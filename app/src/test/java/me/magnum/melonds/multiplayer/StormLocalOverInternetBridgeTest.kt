package me.magnum.melonds.multiplayer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StormLocalOverInternetBridgeTest {

    @After
    fun tearDown() {
        StormLocalOverInternetBridge.stop()
    }

    @Test
    fun envelopeCodecRoundTripsControlAndUdpPayloads() {
        val rawUdp = byteArrayOf(0x00, 0x01, 0x7F, -1, 0x4E, 0x45, 0x54)
        val b64Udp = StormLocalOverInternetBridge.encodeEnvelope(0x02, rawUdp)
        val decodedUdp = StormLocalOverInternetBridge.decodeEnvelope(b64Udp)
        assertNotNull(decodedUdp)
        assertEquals(0x02.toByte(), decodedUdp!!.first)
        assertArrayEquals(rawUdp, decodedUdp.second)

        val ctrlJson = """{"t":"hello","v":1}""".toByteArray(Charsets.UTF_8)
        val b64Ctrl = StormLocalOverInternetBridge.encodeEnvelope(0x01, ctrlJson)
        val decodedCtrl = StormLocalOverInternetBridge.decodeEnvelope(b64Ctrl)
        assertNotNull(decodedCtrl)
        assertEquals(0x01.toByte(), decodedCtrl!!.first)
        assertArrayEquals(ctrlJson, decodedCtrl.second)
    }

    @Test
    fun hostAndListRoomsUseLocalOverInternetMode() {
        val actions = mutableListOf<String>()
        StormLocalOverInternetBridge.transport = StormLocalOverInternetBridge.HttpTransport { _, body ->
            val obj = Json.parseToJsonElement(body).jsonObject
            val action = obj["action"]!!.jsonPrimitive.content
            actions.add(action)
            when (action) {
                "CREATE_ROOM" -> {
                    assertEquals("STORM DS", obj["emulator"]?.jsonPrimitive?.content)
                    assertEquals("local_over_internet", obj["mode"]?.jsonPrimitive?.content)
                    assertEquals("ABCD", obj["roomCode"]?.jsonPrimitive?.content)
                    assertEquals("Mario Kart DS", obj["gameTitle"]?.jsonPrimitive?.content)
                    assertEquals(8, obj["maxPlayers"]?.jsonPrimitive?.intOrNull)
                    """{"ok":true}"""
                }
                "LIST_ROOMS" -> {
                    assertEquals("STORM DS", obj["emulator"]?.jsonPrimitive?.content)
                    assertEquals("local_over_internet", obj["mode"]?.jsonPrimitive?.content)
                    """{"ok":true,"rooms":[{"roomCode":"ABCD","gameTitle":"Mario Kart DS","hostPeerId":"dshost-1","playerCount":2,"maxPlayers":8}]}"""
                }
                else -> """{"ok":true}"""
            }
        }

        val created = StormLocalOverInternetBridge.createAndStartHost(
            roomCode = "ABCD",
            gameTitle = "Mario Kart DS",
            maxPlayers = 8,
        ) { _, _ -> }
        assertTrue(created)
        assertTrue(StormLocalOverInternetBridge.active)
        assertEquals("ABCD", StormLocalOverInternetBridge.activeRoomCode)

        val rooms = StormLocalOverInternetBridge.listRooms()
        assertEquals(1, rooms.size)
        assertEquals("ABCD", rooms[0].roomCode)
        assertEquals("Mario Kart DS", rooms[0].gameTitle)
        assertEquals(2, rooms[0].playerCount)

        StormLocalOverInternetBridge.stop()
        assertTrue("CREATE_ROOM" in actions)
        assertTrue("LIST_ROOMS" in actions)
    }
}
