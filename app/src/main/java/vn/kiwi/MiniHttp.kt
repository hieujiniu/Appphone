package vn.kiwi

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class Req(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray, val from: String)
class Res(val code: Int, val type: String = "application/json", val body: ByteArray = ByteArray(0), val file: File? = null, val more: Map<String, String> = emptyMap())

/** Máy chủ HTTP nhỏ cho mạng Wi-Fi trong nhà: Kiwi TV nhận lệnh, điện thoại chia sẻ file cài và video lời nhắc. */
class MiniHttp(port: Int, private val handle: (Req) -> Res) : Closeable {
    private val server = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
    val port: Int get() = server.localPort
    private val pool = Executors.newFixedThreadPool(4)

    init {
        thread(isDaemon = true, name = "kiwi-http") {
            while (!server.isClosed) {
                val c = try { server.accept() } catch (_: Exception) { break }
                pool.execute { c.use { runCatching { serve(it) } } }
            }
        }
    }

    private fun line(s: InputStream): String {
        val b = StringBuilder()
        while (true) {
            val c = s.read()
            if (c < 0 || c == '\n'.code) return b.toString().trimEnd('\r')
            if (b.length > 8192) error("dòng quá dài")
            b.append(c.toChar())
        }
    }

    private fun serve(c: Socket) {
        c.soTimeout = 15000
        val s = BufferedInputStream(c.getInputStream())
        val first = line(s).split(' ')
        if (first.size < 2) return
        val h = HashMap<String, String>()
        while (h.size < 60) {
            val l = line(s)
            if (l.isEmpty()) break
            h[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim()
        }
        val n = h["content-length"]?.toIntOrNull() ?: 0
        val res = if (n < 0 || n > MAX_BODY) Res(413) else {
            val body = ByteArray(n)
            var at = 0
            while (at < n) { val r = s.read(body, at, n - at); if (r < 0) return; at += r }
            try { handle(Req(first[0], first[1], h, body, c.inetAddress.hostAddress ?: "")) } catch (e: Exception) { Res(500, "text/plain", (e.message ?: "lỗi").toByteArray()) }
        }
        val all = res.file?.length() ?: res.body.size.toLong()
        // TV Samsung đọc video theo từng khúc (Range), khúc cuối trước rồi mới tới khúc đầu.
        val part = res.file?.let { Regex("bytes=(\\d{1,15})-(\\d{0,15})").matchEntire(h["range"] ?: "") }?.groupValues
        val from = part?.get(1)?.toLong() ?: 0
        val to = minOf(part?.get(2)?.toLongOrNull() ?: Long.MAX_VALUE, all - 1)
        val miss = part != null && from > to
        val len = if (miss) 0 else to - from + 1
        val out = c.getOutputStream()
        val head = StringBuilder("HTTP/1.1 ${if (miss) 416 else if (part != null) 206 else res.code} Kiwi\r\nContent-Type: ${res.type}\r\nContent-Length: $len\r\nConnection: close\r\n")
        if (res.file != null) head.append("Accept-Ranges: bytes\r\n")
        if (part != null) head.append("Content-Range: bytes ${if (miss) "*" else "$from-$to"}/$all\r\n")
        res.more.forEach { (k, v) -> head.append("$k: $v\r\n") }
        out.write(head.append("\r\n").toString().toByteArray())
        if (first[0] != "HEAD" && !miss) if (res.file == null) out.write(res.body) else java.io.RandomAccessFile(res.file, "r").use { f ->
            f.seek(from)
            val b = ByteArray(65536); var left = len
            while (left > 0) { val r = f.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (r < 0) break; out.write(b, 0, r); left -= r }
        }
        out.flush()
    }

    override fun close() { server.close(); pool.shutdown() }

    companion object { const val MAX_BODY = 12 * 1024 * 1024 }
}
