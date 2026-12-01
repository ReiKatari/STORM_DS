#include "PokewalkerIR.h"

#include <algorithm>
#include <cstring>

#include "VulkanRuntimeControls.h"

namespace melonDS
{

namespace
{
// EEPROM layout offsets aligned with NTR-032 / Pokewalker header & runtime blocks
constexpr size_t kAddrContrast = 0x0008;
constexpr size_t kAddrIdentityMagic = 0x0010;
constexpr size_t kAddrStepsBE = 0x0060;
constexpr size_t kAddrWattsBE = 0x0064;
constexpr size_t kAddrCaughtBE = 0x0068;
constexpr size_t kAddrItemsBE = 0x006C;
constexpr size_t kAddrStrollFlags = 0x0070;
constexpr size_t kAddrRouteBE = 0x0072;
constexpr size_t kAddrSpeciesBE = 0x0074;
constexpr size_t kAddrStrollBlock = 0x8F00;

inline void WriteU16BE(std::array<u8, PokewalkerDevice::kEepromSize>& buf, size_t addr, u16 val)
{
    if (addr + 1 >= buf.size()) return;
    buf[addr] = static_cast<u8>((val >> 8) & 0xFFu);
    buf[addr + 1] = static_cast<u8>(val & 0xFFu);
}

inline void WriteU32BE(std::array<u8, PokewalkerDevice::kEepromSize>& buf, size_t addr, u32 val)
{
    if (addr + 3 >= buf.size()) return;
    buf[addr] = static_cast<u8>((val >> 24) & 0xFFu);
    buf[addr + 1] = static_cast<u8>((val >> 16) & 0xFFu);
    buf[addr + 2] = static_cast<u8>((val >> 8) & 0xFFu);
    buf[addr + 3] = static_cast<u8>(val & 0xFFu);
}

inline u16 ReadU16BE(const std::array<u8, PokewalkerDevice::kEepromSize>& buf, size_t addr)
{
    if (addr + 1 >= buf.size()) return 0;
    return static_cast<u16>((static_cast<u16>(buf[addr]) << 8) | buf[addr + 1]);
}

inline u32 ReadU32BE(const std::array<u8, PokewalkerDevice::kEepromSize>& buf, size_t addr)
{
    if (addr + 3 >= buf.size()) return 0;
    return (static_cast<u32>(buf[addr]) << 24) |
           (static_cast<u32>(buf[addr + 1]) << 16) |
           (static_cast<u32>(buf[addr + 2]) << 8) |
           static_cast<u32>(buf[addr + 3]);
}
} // namespace

PokewalkerDevice& PokewalkerDevice::Instance()
{
    static PokewalkerDevice instance;
    return instance;
}

PokewalkerDevice::PokewalkerDevice()
{
    InitDefaultEepromLocked();
}

void PokewalkerDevice::InitDefaultEepromLocked()
{
    Eeprom.fill(0xFFu);
    std::memset(Eeprom.data(), 0x00, 0x0100);

    // NTR-032 factory calibration & identification signature
    Eeprom[0x0000] = 'N';
    Eeprom[0x0001] = 'T';
    Eeprom[0x0002] = 'R';
    Eeprom[0x0003] = 0x32;
    Eeprom[0x0004] = 0x01; // firmware rev major
    Eeprom[0x0005] = 0x00; // firmware rev minor
    Eeprom[kAddrContrast] = 0x16;
    Eeprom[0x0009] = 0x64; // battery 100%

    Eeprom[kAddrIdentityMagic + 0] = 'P';
    Eeprom[kAddrIdentityMagic + 1] = 'W';
    Eeprom[kAddrIdentityMagic + 2] = 'D';
    Eeprom[kAddrIdentityMagic + 3] = 'S';

    SyncRuntimeStatsToEepromLocked();
}

void PokewalkerDevice::SyncRuntimeStatsToEepromLocked()
{
    WriteU32BE(Eeprom, kAddrStepsBE, Steps);
    WriteU32BE(Eeprom, kAddrWattsBE, Watts);
    WriteU32BE(Eeprom, kAddrCaughtBE, CaughtCount);
    WriteU32BE(Eeprom, kAddrItemsBE, ItemsFound);
    Eeprom[kAddrStrollFlags] = StrollActive ? 0x01u : 0x00u;
    WriteU16BE(Eeprom, kAddrRouteBE, RouteId);
    WriteU16BE(Eeprom, kAddrSpeciesBE, SpeciesId);
}

void PokewalkerDevice::HydrateRuntimeStatsFromEepromLocked()
{
    if (Eeprom[kAddrIdentityMagic + 0] == 'P' &&
        Eeprom[kAddrIdentityMagic + 1] == 'W' &&
        Eeprom[kAddrIdentityMagic + 2] == 'D' &&
        Eeprom[kAddrIdentityMagic + 3] == 'S')
    {
        Steps = ReadU32BE(Eeprom, kAddrStepsBE);
        Watts = std::min<u32>(9999u, ReadU32BE(Eeprom, kAddrWattsBE));
        CaughtCount = ReadU32BE(Eeprom, kAddrCaughtBE);
        ItemsFound = ReadU32BE(Eeprom, kAddrItemsBE);
        StrollActive = (Eeprom[kAddrStrollFlags] & 0x01u) != 0;
        const u16 savedRoute = ReadU16BE(Eeprom, kAddrRouteBE);
        const u16 savedSpecies = ReadU16BE(Eeprom, kAddrSpeciesBE);
        if (savedRoute > 0) RouteId = savedRoute;
        if (savedSpecies > 0) SpeciesId = savedSpecies;
        StepRemainderForWatt = Steps % 20u;
        MelonDSAndroid::VulkanRuntime::SetIrPedometerStepCount(Steps);
    }
    else
    {
        InitDefaultEepromLocked();
    }
}

u16 PokewalkerDevice::ComputeChecksum(const u8* data, size_t len)
{
    u32 sum = 0x0002u;
    for (size_t i = 0; i < len; i += 2)
    {
        if (i == 2)
        {
            continue;
        }
        const u16 hi = static_cast<u16>(data[i]);
        const u16 lo = (i + 1 < len) ? static_cast<u16>(data[i + 1]) : 0u;
        sum += static_cast<u32>((hi << 8) | lo);
    }
    sum = (sum >> 16) + (sum & 0xFFFFu);
    sum = (sum >> 16) + (sum & 0xFFFFu);
    return static_cast<u16>(sum & 0xFFFFu);
}

void PokewalkerDevice::QueueRawPacketLocked(const std::vector<u8>& decoded)
{
    PendingRx.resize(decoded.size());
    for (size_t i = 0; i < decoded.size(); ++i)
    {
        PendingRx[i] = static_cast<u8>(decoded[i] ^ kWireXor);
    }
}

void PokewalkerDevice::QueueWireResponseLocked(u8 cmd, u8 extra, const u8* payload, size_t payloadLen)
{
    const size_t total = 8u + payloadLen;
    std::vector<u8> pkt(total, 0u);
    pkt[0] = cmd;
    pkt[1] = extra;
    pkt[2] = 0;
    pkt[3] = 0;
    pkt[4] = static_cast<u8>((SessionId >> 24) & 0xFFu);
    pkt[5] = static_cast<u8>((SessionId >> 16) & 0xFFu);
    pkt[6] = static_cast<u8>((SessionId >> 8) & 0xFFu);
    pkt[7] = static_cast<u8>(SessionId & 0xFFu);
    if (payload && payloadLen > 0)
    {
        std::memcpy(pkt.data() + 8, payload, payloadLen);
    }
    const u16 chk = ComputeChecksum(pkt.data(), pkt.size());
    pkt[2] = static_cast<u8>((chk >> 8) & 0xFFu);
    pkt[3] = static_cast<u8>(chk & 0xFFu);
    QueueRawPacketLocked(pkt);
}

void PokewalkerDevice::SetEnabled(bool enabled)
{
    std::lock_guard<std::mutex> lock(Mutex);
    Enabled = enabled;
    if (!enabled)
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Off);
        PendingRx.clear();
    }
    else if (IrLinkState == static_cast<int>(PokewalkerIrLinkState::Off))
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
    }
}

