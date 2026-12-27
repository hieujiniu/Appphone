package vn.kiwi

import android.app.Activity
import android.content.Intent
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import kotlin.math.ceil

const val INK = 0xFFF6EACB.toInt()
const val MUTE = 0xFFBBA66F.toInt()
const val GOLD = 0xFFF3DD98.toInt()
const val DARK = 0xFF0A0907.toInt()
private val METAL = intArrayOf(0xFFB98E37.toInt(), 0xFFEBCF80.toInt(), 0xFFFFF6D0.toInt(), 0xFFDDB650.toInt(), 0xFFB88C33.toInt(), 0xFFF3DD98.toInt())

private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
private fun Context.text(s: String, size: Int, color: Int = INK, font: String = "Regular") = TextView(this).apply {
    text = s; textSize = size.toFloat(); setTextColor(color); includeFontPadding = false; setLineSpacing(0f, 1.15f)
    typeface = Typeface.createFromAsset(assets, "ui/fonts/$font.ttf")
}

/** Màn hình Kiwi trên TV: cho biết đã nối điện thoại chưa và lời hẹn nào sắp tới. */
class TvActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private var started = false
    private var shown = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        TvService.start(this)
        route(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); route(i) }
    override fun onStart() { super.onStart(); started = true; refresh.run() }
    override fun onStop() { super.onStop(); started = false; h.removeCallbacks(refresh) }

    private fun route(i: Intent) {
        val u = i.data ?: return
        when (u.host) {
            // Chỉ nhận khi Kiwi đang mở sẵn trên TV, để trang web lạ trên TV không tự ghép được.
            "noi" -> if (started) u.getQueryParameter("s")?.takeIf { Regex("[0-9a-f]{32}").matches(it) }?.let { TvStore(this).secret = it; draw() }
            "youtube" -> { youtube(u.getQueryParameter("q") ?: ""); finish() }
        }
    }

    // YouTube trên TV không công bố cách mở thẳng trang tìm kiếm, nên thử lần lượt các cách mà app nhận.
    private fun youtube(q: String) {
        val e = Uri.encode(q)
        listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$e")).setPackage(YT),
            Intent(Intent.ACTION_VIEW, Uri.parse("youtube://search?query=$e")).setPackage(YT),
            Intent(Intent.ACTION_SEARCH).setPackage(YT).putExtra("query", q),
            Intent("android.search.action.GLOBAL_SEARCH").putExtra("query", "$q youtube"),
            packageManager.getLeanbackLaunchIntentForPackage(YT),
        ).any { it != null && runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    private val refresh = object : Runnable { override fun run() { draw(); h.removeCallbacks(this); h.postDelayed(this, 2000) } }

    private fun draw() {
        val st = TvStore(this)
        val linked = st.secret != null && st.id != null
        val soon = Schedule.list(st.items).filter { it.optBoolean("on") }
        val sig = "$linked ${myIp()} $soon"
        if (sig == shown) return
        shown = sig
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        fun add(v: View, top: Int) = col.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) })
        add(text("Kiwi TV", 40, GOLD, "Bold"), 0)
        if (linked) {
            add(text("Dạ, con đã nối với điện thoại rồi ạ.", 22), 14)
            if (soon.isEmpty()) add(text("Chưa có lời hẹn nào. Mở Kiwi trên điện thoại, vào Hẹn giờ để đặt.", 18, MUTE), 10)
            soon.take(4).forEach { i ->
                val time = if (i.optBoolean("daily")) i.optString("time") else java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(i.optLong("at"))
                add(text("$time   ${i.optString("text")}", 22, INK, "Medium"), 16)
            }
        } else {
            add(text("Còn một bước để nối với điện thoại:", 22), 14)
            listOf("Để màn hình này mở", "Trên điện thoại, mở Kiwi, vào TV rồi chọn Kết nối TV", "Nhập mã 6 ký tự hiện trên TV vào điện thoại").forEachIndexed { n, s ->
                add(text("${n + 1}.  $s", 22, INK, "Medium"), 16)
            }
        }
        add(text("Địa chỉ TV: ${myIp() ?: "chưa có mạng"}", 15, MUTE), 26)
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(DARK); setPadding(dp(56), dp(36), dp(56), dp(36)) }
        row.addView(ImageView(this).apply { setImageResource(R.drawable.kiwi) }, dp(250), dp(250))
        row.addView(col, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { leftMargin = dp(48) })
        setContentView(row)
    }

    companion object { private const val YT = "com.google.android.youtube.tv" }
}

