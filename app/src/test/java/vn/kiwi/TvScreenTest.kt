package vn.kiwi

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Vẽ thật các màn hình trên TV ra ảnh ở app/build/tv. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class TvScreenTest {
    private fun shot(a: Activity, name: String) {
        val v = a.window.decorView
        v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1920, 1080)
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File("build/tv").mkdirs(); File("build/tv/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun manHinhNhac() {
        val st = TvStore(RuntimeEnvironment.getApplication())
        System.getenv("TV_PHOTO")?.let { File(it).copyTo(st.photo, true) }
        Showing.item = JSONObject().put("id", "a").put("text", "Tới giờ ngủ rồi con ơi").put("who", "Mẹ Diễm").put("secs", 10); Showing.endsAt = System.currentTimeMillis() + 7900
        val c = Robolectric.buildActivity(ReminderActivity::class.java).create().start().resume()
        assertTrue(Showing.visible); shot(c.get(), "nhac")
        assertTrue("phím Back không thoát được", c.get().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))); assertFalse(c.get().isFinishing)
        Showing.item = null; org.robolectric.shadows.ShadowLooper.runUiThreadTasksIncludingDelayedTasks(); assertTrue(c.get().isFinishing)
        c.pause().stop().destroy()
        assertTrue("không có lời nhắc thì đóng ngay", Robolectric.buildActivity(ReminderActivity::class.java).create().get().isFinishing)
    }

    @Test fun manHinhKiwiTv() {
        val st = TvStore(RuntimeEnvironment.getApplication()); val s = "0123456789abcdef0123456789abcdef"
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("kiwi://noi?s=$s"))
        Robolectric.buildActivity(TvActivity::class.java, link).create(); assertNull("trang web lạ mở app thì không được ghép", st.secret)
        val c = Robolectric.buildActivity(TvActivity::class.java).create().start().resume(); shot(c.get(), "chua-noi")
        c.newIntent(link); assertEquals(s, st.secret)
        st.id = AtvId.create(); st.items = JSONArray().put(JSONObject().put("on", true).put("daily", true).put("time", "21:30").put("text", "Tới giờ ngủ rồi con ơi"))
        org.robolectric.shadows.ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS); shot(c.get(), "da-noi")
    }
}
