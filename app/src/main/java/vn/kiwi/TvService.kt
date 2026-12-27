package vn.kiwi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Mã hoá gói gửi chìa khoá điều khiển từ điện thoại sang TV bằng bí mật chung. */
object Box {
    private fun key(secret: String) = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()), "AES")
    fun seal(secret: String, plain: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key(secret)); iv + doFinal(plain) }
    fun open(secret: String, box: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, key(secret), GCMParameterSpec(128, box, 0, 12)); doFinal(box, 12, box.size - 12) }
}

fun myIp(): String? = runCatching {
    NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
}.getOrNull()

/** Những gì Kiwi TV nhớ: bí mật của điện thoại đã ghép, chìa khoá điều khiển, lời hẹn, hình, giọng. */
class TvStore(private val ctx: Context) {
    private val p = ctx.getSharedPreferences("tv", Context.MODE_PRIVATE)
    var secret: String?
        get() = p.getString("secret", null)
        set(v) = p.edit().putString("secret", v).apply()
    var items: JSONArray
        get() = JSONArray(p.getString("items", "[]"))
        set(v) = p.edit().putString("items", v.toString()).apply()
    var id: AtvId?
        get() = p.getString("id", null)?.let { runCatching { idFrom(JSONObject(it)) }.getOrNull() }
        set(v) = p.edit().putString("id", v?.let { idJson(it).toString() }).apply()
    val photo get() = File(ctx.filesDir, "photo.jpg")
    fun voice(id: String) = File(ctx.filesDir, "voice-$id")

    companion object {
        fun idJson(id: AtvId): JSONObject = id.pack().let { (k, c) -> JSONObject().put("k", Base64.encodeToString(k, Base64.NO_WRAP)).put("c", Base64.encodeToString(c, Base64.NO_WRAP)) }
        fun idFrom(j: JSONObject) = AtvId.unpack(Base64.decode(j.getString("k"), 0), Base64.decode(j.getString("c"), 0))
    }
}

/** Lời nhắc đang chiếu, dùng chung giữa dịch vụ và màn hình nhắc. */
object Showing {
    @Volatile var item: JSONObject? = null
    @Volatile var endsAt = 0L // 0 = chưa bắt đầu đếm
    @Volatile var visible = false
}

/** Chạy nền trên TV: nhận lệnh từ điện thoại, canh giờ, chiếu lời nhắc rồi tắt TV. */
class TvService : Service() {
    private lateinit var store: TvStore
    private val clock = Executors.newSingleThreadScheduledExecutor()
    private val worker = Executors.newSingleThreadExecutor()
    private var http: MiniHttp? = null
    private var last = System.currentTimeMillis()

    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        store = TvStore(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("kiwi", "Kiwi TV", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "kiwi").setSmallIcon(R.drawable.ic_bar).setContentTitle("Kiwi TV đang canh giờ").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        clock.scheduleWithFixedDelay({ runCatching { tick() } }, 2, 2, TimeUnit.SECONDS)
    }

    private fun tick() {
        // Cổng có thể đang bận lúc TV vừa bật, nên thử lại tới khi mở được.
        if (http == null) http = runCatching { MiniHttp(PORT) { TvApi(store) { fire(it) }.handle(it) } }.getOrNull()
        val now = System.currentTimeMillis()
        // TV vừa thức dậy hoặc đồng hồ vừa chỉnh: bỏ qua giờ đã lỡ, không chiếu bù.
        val from = if (now - last in 0..60_000) last else now
        last = now
        val i = Schedule.due(store.items, from, now) ?: return
        if (!i.optBoolean("daily")) store.items = JSONArray(Schedule.list(store.items).onEach { if (it.optString("id") == i.optString("id")) it.put("on", false) })
        if (getSystemService(PowerManager::class.java).isInteractive) fire(i)
    }

    private fun fire(i: JSONObject): Boolean {
        if (Showing.item != null) return false
        Showing.endsAt = 0; Showing.item = i
        worker.execute { try { run(i) } finally { Showing.item = null } }
        return true
    }

