package vn.kiwi

import android.speech.SpeechRecognizer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Tạo lời nhắc rồi giao cho Kiwi trên TV Android, hoặc cho điện thoại giữ nếu là TV Samsung. */
class Remind(private val prefs: Prefs, private val tv: Tv, private val mouth: Mouth) {
    private fun make(text: String, rec: Boolean, secs: Int): Pair<JSONObject, ByteArray> {
        if (!tv.linked && !tv.samsung) throw Tv.Off(if (tv.paired) "Chưa nối với Kiwi trên TV" else "Chưa kết nối TV")
        val line = text.trim().ifEmpty { prefs.get("remind") }.take(120)
        val voice = if (rec) prefs.record.takeIf { it.length() > 0 }?.readBytes() ?: throw Tv.Off("Chưa ghi âm giọng nói")
        else mouth.toFile(line) ?: throw Tv.Off("Điện thoại chưa có giọng đọc tiếng Việt")
        // Gửi hình trước, và chỉ gửi lại khi đổi hình.
        val stamp = "${prefs.photo.lastModified()}-${prefs.tvSecret.take(8)}"
        if (!tv.samsung && prefs.photo.exists() && prefs.get("photoSent") != stamp) { tv.putPhoto(prefs.photo.readBytes()); prefs.set("photoSent", stamp) }
        return JSONObject().put("id", UUID.randomUUID().toString().replace("-", "")).put("text", line).put("who", prefs.get("who")).put("secs", secs.coerceIn(5, 600)).put("on", true) to voice
    }

    fun show(text: String, rec: Boolean, secs: Int) { val (i, v) = make(text, rec, secs); i.put("id", "thu"); tv.putVoice("thu", v); tv.show(i) }

    /** [min] phút nữa, hoặc đúng [time] (HH:mm). */
    fun add(text: String, rec: Boolean, secs: Int, min: Int?, time: String?, daily: Boolean): JSONObject {
        val now = System.currentTimeMillis()
        val at = if (min != null) now + min.coerceIn(1, 1440) * 60_000L else Schedule.next(time ?: "", now) ?: throw Tv.Off("Giờ hẹn chưa đúng")
        val (i, v) = make(text, rec, secs)
        i.put("daily", daily && min == null).put("time", clock(at)).put("at", at)
        tv.putVoice(i.getString("id"), v)
        tv.putItems(JSONArray(Schedule.list(tv.items()) + i))
        return i
    }

    fun change(id: String, f: (JSONObject) -> JSONObject?): JSONArray = tv.putItems(JSONArray(Schedule.list(tv.items()).mapNotNull { if (it.getString("id") == id) f(it) else it }))

    companion object { fun clock(at: Long): String = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(at)) }
}

/** Một lượt trò chuyện: chào, nghe, hiểu, làm, báo lại. */
class Talk(private val a: KiwiActivity) {
    /** [then] là việc trên điện thoại, cần mở khoá mới làm được, trừ khi [free]. */
    private class Reply(val say: String, val ask: Boolean = false, val free: Boolean = false, val then: (() -> Unit)? = null)
    private var pending: Reply? = null
    private var missed = 0
    private val history = ArrayDeque<Pair<String, String>>()
    private val p get() = a.prefs
    private val who get() = p.persona
    private val open get() = who.open

    val ear = Ear(a, { emit("listen", heard = it) }, { v -> a.emit("level", JSONObject().put("v", v.toDouble())) },
        { p.keys.takeIf { p.on("hear") && (it.gemini + it.groq).isNotEmpty() } }, { emit("think", heard = "") })

    private fun emit(phase: String, heard: String? = null, say: String? = null, ask: Boolean = false) =
        a.emit("talk", JSONObject().put("phase", phase).putOpt("heard", heard).putOpt("say", say).put("ask", ask))

    fun start() { stop(); a.mouth.warm(); missed = 0; pending = null; say(Reply("$open ${who.me} nghe"), true, true) }
    fun stop() { ear.stop(); a.mouth.hush(); emit("idle") }

