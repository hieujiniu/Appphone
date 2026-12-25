package vn.kiwi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreTest {
    private fun act(s: String) = Brain.parse(s, "Mẹ Diễm")?.let { a -> a.kind + a.args.filterValues { it.isNotEmpty() }.entries.joinToString("", "") { " ${it.key}=${it.value}" } }

    @Test fun hieuCauLenh() {
        val cases = mapOf(
            "Kiwi ơi gọi cho Lan đi" to "call name=Lan",
            "gọi điện thoại cho chú Bảy" to "call name=chú Bảy",
            "gọi cho ba" to "call name=ba",
            "gọi 0909 123 456" to "call name=0909 123 456",
            "nhắn tin cho Lan là con về trễ nha" to "sms name=Lan text=con về trễ",
            "nhắn cho anh Hai nói mai con qua" to "sms name=anh Hai text=mai con qua",
            "nhắn zalo cho Lan là mai họp lúc 9 giờ" to "zalo name=Lan text=mai họp lúc 9 giờ",
            "mở Zalo" to "open name=Zalo",
            "mở ứng dụng máy ảnh cho ba" to "open name=máy ảnh",
            "mở nhạc bolero trên TV" to "youtube q=nhạc bolero where=tv",
            "tìm youtube Phi Nhung hát trên tivi" to "youtube q=Phi Nhung hát where=tv",
            "mở YouTube" to "youtube",
            "tìm cải lương trên YouTube" to "youtube q=cải lương",
            "tìm file báo giá tủ bếp trong Zalo" to "files q=báo giá tủ bếp where=zalo",
            "tìm tài liệu hợp đồng trên drive" to "files q=hợp đồng where=drive",
            "tắt tivi" to "tv_off",
            "tắt TV sau 30 phút" to "tv_remind min=30",
            "tắt tivi sau nửa tiếng nha" to "tv_remind min=30",
            "1 tiếng rưỡi nữa tắt TV" to "tv_remind min=90",
            "tắt TV lúc 9 giờ rưỡi tối hằng ngày" to "tv_remind time=21:30 daily=1",
            "9 giờ tối tắt tivi" to "tv_remind time=21:00",
            "tắt tivi lúc 9 giờ tối" to "tv_remind time=21:00",
            "2 giờ nữa tắt TV" to "tv_remind min=120",
            "gọi cho dì Liên nhé" to "call name=dì Liên",
            "gọi cho Nhã" to "call name=Nhã",
            "hiện Mẹ Diễm lên TV" to "tv_show",
            "20 phút nữa hiện hình Mẹ Diễm" to "tv_remind min=20",
            "tăng âm lượng" to "tv_key key=up n=3",
            "vặn nhỏ tiếng tivi" to "tv_key key=down n=3",
            "tắt tiếng" to "tv_key key=mute",
            "mấy giờ rồi" to "time",
            "hôm nay thứ mấy" to "date",
            "hôm nay thời tiết thế nào" to null,
            "vì sao trời xanh" to null,
            "" to null,
        )
        assertEquals(cases.entries.joinToString("\n") { "${it.key} -> ${it.value}" }, cases.keys.joinToString("\n") { "$it -> ${act(it)}" })
    }

    @Test fun docGio() {
        assertEquals("21:00", Brain.clock("luc 9 gio toi")); assertEquals("06:15", Brain.clock("luc 6 gio 15 phut sang")); assertEquals("21:30", Brain.clock("luc 21h30"))
        assertEquals("00:00", Brain.clock("luc 12 gio dem")); assertEquals("02:00", Brain.clock("luc 2 gio dem")); assertEquals("13:00", Brain.clock("1 gio trua")); assertNull(Brain.clock("sau 2 gio")); assertNull(Brain.clock("luc 30 gio")); assertNull(Brain.clock("may gio"))
        assertEquals(1, Brain.minutes("sau 20 giay")); assertEquals(120, Brain.minutes("hai tieng nua")); assertNull(Brain.minutes("mot chut nua"))
    }

    @Test fun docTraLoiAi() {
        val a = Brain.readAct("```json\n{\"say\":\"**Dạ** mai mưa [xem](http://x)\",\"action\":\"youtube\",\"args\":{\"q\":\"lý con sáo\",\"n\":2}}\n```")
        assertEquals("youtube", a.kind); assertEquals("Dạ mai mưa xem", a.say); assertEquals("lý con sáo", a.args["q"]); assertEquals("2", a.args["n"])
        assertTrue(Brain.prompt(Persona("ba tí", "con", "Dạ", "Mẹ Diễm")).contains("ba tí"))
    }

    @Test fun lichHen() {
        val c = Calendar.getInstance().apply { set(2026, 11, 25, 21, 30, 1); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val daily = JSONObject().put("id", "a").put("on", true).put("daily", true).put("time", "21:30")
        val once = JSONObject().put("id", "b").put("on", true).put("daily", false).put("at", c - 500)
        fun due(from: Long, to: Long, vararg i: JSONObject) = Schedule.due(JSONArray(i.toList()), from, to)?.getString("id")
        assertEquals("a", due(c - 2000, c, daily)); assertNull(due(c, c + 2000, daily)); assertNull(due(c - 5000, c - 3000, daily))
        assertEquals("b", due(c - 2000, c, once)); assertNull(due(c - 2000, c, JSONObject(once.toString()).put("on", false)))
        assertEquals(24 * 3600_000L - 1000, Schedule.next("21:30", c)!! - c); assertEquals(29 * 60_000L - 1000, Schedule.next("21:59", c)!! - c); assertNull(Schedule.next("25:00", c))
    }

    @Test fun danhBaVaFile() {
        assertTrue(match("Lan", "Lan") > match("Lan", "Lân")); assertTrue(match("Bảy", "Chú Bảy") > match("Bảy", "Chú Bảy Sửa Xe")); assertEquals(0, match("Lan", "Phương Anh"))
        val root = Files.createTempDirectory("may").toFile()
        fun put(p: String, t: Long) = File(root, p).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(t) }
        put("Download/Zalo/Báo giá tủ.pdf", 2000); put("Documents/bao gia cu.txt", 5000); put("Android/data/báo giá mật.pdf", 9000); put(".an/báo giá.pdf", 9000)
        assertEquals(listOf("bao gia cu.txt", "Báo giá tủ.pdf"), Phone.search(root, "báo giá", "").map { it.name })
        assertEquals(listOf("Báo giá tủ.pdf"), Phone.search(root, "gia bao", "zalo").map { it.name })
        val d = File(root, "a.docx")
        ZipOutputStream(d.outputStream()).use { it.putNextEntry(ZipEntry("word/document.xml")); it.write("<w:p><w:t>Kính gửi</w:t></w:p><w:p><w:t>A &amp; B</w:t></w:p>".toByteArray()) }
        assertEquals("Kính gửi\nA & B", Phone.read(d)); assertNull(Phone.read(File(root, "x.pdf")))
    }

    @Test fun kiwiTvChiNghePhoneDaNoi() {
        val st = TvStore(RuntimeEnvironment.getApplication())
        val shown = ArrayList<String>()
        MiniHttp(0) { TvApi(st) { shown += it.getString("text"); true }.handle(it) }.use { h ->
            fun go(m: String, p: String, key: String, body: ByteArray? = null): Pair<Int, String> {
                val c = URL("http://127.0.0.1:${h.port}$p").openConnection() as HttpURLConnection
                c.requestMethod = m; c.setRequestProperty("X-Kiwi", key)
                if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body) } }
                return c.responseCode to ((if (c.responseCode < 400) c.inputStream else c.errorStream)?.use { String(it.readBytes()) } ?: "")
            }
            assertEquals(200, go("GET", "/hello", "").first); assertEquals("chưa nối thì không nhận lệnh", 401, go("GET", "/items", "").first)
            st.secret = "bimat"
            assertEquals(401, go("POST", "/show", "sai", "{}".toByteArray()).first); assertTrue(shown.isEmpty())
            val item = JSONObject().put("id", "x1").put("text", "Ngủ đi con").put("on", true)
            assertEquals(200, go("PUT", "/voice?id=x1", "bimat", byteArrayOf(1, 2)).first); assertEquals(400, go("PUT", "/voice?id=../../a", "bimat", byteArrayOf(1)).first)
            assertEquals(200, go("PUT", "/items", "bimat", "[$item]".toByteArray()).first); assertTrue(go("GET", "/items", "bimat").second.contains("Ngủ đi con"))
            assertEquals(200, go("POST", "/show", "bimat", item.toString().toByteArray()).first); assertEquals(listOf("Ngủ đi con"), shown)
            assertTrue(st.voice("x1").exists()); go("PUT", "/items", "bimat", "[]".toByteArray()); assertFalse("xoá lời hẹn thì xoá luôn giọng", st.voice("x1").exists())
            assertEquals(500, go("PUT", "/id", "bimat", byteArrayOf(1, 2, 3)).first); assertNull(st.id)
        }
    }

    @Test fun taiFileCai() {
        val apk = File.createTempFile("kiwi", ".apk").apply { writeBytes(ByteArray(300_000) { (it * 7).toByte() }) }
        MiniHttp(0) { Res(200, "application/vnd.android.package-archive", file = apk) }.use { h -> assertArrayEquals(apk.readBytes(), URL("http://127.0.0.1:${h.port}/kiwi.apk").openStream().use { it.readBytes() }) }
    }

    @Test fun hopKhoa() {
        val id = AtvId.create(); val plain = TvStore.idJson(id).toString().toByteArray()
        assertArrayEquals(plain, Box.open("s", Box.seal("s", plain))); assertThrows(Exception::class.java) { Box.open("t", Box.seal("s", plain)) }
        assertEquals(id.cert, TvStore.idFrom(JSONObject(String(plain))).cert); id.cert.verify(id.cert.publicKey)
    }

    /** TV giả: nói đúng giao thức thật ở cả hai cổng. */
    @Test fun ghepDoiVaRaLenh() {
        val me = AtvId.create(); val tv = AtvId.create()
        fun server() = (tv.context().serverSocketFactory.createServerSocket(0) as SSLServerSocket).apply { needClientAuth = true }
        val pair = server(); val remote = server(); val got = java.util.Collections.synchronizedList(ArrayList<String>())
        // Mã trên TV = 1 byte kiểm tra + 2 byte ngẫu nhiên.
        fun raw(k: java.math.BigInteger) = k.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").run { for (k in listOf(me, tv).map { it.cert.publicKey as RSAPublicKey }) { update(raw(k.modulus)); update(raw(k.publicExponent)) }; update(byteArrayOf(0x1B, 0x2C)); digest() }
        val code = "%02X1B2C".format(hash[0])
        fun SSLSocket.send(m: Pb) { outputStream.write(m.frame()); outputStream.flush() }
        thread(isDaemon = true) { while (true) (pair.accept() as SSLSocket).use { c -> runCatching { c.startHandshake()
            while (true) { val m = Pb.read(Pb.readFrame(c.inputStream)); val ok = Pb().int(1, 2).int(2, 200); val none = ByteArray(0)
                c.send(when { 10 in m -> ok.bytes(11, none); 20 in m -> ok.bytes(20, none); 30 in m -> ok.bytes(31, none); 40 in m -> if ((Pb.read(m[40] as ByteArray)[1] as ByteArray).contentEquals(hash)) ok.bytes(41, none) else Pb().int(1, 2).int(2, 402); else -> error("lạ") }) }
        }.onFailure { it.printStackTrace() } } }
        thread(isDaemon = true) { (remote.accept() as SSLSocket).use { c -> runCatching {
            c.send(Pb().msg(1, Pb().int(1, 639).msg(2, Pb().str(1, "TV"))))
            while (true) { val m = Pb.read(Pb.readFrame(c.inputStream)); fun sub(f: Int) = Pb.read(m[f] as ByteArray)
                when { 1 in m -> { got += "tính năng ${sub(1)[1]}"; c.send(Pb().bytes(2, ByteArray(0))) }; 2 in m -> { c.send(Pb().msg(40, Pb().int(1, 1))); c.send(Pb().msg(8, Pb().int(1, 7))) }
                    9 in m -> got += "pong ${sub(9)[1]}"; 10 in m -> got += "phím ${sub(10)[1]}/${sub(10)[2]}"; 90 in m -> got += String(sub(90)[1] as ByteArray) } }
        } } }
        AtvPairing("127.0.0.1", me, pair.localPort).use { p ->
            p.start(); val wrong = "%02X".format(hash[0].toInt().inv() and 0xFF) + "1B2C"
            assertThrows(WrongCode::class.java) { p.finish(wrong) }; assertThrows(WrongCode::class.java) { p.finish("zzz") }
            p.finish(code.lowercase())
        }
        AtvRemote("127.0.0.1", me, remote.localPort).use { r -> assertTrue(r.on); r.key(AtvRemote.POWER); r.link("kiwi://nhac"); Thread.sleep(500) }
        assertEquals(listOf("tính năng 611", "kiwi://nhac", "phím 26/3", "pong 7").sorted(), got.sorted())
    }

    /** Đối chiếu với máy chủ dùng đúng định nghĩa của androidtvremote2; chỉ chạy khi đặt ATV_CODE. */
    @Test fun doiChieu() {
        val dir = System.getenv("ATV_DIR"); assumeTrue(dir != null)
        val me = AtvId.create()
        AtvPairing("127.0.0.1", me, 16467).use { it.start(); Thread.sleep(300); it.finish(File(dir!!, "code").readText()) }
        AtvRemote("127.0.0.1", me, 16466).use { r -> assertTrue(r.on); r.key(24); r.link("https://www.youtube.com/"); Thread.sleep(500) }
    }
}
