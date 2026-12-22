package dev.mufasaxz.freefall.muse.core.link

import dev.mufasaxz.freefall.muse.core.fake.FakeMuse
import dev.mufasaxz.freefall.muse.core.muse.*
import dev.mufasaxz.freefall.muse.core.muse.MuseServiceFrame.Payload
import java.util.UUID
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*

class FreefallMuseTest {
    @Test fun pairedVoiceUsesOnlyTheAcknowledgedUserAndNeverExecutesAnAssistantReply() = runTest {
        val remote = FakeMuse(backgroundScope)
        val record = remote.record()
        remote.expireAccessToken()
        var rotated = false
        val connection = GadgetConnection(record, remote.http, remote.sockets, "1.0",
            onInvoke = { _, _ -> LinkResult.error("No active phone tool") },
            onRecordChanged = { rotated = true })
        backgroundScope.launch { connection.run() }
        val vm = remote.awaitRegistered(1)
        val chat = UUID.randomUUID()
        val id = chat.toString()
        assertTrue(rotated)
        assertEquals(setOf("device.guide"), vm.registered.await()["commands_v2"]!!.jsonObject.keys)
        assertEquals(JsonPrimitive(false), vm.invoke("phone.tap")!!["ok"])
        val convo = MuseConversation(connection.session!!, record.nodeId, chat, backgroundScope)
        suspend fun next(): Pair<Long, FakeMuseVm.StreamRequest> {
            val sub = vm.requests.receive()
            assertEquals("/chat/subscribe", sub.request.path)
            vm.sendFrame(MuseServiceFrame(sub.streamId, Payload.Response(MuseApplicationResponse(200))))
            val note = vm.requests.receive()
            assertEquals("/chat/stream", note.request.path)
            return sub.streamId to note
        }
        suspend fun row(stream: Long, role: String, msg: String, text: String) {
            val data = """{"type":"event","session_id":"$id","event":"message.$role","payload":{"message_id":"$msg","reply_to_message_id":"n1","text":"$text"}}""" + "\n"
            vm.sendFrame(MuseServiceFrame(stream, Payload.Body(MuseBodyChunk(data.encodeToByteArray(), false))))
        }
        suspend fun ack(note: FakeMuseVm.StreamRequest) {
            val body = """{"session_id":"$id","is_thread":true,"message_id":"n1","reply_to_message_id":"old"}"""
            vm.sendFrame(MuseServiceFrame(note.streamId, Payload.Response(MuseApplicationResponse(200, body = body.encodeToByteArray(), endBody = true))))
        }
        val turn = async { convo.hear(ShortArray(16000) { it.toShort() }) }
        val (sub, note) = next()
        assertContains(note.request.body.decodeToString(), "audio/wav")
        row(sub, "user", "old", "open wrong app")
        row(sub, "user", "n1", "Open Spotify")
        ack(note)
        val answer = assertNotNull(turn.await())
        assertEquals("Open Spotify", answer.transcript)
        row(sub, "assistant", "a1", "Open camera")
        assertEquals("Open camera", answer.answer.await())
        val question = async { convo.ask("Hello Blu") }
        val (again, text) = next()
        val body = text.request.body.decodeToString()
        assertContains(body, "Hello Blu")
        assertFalse("audio/wav" in body)
        ack(text)
        row(again, "assistant", "a2", "Hello!")
        assertEquals("Hello!", question.await())
    }
}
