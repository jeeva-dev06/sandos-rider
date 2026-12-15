package com.sandos.rider.e2e

import com.sandos.rider.data.api.RiderError
import com.sandos.rider.domain.ColdStartPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which failures mean "the backend host is still booting" and how long the app waits between readiness probes. */
class ColdStartPolicyTest {

    @Test
    fun gatewayErrorsAndTimeoutsOnAnOnlinePhone_areAColdStart() {
        for (code in 502..504) assertTrue("$code", ColdStartPolicy.isWakeable(RiderError.Http(code, "Bad Gateway"), deviceOnline = true))
        assertTrue(ColdStartPolicy.isWakeable(RiderError.Network, deviceOnline = true))
    }

    @Test
    fun anOfflinePhone_realErrors_andAuthFailures_areNot() {
        assertFalse(ColdStartPolicy.isWakeable(RiderError.Network, deviceOnline = false))
        for (code in listOf(400, 401, 404, 409, 422, 500, 501)) {
            assertFalse("$code", ColdStartPolicy.isWakeable(RiderError.Http(code, "x"), deviceOnline = true))
        }
        assertFalse(ColdStartPolicy.isWakeable(RiderError.Unauthorized, deviceOnline = true))
        assertFalse(ColdStartPolicy.isWakeable(RiderError.Rejected("Wrong or expired OTP"), deviceOnline = true))
    }

    @Test
    fun backoffGrowsThenCaps_withinTheWaitBudget() {
        val steps = (0 until ColdStartPolicy.MAX_PROBES).map(ColdStartPolicy::backoffMs)
        assertEquals(listOf(2_000L, 3_000L, 5_000L, 8_000L), steps.take(4))
        assertTrue(steps.zipWithNext().all { (a, b) -> b >= a })
        assertEquals(10_000L, steps.last())
        assertTrue("a Render cold start (~60 s) fits the budget", steps.sum() in 60_000L..ColdStartPolicy.MAX_WAIT_MS)
    }
}
