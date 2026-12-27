package vn.kiwi

import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.net.URLEncoder
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

/**
 * Nhờ Gemini chép ngay lúc đang nói (Live API): thu tới đâu gửi tới đó, nên vừa dứt lời là có chữ, khỏi chờ gửi cả đoạn.
 * Đây chỉ là đường nhanh, hỏng chỗ nào thì [end] trả về null và Ear nhờ AI chép lại từ bản thu. [partial] báo chữ tạm.
 */
class LiveEar(key: String, base: String = LiveVoice.GOOGLE, private val partial: (String) -> Unit) : Closeable {
    private val out = LinkedBlockingQueue<ByteArray>() // khúc rỗng = đã nói xong
    private val said = ArrayList<String>() // các đoạn đã chốt
    private var part = "" // đoạn đang nói, còn sửa
    private var sent = 0L; private var sealed = false // lúc báo nói xong, và đã nhận chữ chốt sau lúc đó chưa
    @Volatile private var ws: Ws? = null
    @Volatile private var dead = false

    init {
        thread(isDaemon = true, name = "tai") { try {
            val w = Ws("$base?key=${URLEncoder.encode(key, "UTF-8")}").also { ws = it }
            if (dead) return@thread w.close()
            w.send(JSONObject().put("setup", JSONObject().put("model", "models/gemini-transcribe-live-1").put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT")))
                .put("inputAudioTranscription", JSONObject().put("languageCodes", JSONArray().put("vi-VN")).put("customVocabulary", JSONArray(listOf("Kiwi", "Zalo", "YouTube", "Google Maps", "Drive"))))))
            while (!w.next().has("setupComplete")) Unit
            w.wait = 0
            thread(isDaemon = true, name = "tai-chu") { try { while (true) w.next().optJSONObject("serverContent")?.let { take(it) } } catch (_: Exception) { close() } }
            while (true) {
                val b = out.take()
                if (b.isEmpty()) synchronized(said) { sent = System.currentTimeMillis() }
                w.send(JSONObject().put("realtimeInput", if (b.isEmpty()) JSONObject().put("audioStreamEnd", true) else JSONObject().put("audio", JSONObject().put("mimeType", "audio/pcm;rate=${Hear.RATE}").put("data", Base64.getEncoder().encodeToString(b)))))
                if (b.isEmpty()) break
            }
        } catch (_: Exception) { close() } }
    }

    private fun take(c: JSONObject) {
        val now = synchronized(said) {
            c.optJSONObject("interimInputTranscription")?.let { part = it.optString("text") }
            c.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let { said += it; part = ""; sealed = sent > 0 }
            text()
        }
        if (now.isNotEmpty()) partial(now)
    }
    private fun text() = Brain.tidy((said + part).joinToString(" "))

    fun add(pcm: ByteArray) { if (!dead) out.add(pcm) }

    /** Nói xong rồi: đợi chữ cuối, lâu nhất [ms]. null = đường này không ra chữ. */
    fun end(ms: Long = 1500): String? {
        out.add(ByteArray(0))
        val t = System.currentTimeMillis()
        while (!dead && System.currentTimeMillis() - t < ms) {
            // Google có khi đã chốt trước lúc mình báo xong, lúc đó sẽ không gửi gì thêm.
            if (synchronized(said) { part.isEmpty() && said.isNotEmpty() && (sealed || sent > 0 && System.currentTimeMillis() - sent > 300) }) break
            Thread.sleep(10)
        }
        // Đứt giữa chừng hay chưa gửi hết tiếng thì chữ có thể cụt, làm theo là sai lệnh: bỏ, để Ear chép lại từ bản thu.
        val r = synchronized(said) { if (sealed || !dead && sent > 0) text() else "" }
        close()
        return r.takeIf { x -> x.any { it.isLetterOrDigit() } }
    }

    override fun close() { dead = true; ws?.close() }
}
