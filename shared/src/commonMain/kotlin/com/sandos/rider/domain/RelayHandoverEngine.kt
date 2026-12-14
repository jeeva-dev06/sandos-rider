package com.sandos.rider.domain

import com.sandos.rider.data.api.BreakdownReason
import com.sandos.rider.data.api.RelayHandover
import com.sandos.rider.data.api.RelayStatus
import kotlin.random.Random

enum class RelayError { ILLEGAL_TRANSITION, NO_ORDERS, CODE_FORMAT, CODE_MISMATCH }

/** Breakdown relay: hand the bag (and any COD cash in it) to an incoming rider. */
data class RelayState(
    val status: RelayStatus,
    val orderIds: List<String>,
    val reason: BreakdownReason?,
    val relayId: String? = null,
    val handoverCode: String? = null,
    val incomingRiderName: String? = null,
    val incomingRiderPhone: String? = null,
    val incomingRiderEtaMins: Int? = null,
    val codAmountInBag: Int = 0,
    /** True once HANDED_OVER: the original rider is no longer liable for the COD cash. */
    val codLiabilityLocked: Boolean = false,
    val requestedAtEpochMs: Long? = null,
    val handedOverAtEpochMs: Long? = null,
)

sealed interface RelayCommand {
    data class Request(val reason: BreakdownReason, val orderIds: List<String>, val codAmountInBag: Int) : RelayCommand

    /** Server/demo assigned a rider (carries handoverCode). */
    data class Assigned(val handover: RelayHandover) : RelayCommand

    data class ConfirmHandover(val code: String) : RelayCommand

    data object Cancel : RelayCommand
}

sealed interface RelayTransition {
    val state: RelayState

    data class Ok(override val state: RelayState) : RelayTransition
    data class Rejected(val error: RelayError, override val state: RelayState) : RelayTransition
}

/**
 * ACTIVE → REQUESTING_RELAY → RELAY_ASSIGNED → HANDED_OVER, with Cancel from the two in-flight states.
 * Order ids never change along the way (customer continuity). Pure; never throws.
 */
object RelayHandoverEngine {

    private const val CODE_LENGTH = 4

    fun idle(): RelayState = RelayState(status = RelayStatus.ACTIVE, orderIds = emptyList(), reason = null)

    /** [random] only feeds the locally pre-generated handover code on [RelayCommand.Request]. */
    fun reduce(state: RelayState, command: RelayCommand, nowMs: Long, random: Random = Random.Default): RelayTransition =
        when (command) {
            is RelayCommand.Request -> request(state, command, nowMs, random)
            is RelayCommand.Assigned -> assigned(state, command.handover)
            is RelayCommand.ConfirmHandover -> confirm(state, command.code, nowMs)
            RelayCommand.Cancel -> when (state.status) {
                RelayStatus.REQUESTING_RELAY, RelayStatus.RELAY_ASSIGNED ->
                    RelayTransition.Ok(state.copy(status = RelayStatus.CANCELLED))
                else -> illegal(state)
            }
        }

    /** 4 digits; never 0000, 1234 or all-same digits. */
    fun generateCode(random: Random = Random.Default): String {
        var n = 0
        repeat(16) {
            n = random.nextInt(10_000)
            val candidate = n.toCode()
            if (isAcceptableCode(candidate)) return candidate
        }
        // Pathological source: walk forward deterministically to the nearest acceptable code.
        for (step in 1..10_000) {
            val candidate = ((n + step) % 10_000).toCode()
            if (isAcceptableCode(candidate)) return candidate
        }
        return "4829"
    }

    /** True for exactly four ASCII digits. */
    fun isWellFormedCode(code: String): Boolean = code.length == CODE_LENGTH && code.all { it in '0'..'9' }

    /** Well-formed and not a trivially guessable code (0000, 1234, all-same). */
    fun isAcceptableCode(code: String): Boolean =
        isWellFormedCode(code) && code != "1234" && code.toSet().size > 1

    // ------------------------------------------------------------------ internals

    private fun request(state: RelayState, cmd: RelayCommand.Request, nowMs: Long, random: Random): RelayTransition {
        if (state.status != RelayStatus.ACTIVE) return illegal(state)
        val ids = cmd.orderIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (ids.isEmpty()) return RelayTransition.Rejected(RelayError.NO_ORDERS, state)
        return RelayTransition.Ok(
            RelayState(
                status = RelayStatus.REQUESTING_RELAY,
                orderIds = ids,
                reason = cmd.reason,
                handoverCode = generateCode(random),
                codAmountInBag = cmd.codAmountInBag.coerceAtLeast(0),
                requestedAtEpochMs = nowMs,
            ),
        )
    }

    private fun assigned(state: RelayState, handover: RelayHandover): RelayTransition {
        if (state.status != RelayStatus.REQUESTING_RELAY) return illegal(state)
        val serverCode = handover.handoverCode.trim()
        return RelayTransition.Ok(
            state.copy(
                status = RelayStatus.RELAY_ASSIGNED,
                relayId = handover.relayId,
                handoverCode = if (isWellFormedCode(serverCode)) serverCode else state.handoverCode,
                incomingRiderName = handover.incomingRiderName,
                incomingRiderPhone = handover.incomingRiderPhone,
                incomingRiderEtaMins = handover.incomingRiderEtaMins?.coerceAtLeast(0),
            ),
        )
    }

    private fun confirm(state: RelayState, code: String, nowMs: Long): RelayTransition {
        if (state.status != RelayStatus.RELAY_ASSIGNED) return illegal(state)
        val entered = code.trim()
        if (!isWellFormedCode(entered)) return RelayTransition.Rejected(RelayError.CODE_FORMAT, state)
        if (entered != state.handoverCode) return RelayTransition.Rejected(RelayError.CODE_MISMATCH, state)
        return RelayTransition.Ok(
            state.copy(status = RelayStatus.HANDED_OVER, codLiabilityLocked = true, handedOverAtEpochMs = nowMs),
        )
    }

    private fun illegal(state: RelayState): RelayTransition = RelayTransition.Rejected(RelayError.ILLEGAL_TRANSITION, state)

    private fun Int.toCode(): String = toString().padStart(CODE_LENGTH, '0')
}
