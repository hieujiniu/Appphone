package vn.kiwi

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Việc cần làm. [kind] là tên lệnh, "none" nghĩa là chỉ nói. */
data class Act(val kind: String, val args: Map<String, String> = emptyMap(), val say: String = "")

/** Cách xưng hô và khoá AI, lấy từ Cài đặt. */
data class Persona(val you: String, val me: String, val open: String, val who: String)
data class Keys(val gemini: String, val groq: String, val geminiModel: String, val groqModel: String, val order: List<String>)

fun plain(s: String): String = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace('đ', 'd')

/** Hiểu câu nói: lệnh quen thuộc xử lý ngay trên máy, còn lại hỏi AI. */
object Brain {
    private val NUM = mapOf("mot" to 1, "hai" to 2, "ba" to 3, "bon" to 4, "nam" to 5, "sau" to 6, "bay" to 7, "tam" to 8, "chin" to 9, "muoi" to 10)
    private val HEAD = setOf("kiwi", "ki", "wi", "oi", "a", "con", "giup", "gium", "dum", "lam", "on", "hay", "ba", "ti", "toi", "minh", "tui", "")
    // So đúng cả dấu: "liền" là từ đệm, còn "Liên", "Nhã", "dì" là người, "ngày" là chữ có nghĩa.
    private val TAIL = setOf("đi", "nha", "nhé", "nhe", "giùm", "giúp", "dùm", "ạ", "với", "nào", "luôn", "ngay", "liền", "")
    private val FOR_ME = Regex(" cho (ba ti|ba|toi|minh|tui|con)$")

    /** Câu đã tách từ; [p] là bản không dấu, cùng số từ với [w]. */
    private class Words(val w: List<String>, val p: List<String>) {
        val s = p.joinToString(" ")
        fun from(i: Int, to: Int = w.size) = if (i >= to) "" else w.subList(i, to).joinToString(" ").trim { !it.isLetterOrDigit() && it != '+' }
        fun drop(bad: Set<String>) = w.indices.filter { p[it] !in bad }.joinToString(" ") { w[it] }
    }

    private fun words(t: String): Words {
        var w = Normalizer.normalize(t.trim(), Normalizer.Form.NFC).split(Regex("\\s+"))
        fun p(x: String) = plain(x).trim { !it.isLetterOrDigit() }
        w = w.dropWhile { p(it) in HEAD }.dropLastWhile { x -> x.lowercase().trim { !it.isLetterOrDigit() } in TAIL }
        return Words(w, w.map { p(it) })
    }

    /** "30 phút", "1 tiếng rưỡi", "nửa tiếng" -> số phút (làm tròn lên). */
    fun minutes(s: String): Int? {
        val m = Regex("\\b(\\d+|nua|${NUM.keys.joinToString("|")}) (phut|tieng|gio|giay)\\b( ruoi)?").find(s) ?: return null
        val (n, unit, half) = m.destructured
        val v = if (n == "nua") 0.5 else (n.toIntOrNull() ?: NUM.getValue(n)) + if (half.isEmpty()) 0.0 else 0.5
        return Math.ceil(when (unit) { "phut" -> v; "giay" -> v / 60; else -> v * 60 }).toInt().coerceIn(1, 24 * 60)
    }

    /** "lúc 9 giờ rưỡi tối", "9 giờ tối" -> giờ đồng hồ; "2 giờ nữa", "sau 2 giờ" thì không phải. */
    fun clock(s: String): String? {
        val m = Regex("\\b(luc )?(\\d{1,2}) ?(?:gio|h|:|g)(?![a-z])(?: ?(\\d{1,2}|ruoi)\\b)?(?: phut)?(?: (sang|trua|chieu|toi|dem))?").find(s) ?: return null
        val (at, hh, mm, part) = m.destructured
        if (at.isEmpty() && part.isEmpty() && Regex("\\b(sau|nua)\\b").containsMatchIn(s)) return null
        var h = hh.toInt()
        val min = if (mm == "ruoi") 30 else mm.toIntOrNull() ?: 0
        when (part) {
            "chieu", "toi" -> if (h < 12) h += 12
            "trua" -> if (h < 4) h += 12
            "dem" -> h = if (h == 12) 0 else if (h in 7..11) h + 12 else h // "2 giờ đêm" là 02:00
        }
        if (h == 24) h = 0
        return if (h > 23 || min > 59) null else "%02d:%02d".format(Locale.ROOT, h, min)
    }

