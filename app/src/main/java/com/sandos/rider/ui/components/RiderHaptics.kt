package com.sandos.rider.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Distinct tactile haptic signatures for gloved / bike-mount riding. */
enum class RiderHapticEvent {
    NEW_OFFER,
    SLIDE_CONFIRMED,
    BAG_VERIFIED,
    PIN_ACCEPTED,
    PIN_REJECTED,
    CASH_LIMIT_WARNING,
}

object RiderHaptics {
    fun perform(context: Context, event: RiderHapticEvent) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return

            val effect = when (event) {
                RiderHapticEvent.NEW_OFFER ->
                    VibrationEffect.createWaveform(longArrayOf(0, 70, 50, 110, 50, 70), -1)
                RiderHapticEvent.SLIDE_CONFIRMED ->
                    VibrationEffect.createOneShot(45, 220)
                RiderHapticEvent.BAG_VERIFIED ->
                    VibrationEffect.createWaveform(longArrayOf(0, 30, 40, 55), -1)
                RiderHapticEvent.PIN_ACCEPTED ->
                    VibrationEffect.createWaveform(longArrayOf(0, 40, 35, 90), -1)
                RiderHapticEvent.PIN_REJECTED ->
                    VibrationEffect.createWaveform(longArrayOf(0, 60, 45, 90, 45, 60), -1)
                RiderHapticEvent.CASH_LIMIT_WARNING ->
                    VibrationEffect.createWaveform(longArrayOf(0, 90, 70, 90), -1)
            }
            vibrator.vibrate(effect)
        } catch (_: Throwable) {
            // Haptics are best-effort; never interrupt a rider flow.
        }
    }
}
