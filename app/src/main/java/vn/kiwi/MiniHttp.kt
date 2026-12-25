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
class Res(val code: Int, val type: String = "application/json", val body: ByteArray = ByteArray(0), val file: File? = null)

/** Máy chủ HTTP nhỏ cho mạng Wi-Fi trong nhà: Kiwi TV nhận lệnh, điện thoại chia sẻ file cài. */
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
        val len = res.file?.length() ?: res.body.size.toLong()
        val out = c.getOutputStream()
        val name = if (res.file != null) "Content-Disposition: attachment; filename=\"Kiwi.apk\"\r\n" else ""
        out.write("HTTP/1.1 ${res.code} Kiwi\r\nContent-Type: ${res.type}\r\nContent-Length: $len\r\n${name}Connection: close\r\n\r\n".toByteArray())
        if (first[0] != "HEAD") res.file?.inputStream()?.use { it.copyTo(out) } ?: out.write(res.body)
        out.flush()
    }

    override fun close() { server.close(); pool.shutdown() }

    companion object { const val MAX_BODY = 12 * 1024 * 1024 }
}
