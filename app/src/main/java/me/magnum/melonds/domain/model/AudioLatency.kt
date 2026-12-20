package me.magnum.melonds.domain.model

// Supports 6 ms and 12 ms ultra-low audio latency presets.
enum class AudioLatency(val latencyValue: Int) {
    ULTRA_LOW_6MS(3),
    SUPER_LOW_12MS(4),
    LOW(0),
    MEDIUM(1),
    HIGH(2)
}