bool PokewalkerDevice::IsEnabled() const
{
    std::lock_guard<std::mutex> lock(Mutex);
    return Enabled;
}

void PokewalkerDevice::SetIrLinkActive(bool active)
{
    std::lock_guard<std::mutex> lock(Mutex);
    if (!Enabled)
    {
        Enabled = true;
    }
    if (active)
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Advertising);
        ScreenMode = static_cast<int>(PokewalkerScreenMode::Connect);
    }
    else
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
        PendingRx.clear();
    }
}

void PokewalkerDevice::EndIrSession()
{
    std::lock_guard<std::mutex> lock(Mutex);
    PendingRx.clear();
    if (Enabled)
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
    }
}

int PokewalkerDevice::GetIrLinkState() const
{
    std::lock_guard<std::mutex> lock(Mutex);
    return IrLinkState;
}

void PokewalkerDevice::PressButton(int button)
{
    std::lock_guard<std::mutex> lock(Mutex);
    if (!Enabled) return;

    const auto screen = static_cast<PokewalkerScreenMode>(ScreenMode);
    if (button == static_cast<int>(PokewalkerButton::Left))
    {
        if (screen == PokewalkerScreenMode::Pokeradar)
        {
            MenuIndex = (MenuIndex + 3) % 4;
        }
        else if (screen == PokewalkerScreenMode::Dowsing)
        {
            MenuIndex = (MenuIndex + 5) % 6;
        }
        else
        {
            ScreenMode = (ScreenMode + 4) % 5;
            MenuIndex = 0;
        }
    }
    else if (button == static_cast<int>(PokewalkerButton::Right))
    {
        if (screen == PokewalkerScreenMode::Pokeradar)
        {
            MenuIndex = (MenuIndex + 1) % 4;
        }
        else if (screen == PokewalkerScreenMode::Dowsing)
        {
            MenuIndex = (MenuIndex + 1) % 6;
        }
        else
        {
            ScreenMode = (ScreenMode + 1) % 5;
            MenuIndex = 0;
        }
    }
    else if (button == static_cast<int>(PokewalkerButton::Center))
    {
        switch (screen)
        {
        case PokewalkerScreenMode::Home:
            ScreenMode = static_cast<int>(PokewalkerScreenMode::Pokeradar);
            MenuIndex = 0;
            break;
        case PokewalkerScreenMode::Pokeradar:
            if (Watts >= 10u)
            {
                Watts -= 10u;
                CaughtCount += 1u;
                SyncRuntimeStatsToEepromLocked();
            }
            else
            {
                ScreenMode = static_cast<int>(PokewalkerScreenMode::Home);
            }
            break;
        case PokewalkerScreenMode::Dowsing:
            if (Watts >= 3u)
            {
                Watts -= 3u;
                ItemsFound += 1u;
                SyncRuntimeStatsToEepromLocked();
            }
            else
            {
                ScreenMode = static_cast<int>(PokewalkerScreenMode::Home);
            }
            break;
        case PokewalkerScreenMode::Connect:
            if (IrLinkState == static_cast<int>(PokewalkerIrLinkState::Advertising))
            {
                IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
                PendingRx.clear();
            }
            else
            {
                IrLinkState = static_cast<int>(PokewalkerIrLinkState::Advertising);
            }
            break;
        case PokewalkerScreenMode::Trainer:
            ScreenMode = static_cast<int>(PokewalkerScreenMode::Home);
            MenuIndex = 0;
            break;
        }
    }
}

