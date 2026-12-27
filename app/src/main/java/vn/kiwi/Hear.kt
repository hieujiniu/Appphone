package vn.kiwi

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.SpeechRecognizer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** Đoán lúc bắt đầu nói và lúc nói xong, theo độ to của từng khung 30 ms. */
class Endpoint {
    var spoke = false
        private set
    /** Từ đầu tới giờ gần như không có tiếng gì. */
    var still = true
        private set
    private val last = ArrayDeque<Double>() // 1,5 giây gần nhất, chỗ êm nhất trong đó là tiếng ồn nền
    private var loud = 0.0
    private var quiet = 0
    private var n = 0

    /** Nhận độ to một khung, trả về true khi nên ngừng thu. */
    fun add(rms: Double): Boolean {
        if (++n <= 5) return false // mic vừa mở, tiếng chưa ổn định
        last.addLast(rms); if (last.size > 50) last.removeFirst()
        // Nói bình thường cách máy vài gang tay chỉ chừng 80 tới 450, phòng êm dưới 10.
        val bar = maxOf(last.min() * 3, 20.0)
        if (rms > 20) still = false
        if (!spoke && last.count { it > bar } >= 5) { spoke = true; quiet = 0 }
        // TV đang mở phía xa thì nhỏ hơn hẳn người đang cầm máy, nên coi như im.
        if (rms > maxOf(bar, loud * 0.2)) { quiet = 0; loud = maxOf(loud * 0.99, rms) } else { quiet++; loud *= 0.99 }
        return if (spoke) quiet >= 27 || n >= 660 else n >= 270 // nói xong 0,8 giây; dài nhất 20 giây; không ai nói thì đợi 8 giây
    }
}

/** Tự thu tiếng từ micro, không nhờ ứng dụng Google. Không gọi từ luồng giao diện. */
object Hear {
    const val RATE = 16_000

    private fun pcm(b: ShortArray, up: Double): ByteArray = ByteBuffer.allocate(b.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { b.forEach { putShort((it * up).toInt().toShort()) } }.array()

    /** Thu một câu thành WAV, null khi im lặng hoặc [go] báo thôi. [enough] = người dùng bấm "Xong". [live] nhận từng khúc tiếng ngay lúc đang thu. */
    @SuppressLint("MissingPermission") // Talk đã hỏi quyền trước khi nghe
    fun take(go: () -> Boolean, enough: () -> Boolean, level: (Float) -> Unit, live: (ByteArray) -> Unit = {}): ByteArray? {
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE * 2))
        try {
            if (rec.state != AudioRecord.STATE_INITIALIZED) throw Ear.Bad(SpeechRecognizer.ERROR_AUDIO)
            rec.startRecording()
            val end = Endpoint(); val all = ArrayList<ShortArray>(); var peak = 0
            while (go() && !enough()) {
                val b = ShortArray(RATE * 3 / 100); var got = 0; var at = System.nanoTime()
                while (got < b.size && go()) {
                    val k = rec.read(b, got, b.size - got, AudioRecord.READ_NON_BLOCKING)
                    if (k < 0 || k == 0 && System.nanoTime() - at > 3_000_000_000) throw Ear.Bad(SpeechRecognizer.ERROR_AUDIO)
                    if (k == 0) Thread.sleep(10) else { got += k; at = System.nanoTime() }
                }
                all += b; peak = maxOf(peak, b.maxOf { abs(it.toInt()) })
                // Micro bị chặn thì Android vẫn cho thu nhưng toàn số 0; micro thật lúc nào cũng có chút tiếng xì.
                if (peak == 0 && all.size >= 100) throw Ear.Bad(SpeechRecognizer.ERROR_AUDIO)
                live(pcm(b, 20_000.0 / maxOf(peak, 700))) // chưa biết người ta nói to cỡ nào nên khuếch vừa phải
                val rms = sqrt(b.sumOf { it.toDouble() * it } / b.size)
                level((20 * log10(rms / 10 + 0.1) / 3).toFloat())
                if (end.add(rms)) break
            }
            if (peak == 0 && all.size > 30) throw Ear.Bad(SpeechRecognizer.ERROR_AUDIO)
            // Phòng ồn quá không tách được tiếng nói thì cứ để AI nghe thử.
            if (!go() || all.isEmpty() || end.still && !enough()) return null
            val up = (20_000.0 / maxOf(peak, 1)).coerceIn(1.0, 30.0) // nói nhỏ thì khuếch lên cho AI dễ nghe
            return Mouth.wav(pcm(ShortArray(all.sumOf { it.size }).also { o -> var i = 0; all.forEach { b -> b.copyInto(o, i); i += b.size } }, up), RATE)
        } finally { rec.release() }
    }
}
