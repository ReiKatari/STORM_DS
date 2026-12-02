/*
    Copyright 2026 STORM TEAM. All rights reserved.
    Unified STORM CORE & STORM COMPILER architectural constants and telemetry.
*/

#ifndef STORM_CORE_CONFIG_H
#define STORM_CORE_CONFIG_H

#include <cstdint>

namespace melonDS
{

inline constexpr const char* STORM_CORE_NAME = "STORM CORE";
inline constexpr const char* STORM_COMPILER_NAME = "STORM COMPILER";

inline constexpr unsigned STORM_COMPILER_MIN_BLOCK_SIZE = 1u;
inline constexpr unsigned STORM_COMPILER_DEFAULT_BLOCK_SIZE = 64u;
inline constexpr unsigned STORM_COMPILER_MAX_BLOCK_SIZE = 128u;
inline constexpr size_t STORM_COMPILER_MAX_RETIRED_BLOCKS = 8192u;

struct StormCompilerTelemetry
{
    uint64_t CompiledBlocks = 0;
    uint64_t RestoredBlocks = 0;
    uint64_t Invalidations = 0;
    uint64_t CacheResets = 0;
    unsigned ActiveMaxBlockSize = STORM_COMPILER_DEFAULT_BLOCK_SIZE;
    bool FastMemActive = false;
};

}

#endif // STORM_CORE_CONFIG_H