    /** Trả về null khi câu này nên để AI hiểu. */
    fun parse(text: String, who: String): Act? {
        val q = words(text)
        val s = q.s
        if (s.isEmpty()) return null
        fun has(r: String) = Regex("\\b($r)\\b").containsMatchIn(s)
        val tv = has("tv|tivi|ti vi")
        val time = clock(s)?.let { mapOf("time" to it, "daily" to if (has("hang ngay|moi ngay|moi toi")) "1" else "") } ?: minutes(s)?.let { mapOf("min" to "$it") }
        val asks = has("sao|tai sao|the nao|la gi|bao nhieu|khi nao|o dau|co nen")

        if (asks && !has("may gio|ngay may|thu may")) return null
        if (has("may gio( roi)?$|bay gio la may gio") && !has("mo|dong cua")) return Act("time")
        if (Regex("^(hom nay|nay) (la )?(ngay may|thu may|ngay bao nhieu).*").matches(s)) return Act("date")

        val reminder = who.isNotBlank() && has(Regex.escape(plain(who)))
        if (tv && has("tat") && !has("tat tieng")) return if (time != null) Act("tv_remind", time) else Act("tv_off")
        if (reminder && has("hien|chieu|nhac") && !has("noi|rang|la|nhan|goi")) return if (time != null) Act("tv_remind", time) else Act("tv_show")
        if (Regex("^(tat tieng|im lang)\\b.*").matches(s)) return Act("tv_key", mapOf("key" to "mute"))
        Regex("^(tang|giam|van|mo|cho)( .*)?\\b(am luong|tieng|volume)\\b( (to|nho|lon|be))?.*").matchEntire(s)?.let {
            if (!has("anh|viet|trung|han|nhat")) return Act("tv_key", mapOf("key" to if (has("giam|nho|be")) "down" else "up", "n" to (Regex("\\d+").find(s)?.value ?: "3")))
        }

        val call = Regex("^goi( dien)?( thoai)?( cho)? ").find(s)
        if (call != null && !tv) {
            val name = q.from(call.value.trim().split(" ").size)
            if (!has("zalo")) return Act("call", mapOf("name" to name))
            return Act("zalo_call", mapOf("name" to name.replace(Regex("(?i)^zalo( cho)? | ?(qua|trên|bằng)? ?zalo$"), "").trim()))
        }

        val sms = Regex("^(nhan|gui|soan)( tin)?( nhan)?( (zalo|sms))?( cho)? (.+?) (la|rang|noi|noi rang|noi dung|voi noi dung) (.+)$").find(s)
        if (sms != null && has("nhan|tin")) {
            val before = s.substring(0, sms.groups[7]!!.range.first).trim().split(" ").size
            val name = sms.groupValues[7].split(" ").size
            val mid = sms.groupValues[8].split(" ").size
            return Act(if (has("zalo")) "zalo" else "sms", mapOf("name" to q.from(before, before + name).replace(Regex("(?i)\\s*(qua|trên|bằng)?\\s*zalo$"), ""), "text" to q.from(before + name + mid)))
        }

        if (has("file|tai lieu|pdf|word|excel") && Regex("^(tim|kiem|mo|doc|xem|lay|cho)\\b.*").matches(s)) {
            val where = if (has("drive")) "drive" else if (has("zalo")) "zalo" else ""
            val name = Words(q.w, q.p).drop(setOf("tim", "kiem", "mo", "doc", "xem", "lay", "file", "tai", "lieu", "trong", "tren", "o", "cua", "ve", "zalo", "drive", "google", "cho", "ba", "ti", "tui", "toi", "minh"))
            return Act("files", mapOf("q" to name, "where" to where))
        }

        val yt = has("youtube|yt|du tup|diu tup")
        if (yt || tv && Regex("^(mo|phat|bat|xem|tim|chieu)\\b.*").matches(s)) {
            val phone = has("dien thoai|may nay")
            val bare = FOR_ME.replace(s, "").split(" ").size
            val query = Words(q.w.take(bare), q.p.take(bare)).let { b ->
                val first = b.p.indexOfFirst { it !in setOf("mo", "phat", "bat", "xem", "tim", "kiem", "chieu", "cho", "len", "vao", "tren", "trong", "youtube", "yt", "tv", "tivi", "ti", "vi", "bai", "video") }
                if (first < 0) "" else {
                    val rest = Words(b.w.drop(first), b.p.drop(first))
                    val cut = Regex(" ?\\b(tren|trong|o|qua|bang|len)? ?(youtube|yt|tv|tivi|ti vi|dien thoai|may nay)\\b.*$").find(rest.s)?.range?.first ?: rest.s.length
                    rest.from(0, rest.s.substring(0, cut).trim().split(" ").filter { it.isNotEmpty() }.size)
                }
            }
            return Act("youtube", mapOf("q" to query, "where" to if (phone) "phone" else if (tv) "tv" else ""))
        }

        map(q.w.joinToString(" "))?.let { return it }

        val open = Regex("^(mo|vao|bat)( ung dung| app)? ").find(s)
        if (open != null) return Act("open", mapOf("name" to FOR_ME.replace(s, "").split(" ").size.let { q.from(open.value.trim().split(" ").size, it) }))
        return null
    }

