package me.magnum.melonds.ui.emulator.rewind

/**
 * Calibrated 60Hz slow-motion rewind stepper for STORM DS (E247, E249).
 * Ensures 0.5x is genuinely slow-motion (0.10 frames/tick divided by snapshot interval)
 * and monotonic across all 6 radial-wheel speed tiers (0.5x..4.0x).
 */
object RewindSpeedStepper {
    const val REWIND_SLOWMO_05X_RATE: Float = 0.10f
    const val targetFrameDurationNs: Long = 16_666_667L

    fun computeStepRate(speedMultiplier: Float, rewindInterval: Int): Float {
        val m = speedMultiplier.coerceIn(0.5f, 4.0f)
        val effInterval = rewindInterval.coerceAtLeast(1).toFloat()
        val baseRate = when {
            m <= 0.55f -> 0.10f
            m <= 1.05f -> 0.25f
            m <= 1.55f -> 0.50f
            m <= 2.05f -> 1.00f
            m <= 3.05f -> 2.00f
            else -> 3.50f
        }
        return baseRate / effInterval
    }

    fun computeStepDelayMs(rewindActive: Boolean): Long {
        if (!rewindActive) return 0L
        return (targetFrameDurationNs / 1_000_000L).coerceAtLeast(16L)
    }
}
