package dev.mufasaxz.freefall

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import org.vosk.Model

class Sky : Application() {
    internal val activityLog = ActionLog()
    internal val muse by lazy { MuseLink(this) }
    val prefs by lazy { getSharedPreferences("setup", MODE_PRIVATE) }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) hearing.rest()
    }

    override fun onCreate() {
        super.onCreate()
        dev.mufasaxz.freefall.control.LocalVoice.own = {
            if (hearing.ready) OwnVoice(this) else null
        }
        if (Build.VERSION.SDK_INT >= 31) dev.mufasaxz.freefall.control.BluControl.prepare(this)
        // Typed tasks can run without the hands-free service. Drop their state on lock too.
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (intent.action == Intent.ACTION_SCREEN_OFF) {
                        muse.stop()
                        ui?.endSpeech()
                        activityLog.clear()
                        engine.forgetOnLock()
                    }
                }
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
        )
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    engine.refreshApps()
                }
            },
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            },
        )
        val theme = if (prefs.getString("theme", null) in setOf("Light", "Day")) "Day" else "Night"
        prefs
            .edit()
            .putString("theme", theme)
            .apply {
                if (
                    Commands.isDefaultWake(wake) ||
                        Apps.key(wake) == packageName.substringAfterLast('.')
                )
                    putString("wake", "Freefall")
            }
            .apply()
        if (Build.VERSION.SDK_INT >= 31) {
            dev.mufasaxz.freefall.control.SavedConnections.start(this)
            dev.mufasaxz.freefall.control.CloudVoice.quotaNotice = { note ->
                mainExecutor.execute {
                    if (unlocked) {
                        android.widget.Toast.makeText(this, note, android.widget.Toast.LENGTH_LONG)
                            .show()
                        if (!dev.mufasaxz.freefall.control.BluControl.usingMicrophone) {
                            if (session?.listening == true) session?.talk(note)
                            else ui?.localNotice(note)
                        }
                        ui?.connectionChanged()
                    }
                }
            }
            dev.mufasaxz.freefall.control.BluControl.setEnglish(indianEnglish)
            dev.mufasaxz.freefall.control.BluControl.setCharacter(voice)
            dev.mufasaxz.freefall.control.BluControl.privatePrompt = ConnectionRequest::sensitive
            dev.mufasaxz.freefall.control.BluControl.localRequest = { raw, spoken ->
                val text = Commands.request(ChatIntent.words(raw))
                val drawing = DrawingRequest.parse(text)
                // Home and floating Blu share the same pen and connected drawing model.
                val localArt =
                    drawing != null &&
                        (drawing.writing ||
                            drawing.idea.isNotBlank() && ChatIntent.safe(drawing.idea))
                val workflow =
                    ConnectionRequest.sensitive(raw) ||
                        ConnectionRequest.parse(raw) != null ||
                        session?.mesh?.let { PhoneJob.parse(text, it.peers.keys, it.aliases()) } != null ||
                        PhoneTask.resolve(
                            text,
                            session?.mesh?.peers?.keys.orEmpty(),
                            prefs.getStringSet("known", emptySet()).orEmpty(),
                        ) != null ||
                        AppSection.parse(text, screen?.root()?.packageName?.toString()) != null ||
                        GalleryBatch.parse(text) != null ||
                        SimilarPhotos.parse(ChatIntent.words(raw)) != null ||
                        FileTask.parse(ChatIntent.words(raw)) {
                            session?.mesh?.identify(it) != null
                        }?.sure == true ||
                        NamedDownload.browsing(text) ||
                        Apps.dolbyCommand(text) ||
                        WebQuery.parse(raw) != null ||
                        recent.isRetry(raw) ||
                        screen != null &&
                            (KeyboardRequest.only(Commands.clean(text)) ||
                                KeyboardRequest.text(text) != null ||
                                text.startsWith("type ", ignoreCase = true)) ||
                        MediaShare.parse(text) != null ||
                        MessageAddress.draft(text) != null ||
                        FollowUp.parse(text) != null ||
                        NumberCommand.parse(text) != null ||
                        BackgroundMusic.destination(text) != null ||
                        Destination.parse(text) != null && screen != null ||
                        screen != null && Workflow.parse(text)?.app != null ||
                        BrowserTask.parse(text) != null ||
                        MailSearch.parse(raw) != null ||
                        ImagePrompt.create(text) ||
                        MusicRequest.parse(text) != null ||
                        Directions.parse(text) != null ||
                        Nearby.parse(text, false) != null ||
                        PlaceQuestion.parse(text, false) != null ||
                        HindiRequest.parse(ChatIntent.words(raw)) != null ||
                        CallArtMode.parse(text) != null ||
                        ProfileAction.parse(text) != null ||
                        AppLinks.parse(text) != null ||
                        Instagram.parse(text) != null ||
                        WhatsAppCall.parse(text) != null ||
                        (screen != null || ui != null) &&
                            (Commands.fileRequest(text) != null ||
                                Shopping.parse(text) != null ||
                                Research.visual(text) != null ||
                                Research.parse(text) != null ||
                                RowRequest.parse(text) != null ||
                                Shopping.rupeeChoice(text) != null ||
                                GoogleRoute.parse(text) != null ||
                                AppSequence.parse(text) != null ||
                                VideoCommand.parse(text) != null ||
                                DisplayRequest.parse(text) != null ||
                                Capture.parse(text) != null ||
                                PhotoCommand.zoom(text) != null ||
                                PhotoCommand.open(text) != null ||
                                DeviceControls.parse(text) != null ||
                                Requests.parse(text) is Request.Youtube ||
                                screen != null &&
                                    (Requests.parse(text) is Request.Chat ||
                                        Requests.unfinishedChat(text) != null ||
                                        Requests.replyToCurrent(text) != null) ||
                                Commands.otherRequest(text) != null)
                if (
                    unlocked && (guide || localArt || Commands.clean(text) == "clear" || workflow)
                ) {
                    engine.run(raw, voiceFirst = raw.takeIf { spoken })
                    true
                } else false
            }
            dev.mufasaxz.freefall.control.BluControl.accessGuide = { activity ->
                AccessGuide.open(activity, true)
            }
            dev.mufasaxz.freefall.control.BluControl.microphoneChanged = {
                session?.bluMicrophone(it)
            }
        }
    }

    val guide
        get() = prefs.getBoolean("guide", false)

    val reviews
        get() = prefs.getBoolean("review", false)

    /** Who is speaking: “cute” for Blu or “ultron”. */
    val voice: String
        get() = prefs.getString("voice", null).takeIf { it in Recordings.voices } ?: Persona.BLU.id

    val ultron
        get() = voice == Persona.ULTRON.id

    internal fun become(who: Persona) {
        prefs.edit().putString("voice", who.id).apply()
        if (Build.VERSION.SDK_INT >= 31) dev.mufasaxz.freefall.control.BluControl.setCharacter(who.id)
        dev.mufasaxz.freefall.control.NeuralCore.chosen = who == Persona.ULTRON
    }

    /** The chosen name in the app’s own words. The wake phrase “Hey Blu” stays, because it still works. */
    fun named(text: String) = if (ultron) called.replace(text, "Ultron") else text

    private val called = Regex("""(?<!Hey )(?<!“)(?<!Switch to )\bBlu\b(?! Control)""")

    val indianEnglish
        get() =
            prefs.getBoolean(
                "enIN",
                java.util.Locale.getDefault().country == "IN" ||
                    java.util.TimeZone.getDefault().id in setOf("Asia/Kolkata", "Asia/Calcutta"),
            )

    /** The languages someone speaks to Blu, the one they use most first. */
    var spoken: List<String>
        get() =
            prefs.getString("spoken", null)?.split(' ')?.filter { it in SpeechPacks.languages }?.takeIf { it.isNotEmpty() }
                ?: SpeechPacks.usual(resources.configuration.locales.let { all -> List(all.size()) { all[it] } }, indianEnglish)
        set(value) {
            prefs.edit().putString("spoken", value.joinToString(" ")).apply()
            hearing.rest()
        }

    internal val hearing by lazy { Hearing.open(this) { spoken } }
    private var fetching: Job? = null
    private var fetchAgain = 0L

    /**
     * Downloads the languages on this phone, like the other dependencies. Unless someone [asked] for them,
     * it waits for a connection that costs nothing.
     */
    internal fun prepareHearing(asked: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (fetching?.isActive == true && !asked || !asked && (now < fetchAgain || !prefs.getBoolean("setup", false))) return
        val packs = VoicePacks(filesDir)
        val wanted = spoken
        if (packs.heard(wanted)) return packs.tidy(wanted)
        if (!asked && getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered) return
        fetchAgain = now + 600_000L
        fetching?.cancel()
        fetching =
            CoroutineScope(Dispatchers.IO).launch {
                suspend fun report(step: DownloadStep?) =
                    withContext(NonCancellable + Dispatchers.Main) { downloads.report(SetupDownloads.Source.HEARING, step) }
                try {
                    packs.ensureHearing(wanted) { report(it) }
                    packs.tidy(wanted)
                } catch (e: Exception) {
                    report(null)
                    ensureActive()
                    if (asked)
                        withContext(Dispatchers.Main) {
                            show(if (e.message == "storage") "Free up 200 MB to download your languages." else "Couldn’t download your languages. Check your internet access.")
                        }
                }
            }
    }

    internal val fetchingHearing
        get() = fetching?.isActive == true

    /** The megabytes that the languages someone speaks still need. */
    internal fun missingHearing() = VoicePacks(filesDir).let { packs ->
        if (packs.heard(spoken)) 0 else (SpeechPacks.needed(spoken).filterNot(packs::installed).sumOf { it.size } / 1_000_000 + 1).toInt()
    }

    /** Why nobody can be heard right now. Only one recognizer turns speech into words. */
    internal fun hearingNote() =
        when {
            fetchingHearing -> "Downloading your languages. Try again in a moment."
            missingHearing() > 0 -> "Open Freefall and tap the microphone to download your languages."
            else -> "Speech couldn’t start. Restart Freefall and try again."
        }

    /** Replies in Hindi. Requests can still be made in English, Hindi or both. */
    val hindi
        get() = prefs.getBoolean("hindi", false)

    val savedName
        get() = prefs.getString("name", "Main Phone")!!

    val name
        get() = session?.mesh?.nickname ?: savedName

    val wake
        get() = prefs.getString("wake", "Freefall")!!

    data class Picker(
        val target: String?,
        val type: String,
        val app: String?,
        val capture: Boolean = false,
        val quick: Boolean = false,
        val source: Mesh.Link? = null,
        val recipient: String? = null,
        val selfie: Boolean = false,
        val zoom: Int = 1,
        val openAfter: Boolean = false,
        val viewZoom: Int = 1,
        val previewOnly: Boolean = false,
        val shareId: String? = null,
        val captureId: String? = null,
        val videoSeconds: Int = 0,
    )

    internal var lastPhoto: android.net.Uri? = null
    internal var pendingView: Int? = null

    var picker: Picker? = null
    internal var gallery: GalleryBatch.Pending? = null
    var pendingTorch: Boolean? = null
    val connections
        get() =
            Commands.connections(
                session?.mesh?.peers?.keys.orEmpty(),
                prefs.getStringSet("known", emptySet()).orEmpty(),
            )

    var session: Session? = null
    var screen: Screen? = null
    var ui: Main? = null
    val unlocked
        get() =
            !getSystemService(KeyguardManager::class.java).isDeviceLocked &&
                getSystemService(PowerManager::class.java).isInteractive

    internal val recent = RecentOutput()
    val engine by lazy { Engine(this) }
    internal var transfer: PhoneUpdate? = null
        private set

    internal val downloads = SetupDownloads(::update)
    internal var fileArt: ActivityArt? = null
    internal var fileCopies = 1
    private var fileStage = 0L

    internal fun fileMotion(scene: ActivityArt?, copies: Int = 1, hold: Long = 0) {
        val token = ++fileStage
        fileArt = scene
        fileCopies = copies.coerceIn(1, 2)
        update()
        if (hold > 0)
            android.os
                .Handler(mainLooper)
                .postDelayed({ if (fileStage == token) fileMotion(null) }, hold)
    }

    internal val phoneSignal
        get() = transfer?.signal

    private var message = ""
    var status: String
        get() = message
        set(value) {
            message = value
            if (transfer != null) {
                transfer = null
                ui?.signal(null)
            }
        }

    /** Set while a live conversation is open. */
    internal var live: LiveChat? = null

    /** Blu’s recorded or phone voice is playing. */
    val speaking
        get() = session?.speaking == true

    var active = false
    @Volatile var level = 0f
    internal val liveStatus by lazy { LiveStatus(this) }
    /** Keeps the notification and Blu's small card in step with what is happening. */
    internal fun syncStatus() {
        liveStatus.sync()
        screen?.progress()
    }
    internal val drawing by lazy { ScreenDrawing(this) }

    fun stopListening() {
        prefs.edit().putBoolean("voiceStopped", true).apply()
        finishSession()
    }

    fun update() {
        ui?.refresh()
    }

    internal fun phoneStatus(text: String, event: PhoneUpdate) {
        message = text
        transfer = event
        ui?.signal(event.signal)
        screen?.progress()
        update()
    }

    fun show(text: String) {
        status = ConnectionRequest.display(named(text))
        screen?.progress()
        update()
    }

    fun speak(text: String) = respond(text, false)

    internal fun generatedReply(text: String) = respond(text, true)

    /** Blu’s own words about what it did. The connected model may phrase them. */
    internal fun tell(text: String) = respond(text, false, phrase = true)

    /** The line in the person’s language, when Blu knows it. */
    fun inLanguage(text: String) = if (hindi) Hindi.of(text, voice == "cute") ?: named(text) else named(text)

    private fun respond(english: String, allowCloud: Boolean, phrase: Boolean = false) {
        val text = inLanguage(english)
        show(text)
        // In a live conversation the model learns what happened and says it if it matters.
        val passed = phrase && live?.told(english) == true
        if (passed || phrase && !Aloud.needed(english)) {
            // The spoken turn is over, even though the answer is only shown.
            ui?.answerVoice("")
            if (ui == null && unlocked) if (Aloud.needed(english)) screen?.feedback(text) else screen?.done(text)
            return
        }
        if (session?.speaks == true) session?.talk(text, allowCloud, english.takeIf { phrase })
        else ui?.answerVoice(text, allowCloud, english.takeIf { phrase })
        if (ui == null && unlocked) screen?.feedback(text)
    }

    fun finishSession() {
        if (Build.VERSION.SDK_INT >= 31) dev.mufasaxz.freefall.control.BluControl.stop()
        drawing.clear()
        screen?.stopEffects()
        picker = null
        session?.stopSelf()
        session?.pause()
        screen?.clear()
    }

    fun bringUp(page: String = "home") {
        val i =
            Intent(this, Main::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("page", page)
        (screen ?: this).startActivity(i)
    }
}