/** Vòng vàng thu dần theo số giây còn lại. */
private class Ring(c: Context) : View(c) {
    var part = 1f
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    override fun onDraw(c: Canvas) {
        val w = width * .055f
        p.strokeWidth = w
        val r = RectF(w / 2, w / 2, width - w / 2, height - w / 2)
        p.shader = null; p.color = 0xFF2A2110.toInt(); c.drawArc(r, 0f, 360f, false, p)
        p.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), METAL, null, Shader.TileMode.CLAMP)
        c.drawArc(r, -90f, 360f * part, false, p)
    }
}

/** Màn hình nhắc: hình lớn, lời nhắc và vòng đếm ngược. TV Android hiện thẳng, còn cho TV Samsung thì điện thoại vẽ thành video. */
class Board(c: Context, photo: File, item: JSONObject) : FrameLayout(c) {
    private val total = Schedule.secs(item) * 1000f
    private val ring = Ring(c)
    private val num = c.text("", 48, 0xFFFFF6D0.toInt(), "SemiBold").apply { gravity = Gravity.CENTER }

    init {
        val dp = c::dp
        setBackgroundColor(DARK)
        val pic = BitmapFactory.decodeFile(photo.path)
        addView(ImageView(c).apply { scaleType = when { pic == null -> ImageView.ScaleType.CENTER; pic.height > pic.width -> ImageView.ScaleType.FIT_CENTER /* hình dọc mà cắt thì mất mặt */; else -> ImageView.ScaleType.CENTER_CROP }; if (pic != null) setImageBitmap(pic) else setImageResource(R.drawable.kiwi) }, MATCH_PARENT, MATCH_PARENT)
        addView(View(c).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, 0xE00A0907.toInt(), DARK)) }, LayoutParams(MATCH_PARENT, dp(260), Gravity.BOTTOM))
        val row = LinearLayout(c).apply { gravity = Gravity.BOTTOM; setPadding(dp(40), 0, dp(40), dp(32)) }
        val words = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        words.addView(c.text(item.optString("who").ifEmpty { "Kiwi" } + " đang nói", 18, GOLD, "Medium"))
        words.addView(c.text(item.optString("text"), if (item.optString("text").length > 40) 34 else 46, 0xFFFFF8E1.toInt(), "Bold").apply { maxLines = 3 }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        row.addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dp(32) })
        val dial = FrameLayout(c).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xE60A0907.toInt()) } }
        dial.addView(ring, MATCH_PARENT, MATCH_PARENT)
        dial.addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            addView(c.text("Tắt sau", 14, MUTE).apply { gravity = Gravity.CENTER }); addView(num); addView(c.text("giây", 14, MUTE).apply { gravity = Gravity.CENTER })
        }, MATCH_PARENT, MATCH_PARENT)
        row.addView(dial, dp(128), dp(128))
        addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
    }

    /** Còn [ms] mili giây nữa TV tắt. */
    fun left(ms: Long) { num.text = ceil(ms / 1000.0).toInt().toString(); ring.part = ms / total }
}

/** Hiện màn hình nhắc trên TV Android, giọng nói lặp lại tới lúc tắt TV. */
class ReminderActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private lateinit var board: Board

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val item = Showing.item ?: return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val st = TvStore(this)
        board = Board(this, st.photo, item)
        setContentView(board)
        tick.run()
        speak(st, item.optString("id"))
    }

    private fun speak(st: TvStore, id: String) {
        val f = st.voice(id).takeIf { it.exists() } ?: return
        val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        // Giành loa để YouTube đang mở tự dừng.
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attr).build().also { getSystemService(AudioManager::class.java).requestAudioFocus(it) }
        player = runCatching { MediaPlayer().apply { setAudioAttributes(attr); setDataSource(f.path); isLooping = true; prepare(); start() } }.getOrNull()
    }

    private val tick = object : Runnable {
        override fun run() {
            val i = Showing.item ?: return finish()
            board.left(if (Showing.endsAt == 0L) Schedule.secs(i) * 1000L else (Showing.endsAt - System.currentTimeMillis()).coerceAtLeast(0))
            h.postDelayed(this, 50)
        }
    }

    // Nuốt mọi phím để không bấm Back thoát được; nút Home vẫn thoát nhưng TV vẫn tắt đúng giờ.
    override fun dispatchKeyEvent(e: KeyEvent) = e.keyCode !in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN) || super.dispatchKeyEvent(e)
    override fun onResume() { super.onResume(); Showing.visible = true }
    override fun onStop() { super.onStop(); Showing.visible = false }
    override fun onDestroy() {
        h.removeCallbacks(tick); player?.release()
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        super.onDestroy()
    }
}
