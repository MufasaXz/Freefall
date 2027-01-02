package dev.mufasaxz.freefall.control.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class RootAccessTest {
    @Test fun requestPolicyAsksOnceUnlessExplicitOrPreviouslyGranted() {
        assertTrue(shouldRequestRoot(explicit = false, attempted = false, wasGranted = false))
        assertFalse(shouldRequestRoot(explicit = false, attempted = true, wasGranted = false))
        assertTrue(shouldRequestRoot(explicit = true, attempted = true, wasGranted = false))
        assertTrue(shouldRequestRoot(explicit = false, attempted = true, wasGranted = true))
    }

    @Test fun useRetriesOnlyWhenPreviouslyGrantedAndNotDenied() {
        val status = RootAccessStatus.TIMED_OUT
        assertTrue(shouldAutoRetryOnUse(status, wasGranted = true, elapsedSinceLastRetryMs = 6_000L))
        assertFalse(shouldAutoRetryOnUse(status, wasGranted = true, elapsedSinceLastRetryMs = 1_000L))
        assertFalse(shouldAutoRetryOnUse(status, wasGranted = false, elapsedSinceLastRetryMs = 6_000L))
        assertFalse(shouldAutoRetryOnUse(RootAccessStatus.DENIED, wasGranted = true, 6_000L))
    }

    @Test fun grantedWhenIdReportsZero() {
        val result = BoundedRootCommandExecutor.Result(0, "0\n", "", false, false, "", true)
        val (status, lastGranted) = classifyRootProbeOutcome(false, result)
        assertEquals(RootAccessStatus.GRANTED, status)
        assertTrue(lastGranted)
    }

    @Test fun denialClearsRememberedGrantButTimeoutDoesNot() {
        val denied = BoundedRootCommandExecutor.Result(77, "", "", false, false, "", false)
        val (deniedStatus, deniedLast) = classifyRootProbeOutcome(true, denied)
        assertEquals(RootAccessStatus.DENIED, deniedStatus)
        assertFalse(deniedLast)

        val timeout = BoundedRootCommandExecutor.Result(-2, "", "", true, false, "", false)
        val (timeoutStatus, timeoutLast) = classifyRootProbeOutcome(true, timeout)
        assertEquals(RootAccessStatus.TIMED_OUT, timeoutStatus)
        assertTrue(timeoutLast)
    }

    @Test fun envelopeRemovesMarkerFromStderr() {
        val envelope = RootCommandEnvelope("echo hi")
        assertTrue(envelope.script.contains("exit 77"))
        assertTrue(envelope.script.contains("\"\$(id -u)\" = 0"))
        assertTrue(envelope.script.startsWith("[ \"\$(id -u)\" = 0 ] || exit 77; "))
        val token = envelope.script.substringAfter("FREEFALL_ROOT_GRANTED_").substringBefore("'")
        assertTrue(token.isNotBlank())
        val output = envelope.inspect("warn: something\nFREEFALL_ROOT_GRANTED_$token\nreal error\n")
        assertTrue(output.granted)
        assertEquals("warn: something\nreal error\n", output.stderr)
        assertFalse(output.denied(completed = true))
        val plain = envelope.inspect("warn: something\nreal error\n")
        assertFalse(plain.granted)
        assertEquals("warn: something\nreal error\n", plain.stderr)
        assertTrue(plain.denied(completed = true))
        assertFalse(plain.denied(completed = false))
    }

    @Test fun dangerousCommandsAreRefusedBeforeRootRuns() {
        assertTrue(rootCommandProblem("") != null)
        assertTrue(rootCommandProblem("rm -rf /") != null)
        assertTrue(rootCommandProblem("rm -rf /*") != null)
        assertTrue(rootCommandProblem("dd if=/dev/zero of=/dev/block/by-name/system") != null)
        assertTrue(rootCommandProblem("mkfs.ext4 /dev/block/by-name/userdata") != null)
        assertTrue(rootCommandProblem("recovery --wipe_data") != null)
        assertEquals(null, rootCommandProblem("getprop ro.build.version.release"))
        assertEquals(null, rootCommandProblem("pm disable-user --user 0 com.example"))
    }

    @Test fun executorTimesOutAndDrainsOutput() {
        val starter = { _: String -> ProcessBuilder("/bin/sh", "-c", "echo out; echo err >&2; sleep 5").start() }
        BoundedRootCommandExecutor(rootAvailable = { true }, onRootDenied = {}, processStarter = starter).use {
            val start = System.nanoTime()
            val result = it.execute("ignored", timeoutMillis = 500L, maxOutputBytes = 4096)
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
            assertTrue(result.timedOut)
            assertFalse(result.ok)
            assertEquals("out\n", result.stdout)
            assertEquals("err\n", result.stderr)
            assertTrue("took $elapsedMs ms", elapsedMs < 4_000L)
        }
    }

    @Test fun executorReportsUnavailableWithoutRoot() {
        var denied = false
        BoundedRootCommandExecutor(rootAvailable = { false }, onRootDenied = { denied = true }).use {
            val result = it.execute("echo hi")
            assertEquals("ROOT_REQUIRED", result.errorCode)
            assertFalse(denied)
        }
    }
}
