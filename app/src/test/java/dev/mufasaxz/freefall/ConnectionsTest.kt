package dev.mufasaxz.freefall

import android.provider.Settings
import org.junit.Assert.*
import org.junit.Test

class ConnectionsTest {
    @Test
    fun wirelessSpelling() {
        val line =
            "open Wi-Fi and connect to My Home with password C capital and 1233 and R small at sign four"
        val req = requireNotNull(ConnectionRequest.parse(line))
        assertEquals("My Home", req.name)
        assertEquals("C1233r@4", req.key)
        assertEquals(
            "C1233r#4",
            ConnectionRequest.spell("capital c one two three three small R hash 4"),
        )
        assertEquals("Cats!Hi.45", ConnectionRequest.spell("Cats!Hi.45"))
        assertEquals("Cup of Tea", ConnectionRequest.spell("\"Cup of Tea\""))
        assertFalse(Commands.remoteAllowed(line))
        assertEquals("Private request", ConnectionRequest.display(line))
        assertFalse(req.toString().contains(req.key!!))
        assertEquals(
            "Home",
            ConnectionRequest.parse("connect to WLAN named Home password is abcdefgh")?.name,
        )
        assertNull(ConnectionRequest.parse("tell me how to connect to wifi home"))
        assertNull(ConnectionRequest.parse("do not disconnect Phone 2"))
    }

    @Test
    fun dropsOnlyAnIdentifiedLink() {
        assertEquals("other phone", ConnectionRequest.phoneTarget("the other connected device"))
        assertEquals("main phone", ConnectionRequest.phoneTarget("this phone from the main phone"))
        assertEquals("phone 3", ConnectionRequest.phoneTarget("Phone 3 from this phone"))
        assertTrue(ConnectionRequest.sensitive("join Home with key abcdefghi"))
    }

    @Test
    fun specificDeviceOrPanel() {
        assertEquals(
            "Car Audio",
            ConnectionRequest.parse("open Bluetooth then connect to device named Car Audio")?.name,
        )
        assertEquals("Wave", ConnectionRequest.parse("pair with Wave via Bluetooth")?.name)
        assertEquals(
            true,
            ConnectionRequest.parse("disconnect from bluetooth device named Boom")?.drop,
        )
        assertEquals("phone", ConnectionRequest.parse("disconnect from main phone")?.radio)
        assertEquals(
            "Main",
            PhoneTask.peerName("my main phone", listOf("Main"), mapOf("Main Phone" to "Main")),
        )
        assertEquals(
            Settings.ACTION_SETTINGS,
            (DeviceControls.parse("open phone settings") as DeviceControls.Panel).intent,
        )
        assertEquals(
            Settings.ACTION_BLUETOOTH_SETTINGS,
            (DeviceControls.parse("open bluetooh") as DeviceControls.Panel).intent,
        )
    }
}
