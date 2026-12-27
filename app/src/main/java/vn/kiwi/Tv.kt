package vn.kiwi

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Phía điện thoại: tìm TV, ghép đôi, bấm phím và gửi lời hẹn sang Kiwi TV. Mọi hàm đều chờ mạng, không gọi từ luồng giao diện. */
class Tv(private val ctx: Context, private val prefs: Prefs) {
    class Found(val name: String, val host: String, val samsung: Boolean = false, val note: String = host)
    class Off(msg: String) : IOException(msg)

    private var pairing: AtvPairing? = null
    private var pairingWith: Found? = null
    private var live: AtvRemote? = null
    private var tizen: Samsung? = null

    /** Đang nối với TV Samsung: điều khiển thẳng, không có Kiwi TV. */
    val samsung get() = prefs.get("samsung").isNotEmpty()
    val paired get() = prefs.tvHost.isNotEmpty() && (samsung || prefs.tvId != null)
    val linked get() = paired && prefs.tvSecret.isNotEmpty()

    /** Tìm cùng lúc cả hai loại TV. */
    fun findAll(): List<Found> {
        var samsung = emptyList<Samsung.Info>()
        val t = thread { samsung = Samsung.find() }
        val android = find()
        t.join()
        return android + samsung.map { Found(it.name, it.host, true, "Samsung ${it.model}, ${it.host}") }
    }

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

    /** Đợi tới khi người nhà bấm Cho phép trên TV. */
    fun pairSamsung(host: String) {
        val i = Samsung.info(host) ?: throw Off("Không thấy TV trong mạng Wi-Fi")
        val s = try { Samsung(host, "", 40_000) } catch (e: Off) { throw e } catch (e: Exception) { throw Off("TV không cho kết nối: ${e.message}") }
        forget()
        tizen = s
        prefs.tvName = i.name; prefs.tvHost = host
        prefs.set("samsung", JSONObject().put("id", i.id).put("mac", i.mac).put("token", s.token).toString())
        // Lời hẹn đặt cho TV Android thì giọng nói nằm bên TV đó, không chiếu từ đây được.
        prefs.items = JSONArray(Schedule.list(prefs.items).filter { voice(it.getString("id")).exists() })
        Clock.tick(ctx)
    }

    fun pairFinish(code: String) {
        val p = pairing ?: throw Off("Chưa có mã trên TV")
        try { p.finish(code) } finally { p.close(); pairing = null }
        prefs.tvName = pairingWith!!.name; prefs.tvHost = pairingWith!!.host; prefs.tvSecret = ""; prefs.set("samsung", "")
        live?.close(); live = null; tizen?.close(); tizen = null
    }

    fun forget() { live?.close(); live = null; tizen?.close(); tizen = null; prefs.set("samsung", ""); prefs.tvHost = ""; prefs.tvName = ""; prefs.tvSecret = ""; prefs.tvId = null }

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

    /** TV Samsung đang nối, tìm lại theo số máy nếu địa chỉ đã đổi. */
    private fun samsungNow(): Samsung.Info {
        val id = JSONObject(prefs.get("samsung")).getString("id")
        return Samsung.info(prefs.tvHost)?.takeIf { it.id == id } ?: Samsung.find().firstOrNull { it.id == id }?.also { prefs.tvHost = it.host }
            ?: throw Off("Không thấy TV trong mạng Wi-Fi, TV đang bật thì kiểm tra lại Wi-Fi")
    }

    @Synchronized private fun samsungDo(f: (Samsung) -> Unit) {
        tizen?.takeIf { it.fresh }?.let { try { return f(it) } catch (_: IOException) {} }
        tizen?.close(); tizen = null
        val saved = JSONObject(prefs.get("samsung"))
        val s = try { Samsung(samsungNow().host, saved.optString("token")) } catch (e: Off) { throw e } catch (_: Exception) { throw Off("TV không cho kết nối, ngắt rồi nối lại TV giúp con") }
        tizen = s
        prefs.set("samsung", saved.put("token", s.token).toString())
        f(s)
    }

    /** Nút nguồn lúc TV đã tắt hẳn: không còn ai nghe điều khiển, phải đánh thức. */
    private fun samsungKey(code: Int) = if (code == AtvRemote.POWER && Samsung.info(prefs.tvHost) == null) Samsung.wake(JSONObject(prefs.get("samsung")).optString("mac")) else samsungDo { it.key(code) }
    fun move(x: Int, y: Int) = samsungDo { it.move(x, y) }
    fun click() = samsungDo { it.click() }

