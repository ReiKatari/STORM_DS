// Copyright (c) 2026 STORM TEAM. All rights reserved.
// Licensed under the Apache License, Version 2.0.

using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace StormDs.Core.Input;

public readonly record struct XInputPadState(
    uint UserIndex,
    bool IsConnected,
    ushort Buttons,
    byte LeftTrigger,
    byte RightTrigger,
    short ThumbLX,
    short ThumbLY,
    short ThumbRX,
    short ThumbRY);

/// <summary>
/// NativeAOT-compatible XInput gamepad reader supporting Player 1 (port 0), Player 2 (port 1),
/// P1/P2 port swapping, Nintendo DS active-high input bits, and XInput analog/extra-button hotkeys.
/// </summary>
public sealed unsafe class XInputGamepadService
{
    private const int Deadzone = 8000;
    private const int RightStickThreshold = 18000;
    private const byte TriggerThreshold = 90;

    private const ushort XINPUT_GAMEPAD_DPAD_UP = 0x0001;
    private const ushort XINPUT_GAMEPAD_DPAD_DOWN = 0x0002;
    private const ushort XINPUT_GAMEPAD_DPAD_LEFT = 0x0004;
    private const ushort XINPUT_GAMEPAD_DPAD_RIGHT = 0x0008;
    private const ushort XINPUT_GAMEPAD_START = 0x0010;
    private const ushort XINPUT_GAMEPAD_BACK = 0x0020;
    private const ushort XINPUT_GAMEPAD_LEFT_THUMB = 0x0040;
    private const ushort XINPUT_GAMEPAD_RIGHT_THUMB = 0x0080;
    private const ushort XINPUT_GAMEPAD_LEFT_SHOULDER = 0x0100;
    private const ushort XINPUT_GAMEPAD_RIGHT_SHOULDER = 0x0200;
    private const ushort XINPUT_GAMEPAD_A = 0x1000;
    private const ushort XINPUT_GAMEPAD_B = 0x2000;
    private const ushort XINPUT_GAMEPAD_X = 0x4000;
    private const ushort XINPUT_GAMEPAD_Y = 0x8000;

