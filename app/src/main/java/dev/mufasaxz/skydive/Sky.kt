package dev.mufasaxz.skydive

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.*
import android.speech.tts.TextToSpeech
import java.io.File
import kotlinx.coroutines.*
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

class Sky : Application() {
    val prefs by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    val name
        get() = prefs.getString("name", "Main Phone")!!

    val wake
        get() = prefs.getString("wake", "Skydive")!!

    var mode = Mode.Guide
    var session: Session? = null
    var screen: Screen? = null
    var ui: Main? = null
    val unlocked
        get() =
            !getSystemService(KeyguardManager::class.java).isDeviceLocked &&
                getSystemService(PowerManager::class.java).isInteractive

    val engine by lazy { Engine(this) }
    var status = "Start a session or type a command."
    var active = false

    fun update() {
        ui?.refresh()
    }

    fun show(text: String) {
        status = text
        update()
    }

    fun speak(text: String) {
        show(text)
        session?.talk(text)
    }

    fun finishSession() {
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

class Session : Service(), RecognitionListener {
    val sky
        get() = application as Sky

    val mesh by lazy { Mesh(this, sky) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val started = SystemClock.elapsedRealtime()
    var listening = false
    var ready = false
    var awakeUntil = 0L
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    private var voice: TextToSpeech? = null
    private var expire: Job? = null
    private var speechReady = false
    private var speakingUntil = 0L
    private var lastPartial = ""
    private val lock =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                sky.finishSession()
            }
        }

    override fun onCreate() {
        super.onCreate()
        sky.session = this
        val channel =
            NotificationChannel("live", "Active session", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        registerReceiver(lock, IntentFilter(Intent.ACTION_SCREEN_OFF))
        voice =
            TextToSpeech(this) { result ->
                if (result == TextToSpeech.SUCCESS) {
                    val local =
                        voice?.voices?.firstOrNull {
                            it.locale.language == "en" && !it.isNetworkConnectionRequired
                        }
                    if (local != null) {
                        voice?.voice = local
                        speechReady = true
                    }
                }
            }
    }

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
                    if (listening) "Skydive · listening for ${sky.wake}"
                    else "Skydive · local session"
                )
                .setContentText(
                    mesh.peers.keys.joinToString().ifEmpty { "Tap to return or stop below" }
                )
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, "End session", stop).build())
                .build()
        val type =
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                (if (listening && Build.VERSION.SDK_INT >= 30)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                else 0)
        startForeground(56, n, type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop" || !sky.unlocked) {
            stopSelf()
            return START_NOT_STICKY
        }
        val mic =
            intent?.action == "voice" &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        val start = mic && !listening
        if (mic) listening = true
        notification()
        if (start) startVoice()
        sky.update()
        return START_NOT_STICKY
    }

    private fun startVoice() {
        sky.show("Preparing offline voice…")
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val dir = File(filesDir, "voice-015")
                    val flag = File(dir, "ready")
                    if (!flag.exists()) {
                        fun copyAssets(path: String, folder: File) {
                            folder.mkdirs()
                            for (entry in assets.list(path).orEmpty()) {
                                val source = "$path/$entry"
                                if (!entry.endsWith(".voicebin")) {
                                    copyAssets(source, File(folder, entry))
                                    continue
                                }
                                val out = File(folder, entry.removeSuffix(".voicebin"))
                                assets.openFd(source).use { fd ->
                                    fd.createInputStream().use { input ->
                                        out.outputStream().use { output ->
                                            input.copyTo(output, 262144)
                                        }
                                    }
                                    check(out.length() == fd.length)
                                }
                            }
                        }
                        copyAssets("voice", dir)
                        check(File(dir, "am/final.mdl").length() > 0)
                        flag.createNewFile()
                    }
                    val loaded = Model(dir.absolutePath)
                    if (!scope.isActive) loaded.close() else model = loaded
                }
                recognizer = Recognizer(requireNotNull(model), 16000f)
                service = SpeechService(recognizer, 16000f)
                check(service!!.startListening(this@Session))
                ready = true
                sky.show("Say “${sky.wake}” to begin.")
            } catch (_: Exception) {
                if (isActive) onError(IllegalStateException())
            }
        }
    }

    private fun arm() {
        awakeUntil = SystemClock.elapsedRealtime() + 12000
        sky.active = true
        sky.screen?.glow()
        sky.update()
        expire?.cancel()
        expire = scope.launch {
            delay(12000)
            sky.active = false
            sky.screen?.finishGlow()
            sky.update()
        }
    }

    fun talk(text: String) {
        if (listening && speechReady && sky.unlocked) {
            speakingUntil = SystemClock.elapsedRealtime() + 800
            voice?.speak(text.take(1500), TextToSpeech.QUEUE_FLUSH, null, "reply")
        }
    }

    fun pause() {
        awakeUntil = 0
        expire?.cancel()
        voice?.stop()
        sky.active = false
        sky.engine.cancel()
        sky.screen?.clear()
        sky.update()
    }

    private fun hear(json: String, partial: Boolean) {
        if (!sky.unlocked || sky.session !== this) return
        val phrase = JSONObject(json).optString(if (partial) "partial" else "text")
        if (phrase.isBlank()) return
        val named = Commands.heard(phrase, sky.wake, false)
        if (voice?.isSpeaking == true || SystemClock.elapsedRealtime() < speakingUntil) {
            // Never allow a reply or text read aloud to become a new action.
            if (named !in Commands.stop) return
        }
        val text =
            Commands.heard(phrase, sky.wake, SystemClock.elapsedRealtime() < awakeUntil) ?: return
        if (text in Commands.stop) {
            pause()
            sky.show("Paused · say ${sky.wake} to resume.")
            return
        }
        if (partial) {
            if (phrase == lastPartial) return
            lastPartial = phrase
            if (!sky.active || named != null) {
                voice?.stop()
                sky.screen?.glow()
            }
            sky.show(if (text.isEmpty()) "Listening…" else text)
            return
        }
        lastPartial = ""
        arm()
        if (text.isEmpty()) {
            sky.show("Listening…")
            return
        }
        sky.engine.run(text)
    }

    override fun onPartialResult(h: String) = hear(h, true)

    override fun onResult(h: String) = hear(h, false)

    override fun onFinalResult(h: String) {}

    override fun onTimeout() {}

    override fun onError(e: Exception) {
        sky.show("Voice unavailable. Check microphone permission and restart.")
        stopSelf()
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        pause()
        unregisterReceiver(lock)
        scope.cancel()
        service?.cancel()
        service?.shutdown()
        recognizer?.close()
        model?.close()
        voice?.shutdown()
        sky.session = null
        mesh.close()
        sky.show("Session ended. Microphone and links are off.")
        super.onDestroy()
    }
}
