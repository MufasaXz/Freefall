package dev.mufasaxz.freefall

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Browser
import java.time.Duration
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneTaskTest {
    private val clock
        get() = shadowOf(Looper.getMainLooper())

    private fun choice(sky: Sky, allow: Boolean) =
        sky.ui!!
            .window
            .decorView
            .findViewWithTag<android.view.View>(if (allow) "phone.allow" else "phone.decline")

    private fun connected(test: (Sky, Mesh, Mesh.Link, MutableList<JSONObject>) -> Unit) {
        val session = Robolectric.buildService(Session::class.java).create()
        val sky = session.get().sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .apply()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val mesh = session.get().mesh
        val packets = mutableListOf<JSONObject>()
        val link = Mesh.Link("test", "Wi-Fi", { packets.add(JSONObject(it)) }, {})
        mesh.peers["Phone 2"] = link
        try {
            test(sky, mesh, link, packets)
        } finally {
            host.pause().stop().destroy()
            session.destroy()
        }
    }

    @Test
    fun severalPhonesStartTogetherAfterOneReview() = connected { sky, mesh, _, packets ->
        val third = mutableListOf<JSONObject>()
        mesh.peers["Phone 3"] = Mesh.Link("third", "Wi-Fi", { third.add(JSONObject(it)) }, {})
        sky.prefs.edit().putBoolean("review", true).apply()
        packets.clear()
        sky.engine.run("draw a lantern on Phone 2 and write good evening on Phone 3")
        fun sent(list: List<JSONObject>) = list.filter { it.optString("type") == "action" }.map { it.getString("value") }
        assertTrue("Nothing is sent before the review", sent(packets).isEmpty() && sent(third).isEmpty())
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        clock.idle()
        assertEquals(listOf("draw a lantern"), sent(packets))
        assertEquals(listOf("write good evening on the screen"), sent(third))
    }

    private fun installChrome(sky: Sky) {
        val pm = shadowOf(sky.packageManager)
        val component = ComponentName(BrowserTask.CHROME, "AndroidChrome")
        pm.addActivityIfNotPresent(component).exported = true
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("https")
            },
        )
    }

    private fun request(command: String) =
        JSONObject()
            .put("type", "action")
            .put("id", UUID.randomUUID().toString())
            .put("value", command)
            .toString()

    @Test
    fun recentPhotosReuseTheAccessTheOwnerAlreadyChose() {
        val selected = android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        val photos = android.Manifest.permission.READ_MEDIA_IMAGES
        assertEquals(listOf(photos, selected), GalleryBatch.missingAccess({ false }, 34))
        assertEquals(listOf(photos), GalleryBatch.missingAccess({ it == selected }, 33))
        assertTrue(GalleryBatch.missingAccess({ it == photos }, 34).isEmpty())
        assertTrue(GalleryBatch.missingAccess({ it == selected }, 34).isEmpty())
        assertEquals(
            listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE),
            GalleryBatch.missingAccess({ false }, 30),
        )
    }

    @Test
    fun latestGalleryBatchIsBoundedAndReturnsOnlyToRequester() =
        connected { sky, mesh, link, packets ->
            sky.engine.run(
                "open gallery on phone 2 and select top 3 images and send them to main phone"
            )
            val p = packets.single()
            assertEquals("send the newest 3 photos back", p.getString("value"))
            assertTrue(PhoneTask.allowed(p.getString("value")))
            val id = p.getString("id")
            repeat(3) {
                assertTrue(mesh.history.expects(link, id))
                mesh.history.received(link, id, android.net.Uri.parse("content://gallery/$it"))
            }
            assertFalse(mesh.history.expects(link, id))
            assertNull(GalleryBatch.parse("send the top 11 photos back"))
            assertEquals(2, GalleryBatch.parse("share latest two photos with phone 3")?.count)
            assertFalse(PhoneTask.allowed("send top three images to phone 3"))
        }

    @Test
    fun captureFollowUpWaitsForTheRightCameraAndExpiresOnLock() =
        connected { sky, mesh, link, packets ->
            sky.engine.run("click pic on phone 2")
            val shot = packets.single().getString("id")
            assertEquals("take pic", packets.single().getString("value"))
            sky.engine.run("share that picture on my main phone")
            val other = Mesh.Link("other", "Wi-Fi", {}, {})
            mesh.peers["Phone 3"] = other
            mesh.history.ready(other, shot)
            mesh.history.ready(link, UUID.randomUUID().toString())
            assertEquals(1, packets.size)
            mesh.history.ready(link, shot)
            assertEquals("returnPhoto", packets.last().getString("type"))
            assertEquals(shot, packets.last().getString("id"))
            assertTrue(mesh.history.expects(link, shot))
            assertFalse(mesh.history.expects(other, shot))
            sky.engine.run("send that licture to my phone")
            assertEquals(2, packets.size)
            mesh.clearApprovals()
            assertFalse(mesh.history.expects(link, shot))
            assertFalse(mesh.history.follow("send it back"))
        }

    @Test
    fun samePhoneCanContinueAnEarlierActionByLinkAfterRename() =
        connected { sky, mesh, link, packets ->
            sky.engine.run("open Chrome on phone 2")
            assertTrue(mesh.rename(link, "Desk"))
            sky.engine.run("on that phone, open Maps")
            assertEquals("open Maps", packets.last().getString("value"))
            mesh.disconnect("Desk")
            assertNull(mesh.history.continueTask("on that phone, open Maps"))
        }

    @Test
    fun explicitLocalReviewOffAppliesToRoutineRemoteActions() = connected { sky, mesh, _, packets ->
        installChrome(sky)
        sky.prefs.edit().putBoolean("review", false).apply()
        mesh.receive("Phone 2", request("open Chrome"))
        assertEquals("started", packets.single().getString("value"))
        assertEquals(Intent.ACTION_MAIN, shadowOf(sky).nextStartedActivity.action)
    }

    @Test
    fun aliasesFollowLiveLinksAndDisconnectOnEitherSide() = connected { sky, mesh, first, _ ->
        val packets = mutableListOf<JSONObject>()
        val second = Mesh.Link("spare", "Nearby", { packets.add(JSONObject(it)) }, {})
        mesh.peers["Spare"] = second
        assertEquals("Phone 2", mesh.alias(first))
        assertEquals("Phone 3", mesh.alias(second))
        assertTrue(mesh.rename(second, "Work"))
        assertFalse(mesh.rename(second, "Phone 2"))
        sky.engine.run("disconnect Phone 2")
        assertEquals(listOf("Work"), mesh.peers.keys.toList())
        sky.engine.run("on phone three open Chrome")
        assertEquals("open Chrome", packets.single().getString("value"))
        sky.engine.run("disconnect Work from main phone")
        assertTrue(mesh.peers.isEmpty())
    }

    @Test
    fun routesTheEntireInstructionBeforeAnyLocalHandler() = connected { sky, _, _, packets ->
        installChrome(sky)
        val cases =
            listOf(
                "Open YouTube in one tab and GitHub in another on my other phone" to
                    "Open YouTube in one tab and GitHub in another",
                "On Phone two, open Chrome" to "open Chrome",
                "Open Chrome on my other phone then open YouTube and GitHub in separate tabs" to
                    "Open Chrome then open YouTube and GitHub in separate tabs",
                "Play Kesariya on Spotify on my connected phone" to "Play Kesariya on Spotify",
                "Find email from Ravi in Gmail on Phone 2" to "Find email from Ravi in Gmail",
                "On my other phone, open Telegram then open Tides channel and type hey and send it" to
                    "open Telegram then open Tides channel and type hey and send it",
                "Show numbers on my second phone" to "Show numbers",
                "Tap number three on Phone 2" to "tap number three",
                "On Phone 2, draw a cat on my screen" to "draw a cat on my screen",
                "On Phone 2 set an alarm for 7 am" to "set an alarm for 7 am",
                "On Phone 2 open Photos then tap Albums then switch to Camera" to
                    "open Photos then tap Albums then switch to Camera",
                "Dusre phone pe camera kholo" to "open camera",
                "Open Apple Music on my other phone" to "Open Apple Music",
                "Close Chrome on my other phone" to "Close Chrome",
                "Restore all tabs on Phone 2" to "Restore all tabs",
            )
        for ((phrase, body) in cases) {
            packets.clear()
            sky.ui!!.submitVoice("Hey Blu, $phrase")
            assertEquals("$phrase · ${sky.status}", 1, packets.size)
            assertEquals("action", packets.single().getString("type"))
            assertEquals(phrase, body.lowercase(), packets.single().getString("value").lowercase())
            assertNull(phrase, shadowOf(sky).nextStartedActivity)
        }
    }

    @Test
    fun receiverRunsReviewedBrowserTaskAndIgnoresDuplicatePacket() =
        connected { sky, mesh, _, sent ->
            installChrome(sky)
            val packet = request("Open YouTube in one tab and GitHub in another")
            mesh.receive("Phone 2", packet)
            assertEquals("review", sent.single().getString("value"))
            assertNull(shadowOf(sky).nextStartedActivity)
            choice(sky, true).performClick()
            clock.idle()
            assertEquals("started", sent.last().getString("value"))
            // Robolectric returns the latest activity first. Drain both launches before inspecting
            // it.
            clock.idleFor(Duration.ofSeconds(1))
            for (site in listOf("github.com", "www.youtube.com")) {
                val intent = requireNotNull(shadowOf(sky).nextStartedActivity)
                assertEquals(site, intent.data?.host)
                assertEquals(BrowserTask.CHROME, intent.getPackage())
                assertTrue(intent.getBooleanExtra(Browser.EXTRA_CREATE_NEW_TAB, false))
            }
            mesh.receive("Phone 2", packet)
            assertEquals(2, sent.size)
            assertNull(shadowOf(sky).nextStartedActivity)
        }

    @Test
    fun quickPermissionIsBoundToLinkAndClearedOnLock() = connected { sky, mesh, link, sent ->
        installChrome(sky)
        mesh.allowQuick(link, true)
        mesh.receive("Phone 2", request("Open Chrome"))
        assertEquals("started", sent.last().getString("value"))
        assertEquals(Intent.ACTION_MAIN, shadowOf(sky).nextStartedActivity.action)
        mesh.receive(
            "Phone 2",
            request("open Telegram then open Tides channel and type hello and send it"),
        )
        assertEquals("review", sent.last().getString("value"))
        choice(sky, false).performClick()
        clock.idle()
        assertEquals("declined", sent.last().getString("value"))
        sky.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        clock.idle()
        assertFalse(mesh.quickAllowed(link))
        mesh.allowQuick(link, true)
        mesh.disconnect("Phone 2")
        assertFalse(mesh.quickAllowed(link))
        mesh.peers["Phone 2"] = Mesh.Link("new", "Nearby", {}, {})
        assertFalse(mesh.quickAllowed(mesh.peers.getValue("Phone 2")))
    }

    @Test
    fun previousConnectionCannotApproveAfterReconnect() = connected { sky, mesh, _, _ ->
        installChrome(sky)
        mesh.receive("Phone 2", request("open Chrome"))
        val old = choice(sky, true)
        mesh.disconnect("Phone 2")
        mesh.peers["Phone 2"] = Mesh.Link("new", "Nearby", {}, {})
        old.performClick()
        clock.idle()
        assertNull(shadowOf(sky).nextStartedActivity)
    }

    @Test
    fun receiptsAreMatchedAndNeverDisplayOtherPhoneContent() = connected { sky, mesh, _, packets ->
        mesh.sendCommand("Phone 2", "Open Chrome")
        val packet = packets.single()
        val id = packet.getString("id")
        fun receipt(value: String, key: String = id) =
            mesh.receive(
                "Phone 2",
                JSONObject().put("type", "receipt").put("value", value).put("id", key).toString(),
            )
        receipt("started", "stale")
        receipt("my private inbox")
        assertEquals("Sending to Phone 2…", sky.status)
        receipt("review")
        assertEquals("Waiting for Phone 2 to approve.", sky.status)
        receipt("started")
        assertEquals("Phone 2 started the request.", sky.status)
        receipt("declined")
        assertEquals("Phone 2 started the request.", sky.status)
    }

    @Test
    fun repeatChromeOnOtherPhoneUsesOriginalTabs() = connected { sky, _, _, sent ->
        installChrome(sky)
        sky.engine.run("open GitHub in Chrome")
        assertEquals("github.com", shadowOf(sky).nextStartedActivity.data?.host)
        sky.engine.run("do the same on my other phone")
        assertEquals(sky.status, 1, sent.size)
        assertEquals(sky.status, "open GitHub in Chrome", sent.single().getString("value"))
    }

    @Test
    fun ambiguousOfflineAndPrivateCommandsNeverRunLocally() = connected { sky, mesh, _, packets ->
        installChrome(sky)
        mesh.peers["Tablet"] = Mesh.Link("tablet", "Nearby", { fail("Wrong phone") }, {})
        sky.engine.run("open Chrome on my other phone")
        assertTrue(sky.status, sky.status.contains("name"))
        sky.prefs.edit().putStringSet("known", setOf("Spare")).apply()
        sky.engine.run("open Chrome on Spare")
        assertTrue(sky.status.contains("offline"))
        sky.engine.run("On Phone 2, type my password")
        sky.engine.run("On Phone 2, open Chrome on Tablet")
        assertTrue(packets.isEmpty())
        assertNull(shadowOf(sky).nextStartedActivity)
    }

    @Test
    fun routingKeepsLiteralTextAndUsesLivePeersForAliases() {
        val connected = listOf("Phone 2")
        fun route(text: String) =
            PhoneTask.resolve(text, connected, listOf("Second Phone", "Spare"))
        assertEquals(PhoneTask("Phone 2", "open Chrome"), route("open Chrome on my second phone"))
        assertEquals("Phone 2", FollowUp.parse("do the same on phone two")!!.peer(connected))
        assertEquals(
            "Phone 2",
            FollowUp.parse("share this with my connected phone")!!.peer(connected),
        )
        assertNull(route("share this image on my connected phone"))
        assertNull(route("do the same on Phone two"))
        assertNull(route("type it is on my other phone"))
        assertNull(route("open Telegram then type I saw it on Phone 2"))
        assertNull(route("write a note about what is on Spare"))
        assertEquals("type Hello!", route("On Phone 2, type Hello!")?.command)
        assertNull(route("open Chrome on Phone 3")?.peer)
    }

    @Test
    fun disconnectStopsRemainingTabsButLeavesALocalTaskAlone() = connected { sky, mesh, link, _ ->
        installChrome(sky)
        mesh.allowQuick(link, true)
        mesh.receive("Phone 2", request("open YouTube and GitHub in separate tabs"))
        assertEquals("www.youtube.com", shadowOf(sky).nextStartedActivity.data?.host)
        mesh.disconnect("Phone 2")
        clock.idleFor(Duration.ofSeconds(1))
        assertNull(shadowOf(sky).nextStartedActivity)
        mesh.peers["Phone 2"] = link
        sky.engine.run("open YouTube and GitHub in separate tabs")
        assertEquals("www.youtube.com", shadowOf(sky).nextStartedActivity.data?.host)
        mesh.disconnect("Phone 2")
        clock.idleFor(Duration.ofSeconds(1))
        assertEquals("github.com", shadowOf(sky).nextStartedActivity.data?.host)
    }

    @Test
    fun missingChromeAndMandatoryReviewAreReportedBeforeStarting() =
        connected { sky, mesh, link, packets ->
            mesh.allowQuick(link, true)
            mesh.receive("Phone 2", request("Open Chrome"))
            assertEquals("missing", packets.last().getString("value"))
            installChrome(sky)
            sky.prefs.edit().putBoolean("review", true).apply()
            assertFalse(mesh.quickAllowed(link))
            mesh.receive("Phone 2", request("Open Chrome"))
            assertEquals("review", packets.last().getString("value"))
            assertNull(shadowOf(sky).nextStartedActivity)
            mesh.disconnect("Phone 2")
            assertNull(choice(sky, true))
        }

    @Test
    fun phonesMenuControlsQuickAccessAndPrefillsTheRightDestination() =
        connected { sky, mesh, link, packets ->
            val ui = requireNotNull(sky.ui)
            fun views(v: android.view.View): Sequence<android.view.View> = sequence {
                yield(v)
                if (v is android.view.ViewGroup)
                    for (i in 0 until v.childCount) yieldAll(views(v.getChildAt(i)))
            }
            val content = ui.findViewById<android.view.View>(android.R.id.content)
            fun label(title: String) =
                views(content).filterIsInstance<android.widget.TextView>().first {
                    it.text == title
                }
            fun option(index: Int) {
                (label("Phone 2").parent.parent as android.view.View).performClick()
                val popup = ShadowAlertDialog.getLatestAlertDialog()
                shadowOf(popup).clickOnItem(index)
                clock.idle()
            }
            label("Phones").performClick()
            assertFalse(
                views(content).filterIsInstance<android.widget.TextView>().any {
                    it.text.startsWith("Add Phone")
                }
            )
            assertTrue(mesh.canHost && mesh.canJoin)
            option(1)
            ShadowAlertDialog.getLatestAlertDialog()
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .performClick()
            clock.idle()
            assertTrue(mesh.quickAllowed(link))
            assertNotNull(label("Wi-Fi  ·  Quick commands on"))
            option(1)
            assertFalse(mesh.quickAllowed(link))
            option(0)
            val editor = views(content).filterIsInstance<android.widget.EditText>().single()
            assertEquals("On Phone 2, ", editor.text.toString())
            assertEquals(editor.length(), editor.selectionStart)
            editor.append("open Chrome")
            views(content).first { it.contentDescription == "Send request" }.performClick()
            assertEquals("open Chrome", packets.single().getString("value"))
            label("Phones").performClick()
            option(2)
            assertTrue(mesh.peers.isEmpty())
        }

    @Test
    fun bothPhonesReceiveTheOriginalAndEachMustAcknowledge() = connected { sky, mesh, _, _ ->
        val original = kotlin.random.Random(99).nextBytes(250000)
        val file = android.net.Uri.parse("content://pictures/first")
        shadowOf(sky.contentResolver).registerInputStreamSupplier(file) { original.inputStream() }
        val results = mutableMapOf<String, java.io.ByteArrayOutputStream>()
        val ids = mutableSetOf<String>()
        mesh.peers.clear()
        for (name in listOf("Study", "Work")) {
            val bytes = java.io.ByteArrayOutputStream()
            val sink = FileWindow(original.size.toLong(), bytes)
            results[name] = bytes
            mesh.peers[name] =
                Mesh.Link(
                    name,
                    "Nearby",
                    { raw ->
                        val data = JSONObject(raw)
                        val id = data.getString("id")
                        fun reply(op: String, index: Int = -1) {
                            mesh.receive(
                                name,
                                JSONObject()
                                    .put("type", "stream")
                                    .put("id", id)
                                    .put("op", op)
                                    .put("index", index)
                                    .toString(),
                            )
                        }
                        when (data.getString("op")) {
                            "offer" -> {
                                assertTrue(ids.add(id))
                                reply("ready")
                            }
                            "data" -> sink.append(data)?.let { reply("ack", it) }
                            "finish" -> {
                                sink.verify(data)
                                reply("saved")
                            }
                            else -> fail("Unexpected transfer frame")
                        }
                    },
                    {},
                )
        }
        val image =
            android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        sky.ui!!.attachImage(file, image)
        sky.engine.run("share this photo on both phones")
        val deadline = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < deadline && !sky.status.contains("Saved on Work")) {
            clock.idle()
            Thread.sleep(5)
        }
        assertEquals(sky.status, 2, ids.size)
        assertTrue(
            sky.status,
            sky.status.contains("Saved on Study") && sky.status.contains("Saved on Work"),
        )
        for (result in results.values) assertArrayEquals(original, result.toByteArray())
        val old = mesh.peers.toMap()
        mesh.disconnect("Work")
        mesh.peers["Work"] =
            Mesh.Link("new", "Nearby", { fail("Sent to a replacement connection") }, {})
        mesh.files.send(file, old)
        assertTrue(sky.status.contains("connections"))
    }

    @Test
    fun threeAndroidSessionsExchangeCommandsAndReturnOnlyTheRequestedPhotoOverWifi() {
        val first = Robolectric.buildService(Session::class.java).create()
        val receiver = first.get().sky
        receiver.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .apply()
        val activity = Robolectric.buildActivity(Main::class.java).setup()
        installChrome(receiver)
        // Two isolated Application and service lifetimes share the test machine's private network.
        val sender = Sky()
        org.robolectric.util.ReflectionHelpers.setField(sender, "mBase", receiver.baseContext)
        val second = Robolectric.buildService(Session::class.java)
        org.robolectric.util.ReflectionHelpers.setField(second.get(), "mApplication", sender)
        second.create()
        val extra = Sky()
        org.robolectric.util.ReflectionHelpers.setField(extra, "mBase", receiver.baseContext)
        val third = Robolectric.buildService(Session::class.java)
        org.robolectric.util.ReflectionHelpers.setField(third.get(), "mApplication", extra)
        third.create()
        val guest = third.get().mesh
        val host = first.get().mesh
        val client = second.get().mesh
        fun await(condition: () -> Boolean) {
            val end = System.nanoTime() + 18_000_000_000L
            while (!condition() && System.nanoTime() < end) {
                clock.idle()
                Thread.sleep(10)
            }
            assertTrue(
                "${host.pairingStatus} / ${client.pairingStatus} / ${sender.status} / ${receiver.status}",
                condition(),
            )
        }
        try {
            assertSame(first.get(), receiver.session)
            assertSame(second.get(), sender.session)
            host.host()
            await { host.invite != null }
            client.join(requireNotNull(host.invite))
            await { host.peers.size == 1 && client.peers.size == 1 }
            val other = host.peers.values.single()
            assertTrue(host.canHost && client.canHost && host.canJoin && client.canJoin)
            assertEquals(3, host.nextSlot())
            assertEquals(3, client.nextSlot())
            assertEquals("Phone 2", sender.name)
            assertEquals("Main Phone", receiver.name)
            host.allowQuick(other, true)
            sender.engine.run("Open YouTube in one tab and GitHub in another on my other phone")
            await { sender.status == "Main Phone started the request." }
            clock.idleFor(Duration.ofSeconds(1))
            assertEquals("github.com", shadowOf(receiver).nextStartedActivity.data?.host)
            assertEquals("www.youtube.com", shadowOf(receiver).nextStartedActivity.data?.host)
            assertEquals("Requested 2 Chrome tabs.", receiver.status)
            sender.engine.run("On Main Phone, open Chrome and retrieve all three tabs")
            await { sender.status == "Main Phone started the request." }
            assertEquals(Intent.ACTION_MAIN, shadowOf(receiver).nextStartedActivity.action)
            host.allowQuick(other, false)
            sender.engine.run("On Main Phone, open Chrome")
            await { sender.status == "Waiting for Main Phone to approve." }
            choice(receiver, false).performClick()
            await { sender.status == "Main Phone declined the request." }
            assertNull(shadowOf(receiver).nextStartedActivity)
            val file = android.net.Uri.parse("content://test.photos/one")
            val bytes = kotlin.random.Random(543).nextBytes(8 * 1024 * 1024 + 513)
            val saved = java.io.ByteArrayOutputStream()
            val downloads = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val resolver = shadowOf(receiver.contentResolver)
            resolver.registerInputStreamSupplier(file) { bytes.inputStream() }
            for (i in 0..3) resolver.registerOutputStream(
                android.net.Uri.withAppendedPath(downloads, i.toString()),
                saved,
            )
            host.files.allow(other, true)
            assertTrue(host.files.auto(other))
            client.sendFile("Main Phone", file)
            await { sender.status.contains("Saved on") || sender.status.contains("verify") }
            assertEquals("Saved on Main Phone", sender.status)
            assertArrayEquals(bytes, saved.toByteArray())
            host.clearApprovals()
            assertFalse(host.files.auto(other))
            host.host()
            await { host.invite != null }
            guest.join(requireNotNull(host.invite))
            await { host.peers.size == 2 && guest.peers.size == 1 }
            assertSame(other, host.peers["Phone 2"])
            assertEquals("Phone 3", extra.name)
            assertEquals("Phone 3", host.identify("phone three"))
            assertFalse(host.canHost || host.canJoin)
            assertTrue(client.canHost && guest.canHost)
            val id = UUID.randomUUID().toString()
            saved.reset()
            val image = android.net.Uri.parse("content://test.photos/camera")
            val photo = bytes.copyOf(5301)
            resolver.registerInputStreamSupplier(image) { photo.inputStream() }
            resolver.setCursor(
                image,
                org.robolectric.fakes.RoboCursor().apply {
                    setColumnNames(
                        listOf(
                            android.provider.OpenableColumns.DISPLAY_NAME,
                            android.provider.OpenableColumns.SIZE,
                        )
                    )
                    setResults(arrayOf(arrayOf<Any>("camera.jpg", photo.size.toLong())))
                },
            )
            host.history.sent(other, id, "take pic")
            assertTrue(host.history.follow("share that licture on my main phone"))
            client.history.captured(client.peers.values.single(), id, image)
            await { receiver.lastPhoto != null }
            assertArrayEquals(photo, saved.toByteArray())
            assertFalse(host.history.expects(other, id))
            guest.disconnect("Main Phone")
            await { host.peers.size == 1 && guest.peers.isEmpty() }
            assertSame(other, host.peers["Phone 2"])
            // Phone 2 now invites Phone 3 using its own code. The guest must not
            // mistake Phone 2 for the main phone or send to a nonexistent third link.
            client.host()
            await { client.invite != null }
            guest.join(requireNotNull(client.invite))
            await { client.peers.size == 2 && guest.peers.size == 1 }
            assertEquals("Phone 3", extra.name)
            assertEquals("Phone 2", guest.identify("phone two"))
            assertNull(guest.identify("main phone"))
            assertEquals("Main Phone", client.identify("main phone"))
            assertEquals("Phone 3", client.identify("phone three"))
            assertEquals(1, guest.nextSlot())
            guest.disconnect("Phone 2")
            await { client.peers.size == 1 }
            assertSame(other, host.peers["Phone 2"])
            sender.engine.run("Disconnect from the main phone")
            await { host.peers.isEmpty() }
        } finally {
            third.destroy()
            second.destroy()
            activity.pause().stop().destroy()
            first.destroy()
        }
    }
}
