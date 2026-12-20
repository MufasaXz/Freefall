package dev.mufasaxz.skydive
import org.junit.Test
import org.junit.Assert.*

class CommandsTest {
    @Test fun wake() {
        assertNull(Commands.heard("open camera","nova",false))
        assertEquals("open camera",Commands.heard("hey NOVA open camera","nova",false))
        assertNull(Commands.heard("novato","nova",false))
        assertEquals("stop",Commands.heard("stop","nova",false))
        assertEquals("read screen",Commands.heard("sky dive read screen","Skydive",false))
    }
    @Test fun device() {
        val names=listOf("Phone","Second Phone")
        assertEquals("Second Phone" to "open camera", Commands.route("open camera on second phone",names))
        assertEquals("Phone" to "type Mixed Case", Commands.route("on phone type Mixed Case",names))
        assertEquals(null to "stop",Commands.route("stop",names))
    }
    @Test fun boundaries() {
        listOf("Pay now","Send reply","Delete account","Grant access").forEach {
            assertTrue(Commands.sensitive(it))
            assertFalse(Commands.canAutoTap(it))
        }
        assertTrue(Commands.protectedPackage("com.android.permissioncontroller"))
        assertTrue(Commands.remoteAllowed("open camera"))
        listOf("read screen","tap Send","read messages","copy","swipe down","confirm").forEach {
            assertFalse(Commands.remoteAllowed(it))
        }
    }
    @Test fun localOnly() {
        listOf("127.0.0.1","192.168.100.256","8.8.8.8","host.local","172.32.0.2").forEach {
            assertFalse(Commands.validInviteHost(it))
        }
        assertTrue(Commands.validInviteHost("192.168.43.1"))
        assertTrue(Commands.validInviteHost("172.20.3.8"))
    }
}
