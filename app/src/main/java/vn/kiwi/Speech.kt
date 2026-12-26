package vn.kiwi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Máy nghe của Google (hoặc hãng khác) trên máy, không bao giờ là chính Kiwi. */
fun recognizerOf(c: Context): ComponentName? {
    val all = c.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }.filter { it.packageName != c.packageName }
    return all.firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" } ?: all.firstOrNull { it.packageName.startsWith("com.google.") } ?: all.firstOrNull()
}

/** Câu nghe lại có đúng là câu đã đưa không: ít nhất 8 phần 10 số từ trùng nhau, không dài thêm. */
fun sameWords(said: String, text: String): Boolean {
    fun w(t: String) = plain(t).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    val a = w(said); val b = w(text); val left = a.toMutableList()
    return b.isNotEmpty() && b.count { left.remove(it) } >= b.size * 0.8 && a.size <= b.size * 1.2 + 1
}

/** Miệng của Kiwi: giọng trẻ trực tuyến khi có mã Gemini và có mạng, không thì giọng sẵn trong máy. */
class Mouth(private val c: Context, private val p: Prefs) {
    private val main = Handler(Looper.getMainLooper())
    private val done = HashMap<String, () -> Unit>()
    private val ready = CountDownLatch(1)
    private val n = AtomicInteger()
    @Volatile var vietnamese = false
        private set
    /** Các giọng tiếng Việt có sẵn trong máy. */
    @Volatile var voices = emptyList<String>()
        private set
    private val tts: TextToSpeech = TextToSpeech(c) { ok -> if (ok == TextToSpeech.SUCCESS) setup(); ready.countDown() }

    private val turn = AtomicInteger() // mỗi câu một số; số đổi nghĩa là câu cũ phải im
    private val line = Any()
    @Volatile private var live: LiveVoice? = null
    @Volatile private var speaking = false
    @Volatile private var restUntil = 0L
    private var track: AudioTrack? = null

