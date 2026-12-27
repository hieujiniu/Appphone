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
            "mở Google Maps" to "map",
            "mở bản đồ" to "map",
            "mở google maps tìm 123 Lê Lợi quận 1" to "map q=123 Lê Lợi quận 1",
            "mở google map tìm địa chỉ chợ Bến Thành" to "map q=chợ Bến Thành",
            "mở google maps bệnh viện Chợ Rẫy" to "map q=bệnh viện Chợ Rẫy",
            "mở Google Maps chỉ đường cho ba tí tới chợ Bến Thành" to "map q=chợ Bến Thành go=1",
            "mở google maps đi tới sân bay Tân Sơn Nhất bằng xe máy" to "map q=sân bay Tân Sơn Nhất go=1 mode=l",
            "chỉ đường tới Vincom Thủ Đức" to "map q=Vincom Thủ Đức go=1",
            "Kiwi ơi chỉ đường về nhà" to "map q=nhà go=1",
            "dẫn đường đi bộ đến công viên Tao Đàn" to "map q=công viên Tao Đàn go=1 mode=w",
            "tìm đường đi đến bến xe miền Tây" to "map q=bến xe miền Tây go=1",
            "tìm quán phở gần đây" to "map q=quán phở gần đây",
            "tìm cây xăng trên google maps" to "map q=cây xăng",
            "tìm địa chỉ 45 Nguyễn Trãi" to "map q=45 Nguyễn Trãi",
            "mo google maps tim duong toi cho ben thanh" to "map q=cho ben thanh go=1",
            "gọi cho Dương" to "call name=Dương",
            "gọi zalo cho Lan" to "zalo_call name=Lan",
            "gọi điện cho chú Bảy qua Zalo" to "zalo_call name=chú Bảy",
            "gọi Lan bằng zalo đi" to "zalo_call name=Lan",
            "gọi điện zalo Lan" to "zalo_call name=Lan",
            "tìm video gần đây" to null,
            "đường về quê xa không" to null,
            "có gì mới gần đây" to null,
            "vẽ cho con cái bản đồ" to null,
            "mở bản đồ đường tới chợ Bến Thành" to "map q=chợ Bến Thành go=1",
            "tìm chợ Bến Thành google maps" to "map q=chợ Bến Thành",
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

    @Test fun dongGoiZalo() {
        assertTrue(Phone.voiceRow("vnd.android.cursor.item/vnd.com.zing.zalo.call", null, "Zalo")); assertTrue(Phone.voiceRow("vnd.android.cursor.item/x", null, "Gọi điện Zalo"))
        assertFalse(Phone.voiceRow("vnd.android.cursor.item/vnd.com.zing.zalo.videocall", null, "Gọi video Zalo")); assertFalse(Phone.voiceRow("vnd.android.cursor.item/vnd.com.zing.zalo.chat", null, "Nhắn tin Zalo"))
    }

    /** Google giả: gửi tin bị cắt khúc, ping xen giữa, tin dài; máy đọc phải ghép đúng và trả đúng khung. */
    @Test fun giongTrucTuyen() {
        val srv = java.net.ServerSocket(0); val got = java.util.Collections.synchronizedList(ArrayList<String>()); val pcm = ByteArray(70_000) { (it * 3).toByte() }
        thread(isDaemon = true) { while (true) srv.accept().use { c -> runCatching {
            val i = java.io.DataInputStream(c.inputStream); val o = java.io.DataOutputStream(c.outputStream); val h = StringBuilder(); while (!h.endsWith("\r\n\r\n")) h.append(i.read().toChar())
            got += h.lineSequence().first()
            fun recv(): Pair<Int, String> { val op = i.readUnsignedByte(); val b = i.readUnsignedByte(); assertTrue("khung của máy khách phải che", b >= 128); val n = when (b - 128) { 126 -> i.readUnsignedShort(); 127 -> i.readLong().toInt(); else -> b - 128 }
                val m = ByteArray(4).also { i.readFully(it) }; val d = ByteArray(n).also { i.readFully(it) }; return (op and 15) to String(ByteArray(n) { (d[it].toInt() xor m[it % 4].toInt()).toByte() }) }
            fun send(op: Int, d: ByteArray) { o.write(op); if (d.size < 126) o.write(d.size) else if (d.size < 65536) { o.write(126); o.writeShort(d.size) } else { o.write(127); o.writeLong(d.size.toLong()) }; o.write(d); o.flush() }
            o.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n\r\n".toByteArray())
            val set = JSONObject(recv().second).getJSONObject("setup"); got += set.getString("model") + " " + set.getJSONObject("generationConfig").getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName")
            if ("sai" in h) { send(0x88, byteArrayOf(3, 0xEF.toByte()) + "API key not valid".toByteArray()); return@runCatching }
            send(0x82, "{\"setupComplete\":{}}".toByteArray())
            while (true) { val t = JSONObject(recv().second).getJSONObject("realtimeInput").getString("text"); got += t
                send(0x89, "p".toByteArray()); got += "pong ${recv()}"
                val a = "{\"serverContent\":{\"modelTurn\":{\"parts\":[{\"inlineData\":{\"data\":\"${java.util.Base64.getEncoder().encodeToString(pcm)}\"}}]},\"outputTranscription\":{\"text\":\"Dạ con nghe.\"}}}".toByteArray()
                send(0x02, a.copyOfRange(0, 1000)); send(0x80, a.copyOfRange(1000, a.size)); send(0x81, "{\"serverContent\":{\"generationComplete\":true}}".toByteArray()); send(0x81, "{\"serverContent\":{\"turnComplete\":true}}".toByteArray()) }
        } } }
        val cfg = VoiceCfg("khoa+1", "gemini-4-live", "Leda", "ngọt"); val url = "ws://127.0.0.1:${srv.localPort}/ws"
        LiveVoice(cfg, url).use { v ->
            repeat(2) { val all = java.io.ByteArrayOutputStream(); assertTrue(sameWords(v.read("Dạ con nghe") { b -> all.write(b) }, "Dạ con nghe")); assertArrayEquals(pcm, all.toByteArray()) }
            assertTrue(v.fresh); v.close(); assertFalse(v.fresh)
        }
        assertEquals(listOf("GET /ws?key=khoa%2B1 HTTP/1.1", "models/gemini-4-live Leda", "«Dạ con nghe»", "pong (10, p)", "«Dạ con nghe»", "pong (10, p)"), got.toList())
        val e = assertThrows(Brain.Http::class.java) { LiveVoice(cfg.copy(key = "sai"), url) }; assertEquals(1007, e.code); assertEquals("API key not valid", e.message)
        assertFalse(sameWords("Dạ, con chào ba tí, hôm nay ba tí khoẻ không ạ", "Dạ con nghe")); assertFalse(sameWords("", "Dạ con nghe"))
        val w = Mouth.wav(byteArrayOf(1, 2, 3, 4)); assertEquals(48, w.size); assertEquals(40, w[4].toInt()); assertEquals(4, w[40].toInt())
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

    /** Mạng đứng: nối được nhưng Google im. Mic chỉ mở sau câu chào, nên câu chào không được bắt người ta đợi mạng. */
    @Test fun mangChamMicVanMo() {
        val dead = java.net.ServerSocket(0); thread(isDaemon = true) { while (true) dead.accept() }
        val prefs = Prefs(RuntimeEnvironment.getApplication()); prefs.set("gemini", "khoa")
        val m = Mouth(RuntimeEnvironment.getApplication(), prefs, "ws://127.0.0.1:${dead.localPort}/ws"); val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS); main.idle()
        fun wait(f: (() -> Unit) -> Unit): Long { var end = 0L; val t = System.currentTimeMillis(); f { end = System.currentTimeMillis() }; while (end == 0L && System.currentTimeMillis() - t < 30_000) { Thread.sleep(50); main.idleFor(java.time.Duration.ofMillis(50)) }; return end - t }
        m.warm(); val greet = wait { m.say("Dạ con nghe", quick = true, then = it) }; assertTrue("$greet", greet in 0..3000)
        val reply = wait { m.say("Con tăng tiếng rồi ạ", then = it) }; assertTrue("$reply", reply in 0..6000)
        var old = false; m.say("Dạ con nghe", quick = true) { old = true }; m.hush(); Thread.sleep(300); main.idleFor(java.time.Duration.ofSeconds(9)); assertFalse("đã bảo im thì không được mở mic", old); m.close()
    }

    /** Máy nghe thứ nhất bận, thứ hai đứng im, quay lại cái đầu thì nghe được; tin báo muộn không mở lại mic. */
    @Test fun taiThuLai() {
        val app = RuntimeEnvironment.getApplication(); val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        fun later(ms: Long) = main.idleFor(java.time.Duration.ofMillis(ms))
        fun mic() = org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer().let { it to (org.robolectric.shadow.api.Shadow.extract(it) as org.robolectric.shadows.ShadowSpeechRecognizer) }
        for (n in listOf("com.google.android.tts", "com.google.android.googlequicksearchbox")) android.content.ComponentName(n, "$n.Nghe").let { pm.addServiceIfNotPresent(it); pm.addIntentFilterForService(it, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE)) }
        assertEquals(listOf("com.google.android.googlequicksearchbox", "com.google.android.tts"), recognizersOf(app).map { it.packageName })
        val got = ArrayList<String>(); val ear = Ear(app, {}, {})
        fun listen() = ear.listen({ got += "nghe $it" }, { got += "lỗi ${(it as Ear.Bad).code}" })
        listen(); later(1); val a = mic(); a.second.triggerOnError(android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY); later(400); val b = mic(); assertNotSame(a.first, b.first)
        later(5400); val c = mic(); assertNotSame(b.first, c.first); c.second.triggerOnReadyForSpeech(android.os.Bundle()); later(15_000)
        c.second.triggerOnResults(android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("mở zalo")) }); later(30_000); assertEquals(listOf("nghe mở zalo"), got)
        got.clear(); listen(); repeat(3) { later(1); mic().second.triggerOnError(android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY); later(400) }; assertEquals(listOf("lỗi 8"), got)
        got.clear(); listen(); later(1); val d = mic(); d.second.triggerOnError(android.speech.SpeechRecognizer.ERROR_NO_MATCH); later(1); assertEquals(listOf("nghe null"), got)
        got.clear(); listen(); later(1); mic().second.let { m -> m.triggerOnPartialResults(android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("mở zalo")) }); m.triggerOnResults(android.os.Bundle()) }; later(1); assertEquals("kết quả cuối rỗng thì lấy chữ đã nghe ra lúc đang nói", listOf("nghe mở zalo"), got)
        got.clear(); listen(); later(1); val e = mic(); ear.stop(); runCatching { e.second.triggerOnError(android.speech.SpeechRecognizer.ERROR_CLIENT) }; later(30_000); assertSame(e.first, mic().first); assertTrue(got.isEmpty())
    }

    /** TV Samsung giả ở 127.0.0.77, đúng ba cổng thật: tìm ra, xin phép, nhớ mã, bấm phím, mở YouTube, tắt một lần chứ không bật ngược. */
    /** Độ to từng khung 30 ms: nói bình thường cách máy vài gang tay chỉ chừng 80 tới 450. */
    @Test fun bietLucNoiXong() {
        fun ends(vararg parts: Pair<Int, (Int) -> Double>): Pair<Double, Boolean> { val e = Endpoint(); var n = 0; for ((len, f) in parts) for (i in 0 until len) { n++; if (e.add(f(i))) return n * 0.03 to e.spoke }; return 99.0 to e.spoke }
        val calm = { i: Int -> 4.0 + i % 3 }; val talk = { i: Int -> if (i % 9 < 6) 90.0 + i % 5 * 60 else 12.0 }; val tv = { i: Int -> if (i % 7 < 5) 15.0 + i % 4 * 6 else 6.0 }
        val (a, ok) = ends(40 to calm, 60 to talk, 400 to calm); assertTrue("$a", ok && a in 3.7..4.0) // nói 1,8 giây rồi im
        val (b, ok2) = ends(20 to talk, 400 to calm); assertTrue("$b", ok2 && b < 2.2) // nói ngay lúc mic vừa mở
        val (c, ok3) = ends(40 to calm, 40 to talk, 25 to calm, 40 to talk, 400 to calm); assertTrue("$c", ok3 && c > 5.0) // ngừng lấy hơi 0,75 giây thì chưa xong
        val (d, ok4) = ends(900 to calm); assertTrue("$d", !ok4 && d in 7.9..8.3) // không ai nói
        val (e, ok5) = ends(40 to tv, 50 to { i: Int -> talk(i) * 2 }, 900 to tv); assertTrue("$e", ok5 && e < 5.0) // TV đang mở phía xa
        val (f, ok6) = ends(900 to { i: Int -> 300.0 + i % 9 * 10 }); assertTrue("$f", !ok6 && f < 8.3) // quạt ù đều
    }

    /** Kiwi tự thu rồi nhờ AI: nghe ra câu, micro bị chặn, AI lỗi thì lần sau nhờ máy nghe của Google. */
    @Test fun taiTuNghe() {
        val app = RuntimeEnvironment.getApplication(); val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); val keys = Keys("a", "", "", "", listOf("gemini"))
        var sound = { n: Long -> 0 }; var n = 0L
        org.robolectric.shadows.ShadowAudioRecord.setSourceProvider { object : org.robolectric.shadows.ShadowAudioRecord.AudioRecordSource { override fun readInShortArray(d: ShortArray, o: Int, s: Int, block: Boolean): Int { for (i in 0 until s) d[o + i] = sound(n++).toShort(); return s } } }
        var sent: ByteArray? = null; var fail = false; val got = ArrayList<String>()
        val dead = java.net.ServerSocket(0).use { it.localPort }
        val ear = Ear(app, {}, {}, { keys }, { got += "đang chép" }, "ws://127.0.0.1:$dead/ws") { w, _ -> sent = w; if (fail) throw Brain.Http(429, "") else "mở Zalo" }
        fun hear(): String { got.clear(); n = 0; ear.listen({ got += "$it" }, { got += if (it is Ear.Bad) "lỗi ${it.code}" else it.javaClass.simpleName }); val t = System.currentTimeMillis(); while (got.none { it != "đang chép" } && System.currentTimeMillis() - t < 9000) { Thread.sleep(5); main.idle() }; return got.joinToString() }
        val talk = { i: Long -> val s = i / 16000.0; if (s in 0.6..2.0 && i / 480 % 9 < 6) (400 * Math.sin(i * 0.2)).toInt() else (i % 7 - 3).toInt() }
        sound = talk; assertEquals("đang chép, mở Zalo", hear())
        val w = java.nio.ByteBuffer.wrap(sent!!).order(java.nio.ByteOrder.LITTLE_ENDIAN); assertEquals(16_000, w.getInt(24)); assertEquals(sent!!.size - 44, w.getInt(40)); assertTrue("${sent!!.size}", sent!!.size in 90_000..115_000)
        assertTrue("nói nhỏ phải được khuếch lên", (22 until sent!!.size / 2).maxOf { w.getShort(it * 2).toInt() } in 10_000..20_000)
        sound = { 0 }; assertEquals("lỗi 3", hear()); sound = { (it % 7 - 3).toInt() }; assertEquals("null", hear())
        sound = { (200 * Math.sin(it * 0.2)).toInt() }; assertEquals("ồn đều không tách được tiếng nói thì vẫn để AI nghe thử", "đang chép, mở Zalo", hear())
        sound = talk; fail = true; assertEquals("đang chép, Http", hear()); assertEquals("không có máy nghe Google thì vẫn tự nghe", "đang chép, Http", hear())
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager); android.content.ComponentName("com.google.android.googlequicksearchbox", "g.Nghe").let { pm.addServiceIfNotPresent(it); pm.addIntentFilterForService(it, android.content.IntentFilter(android.speech.RecognitionService.SERVICE_INTERFACE)) }
        fun google(f: (org.robolectric.shadows.ShadowSpeechRecognizer) -> Unit): String { got.clear(); ear.listen({ got += "$it" }, {}); main.idleFor(java.time.Duration.ofMillis(1)); f(org.robolectric.shadow.api.Shadow.extract(org.robolectric.shadows.ShadowSpeechRecognizer.getLatestSpeechRecognizer())); main.idleFor(java.time.Duration.ofMillis(1)); return got.joinToString() }
        assertEquals("AI vừa lỗi thì nhờ Google", "gọi Lan", google { it.triggerOnResults(android.os.Bundle().apply { putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf("gọi Lan")) }) })
        assertEquals("null", google { it.triggerOnError(android.speech.SpeechRecognizer.ERROR_NO_MATCH) }); fail = false; assertEquals("Google cũng không nghe ra thì tự nghe lại", "đang chép, mở Zalo", hear())
        sound = { (it % 7 - 3).toInt() }; got.clear(); ear.listen({ got += "$it" }, {}); ear.stop(); Thread.sleep(200); main.idle(); assertEquals("đã bấm Thôi", "", got.joinToString())
    }

    /** Google giả chép ngay lúc đang nói: chữ tạm, chữ chốt từng đoạn, chốt sớm, đứt giữa chừng, im luôn. */
    @Test fun chepNgayLucNoi() {
        val srv = java.net.ServerSocket(0); var plan = ""; val got = java.util.Collections.synchronizedList(ArrayList<String>()); val pcm = java.io.ByteArrayOutputStream()
        thread(isDaemon = true) { while (true) srv.accept().let { c -> thread(isDaemon = true) { c.use { runCatching {
            val i = java.io.DataInputStream(c.inputStream); val o = java.io.DataOutputStream(c.outputStream); val h = StringBuilder(); while (!h.endsWith("\r\n\r\n")) h.append(i.read().toChar())
            fun recv(): JSONObject { i.readUnsignedByte(); val n = when (val b = i.readUnsignedByte() - 128) { 126 -> i.readUnsignedShort(); 127 -> i.readLong().toInt(); else -> b }; val m = ByteArray(4).also { i.readFully(it) }; val d = ByteArray(n).also { i.readFully(it) }; return JSONObject(String(ByteArray(n) { (d[it].toInt() xor m[it % 4].toInt()).toByte() })) }
            fun send(t: String) { val d = t.toByteArray(); o.write(0x81); if (d.size < 126) o.write(d.size) else { o.write(126); o.writeShort(d.size) }; o.write(d); o.flush() }
            fun say(k: String, t: String) = send("""{"serverContent":{"$k":{"text":"$t"}}}""")
            o.write("HTTP/1.1 101 x\r\n\r\n".toByteArray()); val s = recv().getJSONObject("setup"); got += s.getString("model") + s.getJSONObject("inputAudioTranscription").getJSONArray("languageCodes") + s.getJSONObject("generationConfig")
            Thread.sleep(150); send("""{"setupComplete":{}}""") // nối chậm: tiếng nói lúc chờ không được mất
            var n = 0
            while (true) { val r = recv().getJSONObject("realtimeInput"); if (r.optBoolean("audioStreamEnd")) break
                val a = r.getJSONObject("audio"); got += a.getString("mimeType"); pcm.write(java.util.Base64.getDecoder().decode(a.getString("data"))); n++
                if (n == 1 && plan != "im") say("interimInputTranscription", "Mở"); if (n == 2 && plan != "im") say("inputTranscription", "Mở Zalo"); if (n == 2 && plan == "đứt") return@runCatching
                if (n == 3 && plan == "hai đoạn") say("interimInputTranscription", "cho") }
            if (plan == "hai đoạn") { Thread.sleep(200); say("inputTranscription", "cho Lan.") }
            Thread.sleep(5000)
        } } } } }
        val url = "ws://127.0.0.1:${srv.localPort}/ws"
        fun hear(p: String): Triple<String?, List<String>, Long> { plan = p; got.clear(); pcm.reset(); val parts = java.util.Collections.synchronizedList(ArrayList<String>()); val e = LiveEar("k", url) { parts += it }; for (b in 1..4) e.add(ByteArray(960) { b.toByte() }); Thread.sleep(400); val t = System.currentTimeMillis(); val r = e.end(); return Triple(r, parts.toList(), System.currentTimeMillis() - t) }
        val (a, parts, ms) = hear("hai đoạn"); assertEquals("Mở Zalo cho Lan.", a); assertEquals(listOf("Mở", "Mở Zalo", "Mở Zalo cho", "Mở Zalo cho Lan."), parts); assertTrue("$ms", ms in 150..700)
        assertEquals("""models/gemini-transcribe-live-1["vi-VN"]{"responseModalities":["TEXT"]}""", got[0]); assertEquals(List(4) { "audio/pcm;rate=16000" }, got.drop(1)); assertArrayEquals(ByteArray(3840) { (it / 960 + 1).toByte() }, pcm.toByteArray())
        hear("chốt sớm").let { assertEquals("Mở Zalo", it.first); assertTrue("${it.third}", it.third < 800) } // Google chốt trước lúc mình báo xong thì không gửi gì thêm
        hear("đứt").let { assertNull("mới nghe nửa câu thì không được làm theo", it.first); assertTrue("${it.third}", it.third < 300) }
        hear("im").let { assertNull(it.first); assertTrue("${it.third}", it.third in 1400..2000) }
        val dead = java.net.ServerSocket(0).use { it.localPort }; val e = LiveEar("k", "ws://127.0.0.1:$dead/ws") {}; Thread.sleep(200); val t = System.currentTimeMillis(); assertNull(e.end()); assertTrue(System.currentTimeMillis() - t < 300)
    }

    @Test fun chepLoiNoi() {
        val got = java.util.Collections.synchronizedList(ArrayList<String>()); var reply = ""
        val srv = MiniHttp(0) { r -> got += r.path + " " + String(r.body, Charsets.ISO_8859_1); if (reply.isEmpty()) Res(429) else Res(200, body = reply.toByteArray()) }
        srv.use { val base = "http://127.0.0.1:${srv.port}"; val wav = Mouth.wav(byteArrayOf(1, 2), 16_000); val both = Keys("g", "q", "gemini-thu", "", listOf("gemini", "groq"))
            fun ask(r: String, k: Keys = both): String? { got.clear(); reply = r; return Brain.hear(wav, k, base, base) }
            fun gemini(t: String) = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"$t\"}]}}]}"
            assertEquals("Mở Zalo.", ask(gemini("Mở Zalo.\\n"))); assertTrue(got.single().startsWith("/v1beta/models/gemini-thu:generateContent"))
            assertEquals(java.util.Base64.getEncoder().encodeToString(wav), JSONObject(got.single().substringAfter(" ")).getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(1).getJSONObject("inlineData").getString("data"))
            assertNull(ask(gemini("-"))); assertNull(ask("{\"candidates\":[{\"finishReason\":\"STOP\"}]}"))
            // Gemini trả lời kiểu lạ thì sang Groq
            assertEquals("Gọi cho Lan", ask("{\"segments\":[{\"text\":\" Gọi cho Lan\",\"no_speech_prob\":0.01},{\"text\":\" Hãy đăng ký kênh\",\"no_speech_prob\":0.9}]}")); assertEquals(2, got.size)
            assertTrue(got[1].startsWith("/openai/v1/audio/transcriptions --kiwi") && "whisper-large-v3-turbo" in got[1] && String(wav, Charsets.ISO_8859_1) in got[1])
            assertEquals(429, assertThrows(Brain.Http::class.java) { ask("") }.code); assertThrows(Brain.NoKey::class.java) { ask("{}", Keys("", "", "", "", listOf("gemini"))) } }
    }

    @Test fun tvSamsung() {
        val at = java.net.InetAddress.getByName("127.0.0.77"); val got = java.util.Collections.synchronizedList(ArrayList<String>()); var power = "on"; var answer = "ms.channel.connect"; var frame = false; var yt = false
        fun http(port: Int, reply: (String, String) -> Pair<Int, String>) { val s = java.net.ServerSocket(port, 50, at); thread(isDaemon = true) { while (true) s.accept().use { c -> runCatching {
            val i = c.inputStream.bufferedReader(); val first = i.readLine(); var n = 0; while (true) { val l = i.readLine(); if (l.isEmpty()) break; if (l.startsWith("Content-Length", true)) n = l.substringAfter(':').trim().toInt() }
            val (code, body) = reply(first, String(CharArray(n) { i.read().toChar() })); c.outputStream.write("HTTP/1.1 $code x\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray()) } } } }
        http(8001) { l, _ -> when { "/applications/" !in l -> 200 to """{"device":{"id":"uuid:7","name":"[TV] Phong khach","modelName":"UA55","wifiMac":"a0:b1:c2:d3:e4:f5","TokenAuthSupport":"true","FrameTVSupport":"$frame","PowerState":"$power"},"type":"Samsung SmartTV"}"""
            l.startsWith("GET") -> 200 to """{"id":"111299001912","name":"YouTube","running":$yt,"visible":$yt}"""; else -> { got += l.substringBefore(" HTTP"); yt = l.startsWith("POST"); 200 to "true" } } }
        http(8080) { l, b -> got += "$l $b"; 201 to "" }
        val tls = (AtvId.create().context().serverSocketFactory.createServerSocket(8002, 50, at) as SSLServerSocket)
        thread(isDaemon = true) { while (true) { val c = tls.accept(); thread(isDaemon = true) { c.use { runCatching {
            val i = java.io.DataInputStream(c.inputStream); val h = StringBuilder(); while (!h.endsWith("\r\n\r\n")) h.append(i.read().toChar()); got += h.lineSequence().first().substringAfter("control")
            fun send(t: String) { c.outputStream.write(byteArrayOf(0x81.toByte(), t.length.toByte()) + t.toByteArray()); c.outputStream.flush() }
            c.outputStream.write("HTTP/1.1 101 x\r\n\r\n".toByteArray()); send("""{"event":"ed.edenTV.update"}"""); send("""{"event":"ms.remote.touchDisable"}"""); send("""{"event":"$answer","data":{"token":"123"}}""")
            while (true) { i.readUnsignedByte(); val n = (i.readUnsignedByte() and 127).let { if (it == 126) i.readUnsignedShort() else it }; val m = ByteArray(4).also { i.readFully(it) }; val d = ByteArray(n).also { i.readFully(it) }
                val p = JSONObject(String(ByteArray(n) { (d[it].toInt() xor m[it % 4].toInt()).toByte() })).getJSONObject("params"); val cmd = p.getString("Cmd"); val k = p.optString("DataOfCmd")
                got += when { p.getString("TypeOfRemote") == "ProcessMouseDevice" -> cmd + (p.optJSONObject("Position")?.let { " ${it["x"]},${it["y"]}" } ?: ""); cmd == "Click" -> k; else -> "$cmd $k" }
                if (k == "KEY_POWER" && cmd == (if (frame) "Release" else "Click")) power = "standby" }
        } } } } }
        val f = Samsung.find("127.0.0.5").single { it.host == "127.0.0.77" }; assertEquals(listOf("127.0.0.77", "[TV] Phong khach", "UA55", true), listOf(f.host, f.name, f.model, f.on)); assertNull(Samsung.info("127.0.0.78"))
        val prefs = Prefs(RuntimeEnvironment.getApplication()); val tv = Tv(RuntimeEnvironment.getApplication(), prefs)
        answer = "ms.channel.unauthorized"; assertTrue(assertThrows(Tv.Off::class.java) { tv.pairSamsung(f.host) }.message!!.contains("không cho Kiwi")); assertFalse(tv.paired)
        answer = "ms.channel.connect"; tv.pairSamsung(f.host); assertTrue(tv.paired && tv.samsung && !tv.linked); assertEquals("[TV] Phong khach", prefs.tvName)
        tv.key(24, 2); Tv(RuntimeEnvironment.getApplication(), prefs).key(164); tv.video("abc12345678"); tv.search("Lạc trôi & mưa"); tv.move(-5, 7); tv.click()
        assertTrue(tv.off()); assertFalse(tv.off()); Thread.sleep(200)
        assertEquals(listOf("?name=S2l3aQ%3D%3D HTTP/1.1", "?name=S2l3aQ%3D%3D HTTP/1.1", "KEY_VOLUP", "KEY_VOLUP", "?name=S2l3aQ%3D%3D&token=123 HTTP/1.1", "KEY_MUTE", "POST /api/v2/applications/111299001912", "POST /ws/apps/YouTube HTTP/1.1 v=abc12345678",
            "POST /api/v2/applications/111299001912", "POST /ws/apps/YouTube HTTP/1.1 inApp=true&vs=9&va=search&launch=voice&launch=search&vq=L%E1%BA%A1c+tr%C3%B4i+%26+m%C6%B0a", "Move -5,7", "LeftClick", "KEY_POWER"), got.toList())
        // TV khung tranh: bấm một cái chỉ ra màn hình tranh, nên giữ nút rồi mới nhả, và không bấm thêm lần nào.
        power = "on"; frame = true; got.clear(); assertTrue(tv.off()); assertEquals(List(40) { "Press KEY_POWER" } + "Release KEY_POWER", got.toList())
        // Gõ hộ: đóng mở lại YouTube, vào ô tìm rồi gõ.
        power = "on"; got.clear(); prefs.set("ytType", "1"); tv.search("ba"); assertEquals(listOf("DELETE /api/v2/applications/111299001912", "POST /api/v2/applications/111299001912", "KEY_LEFT", "KEY_UP", "KEY_ENTER"), got.take(5)); assertEquals(3 + Samsung.typing("ba").size, got.count { it.startsWith("KEY_") })
        prefs.tvHost = "127.0.0.78"; assertThrows(Tv.Off::class.java) { tv.off() } // địa chỉ đổi mà không tìm ra thì báo, không đứng máy
        tv.forget(); assertFalse(tv.paired || tv.samsung); assertThrows(Tv.Off::class.java) { tv.key(24) }
    }

    /** Bàn phím YouTube giả, chạy đúng luật đã đo trên TV thật; con trỏ đang ở đâu cũng phải gõ ra đúng chữ. */
    @Test fun goHoYoutube() {
        fun run(q: String, r0: Int, c0: Int): String {
            var row = r0; var col = c0; val box = StringBuilder("bài cũ"); val rows = listOf("abcdefg", "hijklmn", "opqrstu", "vwxyz-'")
            for (k in Samsung.typing(q)) when (k) {
                19 -> { row = maxOf(row - 1, -1); if (row < 0) col = 0 }
                20 -> { row = minOf(row + 1, 4); if (row == 4) col = 0 }
                21 -> { assertTrue("sang trái ở cột đầu là văng khỏi bàn phím", col > 0); col-- }
                22 -> col++
                23 -> if (row in 0..3) box.append(rows[row][col]) else when (col) { 0 -> box.append(' '); 1 -> box.clear(); 2 -> return "$box" }
                else -> box.append(k - 7)
            }
            return "chưa bấm Tìm"
        }
        for (q in listOf("Lạc Trôi" to "lac troi", "Đi để trở về 2" to "di de tro ve 2", "  Ngày 24/7 (live)!" to "ngay 24 7 live", "zagU" to "zagu")) for ((r, c) in listOf(-1 to 0, 0 to 0, 2 to 5, 4 to 2)) assertEquals(q.second, run(q.first, r, c))
    }

    /** Phần chiếu hình của TV Samsung giả ở 127.0.0.78: hỏi đường, gửi đúng khuôn, đợi tới lúc chiếu thật. */
    @Test fun chieuLenSamsung() {
        val got = java.util.Collections.synchronizedList(ArrayList<String>()); var refuse = false; var plays = 0
        val s = java.net.ServerSocket(9197, 50, java.net.InetAddress.getByName("127.0.0.78")); thread(isDaemon = true) { while (true) s.accept().use { c -> runCatching {
            val i = c.inputStream.bufferedReader(); val first = i.readLine(); var n = 0; var act = ""
            while (true) { val l = i.readLine(); if (l.isEmpty()) break; if (l.startsWith("Content-Length", true)) n = l.substringAfter(':').trim().toInt(); if (l.startsWith("SOAPACTION", true)) act = l.substringAfter(':').trim() }
            val body = String(CharArray(n) { i.read().toChar() }); got += "$first $act"
            val (code, out) = when {
                first.startsWith("GET /dmr") -> 200 to "<service><serviceType>urn:schemas-upnp-org:service:RenderingControl:1</serviceType><controlURL>/khac</controlURL></service><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1</serviceType><controlURL>/smp_1</controlURL></service>"
                act.contains("#Stop") -> 500 to "<errorCode>701</errorCode>"
                act.contains("#SetAV") -> { got += body; if (refuse) 500 to "<errorCode>716</errorCode>" else 200 to "" }
                act.contains("#Play") -> { plays++; 200 to "" }
                else -> 200 to "<CurrentTransportState>${if (plays < 2) "STOPPED" else "PLAYING"}</CurrentTransportState>"
            }
            c.outputStream.write("HTTP/1.1 $code x\r\nContent-Length: ${out.length}\r\nConnection: close\r\n\r\n$out".toByteArray()) } } }
        Samsung.play("127.0.0.78", "http://1.2.3.4:5/a.mp4?x=1&y=2"); assertEquals("TV chưa chiếu thì bấm lại", 2, plays)
        assertEquals(listOf("GET /dmr HTTP/1.1 ", "POST /smp_1 HTTP/1.1 \"urn:schemas-upnp-org:service:AVTransport:1#Stop\"", "POST /smp_1 HTTP/1.1 \"urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI\""), got.take(3))
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder(); val set = doc.parse(got[3].byteInputStream()).getElementsByTagName("u:SetAVTransportURI").item(0).childNodes
        assertEquals(listOf("InstanceID", "CurrentURI", "CurrentURIMetaData"), (0 until set.length).map { set.item(it).nodeName }); assertEquals("http://1.2.3.4:5/a.mp4?x=1&y=2", set.item(1).textContent)
        assertEquals("http://1.2.3.4:5/a.mp4?x=1&y=2", doc.parse(set.item(2).textContent.byteInputStream()).getElementsByTagName("res").item(0).textContent)
        refuse = true; assertTrue(assertThrows(Tv.Off::class.java) { Samsung.play("127.0.0.78", "http://1.2.3.4:5/a.mp4") }.message!!.contains("mã 716")); s.close()
        assertTrue(assertThrows(Tv.Off::class.java) { Samsung.play("127.0.0.78", "http://1.2.3.4:5/a.mp4") }.message!!.contains("Không gọi được"))
    }

    /** TV đọc video từng khúc, hỏi trước bằng HEAD. */
    @Test fun phucVuTungKhuc() {
        val f = File.createTempFile("phim", ".mp4").apply { writeBytes(ByteArray(200_000) { it.toByte() }) }
        MiniHttp(0) { if (it.path == "/a") Res(200, "video/mp4", file = f, more = Samsung.DLNA) else Res(404) }.use { s ->
            fun get(range: String?, method: String = "GET", path: String = "/a") = (URL("http://127.0.0.1:${s.port}$path").openConnection() as HttpURLConnection).apply { requestMethod = method; range?.let { setRequestProperty("Range", it) } }
            get(null).let { assertEquals(200, it.responseCode); assertArrayEquals(f.readBytes(), it.inputStream.readBytes()); assertEquals("Streaming", it.getHeaderField("transferMode.dlna.org")); assertEquals("bytes", it.getHeaderField("Accept-Ranges")) }
            get("bytes=199990-").let { assertEquals(206, it.responseCode); assertEquals("bytes 199990-199999/200000", it.getHeaderField("Content-Range")); assertArrayEquals(f.readBytes().copyOfRange(199_990, 200_000), it.inputStream.readBytes()) }
            get("bytes=100-70000").let { assertArrayEquals(f.readBytes().copyOfRange(100, 70_001), it.inputStream.readBytes()) }
            get("bytes=0-999999").let { assertEquals("bytes 0-199999/200000", it.getHeaderField("Content-Range")) }
            get("bytes=200000-").let { assertEquals(416, it.responseCode); assertEquals("bytes */200000", it.getHeaderField("Content-Range")) }
            get(null, "HEAD").let { assertEquals("200000", it.getHeaderField("Content-Length")); assertTrue(it.getHeaderField("contentFeatures.dlna.org").startsWith("DLNA.ORG_OP=01")) }
            assertEquals(404, get(null, path = "/b").responseCode)
        }
    }

    /** Với TV Samsung thì điện thoại giữ lời hẹn và tự đặt chuông. */
    @Test fun dienThoaiGiuGio() {
        val app = RuntimeEnvironment.getApplication(); val p = Prefs(app); val tv = Tv(app, p); val am = org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.AlarmManager::class.java)); val now = System.currentTimeMillis()
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        fun item(id: String, at: Long, daily: Boolean = false) = JSONObject().put("id", id).put("text", "Ngủ").put("on", true).put("secs", 10).put("daily", daily).put("at", at).put("time", Remind.clock(at))
        fun ring() = am.scheduledAlarms.map { it.triggerAtMs }
        p.items = JSONArray().put(item("cu", now + 5000)); Clock.tick(app); assertTrue("chưa nối TV Samsung thì không đặt chuông", ring().isEmpty())
        p.set("samsung", "{}"); val soon = now + 3_600_000; val daily = Schedule.next(Remind.clock(now + 7_200_000), now)!!
        tv.putVoice("a", byteArrayOf(1)); tv.putVoice("b", byteArrayOf(2)); tv.putItems(JSONArray().put(item("a", soon)).put(item("b", now + 7_200_000, true))); assertEquals(listOf(soon), ring())
        tv.putItems(JSONArray().put(item("b", now + 7_200_000, true))); assertEquals(listOf(daily), ring()); assertFalse(tv.voice("a").exists()); assertTrue(tv.voice("b").exists())
        // Tới giờ: lời một lần tự tắt, lời hằng ngày hẹn tiếp hôm sau, và chỉ chiếu đúng một lần.
        p.items = JSONArray().put(item("c", now - 1000)).put(item("d", now - 7_200_000, true)); p.set("alarm", "${now - 1000}")
        BootReceiver().onReceive(app, android.content.Intent()); Clock.tick(app)
        assertEquals(ShowService::class.java.name, org.robolectric.Shadows.shadowOf(app).nextStartedService?.component?.className); assertNull(org.robolectric.Shadows.shadowOf(app).nextStartedService)
        assertEquals(listOf(false, true), Schedule.list(tv.items()).map { it.getBoolean("on") }); assertEquals(listOf(Schedule.next(Remind.clock(now - 7_200_000), now)), ring())
        assertTrue(assertThrows(Tv.Off::class.java) { ShowService.start(app, item("x", 0), true) }.message!!.contains("đang chiếu"))
        // Máy tắt nguồn qua giờ hẹn lâu quá thì không chiếu bù.
        p.items = JSONArray().put(item("e", now - 3_600_000)); p.set("alarm", "${now - 3_600_000}"); Clock.tick(app); assertNull(org.robolectric.Shadows.shadowOf(app).nextStartedService); assertTrue(ring().isEmpty())
        Clock.note(app, item("e", 0), "TV đang tắt"); assertTrue(p.items.getJSONObject(0).getString("last").endsWith(" TV đang tắt"))
    }

    @Test fun phimLoiNhac() {
        fun fix(h: String) = Film.bt709(h.chunked(2).map { it.toInt(16).toByte() }.toByteArray()).joinToString("") { "%02x".format(it) }
        val right = "000000016742c0298d680780227e59080808083c2211a8"
        assertEquals(listOf(right, right), listOf(fix("000000016742c0298d680780227e5908000003003c2211a8"), fix(right)))
        val yuv = arrayOf(ByteArray(4), ByteArray(1), ByteArray(1)); fun of(c: Int) = Film.toYuv(IntArray(4) { c }, yuv, 2, 2).let { yuv.map { it[0].toInt() and 255 } }
        assertEquals(listOf(listOf(16, 128, 128), listOf(235, 128, 128), listOf(63, 102, 240)), listOf(of(0xFF000000.toInt()), of(-1), of(0xFFFF0000.toInt())))
        assertEquals(listOf(0, 50, 100, 150, 200, 200), Film.resample(shortArrayOf(0, 100, 200), 1, 24_000).map { it.toInt() }); assertEquals(listOf(5, 7), Film.resample(shortArrayOf(0, 10, 4, 10), 2, 48_000).map { it.toInt() })
    }

    /** Đối chiếu với máy chủ dùng đúng định nghĩa của androidtvremote2; chỉ chạy khi đặt ATV_CODE. */
    @Test fun doiChieu() {
        val dir = System.getenv("ATV_DIR"); assumeTrue(dir != null)
        val me = AtvId.create()
        AtvPairing("127.0.0.1", me, 16467).use { it.start(); Thread.sleep(300); it.finish(File(dir!!, "code").readText()) }
        AtvRemote("127.0.0.1", me, 16466).use { r -> assertTrue(r.on); r.key(24); r.link("https://www.youtube.com/"); Thread.sleep(500) }
    }
}