    private fun say(r: Reply, listen: Boolean = r.ask, quick: Boolean = false) {
        // Máy đang khoá: hiện khung mở khoá ngay lúc Kiwi bắt đầu nói, nhìn vào máy hay chạm vân tay là việc chạy liền.
        val unlock = r.then != null && !r.ask && !r.free && a.locked()
        val text = if (unlock && a.needsOwner()) "${r.say.trimEnd('.')}. ${who.you.replaceFirstChar { it.uppercase() }} mở khoá giúp ${who.me} nha." else r.say
        emit("speak", say = text, ask = r.ask)
        if (unlock) run(r)
        a.mouth.say(text, quick = quick) {
            if (!unlock && !r.ask) run(r)
            if (listen && !a.isFinishing) hear() else emit("idle")
        }
    }

    private fun run(r: Reply) {
        val f = r.then ?: return
        val job = { a.work { try { f() } catch (e: Exception) { a.runOnUiThread { say(Reply(sorry(e))) } } } }
        if (r.free) job() else a.unlocked(job)
    }

    private fun hear() {
        if (!a.phone.can(android.Manifest.permission.RECORD_AUDIO)) { emit("idle", say = "$open, ${who.you} cho ${who.me} dùng micro trước đã ạ."); a.askPerm("mic"); return }
        emit("listen", heard = "", ask = pending != null)
        ear.listen({ t ->
            if (t != null) { missed = 0; handle(t) }
            else if (missed++ == 0) say(Reply("$open ${who.me} chưa nghe rõ, ${who.you} nói lại giúp ${who.me} nha", ask = pending != null), true)
            else emit("idle")
        }, { e -> emit("idle", say = if (e !is Ear.Bad) sorry(e) else "$open, " + when (e.code) {
            SpeechRecognizer.ERROR_AUDIO -> "điện thoại đang chặn micro. ${who.you.replaceFirstChar { it.uppercase() }} bật lại quyền Micro, tắt ứng dụng đang dùng micro rồi bấm nói lại giúp ${who.me} ạ."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "mạng đang yếu nên ${who.me} chưa nghe được ạ."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ứng dụng Google cần quyền micro thì ${who.me} mới nghe được ạ."
            else -> if (recognizerOf(a) == null) "máy chưa có ứng dụng Google để nghe, ${who.you} cài hoặc bật lại giúp ${who.me} ạ." else "máy nghe của Google đang lỗi (mã ${e.code}), ${who.you} bấm nói lại giúp ${who.me} ạ."
        }) })
    }

    /** Câu người dùng vừa nói hoặc gõ. Gọi từ luồng giao diện. */
    fun handle(text: String) {
        ear.stop()
        val wait = pending
        if (wait != null) yes(text)?.let { return confirm(it) }
        pending = null
        emit("think", heard = text)
        a.work {
            val r = try { reply(text) } catch (e: Exception) { Reply(sorry(e)) }
            history.addLast(text to r.say); while (history.size > 6) history.removeFirst()
            a.runOnUiThread { if (r.ask) pending = r; say(r) }
        }
    }

    fun confirm(ok: Boolean) {
        ear.stop()
        val r = pending ?: return
        pending = null
        say(if (ok) Reply("$open, ${who.me} làm liền ạ", free = r.free, then = r.then) else Reply("$open, ${who.me} không làm nữa ạ"))
    }

    private fun reply(text: String): Reply {
        val act = Brain.parse(text, who.who)
        if (act != null) perform(act)?.let { return it }
        val ai = try { Brain.ask(text, history.toList(), who, p.keys) } catch (_: Brain.NoKey) {
            return Reply("$open, ${who.you} chưa dán mã Gemini trong Cài đặt nên ${who.me} chưa trả lời được câu này ạ.")
        }
        return perform(ai) ?: Reply(ai.say.takeIf { ai.kind == "none" && it.isNotEmpty() } ?: "$open, ${who.me} chưa làm được việc này ạ.")
    }

