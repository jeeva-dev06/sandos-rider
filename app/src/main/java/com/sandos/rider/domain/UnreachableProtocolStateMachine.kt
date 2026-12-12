package com.sandos.rider.domain

import com.sandos.rider.data.api.UnreachableAudit
import com.sandos.rider.data.api.UnreachableResolution

/** The checklist items of the customer-unreachable protocol, in the order the rider is guided through them. */
enum class UnreachableStep { CALLS, PING, GATE_PHOTO, WAIT_TIMER }

/**
 * Evidence collected while the customer cannot be reached. All timestamps are epoch milliseconds and are
 * never earlier than [startedAtEpochMs] (the state machine clamps them).
 */
data class UnreachableState(
    val orderId: String,
    val startedAtEpochMs: Long,
    val callAttemptsAtEpochMs: List<Long> = emptyList(),
    val pingSentAtEpochMs: Long? = null,
    val gatePhotoUri: String? = null,
    val gateLat: Double? = null,
    val gateLng: Double? = null,
    val gatePhotoAtEpochMs: Long? = null,
    val resolution: UnreachableResolution? = null,
    val closedAtEpochMs: Long? = null,
) {
    val callAttemptsCount: Int get() = callAttemptsAtEpochMs.size
    val isClosed: Boolean get() = closedAtEpochMs != null
}

sealed interface UnreachableCommand {
    data class LogCall(val atMs: Long) : UnreachableCommand
    data class SendPing(val atMs: Long) : UnreachableCommand
    data class AttachGatePhoto(val uri: String, val lat: Double?, val lng: Double?, val atMs: Long) : UnreachableCommand
    data class Close(val resolution: UnreachableResolution, val atMs: Long) : UnreachableCommand
}

enum class UnreachableError { ALREADY_CLOSED, CHECKLIST_INCOMPLETE, TIMER_NOT_ELAPSED, PHOTO_WITHOUT_GPS, BLANK_PHOTO }

sealed interface UnreachableResult {
    val state: UnreachableState

    data class Ok(override val state: UnreachableState) : UnreachableResult
    data class Rejected(val error: UnreachableError, override val state: UnreachableState) : UnreachableResult
}

/**
 * Audit-proof 5-minute customer-unreachable protocol. A penalty-free close (return to branch / safe drop at
 * the gate) needs ≥ [MIN_CALL_ATTEMPTS] logged calls, ≥ 1 in-app ping, a GPS-stamped gate photo and at least
 * [PROTOCOL_SECONDS] seconds since the protocol started. Pure and total: never throws.
 */
object UnreachableProtocolStateMachine {
    const val PROTOCOL_SECONDS = 300
    const val MIN_CALL_ATTEMPTS = 2

    private const val PROTOCOL_MS = PROTOCOL_SECONDS * 1_000L

    fun start(orderId: String, nowMs: Long): UnreachableState = UnreachableState(orderId = orderId, startedAtEpochMs = nowMs)

    fun reduce(state: UnreachableState, command: UnreachableCommand): UnreachableResult {
        if (state.isClosed) return UnreachableResult.Rejected(UnreachableError.ALREADY_CLOSED, state)
        return when (command) {
            is UnreachableCommand.LogCall ->
                UnreachableResult.Ok(state.copy(callAttemptsAtEpochMs = state.callAttemptsAtEpochMs + clamp(state, command.atMs)))

            // The first ping is the evidence; re-sending keeps the original timestamp.
            is UnreachableCommand.SendPing ->
                UnreachableResult.Ok(state.copy(pingSentAtEpochMs = state.pingSentAtEpochMs ?: clamp(state, command.atMs)))

            is UnreachableCommand.AttachGatePhoto -> when {
                command.uri.isBlank() -> UnreachableResult.Rejected(UnreachableError.BLANK_PHOTO, state)
                !isValidFix(command.lat, command.lng) -> UnreachableResult.Rejected(UnreachableError.PHOTO_WITHOUT_GPS, state)
                // A retake replaces the previous photo.
                else -> UnreachableResult.Ok(
                    state.copy(
                        gatePhotoUri = command.uri,
                        gateLat = command.lat,
                        gateLng = command.lng,
                        gatePhotoAtEpochMs = clamp(state, command.atMs),
                    ),
                )
            }

            is UnreachableCommand.Close -> {
                val at = clamp(state, command.atMs)
                when {
                    !checklistComplete(state) -> UnreachableResult.Rejected(UnreachableError.CHECKLIST_INCOMPLETE, state)
                    elapsedMs(state, at) < PROTOCOL_MS -> UnreachableResult.Rejected(UnreachableError.TIMER_NOT_ELAPSED, state)
                    else -> UnreachableResult.Ok(state.copy(resolution = command.resolution, closedAtEpochMs = at))
                }
            }
        }
    }

