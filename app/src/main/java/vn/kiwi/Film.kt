package vn.kiwi

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.View.MeasureSpec
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Dựng lời nhắc thành một đoạn MP4 (H.264 và AAC): TV Samsung không cài được Kiwi nên chỉ nhận video. */
object Film {
    private const val W = 1920
    private const val H = 1080
    private const val FPS = 25
    private const val RATE = 48_000
    /** Số giây giữ hình sau khi đếm hết, để TV không quay về kênh cũ trước khi kịp tắt. */
    private const val TAIL = 5

    /** [voice] là file tiếng bất kỳ mà Android đọc được, được lặp lại cho tới hết đoạn. */
    fun make(c: Context, item: JSONObject, photo: File, voice: File, out: File) {
        val secs = Schedule.secs(item)
        val sound = ArrayList<Pair<ByteArray, MediaCodec.BufferInfo>>()
        lateinit var soundFormat: MediaFormat
        aac(pcm(voice), secs + TAIL, { soundFormat = it }) { b, i -> sound += ByteArray(i.size).also { b.get(it) } to MediaCodec.BufferInfo().apply { set(0, i.size, i.presentationTimeUs, i.flags) } }

        // Vẽ đúng màn hình nhắc của TV Android, ở cỡ chữ của màn hình TV chứ không theo cài đặt của điện thoại.
        val board = Board(c.createConfigurationContext(Configuration().apply { densityDpi = 320; fontScale = 1f }), photo, item)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val yuv = arrayOf(ByteArray(W * H), ByteArray(W * H / 4), ByteArray(W * H / 4))
        val rgb = IntArray(W * H)

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000); setInteger(MediaFormat.KEY_FRAME_RATE, FPS); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        }
        fun film(codec: MediaCodec) {
            val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                var n = 0; var video = 0; var audio = 0; var heard = 0
                codec.pump(
                    feed = { i ->
                        if (n == (secs + TAIL) * FPS) null else {
                            if (n % FPS == 0 && n / FPS <= secs) { board.left((secs - n / FPS) * 1000L); board.paint(bmp); bmp.getPixels(rgb, 0, W, 0, 0, W, H); toYuv(rgb, yuv) }
                            getInputImage(i)!!.fill(yuv)
                            getInputBuffer(i)!!.capacity() to n++ * 1_000_000L / FPS
                        }
                    },
                    ready = { f -> f.getByteBuffer("csd-0")?.let { b -> f.setByteBuffer("csd-0", ByteBuffer.wrap(bt709(ByteArray(b.remaining()).also { b.get(it) }))) }; video = mux.addTrack(f); audio = mux.addTrack(soundFormat); mux.start() },
                    out = { b, i ->
                        while (heard < sound.size && sound[heard].second.presentationTimeUs <= i.presentationTimeUs) sound[heard++].let { (a, at) -> mux.writeSampleData(audio, ByteBuffer.wrap(a), at) }
                        mux.writeSampleData(video, b, i)
                    },
                )
                mux.stop()
            } finally { codec.release(); mux.release() }
        }
        // Bộ mã hoá bằng phần mềm của Android máy nào cũng như nhau; máy không có, hoặc nó lỗi, thì dùng bộ của hãng.
        runCatching { film(MediaCodec.createByCodecName("c2.android.avc.encoder")) }.getOrElse { film(MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)) }
    }

    private fun Board.paint(b: Bitmap) {
        measure(MeasureSpec.makeMeasureSpec(W, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(H, MeasureSpec.EXACTLY)); layout(0, 0, W, H)
        draw(Canvas(b))
    }

    /** Màu theo chuẩn BT.709 của truyền hình HD; mỗi ô 2x2 điểm chung một màu. */
    internal fun toYuv(rgb: IntArray, yuv: Array<ByteArray>, w: Int = W, h: Int = H) {
        val (ys, us, vs) = yuv
        for (y in 0 until h step 2) for (x in 0 until w step 2) {
            var r = 0; var g = 0; var b = 0
            for (k in 0..3) {
                val at = (y + k / 2) * w + x + k % 2; val p = rgb[at]
                val pr = p shr 16 and 255; val pg = p shr 8 and 255; val pb = p and 255
                ys[at] = (16 + (47 * pr + 157 * pg + 16 * pb + 128 shr 8)).toByte()
                r += pr; g += pg; b += pb
            }
            val at = y / 2 * (w / 2) + x / 2
            us[at] = (128 + (112 * b - 26 * r - 86 * g + 512 shr 10)).toByte()
            vs[at] = (128 + (112 * r - 102 * g - 10 * b + 512 shr 10)).toByte()
        }
    }

    /**
     * Android 11 ghi bảng màu 0 (RGB) vào phần đầu H.264 dù hình là BT.709, TV nào tin theo sẽ hiện sai màu nên ghi lại cho đúng.
     * shortcut: nhận ra chỗ đó nhờ 24 bit 0 đứng sau cờ màu chứ không đọc hết phần đầu, bộ mã hoá khác mà sai kiểu khác thì phải đọc đủ.
     */
    internal fun bt709(sps: ByteArray): ByteArray {
        val raw = ArrayList<Byte>()
        for (b in sps.drop(4)) if (b == 3.toByte() && raw.takeLast(2) == listOf<Byte>(0, 0)) continue else raw += b // bỏ byte 03 chèn giữa các số 0
        val bits = raw.joinToString("") { (it.toInt() and 255 or 256).toString(2).drop(1) }
        val right = bits.replaceFirst(Regex("(1[01]{3}01)0{24}"), "$1" + "00000001".repeat(3))
        if (right == bits) return sps
        val out = sps.take(4).toMutableList()
        right.chunked(8) { it.toString().toInt(2).toByte() }.forEach { if (out.size > 4 && it in 0..3 && out.takeLast(2) == listOf<Byte>(0, 0)) out += 3; out += it }
        return out.toByteArray()
    }

    private fun Image.fill(yuv: Array<ByteArray>) = planes.forEachIndexed { n, p ->
        val w = if (n == 0) W else W / 2; val src = yuv[n]; val b = p.buffer; val row = p.rowStride; val step = p.pixelStride
        for (y in 0 until src.size / w) if (step == 1) { b.position(y * row); b.put(src, y * w, w) } else for (x in 0 until w) b.put(y * row + x * step, src[y * w + x])
    }

    /** Giải mã file tiếng ra một kênh 48 kHz. */
    private fun pcm(f: File): ShortArray {
        val x = MediaExtractor()
        try {
            x.setDataSource(f.path)
            val track = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") } ?: throw Tv.Off("Không đọc được giọng nói")
            x.selectTrack(track)
            var form = x.getTrackFormat(track)
            val raw = ByteArrayOutputStream()
            val codec = MediaCodec.createDecoderByType(form.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(form, null, null, 0)
                codec.pump({ i -> x.readSampleData(getInputBuffer(i)!!, 0).takeIf { it >= 0 }?.let { it to x.sampleTime.also { x.advance() } } }, { form = it }) { b, i -> raw.write(ByteArray(i.size).also { b.get(it) }) }
            } finally { codec.release() }
            val s = ByteBuffer.wrap(raw.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
            return resample(ShortArray(s.remaining()).also { s.get(it) }, form.getInteger(MediaFormat.KEY_CHANNEL_COUNT), form.getInteger(MediaFormat.KEY_SAMPLE_RATE))
        } finally { x.release() }
    }

    internal fun resample(s: ShortArray, ch: Int, rate: Int): ShortArray {
        val n = s.size / ch
        fun at(i: Int) = (0 until ch).sumOf { s[i.coerceAtMost(n - 1) * ch + it].toInt() } / ch
        return ShortArray((n.toLong() * RATE / rate).toInt()) { i -> val p = i.toDouble() * rate / RATE; val k = p.toInt(); (at(k) + (at(k + 1) - at(k)) * (p - k)).toInt().toShort() }
    }

    /** Giọng nói lặp lại, nghỉ hơn nửa giây giữa hai lần. */
    private fun aac(voice: ShortArray, secs: Int, ready: (MediaFormat) -> Unit, out: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
        val loop = voice.size + RATE * 6 / 10; val end = secs * RATE
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply { setInteger(MediaFormat.KEY_AAC_PROFILE, CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 128_000) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            var at = 0
            codec.pump({ i ->
                val b = getInputBuffer(i)!!.order(ByteOrder.nativeOrder()); val from = at; val n = minOf(b.capacity() / 4, end - at)
                repeat(n) { val v = voice.getOrElse(at++ % loop) { 0 }; b.putShort(v); b.putShort(v) }
                if (n == 0) null else n * 4 to from * 1_000_000L / RATE
            }, ready, out)
        } finally { codec.release() }
    }

    /** Cho dữ liệu chạy qua một bộ mã hoá tới hết. [feed] điền một khay rồi trả về số byte và mốc thời gian, null là hết. */
    private fun MediaCodec.pump(feed: MediaCodec.(Int) -> Pair<Int, Long>?, ready: (MediaFormat) -> Unit, out: (ByteBuffer, MediaCodec.BufferInfo) -> Unit) {
        start()
        val info = MediaCodec.BufferInfo(); var fed = false; var moved = System.nanoTime()
        while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
            val i = if (fed) -1 else dequeueInputBuffer(2_000)
            if (i >= 0) { val f = feed(i); if (f == null) { fed = true; queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM) } else queueInputBuffer(i, 0, f.first, f.second, 0) }
            val o = dequeueOutputBuffer(info, 2_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) ready(outputFormat)
            if (o >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) out(getOutputBuffer(o)!!.apply { position(info.offset); limit(info.offset + info.size) }, info)
                releaseOutputBuffer(o, false)
            }
            if (i >= 0 || o >= 0) moved = System.nanoTime() else if (System.nanoTime() - moved > 20_000_000_000) throw Tv.Off("Điện thoại chưa dựng được hình")
        }
    }
}