    // So trên chữ còn dấu, vì bỏ dấu thì "bản đồ" lẫn với "bạn đó", "đường" lẫn với "Dương".
    private const val MAPS = "(?:google ?maps?|gg ?maps?|maps?|bản đồ|ban do)"
    private const val ME = "(?: (?:giúp|giùm|dùm))?(?: cho)?(?: (?:ba tí|ba|tôi|mình|tui|con))?"
    private const val TO = "(?:đi )?(?:tới|đến|về|ra|qua|sang|toi|den|ve)"

    /** "mở google maps chỉ đường tới chợ Bến Thành" -> chỉ đường; "tìm quán phở gần đây" -> tìm trên bản đồ. */
    private fun map(said: String): Act? {
        var s = " $said "
        fun cut(r: String): Boolean { val t = s.replaceFirst(Regex(r, RegexOption.IGNORE_CASE), " "); return (t != s).also { s = t } }
        val front = cut("^ (?:mở|vào|bật|dùng|lên|mo|vao)(?: (?:ứng dụng|app))? $MAPS (?:(?:rồi|và|để|lên|ra) )*")
        val maps = front || cut(" (?:(?:trên|bằng|qua|trong|ở|tren|bang) $MAPS|(?:google|gg) ?maps?) $")
        val mode = if (cut(" (?:(?:đi )?bằng|đi) xe (?:máy|gắn máy|honda) ")) "l" else if (cut(" (?:bằng cách )?đi bộ ")) "w" else ""
        val way = cut("^ (?:chỉ|dẫn)$ME (?:đường|lối)$ME(?: $TO)? ") || cut("^ (?:tìm|xem|coi|kiếm|tim)$ME (?:đường|lối|duong)$ME $TO ") || maps && cut("^ (?:(?:đường|lối|duong)$ME )?$TO ")
        val near = Regex("^ (?:tìm|kiếm) .+ (?:gần đây|gần nhất|gần nhà|gần chỗ này|quanh đây) $", RegexOption.IGNORE_CASE).matches(s) && !Regex(" (?:tin|tin nhắn|video|clip|phim|ảnh|hình|bài|nhạc|cuộc gọi) ", RegexOption.IGNORE_CASE).containsMatchIn(s)
        val place = if (way) false else cut("^ (?:tìm|kiếm|tra|xem|coi|tim)(?: kiếm)?$ME (?:địa chỉ|vị trí|dia chi) ")
        if (!(maps || way || near || place)) return null
        if (!way) cut("^ (?:tìm kiếm|tìm|kiếm|tra|xem|coi|có|tim)$ME ")
        cut(" cho (?:ba tí|ba|tôi|mình|tui|con) $")
        return Act("map", mapOf("q" to s.trim(), "go" to if (way && s.isNotBlank()) "1" else "", "mode" to mode))
    }

