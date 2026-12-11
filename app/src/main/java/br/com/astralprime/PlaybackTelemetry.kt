package br.com.astralprime

import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Usa o contrato existente do painel. Uma queda de rede não acumula envios sem limite. */
internal class PlaybackTelemetry {
    private var selectedAt = 0L
    private var firstFrame = false
    private var failureReported = false

    fun begin() {
        selectedAt = SystemClock.elapsedRealtime()
        firstFrame = false
        failureReported = false
    }

    fun rendered(entry: PlayQueue.Entry) {
        if (firstFrame) return
        firstFrame = true
        val event = payload(entry).put("state", "playing")
        if (entry.type == "live") event.put("startupMs", elapsed())
        submit("activity", event)
    }

    fun heartbeat(entry: PlayQueue.Entry) {
        if (firstFrame) submit("activity", payload(entry).put("state", "playing"))
    }

    fun failed(entry: PlayQueue.Entry, stage: String) {
        if (failureReported) return
        failureReported = true
        submit("failure", payload(entry).put("stage", stage).put("elapsedMs", elapsed()))
    }

    fun stopped(entry: PlayQueue.Entry) {
        if (firstFrame) submit("activity", payload(entry).put("state", "stopped"))
        firstFrame = false
    }

    private fun elapsed() = (SystemClock.elapsedRealtime() - selectedAt).coerceIn(0L, 120_000L)

    private fun payload(entry: PlayQueue.Entry) = JSONObject()
        .put("type", entry.type)
        .put("id", entry.id)
        .put("title", entry.title.orEmpty().take(120))

    private fun submit(endpoint: String, event: JSONObject) {
        val cookie = Api.cookie() ?: return
        deliveries.execute {
            if (Api.cookie() == cookie) Api.reportPlayback(endpoint, event)
        }
    }

    companion object {
        /** Roda na mesma fila dos eventos: confirma a reprodução antes do aviso "tocando". */
        @JvmStatic fun confirm(task: Runnable) { deliveries.execute(task) }
        private val deliveries = ThreadPoolExecutor(
            0, 1, 30, TimeUnit.SECONDS, ArrayBlockingQueue(8), ThreadPoolExecutor.DiscardOldestPolicy(),
        )
    }
}