    private fun run(i: JSONObject) {
        val ms = Schedule.secs(i) * 1000L
        // Đi qua cổng điều khiển từ xa để mở màn hình nhắc đè lên app khác mà không cần quyền "hiện trên cùng".
        runCatching { command { it.link("kiwi://nhac") } }
        waitFor(6000) { Showing.visible }
        if (!Showing.visible) runCatching { startActivity(Intent(this, ReminderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Showing.endsAt = System.currentTimeMillis() + ms
        Thread.sleep(ms)
        val power = getSystemService(PowerManager::class.java)
        if (!power.isInteractive) return
        runCatching { command { it.key(AtvRemote.POWER) } }
        waitFor(5000) { !power.isInteractive }
        if (power.isInteractive) runCatching { command { it.key(AtvRemote.SLEEP) } }
    }

    private fun waitFor(ms: Long, done: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end && !done()) Thread.sleep(100)
    }

    private fun command(send: (AtvRemote) -> Unit) = selfRemote(store).use { send(it); Thread.sleep(600) }

    override fun onDestroy() { clock.shutdownNow(); worker.shutdownNow(); http?.close(); super.onDestroy() }

    companion object {
        const val PORT = 8765
        fun start(c: Context) { c.startForegroundService(Intent(c, TvService::class.java)) }

        /** TV tự làm chiếc điều khiển của chính nó. */
        fun selfRemote(store: TvStore): AtvRemote {
            val id = store.id ?: error("Chưa nối điện thoại")
            return runCatching { AtvRemote("127.0.0.1", id) }.getOrElse { AtvRemote(myIp() ?: throw it, id) }
        }
    }
}

/** Các lệnh Kiwi TV nhận qua Wi-Fi. Tách khỏi dịch vụ để kiểm tra được. */
class TvApi(private val store: TvStore, private val show: (JSONObject) -> Boolean) {
    fun handle(r: Req): Res {
        val path = r.path.substringBefore('?')
        if (path == "/hello") return ok(JSONObject().put("app", "kiwi-tv").put("linked", store.secret != null))
        val secret = store.secret ?: return Res(401)
        if (!MessageDigest.isEqual(secret.toByteArray(), (r.headers["x-kiwi"] ?: "").toByteArray())) return Res(401)
        return when (r.method + " " + path) {
            "GET /items" -> ok(state())
            "PUT /items" -> {
                val items = JSONArray(String(r.body))
                val keep = Schedule.list(items).map { it.getString("id") }.toSet()
                Schedule.list(store.items).map { it.getString("id") }.filter { it !in keep }.forEach { store.voice(it).delete() }
                store.items = items
                ok(state())
            }
            "PUT /photo" -> { save(store.photo, r.body); ok(state()) }
            "PUT /voice" -> {
                val id = r.path.substringAfter("?id=", "")
                if (!Regex("[A-Za-z0-9]{1,40}").matches(id)) return Res(400)
                save(store.voice(id), r.body); ok(state())
            }
            "PUT /id" -> {
                store.id = TvStore.idFrom(JSONObject(String(Box.open(secret, r.body))))
                val works = runCatching { TvService.selfRemote(store).close() }.isSuccess
                ok(JSONObject().put("power", works))
            }
            "POST /show" -> if (show(JSONObject(String(r.body)))) ok(JSONObject()) else Res(409)
            else -> Res(404)
        }
    }

    // Ghi ra file tạm trước để TV không bao giờ đọc phải nửa tấm hình.
    private fun save(f: File, b: ByteArray) { val t = File(f.path + ".tmp"); t.writeBytes(b); t.renameTo(f) }
    private fun state() = JSONObject().put("items", store.items).put("photo", store.photo.exists()).put("power", store.id != null)
    private fun ok(j: JSONObject) = Res(200, body = j.toString().toByteArray())
}

/** Máy vừa bật, Kiwi vừa cập nhật, hoặc trên điện thoại là tới giờ hẹn. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (isTv(c)) TvService.start(c) else Clock.tick(c) }
}

fun isTv(c: Context) = c.packageManager.hasSystemFeature("android.software.leanback") || c.packageManager.hasSystemFeature("android.hardware.type.television")