u32 PokewalkerDevice::AddSteps(u32 delta)
{
    std::lock_guard<std::mutex> lock(Mutex);
    if (delta == 0) return Steps;

    Steps += delta;
    const u32 totalRem = StepRemainderForWatt + delta;
    const u32 earnedWatts = totalRem / 20u;
    StepRemainderForWatt = totalRem % 20u;
    Watts = std::min<u32>(9999u, Watts + earnedWatts);
    SyncRuntimeStatsToEepromLocked();
    MelonDSAndroid::VulkanRuntime::SetIrPedometerStepCount(Steps);
    return Steps;
}

void PokewalkerDevice::SetSteps(u32 steps)
{
    std::lock_guard<std::mutex> lock(Mutex);
    if (steps >= Steps)
    {
        const u32 delta = steps - Steps;
        const u32 totalRem = StepRemainderForWatt + delta;
        Watts = std::min<u32>(9999u, Watts + (totalRem / 20u));
        StepRemainderForWatt = totalRem % 20u;
    }
    else
    {
        Watts = std::min<u32>(9999u, steps / 20u);
        StepRemainderForWatt = steps % 20u;
    }
    Steps = steps;
    SyncRuntimeStatsToEepromLocked();
    MelonDSAndroid::VulkanRuntime::SetIrPedometerStepCount(Steps);
}

