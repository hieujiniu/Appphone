package vn.kiwi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Máy nghe của Google (hoặc hãng khác) trên máy, không bao giờ là chính Kiwi. */
fun recognizerOf(c: Context): ComponentName? {
    val all = c.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map { ComponentName(it.serviceInfo.packageName, it.serviceInfo.name) }.filter { it.packageName != c.packageName }
    return all.firstOrNull { it.packageName == "com.google.android.googlequicksearchbox" } ?: all.firstOrNull { it.packageName.startsWith("com.google.") } ?: all.firstOrNull()
}

/** Miệng của Kiwi. */
class Mouth(private val c: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val done = HashMap<String, () -> Unit>()
    private val ready = CountDownLatch(1)
    private var n = 0
    @Volatile var vietnamese = false
        private set
    private val tts: TextToSpeech = TextToSpeech(c) { ok -> if (ok == TextToSpeech.SUCCESS) setup(); ready.countDown() }

    private fun setup() {
        vietnamese = tts.setLanguage(Locale("vi", "VN")) >= TextToSpeech.LANG_AVAILABLE
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) = finish(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String) = finish(id)
            override fun onError(id: String, code: Int) = finish(id)
        })
    }

    private fun finish(id: String) { synchronized(done) { done.remove(id) }?.let { main.post(it) } }

    /** Nói rồi gọi [then] trên luồng giao diện. Máy không có giọng Việt thì gọi ngay để không bị treo. */
    fun say(text: String, rate: Float, then: () -> Unit = {}) = Thread {
        ready.await(5, TimeUnit.SECONDS)
        val parts = text.chunked(3500)
        val id = "k${++n}"
        synchronized(done) { done.keys.removeAll { it.startsWith("k") }; done[id] = then }
        tts.setSpeechRate(rate)
        val r = parts.mapIndexed { i, t -> tts.speak(t, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, if (i == parts.lastIndex) id else "p$i") }
        if (!vietnamese || r.last() != TextToSpeech.SUCCESS) finish(id)
    }.start()

    fun hush() { synchronized(done) { done.keys.removeAll { it.startsWith("k") } }; tts.stop() }

    /** Ghi câu nói thành file để gửi sang TV, vì TV có thể không có giọng Việt. Không gọi từ luồng giao diện. */
    fun toFile(text: String, rate: Float): ByteArray? {
        ready.await(5, TimeUnit.SECONDS)
        if (!vietnamese) return null
        val f = File(c.cacheDir, "say.wav"); f.delete()
        val end = CountDownLatch(1)
        val id = "f${++n}"
        synchronized(done) { done[id] = { end.countDown() } }
        tts.setSpeechRate(rate)
        if (tts.synthesizeToFile(text, null, f, id) != TextToSpeech.SUCCESS) return null
        return if (end.await(20, TimeUnit.SECONDS) && f.length() > 44) f.readBytes() else null
    }

    fun close() = tts.shutdown()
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
