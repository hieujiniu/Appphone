package vn.kiwi

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Cài đặt trên điện thoại. Khoá AI nằm trong vùng riêng của app, không sao lưu ra ngoài. */
class Prefs(private val c: Context) {
    private val p = c.getSharedPreferences("kiwi", Context.MODE_PRIVATE)
    fun get(k: String): String = p.getString(k, null) ?: DEFAULTS[k] ?: ""
    fun set(k: String, v: String) = p.edit().putString(k, v).apply()
    fun on(k: String) = get(k) == "1"

    var tvName get() = get("tvName"); set(v) = set("tvName", v)
    var tvHost get() = get("tvHost"); set(v) = set("tvHost", v)
    var tvSecret get() = get("tvSecret"); set(v) = set("tvSecret", v)
    var tvId: AtvId?
        get() = get("tvId").ifEmpty { null }?.let { runCatching { TvStore.idFrom(JSONObject(it)) }.getOrNull() }
        set(v) = set("tvId", v?.let { TvStore.idJson(it).toString() } ?: "")
    var items: JSONArray
        get() = JSONArray(get("items").ifEmpty { "[]" })
        set(v) = set("items", v.toString())

    val persona get() = Persona(get("you"), get("me"), get("open"), get("who"))
    val keys get() = Keys(get("gemini"), get("groq"), get("geminiModel"), get("groqModel"), get("order").split(","))
    val photo get() = File(c.filesDir, "photo.jpg")
    val face get() = File(c.filesDir, "kiwi.jpg")
    val record get() = File(c.filesDir, "record.m4a")

    companion object {
        val DEFAULTS = mapOf(
            "you" to "ba tí", "me" to "con", "open" to "Dạ", "who" to "Mẹ Diễm", "remind" to "Tới giờ ngủ rồi con ơi",
            "order" to "gemini,groq", "geminiModel" to "gemini-flash-lite-latest", "groqModel" to "openai/gpt-oss-120b",
            "confirm" to "1", "lock" to "1", "hear" to "1", "rate" to "1.0",
            "voice" to "Leda", "voiceModel" to "gemini-4-live", "pitch" to "1.2",
            "style" to "cô gái trẻ miền Nam chừng hai mươi tuổi, giọng trong và ngọt, điệu đà, nhí nhảnh, như em gái cưng nói chuyện với người nhà",
        )
        /** Những mục giao diện được phép sửa. */
        val EDITABLE = setOf("you", "me", "open", "who", "remind", "order", "geminiModel", "groqModel", "confirm", "lock", "hear", "rate", "gemini", "groq", "youtube", "voice", "voiceModel", "local", "pitch", "style", "home", "ytType")
        val SECRET = setOf("gemini", "groq", "youtube")
    }
}