    private fun setup() {
        vietnamese = tts.setLanguage(Locale("vi", "VN")) >= TextToSpeech.LANG_AVAILABLE
        voices = runCatching { tts.voices.filter { it.locale.language == "vi" && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }.map { it.name }.sorted() }.getOrDefault(emptyList())
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) = finish(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String) = finish(id)
            override fun onError(id: String, code: Int) = finish(id)
        })
    }

    private fun finish(id: String) { synchronized(done) { done.remove(id) }?.let { main.post(it) } }
    private fun rate() = p.get("rate").toFloatOrNull() ?: 1f
    private fun tune() {
        p.get("local").takeIf { it.isNotEmpty() }?.let { name -> runCatching { tts.voices.first { it.name == name } }.getOrNull()?.let { tts.setVoice(it) } }
        tts.setPitch(p.get("pitch").toFloatOrNull() ?: 1f); tts.setSpeechRate(rate())
    }

    /** Nói rồi gọi [then] trên luồng giao diện. [online] = false để chữ không rời khỏi máy. */
    fun say(text: String, online: Boolean = true, then: () -> Unit = {}) {
        hush()
        val me = turn.get()
        Thread {
            val cfg = cfg()
            val ok = online && cfg != null && text.length <= 600 && System.currentTimeMillis() > restUntil && try { stream(cfg, text, me); true } catch (_: Exception) { rest(); false }
            if (me != turn.get()) return@Thread
            if (ok) main.post { if (me == turn.get()) then() } else local(text, then)
        }.start()
    }

    /** Nghe thử giọng đang chọn; lỗi thì ném ra để người dùng thấy, không lặng lẽ đổi giọng. */
    fun sample(text: String) { hush(); restUntil = 0; val cfg = cfg(); if (cfg == null) local(text) {} else stream(cfg, text, turn.get()) }

    /** Máy không có giọng Việt thì gọi [then] ngay để không bị treo. */
    private fun local(text: String, then: () -> Unit) {
        ready.await(5, TimeUnit.SECONDS)
        val parts = text.chunked(3500)
        val id = "k${n.incrementAndGet()}"
        synchronized(done) { done.keys.removeAll { it.startsWith("k") }; done[id] = then }
        tune()
        val r = parts.mapIndexed { i, t -> tts.speak(t, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (i == parts.lastIndex) id else "p$i") }
        if (!vietnamese || r.last() != TextToSpeech.SUCCESS) finish(id)
    }

    fun hush() {
        turn.incrementAndGet()
        synchronized(done) { done.keys.removeAll { it.startsWith("k") } }
        tts.stop()
        synchronized(this) { track?.let { runCatching { it.pause(); it.flush() } } }
        if (speaking) live?.close()
    }

    // ---- giọng trực tuyến ----
    private fun cfg() = if (p.get("gemini").isEmpty() || p.get("voice").isEmpty()) null else VoiceCfg(p.get("gemini"), p.get("voiceModel"), p.get("voice"), p.get("style"))
    /** Vừa lỗi thì một phút tới dùng giọng máy luôn, để câu nào cũng phải chờ mạng thì rất bực. */
    private fun rest() { restUntil = System.currentTimeMillis() + 60_000 }

    /** Mở sẵn kết nối trong lúc người dùng đang nói, để lúc trả lời không phải chờ. */
    fun warm() { val cfg = cfg() ?: return; if (System.currentTimeMillis() > restUntil) Thread { try { synchronized(line) { open(cfg) } } catch (_: Exception) { rest() } }.start() }
    private fun open(cfg: VoiceCfg) = live?.takeIf { it.cfg == cfg && it.fresh } ?: run { live?.close(); live = null; LiveVoice(cfg).also { live = it } }

    private fun fetch(cfg: VoiceCfg, text: String, whole: Boolean, out: (ByteArray) -> Unit): String = synchronized(line) {
        val old = live
        var got = false
        speaking = true
        try {
            val l = open(cfg)
            try { l.read(text, whole) { got = true; out(it) } } catch (e: Exception) {
                l.close()
                // Kết nối mở sẵn có thể đã bị ngắt từ trước: mở lại một lần.
                if (got || l !== old) throw e
                open(cfg).read(text, whole) { out(it) }
            }
        } catch (e: Exception) { live?.close(); throw e } finally { speaking = false; if (!whole) live?.close() }
    }

    private fun stream(cfg: VoiceCfg, text: String, me: Int) {
        val file = File(File(c.filesDir, "voice").apply { mkdirs() }, MessageDigest.getInstance("SHA-256").digest("${cfg.model}|${cfg.voice}|${cfg.style}|$text".toByteArray()).joinToString("") { "%02x".format(it) } + ".pcm")
        val fmt = AudioFormat.Builder().setSampleRate(24_000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val t = AudioTrack.Builder().setAudioFormat(fmt).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(24_000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), 16_000)).build()
        synchronized(this) { track = t }
        var frames = 0
        fun put(b: ByteArray) {
            var i = 0
            while (i < b.size && me == turn.get()) { val k = t.write(b, i, b.size - i); if (k <= 0) break; i += k }
            frames += i / 2
        }
        try {
            if (rate() != 1f) t.playbackParams = PlaybackParams().setSpeed(rate())
            t.play()
            if (file.exists()) { file.setLastModified(System.currentTimeMillis()); put(file.readBytes()) }
            else {
                val all = ByteArrayOutputStream()
                val said = fetch(cfg, text, true) { all.write(it); put(it) }
                // Chỉ giữ câu ngắn đã đọc đúng, để lần sau ("Dạ con nghe") nói được ngay cả khi mất mạng.
                if (text.length <= 80 && sameWords(said, text)) { file.writeBytes(all.toByteArray()); file.parentFile!!.listFiles()!!.sortedByDescending { it.lastModified() }.drop(60).forEach { it.delete() } }
            }
            if (frames == 0) throw IOException("Không có tiếng")
            // Phải xem còn bao nhiêu trước khi dừng: dừng rồi thì Android luôn báo vị trí 0. Cộng 0,1 giây cho loa phát nốt.
            val end = System.currentTimeMillis() + ((frames - t.playbackHeadPosition) / 24 / rate()).toLong() + 100
            t.stop()
            while (me == turn.get() && System.currentTimeMillis() < end) Thread.sleep(20)
        } catch (e: Exception) {
            // Đã bị bảo im, hoặc đã nói được một phần: không đọc lại từ đầu bằng giọng khác.
            if (me == turn.get()) { rest(); if (frames == 0) throw e }
        } finally { synchronized(this) { track = null; t.release() } }
    }

    /** Ghi câu nói thành file để gửi sang TV, vì TV có thể không có giọng Việt. Không gọi từ luồng giao diện. */
    fun toFile(text: String): ByteArray? {
        val cfg = cfg()
        if (cfg != null && System.currentTimeMillis() > restUntil) try {
            val all = ByteArrayOutputStream()
            fetch(cfg, text, false) { all.write(it) }
            if (all.size() > 0) return wav(all.toByteArray())
        } catch (_: Exception) { rest() }
        ready.await(5, TimeUnit.SECONDS)
        if (!vietnamese) return null
        val f = File(c.cacheDir, "say.wav"); f.delete()
        val end = CountDownLatch(1)
        val id = "f${n.incrementAndGet()}"
        synchronized(done) { done[id] = { end.countDown() } }
        tune()
        if (tts.synthesizeToFile(text, null, f, id) != TextToSpeech.SUCCESS) return null
        return if (end.await(20, TimeUnit.SECONDS) && f.length() > 44) f.readBytes() else null
    }

    fun close() { turn.incrementAndGet(); live?.close(); tts.shutdown() }

    companion object {
        fun wav(pcm: ByteArray): ByteArray = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(24_000).putInt(48_000).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size).put(pcm).array()
    }
}

/** Tai của Kiwi. Chỉ gọi từ luồng giao diện. */
class Ear(private val c: Context, private val partial: (String) -> Unit, private val level: (Float) -> Unit) {
    private var r: SpeechRecognizer? = null

    /** Trả câu nghe được; null = không nghe ra; ném mã lỗi khác qua [fail]. */
    fun listen(heard: (String?) -> Unit, fail: (Int) -> Unit) {
        stop()
        val who = recognizerOf(c) ?: return fail(SpeechRecognizer.ERROR_CLIENT)
        r = SpeechRecognizer.createSpeechRecognizer(c, who).apply {
            setRecognitionListener(object : RecognitionListener {
                private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
                override fun onResults(b: Bundle?) { stop(); heard(best(b)) }
                override fun onPartialResults(b: Bundle?) { best(b)?.let(partial) }
                override fun onError(e: Int) { stop(); if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) heard(null) else fail(e) }
                override fun onRmsChanged(v: Float) = level(v)
                override fun onReadyForSpeech(b: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN").putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, c.packageName))
        }
    }

    /** Bấm "Xong": ngừng thu nhưng vẫn chờ kết quả. */
    fun enough() { r?.stopListening() }
    fun stop() { r?.destroy(); r = null }
}
