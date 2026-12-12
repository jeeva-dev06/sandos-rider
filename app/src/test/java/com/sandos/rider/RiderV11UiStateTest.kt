package com.sandos.rider

import com.sandos.rider.data.api.BreakReason
import com.sandos.rider.data.api.ShiftControlsState
import com.sandos.rider.data.prefs.AppSettings
import com.sandos.rider.data.prefs.InMemorySettingsRepository
import com.sandos.rider.domain.ShiftControlsReducer as R
import com.sandos.rider.domain.ShiftError
import com.sandos.rider.domain.ShiftResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiderV11UiStateTest {
    private val t0 = 1_000_000L
    private val min = 60_000L

    private fun onBreak(now: Long = t0): ShiftControlsState =
        (R.startBreak(ShiftControlsState(), BreakReason.FUEL, now, false) as ShiftResult.Ok).state

    @Test fun startBreakSetsFifteenMinutes() {
        val s = onBreak()
        assertTrue(s.isOnBreak)
        assertEquals(t0 + 15 * min, s.breakEndsAtEpochMs)
        assertEquals(BreakReason.FUEL, s.breakReason)
        assertEquals(1, s.breaksUsedToday)
    }

    @Test fun endBreakClearsButKeepsCount() {
        val ended = (R.endBreak(onBreak()) as ShiftResult.Ok).state
        assertFalse(ended.isOnBreak)
        assertNull(ended.breakEndsAtEpochMs)
        assertNull(ended.breakReason)
        assertEquals(1, ended.breaksUsedToday)
    }

    @Test fun endBreakWhenNotOnBreakRejected() {
        val r = R.endBreak(ShiftControlsState()) as ShiftResult.Rejected
        assertEquals(ShiftError.NOT_ON_BREAK, r.error)
    }

    @Test fun doubleStartRejected() {
        val r = R.startBreak(onBreak(), BreakReason.REST, t0 + 1000, false) as ShiftResult.Rejected
        assertEquals(ShiftError.ALREADY_ON_BREAK, r.error)
        assertEquals(1, r.state.breaksUsedToday)
    }

    @Test fun activeOrderRefusesBreak() {
        val r = R.startBreak(ShiftControlsState(), BreakReason.WATER, t0, true) as ShiftResult.Rejected
        assertEquals(ShiftError.ACTIVE_ORDER, r.error)
        assertFalse(r.state.isOnBreak)
    }

    @Test fun limitOfThreePerDay() {
        var s = ShiftControlsState()
        var now = t0
        repeat(3) {
            s = (R.startBreak(s, BreakReason.REST, now, false) as ShiftResult.Ok).state
            now += 16 * min
            s = R.tick(s, now)
            assertFalse(s.isOnBreak)
        }
        assertEquals(3, s.breaksUsedToday)
        val r = R.startBreak(s, BreakReason.REST, now, false) as ShiftResult.Rejected
        assertEquals(ShiftError.BREAK_LIMIT_REACHED, r.error)
    }

    @Test fun tickAutoEndsOnlyAfterExpiry() {
        val s = onBreak()
        assertTrue(R.tick(s, t0 + 14 * min).isOnBreak)
        assertTrue(R.tick(s, t0 + 15 * min - 1).isOnBreak)
        val ended = R.tick(s, t0 + 15 * min)
        assertFalse(ended.isOnBreak)
        assertNull(ended.breakEndsAtEpochMs)
        assertEquals(1, ended.breaksUsedToday)
    }

    @Test fun secondsLeftCountsDown() {
        val s = onBreak()
        assertEquals(900, R.breakSecondsLeft(s, t0))
        assertEquals(899, R.breakSecondsLeft(s, t0 + 1000))
        assertEquals(1, R.breakSecondsLeft(s, t0 + 15 * min - 1))
        assertEquals(0, R.breakSecondsLeft(s, t0 + 15 * min))
        assertEquals(0, R.breakSecondsLeft(s, t0 + 20 * min))
        assertEquals(0, R.breakSecondsLeft(ShiftControlsState(), t0))
    }

    @Test fun streakProtectedDuringBreakNotAfter() {
        val s = onBreak()
        assertTrue(R.suppressesOffers(s, t0 + 5 * min))
        assertTrue(R.isStreakProtected(s, t0 + 5 * min))
        assertFalse(R.suppressesOffers(s, t0 + 15 * min))
        assertFalse(R.isStreakProtected(R.tick(s, t0 + 16 * min), t0 + 16 * min))
        assertFalse(R.isStreakProtected(ShiftControlsState(), t0))
    }

    @Test fun headingHomeNeedsArea() {
        val base = ShiftControlsState()
        val r = R.setHeadingHome(base, true) as ShiftResult.Rejected
        assertEquals(ShiftError.HOME_AREA_MISSING, r.error)
        assertFalse(r.state.headingHomeEnabled)
        val withArea = R.setHomeArea(base, "Tambaram", null, null)
        val ok = R.setHeadingHome(withArea, true) as ShiftResult.Ok
        assertTrue(ok.state.headingHomeEnabled)
        // disabling is always allowed
        assertTrue(R.setHeadingHome(base, false) is ShiftResult.Ok)
    }

    @Test fun setHomeAreaFillsPresetCoords() {
        val s = R.setHomeArea(ShiftControlsState(), "Tambaram", null, null)
        assertEquals(12.9249, s.homeLat!!, 1e-6)
        assertEquals(80.1000, s.homeLng!!, 1e-6)
        val ta = R.setHomeArea(ShiftControlsState(), "தாம்பரம்", null, null)
        assertEquals(12.9249, ta.homeLat!!, 1e-6)
        val custom = R.setHomeArea(ShiftControlsState(), "My street", 13.0, 80.0)
        assertEquals(13.0, custom.homeLat!!, 1e-6)
        val unknown = R.setHomeArea(ShiftControlsState(), "Nowhere", null, null)
        assertNull(unknown.homeLat)
        assertEquals(5, R.HOME_AREA_PRESETS.size)
    }

    @Test fun isTowardsHomeGeometry() {
        val home = (R.setHeadingHome(R.setHomeArea(ShiftControlsState(), "Tambaram", null, null), true) as ShiftResult.Ok).state
        val branchLat = 12.9400; val branchLng = 80.2300 // OMR branch
        assertTrue(R.isTowardsHome(home, branchLat, branchLng, 12.9171, 80.1923)) // Medavakkam
        assertFalse(R.isTowardsHome(home, branchLat, branchLng, 12.9850, 80.2450)) // Taramani
        // disabled or unknown home => always true
        assertTrue(R.isTowardsHome(home.copy(headingHomeEnabled = false), branchLat, branchLng, 12.9850, 80.2450))
        assertTrue(R.isTowardsHome(home.copy(homeLat = null), branchLat, branchLng, 12.9850, 80.2450))
    }

    @Test fun settingsRoundTripKeepsBreakFields() = runTest {
        val repo = InMemorySettingsRepository(AppSettings())
        val shift = onBreak().copy(
            headingHomeEnabled = true, homeAreaName = "Porur", homeLat = 13.0382, homeLng = 80.1565,
            rainGloveModeEnabled = true, voiceCuesEnabled = false,
        )
        repo.update { R.toSettings(shift, it) }
        val saved = repo.settings.first()
        assertTrue(saved.headingHomeEnabled)
        assertEquals("Porur", saved.homeAreaName)
        assertEquals(13.0382, saved.homeLat!!, 1e-6)
        assertTrue(saved.rainGloveMode)
        assertFalse(saved.voiceCues)

        val previous = onBreak(t0 + 5000)
        val restored = R.fromSettings(saved, previous)
        assertEquals("Porur", restored.homeAreaName)
        assertTrue(restored.rainGloveModeEnabled)
        assertFalse(restored.voiceCuesEnabled)
        assertTrue(restored.isOnBreak)
        assertEquals(previous.breakEndsAtEpochMs, restored.breakEndsAtEpochMs)
        assertEquals(previous.breakReason, restored.breakReason)
        assertEquals(previous.breaksUsedToday, restored.breaksUsedToday)
        assertFalse(R.fromSettings(saved).isOnBreak)
    }
}
