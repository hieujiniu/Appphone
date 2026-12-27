package vn.kiwi

import android.Manifest.permission as P
import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors

/** Vỏ của app trên điện thoại: giao diện là trang HTML nằm sẵn trong app, phần việc nằm ở đây. */
open class KiwiActivity : Activity() {
    protected open val page = "home"
    lateinit var prefs: Prefs; lateinit var phone: Phone; lateinit var mouth: Mouth; lateinit var tv: Tv; lateinit var remind: Remind
    private lateinit var talk: Talk
    private lateinit var web: WebView
    private val pool = Executors.newCachedThreadPool()
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var share: MiniHttp? = null
    private var picking = "photo"
    private val air by lazy { Air(this) { x, y -> tv.move(x, y) } }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (isTv(this)) { startActivity(Intent(this, TvActivity::class.java)); finish(); return }
        prefs = Prefs(this); phone = Phone(this); mouth = Mouth(this, prefs); tv = Tv(this, prefs); remind = Remind(prefs, tv, mouth); talk = Talk(this)
        pool.execute { Clock.tick(this) } // app bị buộc dừng thì chuông hẹn mất, nên mở app là đặt lại
        web = WebView(this).apply {
            setBackgroundColor(DARK)
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.textZoom = 100
            addJavascriptInterface(Bridge(), "KiwiNative")
            webViewClient = Local()
            loadUrl("$HOST/index.html#$page")
        }
        setContentView(web)
    }

    /** Trang web trong app không được ra mạng: mọi địa chỉ khác đều trả về rỗng. */
    private inner class Local : WebViewClient() {
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = !r.url.toString().startsWith("$HOST/")
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse {
            val path = (r.url.path ?: "").trimStart('/')
            val body = if (r.url.host != "kiwi.local") null else runCatching {
                when {
                    path == "img/photo" -> prefs.photo.inputStream()
                    path == "img/face" -> prefs.face.inputStream()
                    path.startsWith("img/yt/") && YT_ID.matches(path.substring(7)) -> URL("https://i.ytimg.com/vi/${path.substring(7)}/mqdefault.jpg").openStream()
                    else -> assets.open("ui/$path")
                }
            }.getOrNull()
            val type = when (path.substringAfterLast('.', "")) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; "ttf" -> "font/ttf"; "png" -> "image/png"; "svg" -> "image/svg+xml"; else -> "image/jpeg" }
            return if (body == null) WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null) else WebResourceResponse(type, "utf-8", body)
        }
    }

    private inner class Bridge {
        @JavascriptInterface fun call(id: Int, method: String, args: String) = work {
            val r = try {
                if (locked() && method !in WHEN_LOCKED) throw Tv.Off("Mở khoá điện thoại trước đã")
                JSONObject().put("ok", api(method, JSONObject(args)) ?: true)
            } catch (e: Exception) { JSONObject().put("err", if (e is Tv.Off || e is WrongCode) e.message else "Có lỗi: ${e.message ?: e.javaClass.simpleName}") }
            js("kiwiReply($id,$r)")
        }
    }

    fun work(f: () -> Unit) { if (!pool.isShutdown) pool.execute(f) }
    // JSON có thể chứa U+2028, ký tự mà trình duyệt cũ coi là xuống dòng trong mã.
    private fun js(s: String) = runOnUiThread { if (!isDestroyed) web.evaluateJavascript(s.replace("\u2028", " ").replace("\u2029", " "), null) }
    fun emit(event: String, data: JSONObject) = js("window.kiwiEvent&&kiwiEvent(${JSONObject.quote(event)},$data)")

    /** Mở khoá có cần khuôn mặt, vân tay hay mã không; false khi máy không đặt khoá hoặc Samsung đang giữ mở khoá. */
    fun needsOwner() = getSystemService(KeyguardManager::class.java).isDeviceLocked
    fun locked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked
    fun unlocked(f: () -> Unit) = runOnUiThread {
        if (!locked()) f() else getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = f() })
    }

    private fun api(m: String, x: JSONObject): Any? {
        val s = { k: String -> x.optString(k) }
        when (m) {
            "state" -> return state()
            "set" -> { if (s("k") !in Prefs.EDITABLE) throw Tv.Off("Không sửa được mục này"); prefs.set(s("k"), s("v").trim()); return state() }

            "start" -> runOnUiThread { talk.start() }
            "enough" -> runOnUiThread { talk.ear.enough() }
            "stop" -> runOnUiThread { talk.stop() }
            "ask" -> runOnUiThread { talk.handle(s("text")) }
            "confirm" -> runOnUiThread { talk.confirm(x.optBoolean("yes")) }
            "voiceTry" -> try { prefs.persona.let { w -> mouth.sample("${w.open} ${w.me} nghe. ${w.you.replaceFirstChar { it.uppercase() }} cần ${w.me} làm gì ạ?") } } catch (e: Exception) { throw Tv.Off(voiceError(e)) }
            "voiceFind" -> return voiceFind()

            "perm" -> runOnUiThread { askPerm(s("p")) }
            "assistant" -> runOnUiThread { openFirst(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS) }
            "voices" -> runOnUiThread { openFirst("com.android.settings.TTS_SETTINGS", Settings.ACTION_SETTINGS) }

            "tvFind" -> return JSONArray(tv.findAll().map { JSONObject().put("name", it.name).put("host", it.host).put("samsung", it.samsung).put("note", it.note) })
            "tvPair" -> { if (x.optBoolean("samsung")) tv.pairSamsung(s("host")) else tv.pairStart(Tv.Found(s("name"), s("host"))); return state() }
            "tvCode" -> { tv.pairFinish(s("code")); if (tv.hasKiwi()) runCatching { tv.linkKiwi() }; return state() }
            "tvKiwi" -> return state().put("power", tv.linkKiwi())
            "tvForget" -> { tv.forget(); return state() }
            "tvKey" -> tv.key(x.getInt("code"))
            "tvOff" -> return tv.off()
            "tvMove" -> tv.move(x.getInt("x"), x.getInt("y"))
            "tvClick" -> tv.click()
            "air" -> air.on(x.getBoolean("on"))
            "youtube" -> return youtube(s("q"))
            "ytTv" -> if (YT_ID.matches(s("id"))) tv.video(s("id")) else youtubeOnTv(s("q"))

            "pick" -> runOnUiThread { picking = s("which"); @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 7) }
            "faceReset" -> { prefs.face.delete(); return state() }
            "recStart" -> recStart()
            "recStop" -> { recStop(); return state() }
            "recPlay" -> { player?.release(); player = MediaPlayer().apply { setDataSource(prefs.record.path); prepare(); start() } }

            "items" -> return tv.items()
            "itemAdd" -> remind.add(s("text"), x.optBoolean("rec"), x.optInt("secs", 10), if (x.has("min")) x.getInt("min") else null, s("time"), x.optBoolean("daily"))
            "itemOn" -> return remind.change(s("id")) { i ->
                // Lời hẹn một lần đã qua giờ mà bật lại thì hẹn sang lần tới của đúng giờ đó.
                if (x.getBoolean("on") && !i.optBoolean("daily")) Schedule.next(i.optString("time"), System.currentTimeMillis())?.let { i.put("at", it) }
                i.put("on", x.getBoolean("on"))
            }
            "itemDel" -> return remind.change(s("id")) { null }
            "itemShow" -> remind.show(s("text"), x.optBoolean("rec"), x.optInt("secs", 10))

            "files" -> { if (!phone.canFiles()) throw Tv.Off("Chưa được phép xem file trong máy"); return fileList(phone.files(s("q"), s("where"))) }
            "fileOpen" -> phone.open(File(s("path")))
            "fileRead" -> { val t = Phone.read(File(s("path"))); if (t.isNullOrBlank()) throw Tv.Off("Chưa đọc được loại file này"); mouth.say(t, online = false) }
            "drive" -> phone.drive(s("q"))
            "web" -> if (s("url") in LINKS) phone.go(Intent(Intent.ACTION_VIEW, Uri.parse(s("url"))))

            "share" -> {
                share?.close(); share = null
                runOnUiThread { web.keepScreenOn = x.getBoolean("on") } // máy ngủ thì TV tải dở dang
                if (!x.getBoolean("on")) return null
                val ip = myIp() ?: throw Tv.Off("Điện thoại chưa vào Wi-Fi")
                share = MiniHttp(SHARE_PORT) { r -> if (r.path.endsWith(".apk")) Res(200, "application/vnd.android.package-archive", file = File(applicationInfo.sourceDir), more = mapOf("Content-Disposition" to "attachment; filename=\"Kiwi.apk\"")) else Res(200, "text/html; charset=utf-8", assets.open("ui/tai.html").readBytes()) }
                return "http://$ip:$SHARE_PORT"
            }
            else -> throw Tv.Off("Lệnh lạ: $m")
        }
        return null
    }

    fun fileList(f: List<File>) = JSONArray(f.map {
        JSONObject().put("name", it.name).put("path", it.path).put("ext", it.extension.uppercase().take(4)).put("from", Phone.source(it.path)).put("day", SimpleDateFormat("dd/MM/yyyy", Locale.ROOT).format(it.lastModified())).put("read", it.extension.lowercase() in Phone.READABLE)
    })

    private fun state(): JSONObject {
        val j = JSONObject()
        Prefs.EDITABLE.forEach { if (it in Prefs.SECRET) j.put("has_$it", prefs.get(it).isNotEmpty()) else j.put(it, prefs.get(it)) }
        return j.put("perms", JSONObject(PERMS.mapValues { (k, v) -> if (k == "files") phone.canFiles() else phone.can(v) }))
            .put("assistant", Build.VERSION.SDK_INT >= 29 && getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT))
            .put("ear", recognizerOf(this) != null).put("mouth", mouth.vietnamese).put("voices", JSONArray(mouth.voices))
            .put("tvName", if (tv.paired) prefs.tvName else "").put("tvLinked", tv.linked).put("samsung", tv.samsung).put("ip", myIp() ?: "").put("items", prefs.items)
            .put("photo", stamp(prefs.photo)).put("face", stamp(prefs.face)).put("record", prefs.record.length() > 0)
            .put("locked", locked()).put("version", packageManager.getPackageInfo(packageName, 0).versionName)
    }
    /** Giọng nữ tiếng Việt trong kho giọng của Google, giọng cao đứng trước. */
    private fun voiceFind(): JSONArray {
        val key = prefs.get("gemini").ifEmpty { throw Tv.Off("Chưa có mã Gemini") }
        val r = Brain.post("https://generativelanguage.googleapis.com/v1beta/voices?type=prebuilt&gender=female&language_code=vi-VN&language_code=vi&page_size=100", mapOf("x-goog-api-key" to key), null).optJSONArray("voices") ?: JSONArray()
        return JSONArray((0 until r.length()).map { r.getJSONObject(it) }.sortedBy { listOf("high", "medium", "low").indexOf(it.optString("pitch")).let { i -> if (i < 0) 3 else i } }
            .map { JSONObject().put("id", it.getString("id")).put("name", it.optString("display_name").ifEmpty { it.getString("id") }).put("note", listOf("accent", "persona", "description").map { k -> it.optString(k) }.filter { t -> t.isNotEmpty() }.joinToString(", ").take(90)) })
    }

    private fun voiceError(e: Exception) = when {
        e is Brain.Http && (e.code == 429 || "quota" in e.message!!.lowercase()) -> "Giọng trực tuyến hết lượt miễn phí lúc này, lát nữa thử lại"
        e is Brain.Http && "api key" in e.message!!.lowercase() -> "Mã Gemini chưa đúng"
        e is Brain.Http -> "Google chưa cho dùng giọng này: ${e.message!!.take(120)} (${e.code})"
        e is java.io.IOException -> "Mạng đang yếu, chưa tải được giọng"
        else -> "Chưa phát được giọng: ${e.message ?: e.javaClass.simpleName}"
    }

    private fun stamp(f: File) = if (f.exists()) f.lastModified() else 0

    private fun youtube(q: String): JSONArray {
        val key = prefs.get("youtube").ifEmpty { throw Tv.Off("Chưa có mã YouTube") }
        val r = Brain.post("https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=10&regionCode=VN&relevanceLanguage=vi&q=" + URLEncoder.encode(q, "UTF-8"), mapOf("X-Goog-Api-Key" to key), null).getJSONArray("items")
        return JSONArray((0 until r.length()).map { r.getJSONObject(it) }.map { JSONObject().put("id", it.getJSONObject("id").getString("videoId")).put("title", android.text.Html.fromHtml(it.getJSONObject("snippet").getString("title"), 0).toString()).put("by", it.getJSONObject("snippet").getString("channelTitle")) })
    }

    fun youtubeOnTv(q: String) {
        if (q.isEmpty()) return tv.video("")
        if (tv.samsung) return tv.search(q)
        val id = if (prefs.get("youtube").isEmpty()) null else runCatching { youtube(q).getJSONObject(0).getString("id") }.getOrNull()
        if (id != null) tv.video(id) else tv.link(if (tv.linked) "kiwi://youtube?q=" + Uri.encode(q) else "https://www.youtube.com/results?search_query=" + Uri.encode(q))
    }

    fun askPerm(p: String) {
        val perm = PERMS[p] ?: return
        if (p == "files" && Build.VERSION.SDK_INT >= 30) { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }.onFailure { openFirst(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION) }; return }
        requestPermissions(arrayOf(perm), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, grants: IntArray) {
        // Từ chối hai lần thì Android không hỏi nữa, phải bật trong trang thông tin app.
        if (perms.isNotEmpty() && !phone.can(perms[0]) && !shouldShowRequestPermissionRationale(perms[0])) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        emit("state", JSONObject())
    }

    private fun openFirst(vararg actions: String) { actions.any { runCatching { startActivity(Intent(it)) }.isSuccess } }

    @RequiresApi(28)
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val uri = data?.data ?: return
        work {
            runCatching {
                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val k = maxOf(info.size.width, info.size.height) / 1920.0
                    if (k > 1) d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
                }
                (if (picking == "face") prefs.face else prefs.photo).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            }.onFailure { emit("toast", JSONObject().put("t", "Không mở được hình này")) }
            emit("state", JSONObject())
        }
    }

    private fun recStart() {
        if (!phone.can(P.RECORD_AUDIO)) { runOnUiThread { askPerm("mic") }; throw Tv.Off("Cho Kiwi dùng micro trước đã") }
        recStop()
        recorder = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(96000); setAudioSamplingRate(44100); setMaxDuration(20000); setOutputFile(prefs.record.path); prepare(); start()
        }
    }
    private fun recStop() { recorder?.let { r -> runCatching { r.stop() }.onFailure { prefs.record.delete() }; r.release() }; recorder = null }

    override fun onResume() { super.onResume(); if (::web.isInitialized) emit("state", JSONObject()) }
    override fun onStop() { super.onStop(); if (::web.isInitialized) { talk.stop(); recStop(); air.on(false) } }
    override fun onDestroy() {
        super.onDestroy()
        if (::web.isInitialized) { mouth.close(); share?.close(); player?.release(); web.destroy() }
        pool.shutdown()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = web.evaluateJavascript("kiwiBack()") { if (it != "true") finish() }

    companion object {
        private const val HOST = "https://kiwi.local"
        private const val SHARE_PORT = 8080
        private val YT_ID = Regex("[A-Za-z0-9_-]{11}")
        private val PERMS = mapOf("mic" to P.RECORD_AUDIO, "contacts" to P.READ_CONTACTS, "call" to P.CALL_PHONE, "sms" to P.SEND_SMS, "files" to P.READ_EXTERNAL_STORAGE)
        /** Các lệnh giao diện được phép khi máy đang khoá; mở khoá hay không là do từng việc trong Talk quyết định. */
        private val WHEN_LOCKED = setOf("state", "start", "enough", "stop", "ask", "confirm")
        private val LINKS = setOf("https://aistudio.google.com/apikey", "https://console.groq.com/keys")
    }
}

/** Mở bằng nút bên hông: hiện đè lên màn hình khoá và nghe ngay. */
class ListenActivity : KiwiActivity() {
    override val page = "nghe"
    override fun onCreate(b: Bundle?) {
        val allowed = Prefs(this).on("lock")
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(allowed); setTurnScreenOn(allowed) }
        super.onCreate(b)
        if (!allowed && locked()) finish()
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); emit("again", JSONObject()) }
}