    private fun sorry(e: Exception) = "$open, ${who.me} chưa làm được. " + when (e) {
        is Tv.Off -> e.message + " ạ."
        is Brain.Http -> when (e.code) { 429 -> "Hôm nay AI hết lượt miễn phí rồi ạ."; 400, 401, 403 -> "Mã AI trong Cài đặt chưa đúng ạ."; else -> "AI đang bận, lát nữa ${who.you} hỏi lại giúp ${who.me} ạ." }
        is java.io.IOException -> "Mạng đang trục trặc ạ."
        is android.content.ActivityNotFoundException -> "Máy chưa có ứng dụng cho việc này ạ."
        else -> "Có lỗi, ${who.you} thử lại giúp ${who.me} ạ."
    }

    private fun yes(t: String): Boolean? {
        val s = " " + plain(t).replace(Regex("[^a-z ]"), " ") + " "
        return when {
            Regex(" (khong|thoi|dung lai|huy|sai|khoan|dung co) ").containsMatchIn(s) -> false
            Regex(" (dung|u|uh|um|ok|oke|okay|phai|vang|da|co|goi|gui|lam|dong y|roi|chuan) ").containsMatchIn(s) -> true
            else -> null
        }
    }

    /** Hỏi lại trước khi gọi hay nhắn, nếu Cài đặt đang bật. Có quyền [perm] thì làm được cả khi máy đang khoá; null là việc phải mở khoá. */
    private fun sure(question: String, now: String, perm: String?, f: () -> Unit) = p.on("confirm").let { Reply(if (it) question else now, it, perm != null && a.phone.can(perm), f) }

    private fun perform(act: Act): Reply? {
        val x = { k: String -> act.args[k]?.trim() ?: "" }
        val name = x("name")
        return when (act.kind) {
            "time" -> Reply("$open, bây giờ là ${SimpleDateFormat("H 'giờ' m 'phút'", Locale.ROOT).format(Date())} ạ.")
            "date" -> Reply("$open, hôm nay là ${SimpleDateFormat("EEEE, 'ngày' d 'tháng' M 'năm' yyyy", Locale("vi", "VN")).format(Date()).lowercase()} ạ.")
            "call", "sms", "zalo", "zalo_call" -> {
                val zalo = act.kind == "zalo"; val body = x("text")
                if (!a.phone.can(android.Manifest.permission.READ_CONTACTS) && name.any { it.isLetter() }) { a.runOnUiThread { a.askPerm("contacts") }; return Reply("$open, ${who.you} cho ${who.me} xem danh bạ trước đã ạ.") }
                val c = a.phone.contact(name) ?: return Reply("$open, ${who.me} không thấy ai tên $name trong danh bạ ạ.")
                when {
                    act.kind == "call" -> sure("$open, ${who.me} gọi cho ${c.name}, đúng không ${who.you}?", "$open, ${who.me} gọi cho ${c.name} ạ", android.Manifest.permission.CALL_PHONE, { a.phone.call(c.number) })
                    act.kind == "zalo_call" -> a.phone.zaloCall(c)?.let { i -> sure("$open, ${who.me} gọi Zalo cho ${c.name}, đúng không ${who.you}?", "$open, ${who.me} gọi Zalo cho ${c.name} ạ", null) { try { a.phone.go(i) } catch (_: android.content.ActivityNotFoundException) { a.phone.zalo(c.number, "") } } }
                        ?: Reply("$open, ${who.me} mở Zalo của ${c.name}, ${who.you} bấm hình điện thoại giúp ${who.me} ạ.") { a.phone.zalo(c.number, "") }
                    body.isEmpty() -> Reply("$open, ${who.you} muốn nhắn ${c.name} nội dung gì ạ? Nói: nhắn ${c.name} là, rồi tới nội dung.")
                    zalo -> Reply("$open, ${who.me} mở Zalo của ${c.name} và chép sẵn lời nhắn, ${who.you} dán rồi bấm gửi giúp ${who.me} ạ.", then = { a.phone.zalo(c.number, body) })
                    else -> sure("$open, ${who.me} nhắn cho ${c.name}: $body. Gửi nha ${who.you}?", "$open, ${who.me} nhắn cho ${c.name} ạ", android.Manifest.permission.SEND_SMS, { if (a.phone.sms(c.number, body)) a.runOnUiThread { say(Reply("$open, ${who.me} gửi tin cho ${c.name} rồi ạ.")) } })
                }
            }
            // Máy ảnh là ứng dụng duy nhất Android cho mở ngay trên màn hình khoá.
            "open" -> if (Regex("camera|may anh|chup (hinh|anh)").matches(plain(name))) Reply("$open, ${who.me} mở máy ảnh ạ", free = true) { a.phone.camera(a.locked()) }
                else a.phone.app(name)?.let { (label, i) -> Reply("$open, ${who.me} mở $label ạ") { a.phone.go(i) } }
            "map" -> map(x("q"), x("go") == "1", x("mode"))
            "files" -> files(x("q"), x("where"))
            "youtube" -> youtube(x("q"), x("where"))
            "tv_off" -> if (a.tv.off()) Reply("$open, ${who.me} tắt TV rồi ạ.") else Reply("$open, TV đang tắt sẵn rồi ạ.")
            "tv_key" -> {
                val code = mapOf("up" to 24, "down" to 25, "mute" to 164, "home" to 3, "back" to 4)[x("key")] ?: return null
                a.tv.key(code, x("n").toIntOrNull() ?: 1)
                Reply("$open, xong rồi ạ.")
            }
            "tv_show" -> { a.remind.show(x("text"), false, 10); Reply("$open, ${who.who} đang hiện trên TV, 10 giây nữa TV tắt ạ.") }
            "tv_remind" -> {
                val i = a.remind.add(x("text"), false, 10, x("min").toDoubleOrNull()?.toInt(), x("time").ifEmpty { null }, x("daily") == "1")
                a.emit("items", JSONObject())
                Reply("$open, ${if (i.getBoolean("daily")) "mỗi ngày " else ""}lúc ${i.getString("time").replace(":00", " giờ").replace(":", " giờ ")} ${who.who} sẽ nhắc trên TV, rồi TV tắt ạ.")
            }
            "none" -> null
            else -> null
        }
    }

