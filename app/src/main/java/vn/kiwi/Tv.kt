package vn.kiwi

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Phía điện thoại: tìm TV, ghép đôi, bấm phím và gửi lời hẹn sang Kiwi TV. Mọi hàm đều chờ mạng, không gọi từ luồng giao diện. */
class Tv(private val ctx: Context, private val prefs: Prefs) {
    class Found(val name: String, val host: String)
    class Off(msg: String) : IOException(msg)

    private var pairing: AtvPairing? = null
    private var pairingWith: Found? = null
    private var live: AtvRemote? = null

    val paired get() = prefs.tvId != null && prefs.tvHost.isNotEmpty()
    val linked get() = paired && prefs.tvSecret.isNotEmpty()

    @Suppress("DEPRECATION") // resolveService: cách mới chỉ có từ Android 14
    fun find(ms: Long = 4000, until: String? = null): List<Found> {
        val nsd = ctx.getSystemService(NsdManager::class.java)
        val queue = LinkedBlockingQueue<NsdServiceInfo>()
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(s: NsdServiceInfo) { queue.add(s) }
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
        }
        val out = ArrayList<Found>()
        nsd.discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, l)
        try {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                val s = queue.poll((end - System.currentTimeMillis()).coerceAtLeast(1), TimeUnit.MILLISECONDS) ?: break
                val done = CountDownLatch(1) // Android chỉ cho hỏi địa chỉ từng máy một
                nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, e: Int) = done.countDown()
                    override fun onServiceResolved(i: NsdServiceInfo) { i.host?.hostAddress?.let { h -> synchronized(out) { if (out.none { it.host == h }) out += Found(i.serviceName, h) } }; done.countDown() }
                })
                done.await(3, TimeUnit.SECONDS)
                if (until != null && synchronized(out) { out.any { it.name == until } }) break
            }
        } finally { runCatching { nsd.stopServiceDiscovery(l) } }
        return synchronized(out) { out.toList() }
    }

    fun pairStart(f: Found) {
        val id = prefs.tvId ?: AtvId.create().also { prefs.tvId = it }
        pairing?.close()
        pairing = AtvPairing(f.host, id).also { it.start() }
        pairingWith = f
    }

    fun pairFinish(code: String) {
        val p = pairing ?: throw Off("Chưa có mã trên TV")
        try { p.finish(code) } finally { p.close(); pairing = null }
        prefs.tvName = pairingWith!!.name; prefs.tvHost = pairingWith!!.host; prefs.tvSecret = ""
        live?.close(); live = null
    }

    fun forget() { live?.close(); live = null; prefs.tvHost = ""; prefs.tvName = ""; prefs.tvSecret = ""; prefs.tvId = null }

    /** TV hay đổi địa chỉ khi bật lại bộ phát Wi-Fi, nên lỗi thì tìm lại theo tên. */
    @Synchronized private fun remote(): AtvRemote {
        live?.takeIf { it.alive }?.let { return it }
        val id = prefs.tvId ?: throw Off("Chưa kết nối TV")
        val r = try { AtvRemote(prefs.tvHost, id) } catch (first: Exception) {
            val f = find(3000, prefs.tvName).firstOrNull { it.name == prefs.tvName } ?: throw Off("Không thấy TV trong mạng Wi-Fi")
            prefs.tvHost = f.host
            try { AtvRemote(f.host, id) } catch (_: Exception) { throw Off("TV không cho kết nối, ghép đôi lại giúp con") }
        }
        live = r
        return r
    }

    private fun <T> run(f: (AtvRemote) -> T): T = try { f(remote()) } catch (e: Off) { throw e } catch (_: IOException) { live?.close(); f(remote()) }

    fun key(code: Int, n: Int = 1) = repeat(n.coerceIn(1, 20)) { if (it > 0) Thread.sleep(120); run { r -> r.key(code) } }
    fun link(url: String) = run { it.link(url) }

    /** Tắt hẳn chứ không bật ngược: nút nguồn là nút bật/tắt nên phải biết TV đang bật. */
    fun off(): Boolean = run { r -> r.on.also { if (it) r.key(AtvRemote.POWER) } }

    // ---- Kiwi TV (app cài trên TV)

    fun hasKiwi(): Boolean = runCatching { http("GET", "/hello").getString("app") == "kiwi-tv" }.getOrDefault(false)

    /** Trao bí mật chung qua cổng điều khiển (đã mã hoá và đã ghép đôi), rồi gửi chìa khoá để TV tự tắt được. */
    fun linkKiwi(): Boolean {
        if (!hasKiwi()) throw Off("Kiwi chưa mở trên TV")
        val secret = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        for (n in 0..15) {
            if (n % 5 == 0) link("kiwi://noi?s=$secret") // hộp mã vừa đóng thì Kiwi TV có thể chưa kịp hiện lại, nên gửi lặp
            Thread.sleep(500)
            val r = runCatching { http("PUT", "/id", Box.seal(secret, TvStore.idJson(prefs.tvId!!).toString().toByteArray()), secret) }.getOrNull() ?: continue
            prefs.tvSecret = secret
            return r.getBoolean("power")
        }
        throw Off("TV chưa nhận, mở lại Kiwi trên TV rồi thử lần nữa")
    }

    fun items(): JSONArray = http("GET", "/items").getJSONArray("items").also { prefs.items = it }
    fun putItems(a: JSONArray): JSONArray = http("PUT", "/items", a.toString().toByteArray()).getJSONArray("items").also { prefs.items = it }
    fun putVoice(id: String, b: ByteArray) = http("PUT", "/voice?id=$id", b)
    fun putPhoto(b: ByteArray) = http("PUT", "/photo", b)
    fun show(i: JSONObject) = http("POST", "/show", i.toString().toByteArray())

    private fun http(method: String, path: String, body: ByteArray? = null, secret: String = prefs.tvSecret): JSONObject {
        val c = URL("http://${prefs.tvHost}:${TvService.PORT}$path").openConnection() as HttpURLConnection
        try {
            c.requestMethod = method; c.connectTimeout = 3000; c.readTimeout = 20000
            c.setRequestProperty("X-Kiwi", secret)
            if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
            when (c.responseCode) {
                200 -> return JSONObject(c.inputStream.use { String(it.readBytes()) })
                401 -> throw Off("Kiwi trên TV chưa nối với điện thoại này")
                409 -> throw Off("TV đang chiếu lời nhắc rồi")
                else -> throw Off("Kiwi trên TV báo lỗi ${c.responseCode}")
            }
        } catch (e: Off) { throw e } catch (_: IOException) { throw Off("Không liên lạc được Kiwi trên TV") } finally { c.disconnect() }
    }
}