    /** Outstanding steps, always in the order CALLS, PING, GATE_PHOTO, WAIT_TIMER. */
    fun remainingSteps(state: UnreachableState, nowMs: Long): List<UnreachableStep> = buildList {
        if (state.callAttemptsCount < MIN_CALL_ATTEMPTS) add(UnreachableStep.CALLS)
        if (state.pingSentAtEpochMs == null) add(UnreachableStep.PING)
        if (!hasGatePhoto(state)) add(UnreachableStep.GATE_PHOTO)
        if (secondsRemaining(state, nowMs) > 0) add(UnreachableStep.WAIT_TIMER)
    }

    /** Seconds left on the 5-minute timer (rounded up), 0 once elapsed; frozen at the close time once closed. */
    fun secondsRemaining(state: UnreachableState, nowMs: Long): Int {
        val leftMs = PROTOCOL_MS - elapsedMs(state, effectiveNow(state, nowMs))
        if (leftMs <= 0L) return 0
        return ((leftMs + 999L) / 1_000L).toInt().coerceIn(0, PROTOCOL_SECONDS)
    }

    fun isEligible(state: UnreachableState, nowMs: Long): Boolean = remainingSteps(state, nowMs).isEmpty()

    /** Immutable snapshot of the evidence for the backend audit trail. */
    fun auditPayload(state: UnreachableState, nowMs: Long, clientEventId: String): UnreachableAudit = UnreachableAudit(
        orderId = state.orderId,
        startedAtEpochMs = state.startedAtEpochMs,
        callAttemptsCount = state.callAttemptsCount,
        callAttemptsAtEpochMs = state.callAttemptsAtEpochMs.toList(),
        pingSentAtEpochMs = state.pingSentAtEpochMs,
        gatePhotoUri = state.gatePhotoUri,
        gateLat = state.gateLat,
        gateLng = state.gateLng,
        eligibleForPenaltyFreeClose = isEligible(state, nowMs),
        resolution = if (state.isClosed) state.resolution else null,
        closedAtEpochMs = state.closedAtEpochMs,
        clientEventId = clientEventId,
    )

    // ------------------------------------------------------------------ helpers

    private fun clamp(state: UnreachableState, atMs: Long): Long = maxOf(atMs, state.startedAtEpochMs)

    private fun effectiveNow(state: UnreachableState, nowMs: Long): Long = state.closedAtEpochMs ?: nowMs

    private fun elapsedMs(state: UnreachableState, atMs: Long): Long =
        if (atMs <= state.startedAtEpochMs) 0L else atMs - state.startedAtEpochMs

    private fun hasGatePhoto(state: UnreachableState): Boolean =
        !state.gatePhotoUri.isNullOrBlank() && isValidFix(state.gateLat, state.gateLng)

    private fun checklistComplete(state: UnreachableState): Boolean =
        state.callAttemptsCount >= MIN_CALL_ATTEMPTS && state.pingSentAtEpochMs != null && hasGatePhoto(state)

    private fun isValidFix(lat: Double?, lng: Double?): Boolean =
        lat != null && lng != null && lat.isFinite() && lng.isFinite() && lat in -90.0..90.0 && lng in -180.0..180.0
}
