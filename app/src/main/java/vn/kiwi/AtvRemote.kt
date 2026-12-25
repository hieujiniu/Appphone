package vn.kiwi

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/*
 * Điều khiển từ xa Android TV phiên bản 2: cổng 6467 để ghép đôi, 6466 để ra lệnh.
 * Số thứ tự các trường lấy từ thư viện androidtvremote2.
 */

/** Định dạng protobuf, chỉ phần mà điều khiển từ xa cần. */
class Pb {
    private val out = ByteArrayOutputStream()
    private fun varint(v: Long) {
        var n = v
        while (n and 0x7FL.inv() != 0L) { out.write((n.toInt() and 0x7F) or 0x80); n = n ushr 7 }
        out.write(n.toInt())
    }
    fun int(field: Int, v: Int) = apply { varint(field.toLong() shl 3); varint(v.toLong()) }
    fun bytes(field: Int, v: ByteArray) = apply { varint((field.toLong() shl 3) or 2); varint(v.size.toLong()); out.write(v) }
    fun str(field: Int, v: String) = bytes(field, v.toByteArray())
    fun msg(field: Int, m: Pb) = bytes(field, m.done())
    fun done(): ByteArray = out.toByteArray()
    fun frame(): ByteArray = done().let { b -> Pb().also { it.varint(b.size.toLong()) }.done() + b }

    companion object {
        private const val MAX = 1 shl 20

        /** Trường -> Long hoặc ByteArray; trường lặp lại thì giữ giá trị cuối. */
        fun read(b: ByteArray): Map<Int, Any> {
            val s = ByteArrayInputStream(b)
            val m = HashMap<Int, Any>()
            while (s.available() > 0) {
                val tag = varint(s)
                val f = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> m[f] = varint(s)
                    1 -> exact(s, 8)
                    2 -> m[f] = exact(s, varint(s))
                    5 -> exact(s, 4)
                    else -> throw IOException("protobuf hỏng")
                }
            }
            return m
        }

        fun readFrame(s: InputStream): ByteArray = exact(s, varint(s))

        private fun varint(s: InputStream): Long {
            var r = 0L
            for (shift in 0..63 step 7) {
                val c = s.read()
                if (c < 0) throw EOFException()
                r = r or ((c and 0x7F).toLong() shl shift)
                if (c and 0x80 == 0) return r
            }
            throw IOException("varint quá dài")
        }

        private fun exact(s: InputStream, n: Long): ByteArray {
            if (n < 0 || n > MAX) throw IOException("gói tin quá lớn")
            val b = ByteArray(n.toInt())
            var at = 0
            while (at < b.size) {
                val r = s.read(b, at, b.size - at)
                if (r < 0) throw EOFException()
                at += r
            }
            return b
        }
    }
}

/** Chứng chỉ của "chiếc điều khiển" này. TV nhớ nó sau khi ghép đôi. */
class AtvId(val key: PrivateKey, val cert: X509Certificate) {
    fun context(): SSLContext {
        val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null); setKeyEntry("kiwi", key, CharArray(0), arrayOf(cert)) }
        val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, CharArray(0)) }
        // TV dùng chứng chỉ tự ký nên không có ai để đối chiếu; mã ghép đôi mới là thứ xác thực hai bên.
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?) {}
            override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?) {}
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }
        return SSLContext.getInstance("TLS").apply { init(km.keyManagers, arrayOf(trust), null) }
    }

    fun pack(): Pair<ByteArray, ByteArray> = key.encoded to cert.encoded

    companion object {
        fun unpack(key: ByteArray, cert: ByteArray) = AtvId(
            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)),
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cert)) as X509Certificate,
        )

        fun create(): AtvId {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val der = selfSigned(pair.public, pair.private)
            return AtvId(pair.private, CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate)
        }

        // Android không có sẵn hàm tạo chứng chỉ tự ký ngoài kho khoá, mà khoá trong kho thì không gửi sang TV được.
        private fun tlv(tag: Int, vararg parts: ByteArray): ByteArray {
            val body = parts.fold(ByteArray(0)) { a, b -> a + b }
            val len = when {
                body.size < 0x80 -> byteArrayOf(body.size.toByte())
                body.size < 0x100 -> byteArrayOf(0x81.toByte(), body.size.toByte())
                else -> byteArrayOf(0x82.toByte(), (body.size shr 8).toByte(), body.size.toByte())
            }
            return byteArrayOf(tag.toByte()) + len + body
        }

        private fun selfSigned(pub: PublicKey, key: PrivateKey): ByteArray {
            fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val sha256Rsa = tlv(0x30, hex("06092a864886f70d01010b"), hex("0500"))
            val name = tlv(0x30, tlv(0x31, tlv(0x30, hex("0603550403"), tlv(0x0C, "kiwi".toByteArray()))))
            val dates = tlv(0x30, tlv(0x17, "200101000000Z".toByteArray()), tlv(0x17, "491231235959Z".toByteArray()))
            val serial = tlv(0x02, BigInteger.valueOf(System.currentTimeMillis()).toByteArray())
            val tbs = tlv(0x30, tlv(0xA0, hex("020102")), serial, sha256Rsa, name, dates, name, pub.encoded)
            val sig = Signature.getInstance("SHA256withRSA").apply { initSign(key); update(tbs) }.sign()
            return tlv(0x30, tbs, sha256Rsa, tlv(0x03, byteArrayOf(0), sig))
        }
    }
}

