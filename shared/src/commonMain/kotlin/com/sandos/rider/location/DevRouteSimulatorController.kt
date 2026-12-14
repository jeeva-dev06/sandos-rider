package com.sandos.rider.location

import com.sandos.rider.data.api.GeoPoint
import com.sandos.rider.data.api.LocationPing
import com.sandos.rider.data.map.OsrmRouteProvider
import com.sandos.rider.domain.LiveBroadcastThrottle
import com.sandos.rider.domain.RiderPose
import com.sandos.rider.domain.RoadRoute
import com.sandos.rider.domain.RouteRideSimulator
import com.sandos.rider.domain.SimLegKind
import com.sandos.rider.domain.SimLegPlan
import com.sandos.rider.domain.SimSpeed
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Process-wide "a simulated ride owns the GPS" flag. The Android tracking service reads it to stop
 * pushing real fixes while a dev simulation broadcasts, so the customer never sees two riders.
 */
object SimulatedGpsGate {
    @Volatile
    var active: Boolean = false
}

/** What the floating simulator bar and the map need to show. */
data class SimulatorUiState(
    /** A simulated position currently replaces real GPS. */
    val active: Boolean = false,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val arrived: Boolean = false,
    val speed: SimSpeed = SimSpeed.X1,
    val leg: SimLegKind? = null,
    val orderId: String? = null,
    /** The exact road polyline being driven (shown as the active route while simulating). */
    val path: List<GeoPoint> = emptyList(),
    val roadSnapped: Boolean = false,
    val routeDurationSeconds: Double = 0.0,
    val pose: RiderPose? = null,
    val remainingMeters: Double = 0.0,
    /** Location pings pushed to the backend in this session. */
    val broadcasts: Int = 0,
)

/**
 * Runs a [RouteRideSimulator] on a coroutine: fetches the real road route for a [SimLegPlan], steps the
 * pose every [stepMs], publishes it through [state], and pushes it to the backend through [broadcaster]
 * (the same `POST /api/v1/rider/location` pipeline as real GPS) every [broadcastIntervalMs].
 */
class DevRouteSimulatorController(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val broadcaster: suspend (LocationPing) -> Unit,
    private val routeFetcher: suspend (GeoPoint, GeoPoint) -> RoadRoute = { a, b ->
        OsrmRouteProvider.routeWithActiveLeg(listOf(a, b)).fullRoute
    },
    private val stepMs: Long = STEP_MS,
    broadcastIntervalMs: Long = LiveBroadcastThrottle.DEFAULT_INTERVAL_MS,
) {
    private val sim = RouteRideSimulator()
    private val throttle = LiveBroadcastThrottle(broadcastIntervalMs)
    private val _state = MutableStateFlow(SimulatorUiState())
    val state: StateFlow<SimulatorUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var plan: SimLegPlan? = null
    private var route: RoadRoute? = null

    val isSimulating: Boolean get() = _state.value.active
    val currentPlan: SimLegPlan? get() = plan

    /**
     * Loads [newPlan]'s road route and parks the rider at its start; plays straight away when [autoPlay].
     * Replaces any running leg.
     */
    fun start(newPlan: SimLegPlan, orderId: String?, autoPlay: Boolean) {
        cancelJobs()
        plan = newPlan
        sim.clear()
        throttle.reset()
        SimulatedGpsGate.active = true
        _state.value = _state.value.copy(
            active = true,
            playing = false,
            loading = true,
            arrived = false,
            leg = newPlan.kind,
            orderId = orderId,
            path = listOf(newPlan.origin, newPlan.target),
            roadSnapped = false,
            routeDurationSeconds = 0.0,
            pose = RiderPose(newPlan.origin, 0.0),
            remainingMeters = 0.0,
        )
        loadJob = scope.launch {
            val fetched = try {
                routeFetcher(newPlan.origin, newPlan.target)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val points = fetched?.points?.takeIf { it.size >= 2 } ?: listOf(newPlan.origin, newPlan.target)
            route = fetched
            sim.load(points, newPlan.stopShortMeters)
            publish(loading = false)
            if (autoPlay) play()
        }
    }

    /** ▶ / ⏸. Returns false when there is nothing loaded to play. */
    fun togglePlay(): Boolean {
        if (_state.value.loading) return true
        return if (sim.isPlaying) {
            pause()
            true
        } else {
            play()
        }
    }

    fun play(): Boolean {
        if (!sim.play()) {
            publish()
            return false
        }
        throttle.reset()
        publish()
        tickJob?.cancel()
        tickJob = scope.launch {
            broadcastNow()
            while (isActive && sim.isPlaying) {
                delay(stepMs)
                val arrived = sim.advance(stepMs)
                publish()
                if (arrived) {
                    broadcastNow()
                    break
                }
                if (throttle.shouldSend(clock())) send()
            }
        }

        return true
    }

    fun pause() {
        val wasPlaying = sim.isPlaying
        sim.pause()
        tickJob?.cancel()
        tickJob = null
        publish()
        if (wasPlaying) send()
    }

    fun cycleSpeed(): SimSpeed {
        val next = sim.cycleSpeed()
        _state.value = _state.value.copy(speed = next)
        return next
    }

    /** ↺: back to the start of the leg and drive it again. */
    fun rewindAndPlay() {
        if (!sim.isLoaded) return
        tickJob?.cancel()
        sim.rewind()
        publish()
        play()
    }

    /** Leg finished or the order moved to a stage with nothing to drive: keep the pose, drop the road. */
    fun parkHere() {
        cancelJobs()
        plan = null
        route = null
        sim.clear()
        _state.value = _state.value.copy(
            playing = false,
            loading = false,
            arrived = false,
            leg = null,
            path = emptyList(),
            remainingMeters = 0.0,
        )
    }

    /** Hands GPS back to the real provider. */
    fun stop() {
        cancelJobs()
        plan = null
        route = null
        sim.clear()
        throttle.reset()
        SimulatedGpsGate.active = false
        _state.value = SimulatorUiState(speed = sim.speed)
    }

    private fun cancelJobs() {
        loadJob?.cancel()
        loadJob = null
        tickJob?.cancel()
        tickJob = null
    }

    /**
     * Snapshots the current pose as a ping and pushes it on its own coroutine, so a slow network never
     * stalls the 250 ms ride steps.
     */
    private fun send() {
        val ping = sim.toPing(_state.value.orderId, clock()) ?: return
        scope.launch {
            try {
                broadcaster(ping)
                _state.value = _state.value.copy(broadcasts = _state.value.broadcasts + 1)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best effort, like real GPS telemetry: the next step supersedes a failed push.
            }
        }
    }

    private fun broadcastNow() {
        throttle.shouldSend(clock())
        send()
    }

    private fun publish(loading: Boolean = _state.value.loading) {
        val pose = sim.pose() ?: _state.value.pose
        _state.value = _state.value.copy(
            active = true,
            playing = sim.isPlaying,
            loading = loading,
            arrived = sim.isArrived && sim.isLoaded,
            speed = sim.speed,
            path = if (sim.isLoaded) sim.path else _state.value.path,
            roadSnapped = route?.isRoadSnapped == true,
            routeDurationSeconds = route?.durationSeconds ?: 0.0,
            pose = pose,
            remainingMeters = sim.remainingMeters,
        )
    }

    companion object {
        const val STEP_MS = 250L
    }
}