class Session : Service() {
    internal companion object {
        /** How long Blu listens when nobody speaks. */
        fun followUp(on: Boolean) = if (on) 45_000L else 12_000L
    }

    val sky
        get() = application as Sky

    val mesh by lazy { Mesh(this, sky) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val started = SystemClock.elapsedRealtime()
    var listening = false
    var ready = false
    var awakeUntil = 0L

    // A fresh lease must be observable even if mic handoff and return happen in the
    // same frame. StateFlow could previously coalesce null -> the same wake name.
    internal class WakeLease(val name: String)

    private val captureName = MutableStateFlow<WakeLease?>(null)
    @Volatile private var lastRead = 0L
    private var blocked = false
    internal val micBlocked
        get() = blocked && listening

    private var preview = false
    @Volatile private var inputVersion = 0
    private val bluListening
        get() =
            Build.VERSION.SDK_INT >= 31 && dev.mufasaxz.freefall.control.BluControl.usingMicrophone

    fun bluMicrophone(inUse: Boolean) {
        if (!listening) return
        if (inUse) {
            pause(keepNumbers = true)
            ready = false
            captureName.value = null
        } else if (!locked && sky.unlocked) captureName.value = WakeLease(sky.wake)
        notification()
    }

    internal fun resumeListening() {
        if (!listening || !sky.unlocked || sky.session !== this || bluListening) return
        val stale = ready && SystemClock.elapsedRealtime() - lastRead > 3500L
        val restart = voiceJob?.isActive != true
        if (!restart && !locked && !blocked && !stale && captureName.value?.name == sky.wake) return
        locked = false
        ready = false
        blocked = false
        if (restart) startVoice() else captureName.value = WakeLease(sky.wake)
        notification()
    }

    fun reloadName() {
        if (listening && !locked && !bluListening && captureName.value?.name != sky.wake) {
            pause()
            ready = false
            captureName.value = WakeLease(sky.wake)
            notification()
        }
    }

    private val replies by lazy { Replies(sky) }
    private var expire: Job? = null
    private var decodeJob: Job? = null
    private var lastPartial = ""
    private var locked = false
    private var invokeWhenReady = false
    private val lock =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_OFF || !sky.unlocked) {
                    locked = true
                    mesh.cancelPairing()
                    mesh.clearApprovals()
                    pause()
                    sky.picker = null
                    ready = false
                    captureName.value = null
                    invokeWhenReady = false
                    lastPartial = ""
                } else if (locked) {
                    locked = false
                    sky.muse.sync()
                    if (listening && !bluListening) captureName.value = WakeLease(sky.wake)
                }
                notification()
            }
        }

    override fun onCreate() {
        super.onCreate()
        sky.session = this
        val channel =
            NotificationChannel("live", "Active session", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        registerReceiver(
            lock,
            IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON)
            },
        )
        replies.start()
    }

    private var currentType = -1

    fun notification() {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, Main::class.java), flags)
        val stop =
            PendingIntent.getService(
                this,
                1,
                Intent(this, Session::class.java).setAction("stop"),
                flags,
            )
        val n =
            Notification.Builder(this, "live")
                .setSmallIcon(R.drawable.mark)
                .setContentTitle(
                    if (locked) "Freefall · paused while locked"
                    else if (sky.live != null) "Freefall · listening now"
                    else if (bluListening) "Freefall · Blu Control has the mic"
                    else if (blocked) "Freefall · microphone unavailable"
                    else if (sky.active && ready) "Freefall · listening now"
                    else if (ready) "Freefall · listening for ${sky.wake}"
                    else if (listening) "Freefall · preparing voice" else "Freefall · local session"
                )
                .setContentText(if (locked) "Unlock to resume" else sky.connections)
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, "End session", stop).build())
                .build()
        val type =
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                (if (speaks && Build.VERSION.SDK_INT >= 30)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else 0)
        if (type != currentType) {
            startForeground(56, n, type)
            currentType = type
        } else getSystemService(NotificationManager::class.java).notify(56, n)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            sky.stopListening()
            return START_NOT_STICKY
        }
        if (!sky.unlocked) {
            stopSelf()
            return START_NOT_STICKY
        }
        val mic =
            intent?.action in listOf("voice", "invoke") &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        val start = mic && !listening
        if (mic) {
            sky.prefs.edit().putBoolean("voiceStopped", false).apply()
            listening = true
            sky.muse.sync()
        }
        notification()
        if (mic && intent?.action == "invoke") {
            if (ready) invokeVoice() else invokeWhenReady = true
        }
        if (start) startVoice() else if (mic) resumeListening()
        if (intent?.action == "talk" && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            startLive()
        sky.update()
        return START_NOT_STICKY
    }

    private var voiceJob: Job? = null

    fun changeAccent() {
        if (!listening) return
        pause()
        ready = false
        startVoice()
        notification()
    }

    private fun startVoice() {
        blocked = false
        if (sky.unlocked) locked = false
        sky.show("Preparing voice…")
        captureName.value = if (locked || bluListening) null else WakeLease(sky.wake)
        val indian = sky.indianEnglish
        val previous = voiceJob
        previous?.cancel()
        voiceJob =
            scope.launch(Dispatchers.IO) {
                previous?.join()
                try {
                    val packs = VoicePacks(filesDir)
                    val dir = packs.wakeDirectory(indian)
                    try {
                        packs.ensure(indian, speaker = !replies.hasSystemVoice(), spoken = sky.spoken) { step ->
                            withContext(Dispatchers.Main) {
                                if (sky.session === this@Session)
                                    sky.downloads.report(SetupDownloads.Source.VOICE, step)
                            }
                        }
                    } catch (e: Exception) {
                        withContext(NonCancellable + Dispatchers.Main) {
                            if (sky.session === this@Session)
                                sky.downloads.report(SetupDownloads.Source.VOICE, null)
                        }
                        currentCoroutineContext().ensureActive()
                        withContext(Dispatchers.Main) {
                            sky.show(
                                if (e.message == "storage")
                                    "Voice unavailable. Free up at least 300 MB, then tap the mic."
                                else
                                    "Voice unavailable. Check internet access and tap the mic to retry setup."
                            )
                            listening = false
                            captureName.value = null
                            if (mesh.peers.isEmpty()) stopSelf() else notification()
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Main) { sky.show("Finishing setup…") }
                    Model(dir.absolutePath).use { model ->
                        captureName.collectLatest { lease ->
                            if (lease == null) return@collectLatest
                            val name = lease.name
                            val silence = SilentStream()
                            var retry = 0
                            while (isActive) {
                                try {
                                    VoiceInput.capture(
                                        sky,
                                        model,
                                        name,
                                        indian,
                                        {
                                            lastRead = SystemClock.elapsedRealtime()
                                            sky.level = it
                                        },
                                        { available ->
                                            if (captureName.value === lease && sky.unlocked) {
                                                ready = available
                                                blocked = !available
                                                if (!available) pause()
                                                notification()
                                                sky.show(
                                                    if (available) ""
                                                    else
                                                        "Microphone busy or muted. Check Android mic access."
                                                )
                                                if (available && invokeWhenReady) invokeVoice()
                                            }
                                        },
                                        { replies.speaking },
                                        { inputVersion },
                                        silence,
                                        { frame, audio ->
                                            if (captureName.value === lease) hear(frame, audio)
                                        },
                                    )
                                    currentCoroutineContext().ensureActive()
                                    error("Recorder stopped")
                                } catch (e: Exception) {
                                    currentCoroutineContext().ensureActive()
                                    if (++retry > 3 || e is SecurityException) throw e
                                    withContext(Dispatchers.Main) {
                                        ready = false
                                        blocked = true
                                        pause()
                                        notification()
                                        sky.show("Reconnecting microphone…")
                                    }
                                    delay(1000L * retry)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    withContext(Dispatchers.Main) {
                        listening = false
                        ready = false
                        captureName.value = null
                        sky.show("Voice unavailable. Check microphone access and try again.")
                        if (mesh.peers.isEmpty()) stopSelf() else notification()
                    }
                }
            }
    }

    private var activeRecognition: VoiceRoute? = null
    private var afterGreeting: VoiceRoute? = null
    private var greetingUntil = 0L

    private fun cancelDecoding() {
        activeRecognition?.cancel()
        activeRecognition = null
        afterGreeting = null
        greetingUntil = 0L
        decodeJob?.cancel()
    }

    private suspend fun recognizeCommand(
        client: VoiceRoute,
        speech: WakeCommand.Speech,
        clip: ShortArray,
    ): String? = coroutineScope {
        // Bound the time a slow phone or a slow translation may take.
        val timeout = launch {
            delay(9500)
            client.cancel()
        }
        try {
            withContext(Dispatchers.IO) {
                val selected = clip.copyOfRange(speech.start, speech.end)
                val prepared = SpeechClip.prepare(selected)
                try {
                    ensureActive()
                    if (!sky.unlocked || !client.validRecording()) return@withContext null
                    client.transcribe(prepared)
                } finally {
                    selected.fill(0)
                    if (prepared !== selected) prepared.fill(0)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            timeout.cancel()
        }
    }

    fun invokeVoice() {
        if (!ready || !sky.unlocked) return
        invokeWhenReady = false
        inputVersion++
        cancelDecoding()
        lastPartial = ""
        replies.stop()
        arm()
        sky.show("Listening…")
    }

    private val followUpMs
        get() = followUp(sky.prefs.getBoolean("followUp", true))

    private val speechFocus by lazy { dev.mufasaxz.freefall.control.SpeechFocus(this) { pause() } }

    private fun arm() {
        speechFocus.acquire()
        awakeUntil = SystemClock.elapsedRealtime() + followUpMs
        sky.active = true
        preview = false
        sky.syncStatus()
        notification()
        sky.update()
        expire?.cancel()
        expire =
            scope.launch {
                while (isActive) {
                    delay(250)
                    val now = SystemClock.elapsedRealtime()
                    if (now >= greetingUntil) afterGreeting = null
                    if (
                        replies.speaking ||
                            decodeJob?.isActive == true ||
                            sky.engine.working ||
                            sky.ui?.replying == true ||
                            sky.screen?.reviewing == true
                    ) {
                        if (awakeUntil > 0L) awakeUntil = now + followUpMs
                    } else if (now >= awakeUntil) break
                }
                speechFocus.close()
                sky.active = false
                preview = false
                sky.syncStatus()
                notification()
                sky.screen?.finishGlow()
                if (sky.status == "Listening…") sky.show("")
                sky.update()
            }
    }

    internal val speaking
        get() = replies.speaking

    internal fun silence() = replies.stop()

    fun talk(text: String, allowCloud: Boolean = false, phrase: String? = null) {
        if (speaks && sky.unlocked) replies.say(text, allowCloud, phrase)
    }

    val speaks
        get() = listening || sky.live != null

    private fun startLive() {
        if (sky.live != null || !sky.unlocked || Build.VERSION.SDK_INT < 31) return
        lateinit var next: LiveChat
        next = LiveChat(sky, { null }, speak = replies::answer, phone = LiveChat.phone(sky)) { endLive(next, it) }
        // The wake phrase gives up the microphone first.
        dev.mufasaxz.freefall.control.CloudVoice.microphone(next, true)
        sky.live = next
        if (!next.start()) return next.end("Live conversation is unavailable.")
        sky.active = true
        notification()
        next.listen()
        sky.syncStatus()
        sky.update()
    }

    private fun endLive(old: LiveChat, detail: String) {
        if (sky.live !== old) return
        sky.live = null
        dev.mufasaxz.freefall.control.CloudVoice.microphone(old, false)
        sky.active = false
        if (detail.isNotEmpty() || sky.status == "Listening…") sky.show(detail)
        sky.syncStatus()
        sky.update()
        // This tap still counts when the live models can't be reached.
        if (detail.isNotEmpty() && !old.opened) sky.ui?.listenWithoutLive()
        if (!listening && mesh.peers.isEmpty()) stopSelf() else notification()
    }

    fun takeOver() {
        if (!sky.active || !sky.unlocked || awakeUntil == 0L) return pause()
        cancelDecoding()
        sky.engine.cancel()
        replies.stop()
        sky.screen?.clear()
        arm()
        sky.show("Listening…")
    }

    fun pause(keepNumbers: Boolean = false) {
        sky.live?.end()
        speechFocus.close()
        inputVersion++
        cancelDecoding()
        awakeUntil = 0
        expire?.cancel()
        replies.stop()
        val wasActive = sky.active
        sky.active = false
        preview = false
        sky.syncStatus()
        if (wasActive && scope.isActive) notification()
        if (sky.status == "Listening…") sky.status = ""
        sky.engine.cancel()
        if (!keepNumbers || sky.screen?.numbers == null) sky.screen?.clear()
        sky.update()
    }

    private var written: Job? = null
    private var writeAt = 0L

    /** The words so far, in the language that is spoken. A slow phone shows them less often, never later. */
    private fun showWords(audio: UtteranceBuffer, now: Long) {
        if (written?.isActive == true || now < writeAt || audio.size < 9600) return
        val said = audio.copy()
        val version = inputVersion
        written =
            scope.launch {
                val words = try { sky.hearing.words(said)?.words } finally { said.fill(0) }
                val spent = SystemClock.elapsedRealtime() - now
                writeAt = now + spent + maxOf(350L, spent * 3)
                if (words != null && version == inputVersion && sky.active && decodeJob?.isActive != true) sky.show(words)
            }
    }

    private fun hear(frame: Transcript, audio: UtteranceBuffer) {
        if (locked || !ready || !sky.unlocked || sky.session !== this) return
        val (phrase, key, partial) = frame
        val now = SystemClock.elapsedRealtime()
        val verify = !partial && now >= awakeUntil && Commands.verifyWake(phrase, sky.wake, key)
        val recover =
            !partial &&
                now < awakeUntil &&
                phrase.isBlank() &&
                !replies.speaking &&
                decodeJob?.isActive != true &&
                audio.hasSpeech()
        val text =
            Commands.heard(phrase, sky.wake, now < awakeUntil, key)
                ?: if (verify || recover) "" else null
        if (text in Commands.stop) {
            if (Build.VERSION.SDK_INT >= 31) dev.mufasaxz.freefall.control.BluControl.stop()
            pause()
            sky.show("Paused · say ${sky.wake} to resume.")
            return
        }
        if (replies.speaking) return
        if (text == null) {
            if (!partial && preview) {
                preview = false
                sky.active = false
                sky.syncStatus()
                sky.show("")
            }
            return
        }
        if (partial) {
            if (!sky.active) {
                preview = true
                expire?.cancel()
                expire =
                    scope.launch {
                        delay(8000)
                        if (preview) {
                            preview = false
                            sky.active = false
                            sky.syncStatus()
                            sky.show("")
                        }
                    }
                sky.active = true
                sky.syncStatus()
            }
            if (now < awakeUntil) awakeUntil = now + followUpMs
            if (sky.hearing.ready) {
                // The wake model turns Hindi into English nonsense, so the phone’s own recognizer writes the words.
                if (text.isNotEmpty() && now < awakeUntil) showWords(audio, now)
                else if (sky.status != "Listening…") sky.show("Listening…")
                return
            }
            if (text == lastPartial && sky.status == "Listening…") return
            lastPartial = text
            sky.show(text.ifEmpty { "Listening…" })
            return
        }
        lastPartial = ""
        written?.cancel()
        val pending =
            afterGreeting?.takeIf { now < greetingUntil && now < awakeUntil && it.validRecording() }
        cancelDecoding()
        // The wake model caught the name, or a request was expected.
        val called =
            if (!recover && audio.hasSpeech()) WakeCommand.parse(frame, sky.wake, audio.size, pending != null) else null
        // The phone’s own recognizer may hear every request, also in languages the wake model can’t write.
        val request =
            if (sky.hearing.ready && !recover && audio.hasSpeech())
                WakeCommand.parse(frame, sky.wake, audio.size, pending != null || now < awakeUntil, local = true)
            else null
        // Words right after the name are meant for Blu, so a connected model may translate them as text.
        val meant = called != null || verify || pending != null
        val client = if (request != null) VoiceRoute(sky, translate = meant) else null
        val newWake = now >= awakeUntil
        arm()
        // A tentative wake must not grant a follow-up window before the second pass confirms it.
        if (verify && text.isBlank() && request != WakeCommand.Greeting) awakeUntil = 0L
        if (newWake) {
            getSystemService(Vibrator::class.java)
                ?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            if (sky.ui == null && sky.screen == null)
                android.widget.Toast.makeText(
                        this,
                        "Freefall is listening",
                        android.widget.Toast.LENGTH_SHORT,
                    )
                    .show()
        }
        if (request == WakeCommand.Greeting && text.isEmpty()) {
            afterGreeting = client
            greetingUntil = now + WakeCommand.NEXT_COMMAND_MS
            sky.show("Listening…")
            return
        }
        val uncertain =
            recover ||
                verify ||
                text.isBlank() && (key.endsWith("[unk]") || phrase.trim().split(" ").size >= 4)
        if (text.isEmpty() && !uncertain) {
            sky.show("Listening…")
            return
        }
        val named = !recover && (verify || Commands.heard(phrase, sky.wake, false, key) != null)
        val exactWake =
            !recover &&
                ((Commands.acceptsBlu(sky.wake) &&
                    phrase.startsWith("hey blue ") &&
                    key.startsWith("hey blue ")) ||
                    (Commands.isDefaultWake(sky.wake) &&
                        phrase.startsWith("hey free fall ") &&
                        key.startsWith("hey free fall ")))
        if (client == null && (!uncertain || exactWake) && Commands.immediate(text)) {
            sky.show(text)
            sky.engine.run(text, voiceFirst = text)
            return
        }
        val clip = audio.copy()
        sky.show("Understanding…")
        activeRecognition = client
        decodeJob =
            scope.launch {
                var online: String? = null
                var own: Heard? = null
                val raw =
                    try {
                        val cloud =
                            if (client != null && request is WakeCommand.Speech) {
                                recognizeCommand(client, request, clip)
                            } else null
                        ensureActive()
                        if (!sky.unlocked || sky.session !== this@Session || !sky.active)
                            return@launch
                        if (cloud != null && client?.validRecording() == true) {
                            // Restore only the locally verified name for the two-pass command
                            // matcher.
                            val prefix = if (named) phrase.removeSuffix(text) else ""
                            online = Commands.tapRequest(cloud, sky.wake)
                            prefix + online
                        } else sky.hearing.words(clip)?.also { own = it }?.words
                    } finally {
                        clip.fill(0)
                        if (activeRecognition === client) activeRecognition = null
                    }
                val second = if (named) Commands.verifiedPrefix(raw, sky.wake, key) else raw
                ensureActive()
                if (!sky.unlocked || sky.session !== this@Session || !sky.active) return@launch
                val action =
                    when {
                        online != null -> if (client?.foreign == true) online else Commands.online(text, online)
                        own?.foreign == true -> Commands.own(raw.orEmpty(), sky.wake, verify && request == null).orEmpty()
                        // Nobody understood it. What the wake model guessed only counts as a plain request.
                        client != null && raw.isNullOrBlank() && !Hearing.understood(text) -> ""
                        else -> sky.engine.refine(text, second, named)
                    }
                if (
                    verify &&
                        request == null &&
                        action.isBlank() &&
                        text.isBlank() &&
                        !Commands.verifiedBluGreeting(phrase, second, sky.wake, key) &&
                        !(Commands.isDefaultWake(sky.wake) &&
                            Commands.clean(second.orEmpty()).trimEnd('.', ',', '!', '?') in
                                setOf("hey freefall", "hey free fall"))
                ) {
                    pause()
                    sky.show("")
                    return@launch
                }
                arm()
                if (verify && action.isBlank()) {
                    // The name was confirmed a moment later. The request may still follow.
                    afterGreeting = VoiceRoute(sky)
                    greetingUntil = SystemClock.elapsedRealtime() + WakeCommand.NEXT_COMMAND_MS
                }
                if (action.isBlank()) sky.show("Listening…")
                else if (action in Commands.stop) sky.engine.run(action)
                else if (recover && DrawingRequest.parse(action) == null) {
                    sky.engine.confirmHeard(action)
                } else {
                    val proposal =
                        if (action == text) Commands.cameraSuggestion(text, second, sky.wake, named)
                        else null
                    if (proposal != null) sky.engine.confirmCapture(proposal)
                    else {
                        sky.show(action)
                        sky.engine.run(action, voiceFirst = text)
                    }
                }
            }
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        scope.cancel()
        sky.hearing.rest()
        pause()
        unregisterReceiver(lock)
        replies.shutdown()
        if (sky.session === this) {
            sky.downloads.report(SetupDownloads.Source.VOICE, null)
            sky.session = null
        }
        if (sky.ui == null) sky.muse.stopWhenIdle()
        mesh.close()
        if (!sky.status.startsWith("Voice unavailable")) sky.show("Voice and links are off.")
        sky.ui?.devicesChanged()
        super.onDestroy()
    }
}