    private const val ACTIONS = """none {} chỉ trả lời
web {"q"} khi cần tin mới, thời tiết, giá cả, lịch thi đấu, thông tin có thể đã đổi
call {"name"} gọi điện
sms {"name","text"} nhắn tin SMS
zalo {"name","text"} nhắn Zalo
zalo_call {"name"} gọi điện bằng Zalo
open {"name"} mở ứng dụng trên điện thoại
map {"q","go","mode"} mở Google Maps ở đúng địa điểm q (tên hoặc địa chỉ đầy đủ), go là "1" khi muốn chỉ đường tới đó, mode là "l" xe máy, "w" đi bộ hoặc ""
youtube {"q","where"} tìm YouTube, where là "tv" hoặc "phone"
files {"q","where"} tìm file, where là "zalo" hoặc "drive" hoặc ""
tv_off {} tắt TV ngay
tv_show {"text"} hiện hình người nhắc lên TV ngay rồi tắt TV
tv_remind {"min" hoặc "time":"HH:MM","daily":"1" hoặc "","text"} hẹn giờ hiện hình người nhắc rồi tắt TV
tv_key {"key":"up|down|mute|home|back","n"} chỉnh âm lượng hoặc bấm phím TV"""

    fun prompt(who: Persona, now: Date = Date()) = """Con là Kiwi, trợ lý giọng nói tiếng Việt trên điện thoại. Xưng "${who.me}", gọi người dùng là "${who.you}", mở đầu câu trả lời bằng "${who.open}".
Bây giờ là ${SimpleDateFormat("EEEE dd/MM/yyyy HH:mm", Locale("vi", "VN")).format(now)}, ở Việt Nam. Người nhắc trên TV tên là "${who.who}".
Chỉ trả về một JSON: {"say":"...","action":"...","args":{...}}. "say" sẽ được đọc thành tiếng: ngắn gọn, tối đa 4 câu, không dùng ký hiệu, không gạch đầu dòng. Không biết chắc thì nói là không chắc.
action là một trong:
$ACTIONS"""

    class NoKey : Exception()

    /** Hỏi lần lượt từng AI theo thứ tự; cái nào lỗi hay hết lượt thì sang cái kế. */
    fun ask(text: String, history: List<Pair<String, String>>, who: Persona, keys: Keys): Act {
        var last: Exception = NoKey()
        for (ai in keys.order) try {
            val raw = when (ai) {
                "gemini" -> if (keys.gemini.isEmpty()) continue else gemini(prompt(who), history, text, keys, false)
                "groq" -> if (keys.groq.isEmpty()) continue else groq(prompt(who), history, text, keys, false)
                else -> continue
            }
            val a = readAct(raw)
            return if (a.kind == "web") Act("none", say = search(a.args["q"]?.ifBlank { null } ?: text, who, keys) ?: a.say) else a
        } catch (e: Exception) { last = e }
        throw last
    }

    fun readAct(raw: String): Act {
        val j = JSONObject(raw.substring(raw.indexOf('{').coerceAtLeast(0), raw.lastIndexOf('}') + 1))
        val a = j.optJSONObject("args") ?: JSONObject()
        return Act(j.optString("action", "none").ifEmpty { "none" }, a.keys().asSequence().associateWith { a.optString(it) }, tidy(j.optString("say")))
    }