    fun key(code: Int, n: Int = 1) = repeat(n.coerceIn(1, 20)) { if (it > 0) Thread.sleep(if (samsung) 250 else 120); if (samsung) samsungKey(code) else run { r -> r.key(code) } }
    fun link(url: String) = run { it.link(url) }
    /** Mở video YouTube, [id] rỗng thì chỉ mở YouTube. */
    fun video(id: String) = if (samsung) Samsung.youtube(samsungNow().host, if (id.isEmpty()) "" else "v=$id") else link("https://www.youtube.com/" + if (id.isEmpty()) "" else "watch?v=$id")

    /** Hiện danh sách bài của [q] trên YouTube của TV Samsung. Mục "Gõ hộ trên TV" bật thì vào ô tìm của YouTube gõ từng chữ. */
    fun search(q: String) {
        val host = samsungNow().host
        if (!prefs.on("ytType")) return Samsung.youtube(host, Samsung.searchLink(q))
        if (!Samsung.openYoutube(host, true, 7000)) throw Off("TV không cho mở YouTube từ điện thoại")
        // Từ trang đầu: sang trái ra dãy mục, lên một mục là ô tìm.
        for (k in listOf(21, 19, 23)) { samsungKey(k); Thread.sleep(800) }
        Thread.sleep(1500)
        for (k in Samsung.typing(q)) { samsungKey(k); Thread.sleep(180) }
    }

    /**
     * Tắt hẳn chứ không bật ngược: nút nguồn là nút bật/tắt nên phải biết TV đang bật. false = TV đang tắt sẵn.
     * TV khung tranh bấm nút nguồn một cái chỉ ra màn hình tranh, phải giữ nút mới tắt.
     */
    fun off(): Boolean {
        if (!samsung) return run { r -> r.on.also { if (it) r.key(AtvRemote.POWER) } }
        val tv = samsungNow()
        if (!tv.on) return false
        // Hai lần liền không thấy bật mới tính là tắt, vì Wi-Fi chập chờn cũng làm TV im một nhịp.
        fun gone(): Boolean { var n = 0; repeat(20) { n = if (Samsung.info(tv.host, 1000)?.on == true) 0 else n + 1; if (n == 2) return true; Thread.sleep(500) }; return false }
        if (tv.frame) samsungDo { it.hold() } else samsungDo { it.key(AtvRemote.POWER) }
        if (!tv.tells || gone()) return true
        if (!tv.frame) { samsungDo { it.hold() }; if (gone()) return true }
        throw Off("TV vẫn chưa tắt hẳn, giữ nút nguồn trên điều khiển của TV để tắt")
    }

    fun isOn() = samsungNow().on
    /** Điện thoại đang mở video [path] ở cổng [port], TV Samsung tự tải về chiếu. Trả về khi TV đã chiếu. */
    fun play(port: Int, path: String) {
        val host = samsungNow().host
        val me = DatagramSocket().use { it.connect(InetAddress.getByName(host), 9); it.localAddress.hostAddress } // địa chỉ của điện thoại nhìn từ phía TV
        Samsung.play(host, "http://$me:$port$path")
    }

    // ---- Lời hẹn: nằm ở Kiwi trên TV Android, còn với TV Samsung thì nằm ngay trong điện thoại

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

    fun voice(id: String) = File(ctx.filesDir, "voice-$id")
    fun items(): JSONArray = if (samsung) prefs.items else http("GET", "/items").getJSONArray("items").also { prefs.items = it }
    fun putItems(a: JSONArray): JSONArray = if (samsung) {
        val keep = Schedule.list(a).map { it.getString("id") }
        Schedule.list(prefs.items).map { it.getString("id") }.filter { it !in keep }.forEach { voice(it).delete() }
        prefs.items = a; Clock.tick(ctx); prefs.items
    } else http("PUT", "/items", a.toString().toByteArray()).getJSONArray("items").also { prefs.items = it }
    fun putVoice(id: String, b: ByteArray) { if (samsung) voice(id).writeBytes(b) else http("PUT", "/voice?id=$id", b) }
    fun putPhoto(b: ByteArray) = http("PUT", "/photo", b)
    fun show(i: JSONObject) {
        if (!samsung) { http("POST", "/show", i.toString().toByteArray()); return }
        try { ShowService.start(ctx, i, true).get(4, TimeUnit.MINUTES) } catch (e: ExecutionException) { throw e.cause ?: e }
    }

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
