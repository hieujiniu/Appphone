package vn.kiwi

import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/*
 * TV Samsung đời 2016 trở đi (hệ Tizen) có sẵn ba cổng trong mạng nhà, không phải cài gì:
 * 8001 hỏi thông tin, 8002 làm điều khiển từ xa, 8080 mở YouTube.
 * Cách nói chuyện lấy từ thư viện samsungtvws và Home Assistant.
 */

/** Chiếc điều khiển. Chưa có [token] thì TV hiện bảng hỏi, và hàm tạo đợi tới khi người nhà chọn Cho phép, lâu nhất [wait] mili giây. */
class Samsung(host: String, token: String, wait: Int = 8000) : Closeable {
    class Info(val id: String, val name: String, val model: String, val host: String, val mac: String, val on: Boolean)

    private val ws: Ws
    private var last = System.currentTimeMillis()
    /** TV mới khi đã cho phép, giữ lại để lần sau không hỏi nữa. */
    val token: String
    /** Để lâu thì mở lại, vì TV tắt ngang không báo và phím gửi vào kết nối cũ sẽ mất. */
    val fresh get() = !ws.closed && System.currentTimeMillis() - last < 60_000

    init {
        val path = "/api/v2/channels/samsung.remote.control?name=S2l3aQ%3D%3D" // "Kiwi", tên hiện trong bảng hỏi trên TV
        ws = try { Ws("wss://$host:8002$path" + if (token.isEmpty()) "" else "&token=" + URLEncoder.encode(token, "UTF-8"), homeTv = true) }
        catch (_: ConnectException) { Ws("ws://$host:8001$path") } // đời 2016 chưa có cổng 8002
        try {
            ws.wait = wait
            var got: JSONObject
            while (true) {
                got = ws.next()
                when (got.optString("event")) {
                    "ms.channel.connect" -> break
                    "ms.channel.unauthorized" -> throw Tv.Off("TV không cho Kiwi điều khiển. Trên TV vào phần Quản lý kết nối thiết bị, cho phép Kiwi rồi thử lại")
                    "ms.channel.timeOut" -> throw Tv.Off(WAITED)
                }
            }
            this.token = got.optJSONObject("data")?.optString("token").orEmpty().ifEmpty { token }
            ws.wait = 0
        } catch (e: java.net.SocketTimeoutException) { close(); throw Tv.Off(WAITED) } catch (e: Throwable) { close(); throw e }
        thread(isDaemon = true, name = "samsung") { runCatching { while (true) ws.next() }; close() } // trả lời ping và biết khi TV ngắt
    }

    fun key(code: Int) {
        val k = KEYS[code] ?: throw Tv.Off("TV Samsung không có phím này")
        if (ws.closed) throw IOException("TV đã ngắt")
        ws.send(JSONObject().put("method", "ms.remote.control").put("params", JSONObject().put("Cmd", "Click").put("DataOfCmd", "KEY_$k").put("Option", "false").put("TypeOfRemote", "SendRemoteKey")))
        last = System.currentTimeMillis()
    }

    override fun close() = ws.close()

    companion object {
        private const val WAITED = "Chưa thấy ai bấm Cho phép trên TV. Bấm lại tên TV rồi chọn Cho phép trên màn hình TV"
        /** Số phím của Android sang tên phím của Samsung. */
        private val KEYS = mapOf(3 to "HOME", 4 to "RETURN", 19 to "UP", 20 to "DOWN", 21 to "LEFT", 22 to "RIGHT", 23 to "ENTER", 24 to "VOLUP", 25 to "VOLDOWN",
            AtvRemote.POWER to "POWER", 164 to "MUTE", 166 to "CHUP", 167 to "CHDOWN", 178 to "SOURCE")

        /** null = địa chỉ này không phải TV Samsung, hoặc TV đang tắt hẳn. */
        fun info(host: String, ms: Int = 3000): Info? = runCatching {
            val c = URL("http://$host:8001/api/v2/").openConnection() as HttpURLConnection
            c.connectTimeout = ms; c.readTimeout = 3000
            val d = try { JSONObject(c.inputStream.use { String(it.readBytes()) }).getJSONObject("device") } finally { c.disconnect() }
            // shortcut: TV đời cũ không báo PowerState thì coi như đang bật; tắt rồi mà vẫn trả lời thì "tắt TV" sẽ bật ngược, lúc đó xét thêm cổng 9197.
            Info(d.optString("id"), d.optString("name").ifEmpty { "TV Samsung" }, d.optString("modelName"), host, d.optString("wifiMac"), d.optString("PowerState", "on") == "on")
        }.getOrNull()

        /**
         * Gõ cửa từng địa chỉ trong mạng nhà, vì nhiều bộ phát Wi-Fi chặn kiểu gọi chung mà TV dùng để báo tên.
         * shortcut: chỉ xét 254 địa chỉ cùng ba số đầu, đủ cho mạng nhà; mạng công ty chia rộng hơn thì phải tính theo mặt nạ mạng.
         */
        fun find(me: String? = myIp()): List<Info> {
            val net = (me ?: return emptyList()).substringBeforeLast('.')
            val pool = Executors.newFixedThreadPool(128)
            try { return pool.invokeAll((1..254).map { n -> Callable { info("$net.$n", 1500) } }, 7, TimeUnit.SECONDS).mapNotNull { runCatching { it.get() }.getOrNull() } } finally { pool.shutdownNow() }
        }

        /** Mở video trên YouTube của TV, [id] rỗng thì chỉ mở YouTube. */
        fun youtube(host: String, id: String) {
            val c = URL("http://$host:8080/ws/apps/YouTube").openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.connectTimeout = 3000; c.readTimeout = 8000; c.doOutput = true
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                c.setRequestProperty("Origin", "https://www.youtube.com") // thiếu dòng này thì TV từ chối
                c.outputStream.use { it.write((if (id.isEmpty()) "" else "v=$id").toByteArray()) }
                if (c.responseCode !in 200..201) throw Tv.Off("TV chưa mở được YouTube (${c.responseCode})")
            } catch (e: Tv.Off) { throw e } catch (_: IOException) { throw Tv.Off("Không gọi được YouTube trên TV") } finally { c.disconnect() }
        }

        /** Đánh thức TV đang tắt hẳn; TV phải bật mục Bật nguồn bằng di động. */
        fun wake(mac: String) {
            val m = mac.split(':', '-').mapNotNull { it.toIntOrNull(16)?.toByte() }
            if (m.size != 6) throw Tv.Off("TV đang tắt, bật bằng điều khiển của TV giúp con")
            val p = (List(6) { (-1).toByte() } + List(16) { m }.flatten()).toByteArray()
            DatagramSocket().use { s -> s.broadcast = true; repeat(3) { s.send(DatagramPacket(p, p.size, InetAddress.getByName("255.255.255.255"), 9)); Thread.sleep(100) } }
        }
    }
}