    /** Bỏ ký hiệu định dạng để giọng đọc không đọc "sao sao". */
    fun tidy(s: String) = s.replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1").replace(Regex("[*_#`>|]+"), "").replace(Regex("【[^】]*】"), "").replace(Regex("\\s+"), " ").trim()

    private fun search(q: String, who: Persona, keys: Keys): String? {
        val sys = "Tìm trên mạng rồi trả lời bằng tiếng Việt để đọc thành tiếng: mở đầu bằng \"${who.open}\", xưng \"${who.me}\", gọi người dùng là \"${who.you}\", tối đa 4 câu, không ký hiệu, không liên kết. Hôm nay là ${SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(Date())}."
        for (ai in keys.order) try {
            val r = when (ai) {
                "gemini" -> if (keys.gemini.isEmpty()) continue else gemini(sys, emptyList(), q, keys, true)
                "groq" -> if (keys.groq.isEmpty()) continue else groq(sys, emptyList(), q, keys, true)
                else -> continue
            }
            if (r.isNotBlank()) return tidy(r)
        } catch (_: Exception) {}
        return null
    }

    private fun gemini(sys: String, hist: List<Pair<String, String>>, text: String, k: Keys, web: Boolean): String {
        fun part(t: String) = JSONArray().put(JSONObject().put("text", t))
        val contents = JSONArray()
        hist.forEach { (u, a) -> contents.put(JSONObject().put("role", "user").put("parts", part(u))).put(JSONObject().put("role", "model").put("parts", part(a))) }
        contents.put(JSONObject().put("role", "user").put("parts", part(text)))
        val body = JSONObject().put("systemInstruction", JSONObject().put("parts", part(sys))).put("contents", contents)
        if (web) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        else body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val r = post("https://generativelanguage.googleapis.com/v1beta/models/${k.geminiModel}:generateContent", mapOf("x-goog-api-key" to k.gemini), body)
        return said(r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts"))
    }
    private fun said(parts: JSONArray) = (0 until parts.length()).map { parts.getJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }

    /** Nhờ AI chép lời nói trong file WAV ra chữ, theo thứ tự AI trong Cài đặt; null = không có lời nào. */
    fun hear(wav: ByteArray, keys: Keys, google: String = "https://generativelanguage.googleapis.com", groq: String = "https://api.groq.com"): String? {
        var last: Exception = NoKey()
        for (ai in keys.order) try {
            val t = when (ai) {
                "gemini" -> if (keys.gemini.isEmpty()) continue else {
                    val parts = JSONArray().put(JSONObject().put("text", "Chép lại đúng nguyên văn lời nói tiếng Việt trong đoạn ghi âm, đủ dấu. Người nói đang nói với trợ lý tên Kiwi. Chỉ trả về lời chép, không trả lời, không giải thích. Không có lời nói thì chỉ trả về dấu -"))
                        .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "audio/wav").put("data", java.util.Base64.getEncoder().encodeToString(wav))))
                    val r = post("$google/v1beta/models/${keys.geminiModel}:generateContent", mapOf("x-goog-api-key" to keys.gemini), JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts))))
                    said(r.getJSONArray("candidates").getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: JSONArray())
                }
                "groq" -> if (keys.groq.isEmpty()) continue else {
                    val cut = "kiwi${System.nanoTime()}"
                    val form = mapOf("model" to "whisper-large-v3-turbo", "language" to "vi", "temperature" to "0", "response_format" to "verbose_json").map { (k, v) -> "--$cut\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n" }.joinToString("") +
                        "--$cut\r\nContent-Disposition: form-data; name=\"file\"; filename=\"noi.wav\"\r\nContent-Type: audio/wav\r\n\r\n"
                    val s = send("$groq/openai/v1/audio/transcriptions", mapOf("Authorization" to "Bearer ${keys.groq}"), "multipart/form-data; boundary=$cut" to form.toByteArray() + wav + "\r\n--$cut--\r\n".toByteArray()).getJSONArray("segments")
                    // Whisper gặp đoạn im thì hay bịa ra câu, nhưng tự biết là đoạn đó không có tiếng người.
                    (0 until s.length()).map { s.getJSONObject(it) }.filter { it.optDouble("no_speech_prob", 0.0) < 0.6 }.joinToString("") { it.getString("text") }
                }
                else -> continue
            }
            return tidy(t).takeIf { x -> x.any { it.isLetterOrDigit() } }
        } catch (e: Exception) { last = e }
        throw last
    }

    private fun groq(sys: String, hist: List<Pair<String, String>>, text: String, k: Keys, web: Boolean): String {
        fun msg(role: String, t: String) = JSONObject().put("role", role).put("content", t)
        val m = JSONArray().put(msg("system", sys))
        hist.forEach { (u, a) -> m.put(msg("user", u)).put(msg("assistant", a)) }
        val body = JSONObject().put("model", k.groqModel).put("messages", m.put(msg("user", text)))
        if (web) body.put("tools", JSONArray().put(JSONObject().put("type", "browser_search")))
        else body.put("response_format", JSONObject().put("type", "json_object"))
        val r = post("https://api.groq.com/openai/v1/chat/completions", mapOf("Authorization" to "Bearer ${k.groq}"), body)
        return r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    }

    class Http(val code: Int, msg: String) : Exception(msg)

    fun post(url: String, headers: Map<String, String>, body: JSONObject?) = send(url, headers, body?.let { "application/json" to it.toString().toByteArray() })

    /** [body] là kiểu nội dung và nội dung; null thì chỉ hỏi (GET). */
    private fun send(url: String, headers: Map<String, String>, body: Pair<String, ByteArray>?): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 25000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", body.first); c.outputStream.use { it.write(body.second) } }
            if (c.responseCode !in 200..299) throw Http(c.responseCode, c.errorStream?.use { String(it.readBytes()).take(300) } ?: "")
            return JSONObject(c.inputStream.use { String(it.readBytes()) })
        } finally { c.disconnect() }
    }
}
