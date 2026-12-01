#pragma once

#include <array>
#include <cstddef>
#include <cstdint>
#include <mutex>
#include <vector>

#include "types.h"

namespace melonDS
{

enum class PokewalkerIrLinkState : int
{
    Off = 0,
    Idle = 1,
    Advertising = 2,
    Connected = 3,
    Synced = 4,
};

enum class PokewalkerScreenMode : int
{
    Home = 0,
    Pokeradar = 1,
    Dowsing = 2,
    Connect = 3,
    Trainer = 4,
};

enum class PokewalkerButton : int
{
    Left = 0,
    Center = 1,
    Right = 2,
};

class PokewalkerDevice
{
public:
    static constexpr size_t kEepromSize = 0x10000; // 64 KB NTR-032 EEPROM
    static constexpr u8 kWireXor = 0xAA;

    static PokewalkerDevice& Instance();

    void SetEnabled(bool enabled);
    bool IsEnabled() const;

    void SetIrLinkActive(bool active);
    void EndIrSession();
    int GetIrLinkState() const;

    void PressButton(int button);
    u32 AddSteps(u32 delta);
    void SetSteps(u32 steps);
    void Reset();

    // 13-element state snapshot:
    // [0]=enabled, [1]=ir_link_state, [2]=steps, [3]=watts, [4]=screen_mode,
    // [5]=menu_index, [6]=caught_count, [7]=items_found, [8]=stroll_active,
    // [9]=route_id, [10]=species_id, [11]=packet_count, [12]=last_ir_cmd
    void GetSnapshot(int32_t* out13) const;

    bool HasPendingRx() const;
    size_t PopPendingRx(u8* outBuf, size_t maxLen);
    void ProcessIrTxPacket(const u8* wireData, size_t len);

    bool LoadEeprom(const u8* data, size_t len);
    bool SaveEeprom(u8* outData, size_t len) const;

private:
    PokewalkerDevice();
    PokewalkerDevice(const PokewalkerDevice&) = delete;
    PokewalkerDevice& operator=(const PokewalkerDevice&) = delete;

    void InitDefaultEepromLocked();
    void SyncRuntimeStatsToEepromLocked();
    void HydrateRuntimeStatsFromEepromLocked();
    void QueueWireResponseLocked(u8 cmd, u8 extra, const u8* payload, size_t payloadLen);
    void QueueRawPacketLocked(const std::vector<u8>& decoded);
    static u16 ComputeChecksum(const u8* data, size_t len);

    mutable std::mutex Mutex;
    std::array<u8, kEepromSize> Eeprom {};
    bool Enabled = true;
    int IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
    u32 SessionId = 0x00000000u;
    u32 PwKey = 0x50573031u; // 'PW01'
    u32 PacketCount = 0;
    u8 LastIrCmd = 0;

    u32 Steps = 0;
    u32 StepRemainderForWatt = 0;
    u32 Watts = 0;
    int ScreenMode = static_cast<int>(PokewalkerScreenMode::Home);
    int MenuIndex = 0;
    u32 CaughtCount = 0;
    u32 ItemsFound = 0;
    bool StrollActive = false;
    u16 RouteId = 1;
    u16 SpeciesId = 25; // Default starter display silhouette (Pikachu-like companion)

    std::vector<u8> PendingRx;
};

} // namespace melonDS