    public static readonly string[] AvailableHotkeyTokens =
    [
        "None",
        "Back+Start",
        "LB+RB",
        "L3",
        "R3",
        "LT",
        "RT",
        "RightStickLeft",
        "RightStickRight",
        "RightStickUp",
        "RightStickDown"
    ];

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_GAMEPAD
    {
        public ushort wButtons;
        public byte bLeftTrigger;
        public byte bRightTrigger;
        public short sThumbLX;
        public short sThumbLY;
        public short sThumbRX;
        public short sThumbRY;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct XINPUT_STATE
    {
        public uint dwPacketNumber;
        public XINPUT_GAMEPAD Gamepad;
    }

    private readonly delegate* unmanaged[Stdcall]<uint, XINPUT_STATE*, uint> _xInputGetState;

    public bool IsSupported => _xInputGetState != null;

    public XInputGamepadService()
    {
        if (!OperatingSystem.IsWindows()) return;

        nint lib = nint.Zero;
        if (!NativeLibrary.TryLoad("xinput1_4.dll", out lib) &&
            !NativeLibrary.TryLoad("xinput9_1_0.dll", out lib) &&
            !NativeLibrary.TryLoad("xinput1_3.dll", out lib))
        {
            return;
        }

        if (NativeLibrary.TryGetExport(lib, "XInputGetState", out nint proc))
        {
            _xInputGetState = (delegate* unmanaged[Stdcall]<uint, XINPUT_STATE*, uint>)proc;
        }
    }

    public bool IsControllerConnected(uint userIndex = 0)
    {
        if (_xInputGetState == null || userIndex > 3) return false;
        XINPUT_STATE state = default;
        return _xInputGetState(userIndex, &state) == 0;
    }

    public IReadOnlyList<uint> GetConnectedPortIndices()
    {
        var list = new List<uint>();
        if (_xInputGetState == null) return list;
        for (uint i = 0; i < 4; i++)
        {
            if (IsControllerConnected(i)) list.Add(i);
        }
        return list;
    }

    public XInputPadState ReadState(uint userIndex)
    {
        if (_xInputGetState == null || userIndex > 3)
        {
            return new XInputPadState(userIndex, false, 0, 0, 0, 0, 0, 0, 0);
        }
        XINPUT_STATE state = default;
        if (_xInputGetState(userIndex, &state) != 0)
        {
            return new XInputPadState(userIndex, false, 0, 0, 0, 0, 0, 0, 0);
        }
        var gp = state.Gamepad;
        return new XInputPadState(userIndex, true, gp.wButtons, gp.bLeftTrigger, gp.bRightTrigger, gp.sThumbLX, gp.sThumbLY, gp.sThumbRX, gp.sThumbRY);
    }

    /// <summary>
    /// Reads active-high NDS button bits from the selected physical XInput port (0..3).
    /// </summary>
    public uint PollNdsButtonMask(uint userIndex = 0, IReadOnlyDictionary<string, string>? hotkeyBindings = null)
    {
        var st = ReadState(userIndex);
        if (!st.IsConnected) return 0;

        ushort b = st.Buttons;
        uint mask = 0;

        // Nintendo layout vs Xbox face buttons: Xbox B->A, Xbox A->B, Xbox Y->X, Xbox X->Y
        if ((b & XINPUT_GAMEPAD_B) != 0) mask |= 1u << 0;      // DS A
        if ((b & XINPUT_GAMEPAD_A) != 0) mask |= 1u << 1;      // DS B
        if ((b & XINPUT_GAMEPAD_BACK) != 0) mask |= 1u << 2;   // Select
        if ((b & XINPUT_GAMEPAD_START) != 0) mask |= 1u << 3;  // Start

        if ((b & XINPUT_GAMEPAD_DPAD_RIGHT) != 0 || st.ThumbLX > Deadzone) mask |= 1u << 4;
        if ((b & XINPUT_GAMEPAD_DPAD_LEFT) != 0 || st.ThumbLX < -Deadzone) mask |= 1u << 5;
        if ((b & XINPUT_GAMEPAD_DPAD_UP) != 0 || st.ThumbLY > Deadzone) mask |= 1u << 6;
        if ((b & XINPUT_GAMEPAD_DPAD_DOWN) != 0 || st.ThumbLY < -Deadzone) mask |= 1u << 7;

        bool rtBoundToHotkey = IsTokenBound(hotkeyBindings, "RT");
        bool ltBoundToHotkey = IsTokenBound(hotkeyBindings, "LT");

        if ((b & XINPUT_GAMEPAD_RIGHT_SHOULDER) != 0 || (!rtBoundToHotkey && st.RightTrigger > TriggerThreshold)) mask |= 1u << 8; // R
        if ((b & XINPUT_GAMEPAD_LEFT_SHOULDER) != 0 || (!ltBoundToHotkey && st.LeftTrigger > TriggerThreshold)) mask |= 1u << 9;   // L
        if ((b & XINPUT_GAMEPAD_Y) != 0) mask |= 1u << 10;     // DS X
        if ((b & XINPUT_GAMEPAD_X) != 0) mask |= 1u << 11;     // DS Y

        return mask;
    }

    /// <summary>
    /// Reads combined P1/P2 NDS button mask, prioritizing primary port (0 or 1 when swapped)
    /// while still allowing a secondary P2 gamepad on port 1/0 to join seamlessly.
    /// </summary>
    public uint PollCombinedNdsButtonMask(bool swapPorts, IReadOnlyDictionary<string, string>? hotkeyBindings = null)
    {
        uint p1Index = swapPorts ? 1u : 0u;
        uint p2Index = swapPorts ? 0u : 1u;
        uint p1Mask = PollNdsButtonMask(p1Index, hotkeyBindings);
        uint p2Mask = PollNdsButtonMask(p2Index, hotkeyBindings);
        return p1Mask | p2Mask;
    }

    public static bool IsTokenPressed(in XInputPadState st, string? token)
    {
        if (!st.IsConnected || string.IsNullOrWhiteSpace(token) || string.Equals(token, "None", StringComparison.OrdinalIgnoreCase))
        {
            return false;
        }
        return token.Trim().ToLowerInvariant() switch
        {
            "back+start" => (st.Buttons & XINPUT_GAMEPAD_BACK) != 0 && (st.Buttons & XINPUT_GAMEPAD_START) != 0,
            "lb+rb" => (st.Buttons & XINPUT_GAMEPAD_LEFT_SHOULDER) != 0 && (st.Buttons & XINPUT_GAMEPAD_RIGHT_SHOULDER) != 0,
            "l3" => (st.Buttons & XINPUT_GAMEPAD_LEFT_THUMB) != 0,
            "r3" => (st.Buttons & XINPUT_GAMEPAD_RIGHT_THUMB) != 0,
            "lt" => st.LeftTrigger > TriggerThreshold,
            "rt" => st.RightTrigger > TriggerThreshold,
            "rightstickleft" => st.ThumbRX < -RightStickThreshold,
            "rightstickright" => st.ThumbRX > RightStickThreshold,
            "rightstickup" => st.ThumbRY > RightStickThreshold,
            "rightstickdown" => st.ThumbRY < -RightStickThreshold,
            _ => false
        };
    }

    public bool IsHotkeyActionActive(string actionId, bool swapPorts, IReadOnlyDictionary<string, string>? bindings)
    {
        if (bindings == null || !bindings.TryGetValue(actionId, out string? token) || string.IsNullOrWhiteSpace(token) || string.Equals(token, "None", StringComparison.OrdinalIgnoreCase))
        {
            return false;
        }
        uint p1Index = swapPorts ? 1u : 0u;
        uint p2Index = swapPorts ? 0u : 1u;
        var st1 = ReadState(p1Index);
        if (IsTokenPressed(in st1, token)) return true;
        var st2 = ReadState(p2Index);
        return IsTokenPressed(in st2, token);
    }

    private static bool IsTokenBound(IReadOnlyDictionary<string, string>? bindings, string token)
    {
        if (bindings == null) return false;
        foreach (string val in bindings.Values)
        {
            if (string.Equals(val, token, StringComparison.OrdinalIgnoreCase)) return true;
        }
        return false;
    }
}