void PokewalkerDevice::Reset()
{
    std::lock_guard<std::mutex> lock(Mutex);
    Steps = 0;
    StepRemainderForWatt = 0;
    Watts = 0;
    ScreenMode = static_cast<int>(PokewalkerScreenMode::Home);
    MenuIndex = 0;
    CaughtCount = 0;
    ItemsFound = 0;
    StrollActive = false;
    RouteId = 1;
    SpeciesId = 25;
    SessionId = 0;
    PacketCount = 0;
    LastIrCmd = 0;
    PendingRx.clear();
    if (Enabled)
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
    }
    InitDefaultEepromLocked();
    MelonDSAndroid::VulkanRuntime::SetIrPedometerStepCount(0);
}

void PokewalkerDevice::GetSnapshot(int32_t* out13) const
{
    if (!out13) return;
    std::lock_guard<std::mutex> lock(Mutex);
    out13[0] = Enabled ? 1 : 0;
    out13[1] = IrLinkState;
    out13[2] = static_cast<int32_t>(std::min<u32>(Steps, 0x7FFFFFFFu));
    out13[3] = static_cast<int32_t>(Watts);
    out13[4] = ScreenMode;
    out13[5] = MenuIndex;
    out13[6] = static_cast<int32_t>(CaughtCount);
    out13[7] = static_cast<int32_t>(ItemsFound);
    out13[8] = StrollActive ? 1 : 0;
    out13[9] = static_cast<int32_t>(RouteId);
    out13[10] = static_cast<int32_t>(SpeciesId);
    out13[11] = static_cast<int32_t>(PacketCount);
    out13[12] = static_cast<int32_t>(LastIrCmd);
}

bool PokewalkerDevice::HasPendingRx() const
{
    std::lock_guard<std::mutex> lock(Mutex);
    if (!PendingRx.empty()) return true;
    return Enabled && IrLinkState == static_cast<int>(PokewalkerIrLinkState::Advertising);
}

size_t PokewalkerDevice::PopPendingRx(u8* outBuf, size_t maxLen)
{
    if (!outBuf || maxLen == 0) return 0;
    std::lock_guard<std::mutex> lock(Mutex);
    if (!PendingRx.empty())
    {
        const size_t n = std::min(maxLen, PendingRx.size());
        std::memcpy(outBuf, PendingRx.data(), n);
        PendingRx.erase(PendingRx.begin(), PendingRx.begin() + static_cast<ptrdiff_t>(n));
        return n;
    }
    if (Enabled && IrLinkState == static_cast<int>(PokewalkerIrLinkState::Advertising))
    {
        // Pokewalker 1-byte advertising beacon (0xFC ^ 0xAA = 0x56)
        outBuf[0] = static_cast<u8>(0xFCu ^ kWireXor);
        return 1;
    }
    return 0;
}