    private fun map(said: String, go: Boolean, mode: String): Reply {
        val home = go && Regex("nha( (minh|toi|ba|ba ti|con|em|anh))?").matches(plain(said))
        val q = if (home) p.get("home").ifEmpty { return Reply("$open, ${who.you} ghi địa chỉ nhà trong Cài đặt trước thì ${who.me} mới chỉ đường về nhà được ạ.") } else said
        val what = if (q.isEmpty()) "mở Google Maps" else if (go) "chỉ đường tới ${if (home) "nhà" else q}" else "tìm $q trên Google Maps"
        return Reply("$open, ${who.me} $what ạ") { a.phone.map(q, go, mode) }
    }

    private fun files(q: String, where: String): Reply {
        if (where == "drive") return Reply("$open, ${who.me} tìm trong Drive ạ", then = { a.phone.drive(q) })
        if (!a.phone.canFiles()) { a.runOnUiThread { a.askPerm("files") }; return Reply("$open, ${who.you} cho ${who.me} xem file trong máy trước đã ạ.") }
        if (a.locked()) return Reply("$open, ${who.you} mở khoá điện thoại thì ${who.me} mới tìm file được ạ.")
        val f = a.phone.files(q, where)
        a.emit("files", JSONObject().put("q", q).put("where", where).put("files", a.fileList(f)))
        return Reply(if (f.isEmpty()) "$open, ${who.me} không thấy file nào ạ." else "$open, ${who.me} thấy ${f.size} file. Mới nhất là ${f[0].nameWithoutExtension} ạ.")
    }

    private fun youtube(q: String, where: String): Reply {
        val onTv = where == "tv" || where != "phone" && a.tv.paired
        val what = if (q.isEmpty()) "YouTube" else "$q trên YouTube"
        if (!onTv) return Reply("$open, ${who.me} mở $what ạ", then = { a.phone.youtube(q) })
        if (!a.youtubeOnTv(q)) return Reply("$open, ${who.me} mở YouTube trên TV rồi, " + if (a.prefs.get("youtube").isEmpty()) "còn muốn ra đúng bài thì ${who.you} thêm mã YouTube trong Cài đặt giúp ${who.me} ạ." else "nhưng ${who.me} chưa tìm ra bài đó ạ.")
        return Reply("$open, ${who.me} mở $what trên TV rồi ạ.")
    }
}
