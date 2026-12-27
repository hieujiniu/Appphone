package vn.kiwi

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** TV Samsung không cài được Kiwi nên điện thoại giữ giờ: đúng giờ hẹn Android đánh thức Kiwi, kể cả khi máy đang khoá. */
object Clock {
    /** Trễ hơn chừng này (máy vừa tắt nguồn) thì bỏ qua, không chiếu bù. */
    private const val LATE = 10 * 60_000L

    /** Chiếu lời hẹn vừa tới giờ, nếu có, rồi đặt chuông cho lời kế tiếp. Gọi thừa cũng không sao. */
    @Synchronized fun tick(c: Context) {
        val p = Prefs(c)
        if (p.get("samsung").isEmpty()) return
        val now = System.currentTimeMillis()
        val at = p.get("alarm").toLongOrNull() ?: 0
        val due = if (at in now - LATE..now) Schedule.due(p.items, at - 1, at) else null
        p.items = JSONArray(Schedule.list(p.items).onEach { if (!it.optBoolean("daily") && it.optLong("at") <= now) it.put("on", false) })
        val next = Schedule.soonest(p.items, now)
        p.set("alarm", "${next ?: 0}")
        val am = c.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(c, 0, Intent(c, BootReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (next == null) am.cancel(pi)
        else if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        if (due != null) runCatching { ShowService.start(c, due, false) }.onFailure { note(c, due, it.message) }
    }

    /** Ghi lại lần chiếu gần nhất ra sao, để người nhà mở app là biết. */
    @Synchronized fun note(c: Context, i: JSONObject, what: String?) = Prefs(c).let { p ->
        p.items = JSONArray(Schedule.list(p.items).onEach { if (it.optString("id") == i.optString("id")) it.put("last", "${Remind.clock(System.currentTimeMillis())} $what") })
    }
}

/** Chiếu một lời nhắc lên TV Samsung: dựng video, mở cho TV tải về, đợi hết giờ rồi tắt TV. */
class ShowService : Service() {
    private class Job(val item: JSONObject, val byHand: Boolean, val lock: PowerManager.WakeLock) { val shown = CompletableFuture<Unit>() }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("kiwi", "Lời nhắc trên TV", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "kiwi").setSmallIcon(R.drawable.ic_bar).setContentTitle("Kiwi đang chiếu lời nhắc lên TV").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        val job = now.get()
        if (job == null) stopSelf(id) else thread(name = "kiwi-nhac") {
            val end = runCatching { run(job) }.exceptionOrNull()
            if (end != null) job.shown.completeExceptionally(end)
            Clock.note(this, job.item, if (end == null) "đã chiếu rồi tắt TV" else end.message ?: "chưa chiếu được")
            now.set(null); if (job.lock.isHeld) job.lock.release(); stopSelf(id)
        }
        return START_NOT_STICKY
    }

    private fun run(job: Job) {
        val prefs = Prefs(this); val tv = Tv(this, prefs)
        // Tới giờ hẹn thì điện thoại vừa thức dậy, Wi-Fi có thể chưa kịp thông.
        val on = try { tv.isOn() } catch (e: Tv.Off) { if (job.byHand) throw e; Thread.sleep(5000); tv.isOn() }
        if (!on) throw Tv.Off("TV đang tắt")
        val film = File(cacheDir, "nhac.mp4")
        Film.make(this, job.item, prefs.photo, tv.voice(job.item.getString("id")), film)
        val path = "/${UUID.randomUUID()}.mp4" // địa chỉ không đoán được, để máy khác trong nhà không xem được hình
        MiniHttp(0) { r -> if (r.path == path) Res(200, "video/mp4", file = film, more = Samsung.DLNA) else Res(404) }.use { http ->
            tv.play(http.port, path)
            job.shown.complete(Unit)
            Thread.sleep(Schedule.secs(job.item) * 1000L + 1000) // TV báo đang chiếu trước khi hình hiện chừng một giây
            tv.off()
        }
    }

    companion object {
        private val now = AtomicReference<Job?>()

        /** [byHand]: người nhà đang đợi nhìn, nên có lỗi thì báo ngay. Kết quả xong khi hình đã lên TV. */
        fun start(c: Context, item: JSONObject, byHand: Boolean): CompletableFuture<Unit> {
            val lock = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kiwi:nhac")
            val job = Job(item, byHand, lock)
            if (!now.compareAndSet(null, job)) throw Tv.Off("TV đang chiếu lời nhắc rồi")
            lock.acquire((Schedule.secs(item) * 2 + 240) * 1000L)
            try { c.startForegroundService(Intent(c, ShowService::class.java)) } catch (e: Exception) { now.set(null); lock.release(); throw e }
            return job.shown
        }
    }
}
