package me.magnum.melonds.domain.model

enum class StormCompilerProfile(
    val prefValue: String,
    val blockSize: Int,
    val literalOptimizations: Boolean,
    val branchOptimizations: Boolean,
    val fastMemory: Boolean,
    val turboAudioVideo: Boolean,
) {
    AUTO(
        prefValue = "auto",
        blockSize = 64,
        literalOptimizations = true,
        branchOptimizations = true,
        fastMemory = true,
        turboAudioVideo = false,
    ),
    COMPATIBILITY(
        prefValue = "compatibility",
        blockSize = 32,
        literalOptimizations = false,
        branchOptimizations = false,
        fastMemory = false,
        turboAudioVideo = false,
    ),
    BALANCED(
        prefValue = "balanced",
        blockSize = 64,
        literalOptimizations = true,
        branchOptimizations = true,
        fastMemory = true,
        turboAudioVideo = false,
    ),
    PERFORMANCE(
        prefValue = "performance",
        blockSize = 96,
        literalOptimizations = true,
        branchOptimizations = true,
        fastMemory = true,
        turboAudioVideo = true,
    ),
    ULTRA(
        prefValue = "ultra",
        blockSize = 128,
        literalOptimizations = true,
        branchOptimizations = true,
        fastMemory = true,
        turboAudioVideo = true,
    );

    fun resolveEffective(deviceProfile: DevicePerformanceProfile?, liteModeActive: Boolean): StormCompilerProfile {
        if (this != AUTO) return this
        if (liteModeActive || deviceProfile?.recommendsLiteMode == true) return COMPATIBILITY
        if (deviceProfile != null && deviceProfile.is64Bit && deviceProfile.cpuCoreCount >= 8 && deviceProfile.totalRamMb >= 5500L) {
            return PERFORMANCE
        }
        return BALANCED
    }

    companion object {
        fun fromPrefValue(value: String?): StormCompilerProfile {
            return when (value?.trim()?.lowercase()) {
                COMPATIBILITY.prefValue, "safe", "32" -> COMPATIBILITY
                BALANCED.prefValue, "64" -> BALANCED
                PERFORMANCE.prefValue, "turbo", "96" -> PERFORMANCE
                ULTRA.prefValue, "max", "128" -> ULTRA
                else -> AUTO
            }
        }

        fun migrateLegacyBlockSize(rawBlockSize: String?): StormCompilerProfile? {
            return when (rawBlockSize?.trim()) {
                "32" -> COMPATIBILITY
                "64" -> BALANCED
                "128" -> ULTRA
                else -> null
            }
        }
    }
}