void PokewalkerDevice::ProcessIrTxPacket(const u8* wireData, size_t len)
{
    if (!wireData || len == 0) return;
    std::lock_guard<std::mutex> lock(Mutex);
    if (!Enabled) return;

    std::vector<u8> d(len);
    for (size_t i = 0; i < len; ++i)
    {
        d[i] = static_cast<u8>(wireData[i] ^ kWireXor);
    }

    const u8 cmd = d[0];
    LastIrCmd = cmd;
    PacketCount += 1u;

    switch (cmd)
    {
    case 0xFA: // DS SYN
    {
        u32 dsKey = 0;
        if (d.size() >= 8)
        {
            dsKey = (static_cast<u32>(d[4]) << 24) |
                    (static_cast<u32>(d[5]) << 16) |
                    (static_cast<u32>(d[6]) << 8) |
                    static_cast<u32>(d[7]);
        }
        SessionId = dsKey ^ PwKey;
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Connected);

        std::vector<u8> reply(8, 0u);
        reply[0] = 0xF8u;
        reply[1] = 0x02u;
        reply[4] = static_cast<u8>((PwKey >> 24) & 0xFFu);
        reply[5] = static_cast<u8>((PwKey >> 16) & 0xFFu);
        reply[6] = static_cast<u8>((PwKey >> 8) & 0xFFu);
        reply[7] = static_cast<u8>(PwKey & 0xFFu);
        const u16 chk = ComputeChecksum(reply.data(), reply.size());
        reply[2] = static_cast<u8>((chk >> 8) & 0xFFu);
        reply[3] = static_cast<u8>(chk & 0xFFu);
        QueueRawPacketLocked(reply);
        break;
    }

    case 0x20: // Read Identity (104 bytes)
    {
        SyncRuntimeStatsToEepromLocked();
        QueueWireResponseLocked(0x22u, 0x02u, Eeprom.data(), 0x68u);
        break;
    }

    case 0x24: // Write Identity
    {
        if (d.size() > 8)
        {
            const size_t copyLen = std::min<size_t>(d.size() - 8u, 0x68u);
            std::memcpy(Eeprom.data(), d.data() + 8u, copyLen);
            SyncRuntimeStatsToEepromLocked();
        }
        QueueWireResponseLocked(0x26u, 0x02u, nullptr, 0);
        break;
    }

    case 0x0C: // Read EEPROM
    {
        SyncRuntimeStatsToEepromLocked();
        u16 addr = 0;
        size_t readLen = 16;
        if (d.size() >= 11)
        {
            addr = static_cast<u16>((static_cast<u16>(d[8]) << 8) | d[9]);
            readLen = std::min<size_t>(128u, d[10]);
        }
        else if (d.size() >= 7)
        {
            addr = static_cast<u16>((static_cast<u16>(d[4]) << 8) | d[5]);
            readLen = std::min<size_t>(128u, d[6]);
        }
        if (static_cast<size_t>(addr) + readLen > kEepromSize)
        {
            readLen = kEepromSize - static_cast<size_t>(addr);
        }
        QueueWireResponseLocked(0x0Eu, 0x02u, Eeprom.data() + addr, readLen);
        break;
    }

    case 0x0A: // Write EEPROM
    case 0x06: // Direct Write EEPROM
    {
        if (d.size() > 10)
        {
            const size_t addr = static_cast<size_t>((static_cast<u16>(d[8]) << 8) | d[9]);
            const size_t avail = kEepromSize > addr ? (kEepromSize - addr) : 0u;
            const size_t writeLen = std::min(d.size() - 10u, avail);
            if (writeLen > 0)
            {
                std::memcpy(Eeprom.data() + addr, d.data() + 10u, writeLen);
            }
        }
        QueueWireResponseLocked(0x04u, 0x02u, nullptr, 0);
        break;
    }

    case 0x32: // Start Stroll / Receive Pokemon
    {
        if (d.size() > 8)
        {
            const size_t copyLen = std::min<size_t>(d.size() - 8u, 128u);
            std::memcpy(Eeprom.data() + kAddrStrollBlock, d.data() + 8u, copyLen);
            if (d.size() >= 12)
            {
                const u16 sp = static_cast<u16>((static_cast<u16>(d[8]) << 8) | d[9]);
                const u16 rt = static_cast<u16>((static_cast<u16>(d[10]) << 8) | d[11]);
                if (sp > 0 && sp < 500) SpeciesId = sp;
                if (rt > 0 && rt < 64) RouteId = rt;
            }
        }
        StrollActive = true;
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Synced);
        SyncRuntimeStatsToEepromLocked();
        QueueWireResponseLocked(0x34u, 0x02u, nullptr, 0);
        break;
    }

    case 0x40: // Return from Stroll / Send Steps, Watts & Gifts
    {
        SyncRuntimeStatsToEepromLocked();
        std::array<u8, 16> summary {};
        summary[0] = static_cast<u8>((Steps >> 24) & 0xFFu);
        summary[1] = static_cast<u8>((Steps >> 16) & 0xFFu);
        summary[2] = static_cast<u8>((Steps >> 8) & 0xFFu);
        summary[3] = static_cast<u8>(Steps & 0xFFu);
        summary[4] = static_cast<u8>((Watts >> 8) & 0xFFu);
        summary[5] = static_cast<u8>(Watts & 0xFFu);
        summary[6] = static_cast<u8>(CaughtCount & 0xFFu);
        summary[7] = static_cast<u8>(ItemsFound & 0xFFu);
        summary[8] = StrollActive ? 0x01u : 0x00u;
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Synced);
        QueueWireResponseLocked(0x42u, 0x02u, summary.data(), summary.size());
        break;
    }

    case 0x52: // Clear Stroll
    {
        StrollActive = false;
        SyncRuntimeStatsToEepromLocked();
        QueueWireResponseLocked(0x54u, 0x02u, nullptr, 0);
        break;
    }

    case 0x60: // Step & Watt Peer Sync
    {
        SyncRuntimeStatsToEepromLocked();
        std::array<u8, 8> stats {};
        stats[0] = static_cast<u8>((Steps >> 24) & 0xFFu);
        stats[1] = static_cast<u8>((Steps >> 16) & 0xFFu);
        stats[2] = static_cast<u8>((Steps >> 8) & 0xFFu);
        stats[3] = static_cast<u8>(Steps & 0xFFu);
        stats[4] = static_cast<u8>((Watts >> 8) & 0xFFu);
        stats[5] = static_cast<u8>(Watts & 0xFFu);
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Synced);
        QueueWireResponseLocked(0x62u, 0x02u, stats.data(), stats.size());
        break;
    }

    case 0x66: // Disconnect
    {
        IrLinkState = static_cast<int>(PokewalkerIrLinkState::Idle);
        QueueWireResponseLocked(0x68u, 0x02u, nullptr, 0);
        break;
    }

    case 0xF4: // Factory Reset
    {
        Steps = 0;
        StepRemainderForWatt = 0;
        Watts = 0;
        CaughtCount = 0;
        ItemsFound = 0;
        StrollActive = false;
        InitDefaultEepromLocked();
        MelonDSAndroid::VulkanRuntime::SetIrPedometerStepCount(0);
        QueueWireResponseLocked(0xF6u, 0x02u, nullptr, 0);
        break;
    }

    default:
        QueueWireResponseLocked(0x04u, 0x02u, nullptr, 0);
        break;
    }
}

bool PokewalkerDevice::LoadEeprom(const u8* data, size_t len)
{
    if (!data || len < kEepromSize) return false;
    std::lock_guard<std::mutex> lock(Mutex);
    std::memcpy(Eeprom.data(), data, kEepromSize);
    HydrateRuntimeStatsFromEepromLocked();
    return true;
}

bool PokewalkerDevice::SaveEeprom(u8* outData, size_t len) const
{
    if (!outData || len < kEepromSize) return false;
    std::lock_guard<std::mutex> lock(Mutex);
    auto* self = const_cast<PokewalkerDevice*>(this);
    self->SyncRuntimeStatsToEepromLocked();
    std::memcpy(outData, Eeprom.data(), kEepromSize);
    return true;
}

} // namespace melonDS