private fun connect(host: String, port: Int, id: AtvId): SSLSocket {
    val raw = Socket().apply { connect(InetSocketAddress(host, port), 4000) }
    try {
        return (id.context().socketFactory.createSocket(raw, host, port, true) as SSLSocket).apply { soTimeout = 10000; startHandshake() }
    } catch (e: Exception) {
        raw.close(); throw e
    }
}

class WrongCode : IOException("Mã chưa đúng")

/** Ghép đôi: start() làm TV hiện mã 6 ký tự, finish() gửi mã đó lại. */
class AtvPairing(host: String, private val id: AtvId, port: Int = 6467) : Closeable {
    private val s = connect(host, port, id)
    private fun head() = Pb().int(1, 2).int(2, 200)

    private fun step(m: Pb, reply: Int) {
        s.outputStream.write(m.frame()); s.outputStream.flush()
        val r = Pb.read(Pb.readFrame(s.inputStream))
        if (r[2] == 402L) throw WrongCode()
        if (r[2] != 200L || reply !in r) throw IOException("TV từ chối ghép đôi (${r[2]})")
    }

    fun start() {
        val hex6 = { Pb().int(1, 3).int(2, 6) }
        step(head().msg(10, Pb().str(1, "atvremote").str(2, "Kiwi")), 11)
        step(head().msg(20, Pb().msg(1, hex6()).int(3, 1)), 20)
        step(head().msg(30, Pb().msg(1, hex6()).int(2, 1)), 31)
    }

    fun finish(code: String) {
        val hash = secret(id.cert.publicKey as RSAPublicKey, s.session.peerCertificates[0].publicKey as RSAPublicKey, code)
        s.soTimeout = 10000
        step(head().msg(40, Pb().bytes(1, hash)), 41)
    }

    override fun close() = s.close()

    companion object {
        fun secret(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray {
            val c = code.trim()
            if (!Regex("[0-9a-fA-F]{6}").matches(c)) throw WrongCode()
            fun raw(v: BigInteger) = v.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
            val b = c.chunked(2).map { it.toInt(16).toByte() }
            val md = MessageDigest.getInstance("SHA-256")
            for (k in listOf(client, server)) { md.update(raw(k.modulus)); md.update(raw(k.publicExponent)) }
            md.update(byteArrayOf(b[1], b[2]))
            return md.digest().also { if (it[0] != b[0]) throw WrongCode() }
        }
    }
}

/** Kết nối ra lệnh. Mở một lần, dùng nhiều lần; đứt thì [alive] = false. */
class AtvRemote(host: String, id: AtvId, port: Int = 6466) : Closeable {
    private val s = connect(host, port, id)
    private val ready = CountDownLatch(1)
    private var features = WANT
    @Volatile var alive = true
        private set
    @Volatile var on = false
        private set
    @Volatile var volume = -1
        private set

    init {
        s.soTimeout = 30000 // TV gửi ping khoảng 5 giây một lần
        thread(isDaemon = true, name = "atv-remote") {
            try { while (true) handle(Pb.read(Pb.readFrame(s.inputStream))) } catch (_: Exception) {} finally { close() }
        }
        if (!ready.await(8, TimeUnit.SECONDS) || !alive) { close(); throw IOException("TV không trả lời") }
    }

    private fun handle(m: Map<Int, Any>) {
        fun sub(f: Int) = Pb.read(m[f] as ByteArray)
        when {
            1 in m -> {
                features = WANT and ((sub(1)[1] as? Long)?.toInt() ?: WANT)
                send(Pb().msg(1, Pb().int(1, features).msg(2, Pb().int(3, 1).str(4, "1").str(5, "atvremote").str(6, "1.0.0"))))
            }
            2 in m -> send(Pb().msg(2, Pb().int(1, features)))
            8 in m -> send(Pb().msg(9, Pb().int(1, (sub(8)[1] as? Long)?.toInt() ?: 0)))
            40 in m -> { on = sub(40)[1] == 1L; ready.countDown() }
            50 in m -> volume = (sub(50)[7] as? Long)?.toInt() ?: 0
        }
    }

    @Synchronized private fun send(m: Pb) { s.outputStream.write(m.frame()); s.outputStream.flush() }

    fun key(code: Int) = send(Pb().msg(10, Pb().int(1, code).int(2, 3)))
    fun link(url: String) = send(Pb().msg(90, Pb().str(1, url)))

    override fun close() { alive = false; ready.countDown(); runCatching { s.close() } }

    companion object {
        private const val WANT = 1 or 2 or 32 or 64 or 512 // ping, phím, nguồn, âm lượng, mở liên kết
        const val POWER = 26
        const val SLEEP = 223
    }
}
