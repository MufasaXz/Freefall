package dev.mufasaxz.freefall

import android.os.Handler
import android.os.Looper

/** AICore can start a download before reporting the total, or never report it at all. */
internal data class DownloadStep(
    val percent: Int,
    val label: String = "Downloading dependencies…",
) {
    val ready
        get() = percent == 100

    val description
        get() = if (percent < 0) label else "${label.removeSuffix("…")} · $percent%"

    companion object {
        fun bytes(copied: Long, total: Long) =
            DownloadStep(if (total <= 0) -1 else (copied * 100.0 / total).toInt().coerceIn(0, 99))

        fun finishing() = DownloadStep(99, "Finishing setup…")

        fun complete() = DownloadStep(100, "Dependencies ready")
    }
}

/** Main thread only. A completed job must never hide another download or a later retry. */
internal class SetupDownloads(private val refresh: () -> Unit) {
    enum class Source {
        VOICE,
        HEARING,
        DEVICE,
    }

    private val steps = mutableMapOf<Source, DownloadStep>()

    val current
        get() = steps.values.minByOrNull { it.percent }

    fun report(source: Source, step: DownloadStep?) {
        if (steps[source] == step) return
        if (step == null) steps.remove(source) else steps[source] = step
        if (step?.ready == true) {
            Handler(Looper.getMainLooper())
                .postDelayed({ if (steps[source] === step) report(source, null) }, 1250L)
        }
        refresh()
    }
}
