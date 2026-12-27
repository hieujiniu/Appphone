package vn.kiwi

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** WebSocket vừa đủ cho Kiwi: tin nào cũng là JSON. [homeTv] = TV trong nhà dùng chứng chỉ tự ký, không có tên để đối chiếu. */
class Ws(url: String, homeTv: Boolean = false) : Closeable {
    private val raw = Socket()
    private val s: Socket
    private val input: DataInputStream
    val closed get() = raw.isClosed
    /** Chờ tin kế tiếp bao lâu, tính bằng mili giây; 0 = chờ mãi. */
    var wait: Int
        get() = s.soTimeout
        set(v) { s.soTimeout = v }

    init {
        try {
            val u = URI(url)
            val tls = u.scheme == "wss"
            val port = if (u.port > 0) u.port else 443
            raw.connect(InetSocketAddress(u.host, port), 3000)
            raw.tcpNoDelay = true
            val maker = if (homeTv) SSLContext.getInstance("TLS").apply { init(null, arrayOf(AnyCert), null) }.socketFactory else SSLSocketFactory.getDefault() as SSLSocketFactory
            s = if (!tls) raw else (maker.createSocket(raw, u.host, port, true) as SSLSocket).apply {
                // SSLSocket không tự so tên máy chủ như HttpsURLConnection, phải bật.
                if (!homeTv) sslParameters = sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            }
            s.soTimeout = 5000
            input = DataInputStream(BufferedInputStream(s.getInputStream()))
            val nonce = Base64.getEncoder().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })
            s.getOutputStream().run {
                write("GET ${u.rawPath}?${u.rawQuery} HTTP/1.1\r\nHost: ${u.host}${if (u.port > 0) ":${u.port}" else ""}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: $nonce\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
                flush()
            }
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n") && head.length < 16_384) head.append(input.readUnsignedByte().toChar())
            val code = head.split(" ", limit = 3).getOrNull(1)?.toIntOrNull() ?: 0
            if (code != 101) throw Brain.Http(code, "Không mở được kết nối")
        } catch (e: Throwable) { close(); throw e }
    }

    fun send(j: JSONObject) = frame(1, j.toString().toByteArray())

    @Synchronized private fun frame(op: Int, b: ByteArray) {
        val o = ByteArrayOutputStream(b.size + 14)
        o.write(0x80 or op)
        val wide = if (b.size < 126) 0 else if (b.size < 65_536) 2 else 8
        o.write(0x80 or when (wide) { 0 -> b.size; 2 -> 126; else -> 127 })
        for (i in wide - 1 downTo 0) o.write((b.size.toLong() ushr (8 * i)).toInt())
        val mask = ByteArray(4).also { SecureRandom().nextBytes(it) }
        o.write(mask)
        b.forEachIndexed { i, x -> o.write(x.toInt() xor mask[i and 3].toInt()) }
        s.getOutputStream().run { write(o.toByteArray()); flush() }
    }

    /** Tin kế tiếp của bên kia; ghép các mảnh, trả lời ping. */
    fun next(): JSONObject {
        val msg = ByteArrayOutputStream()
        while (true) {
            val a = input.readUnsignedByte(); val n = input.readUnsignedByte() and 0x7F
            val size = when (n) { 126 -> input.readUnsignedShort().toLong(); 127 -> input.readLong(); else -> n.toLong() }
            if (size < 0 || size + msg.size() > 8_000_000) throw Brain.Http(0, "Tin gửi về quá lớn")
            val b = ByteArray(size.toInt()).also { input.readFully(it) }
            when (a and 0x0F) {
                8 -> throw Brain.Http(if (b.size > 1) (b[0].toInt() and 0xFF shl 8) or (b[1].toInt() and 0xFF) else 0, String(b.drop(2).toByteArray()))
                9 -> frame(10, b)
                10 -> {}
                else -> { msg.write(b); if (a and 0x80 != 0) return JSONObject(String(msg.toByteArray())) }
            }
        }
    }

    /** Đóng ổ cắm gốc chứ không đóng SSL, vì đóng SSL có gửi dữ liệu nên bị cấm trên luồng giao diện. */
    override fun close() { runCatching { raw.close() } }
}
