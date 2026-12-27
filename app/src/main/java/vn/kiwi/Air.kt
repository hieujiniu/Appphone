package vn.kiwi

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.concurrent.thread

/** Chuột bay: xoay cổ tay thì con trỏ trên TV chạy theo, đo bằng con quay trong điện thoại. */
class Air(c: Context, private val move: (Int, Int) -> Unit) : SensorEventListener {
    private val sm = c.getSystemService(SensorManager::class.java)
    private var x = 0f; private var y = 0f; private var last = 0L
    @Volatile private var turn = 0

    @Synchronized fun on(yes: Boolean) {
        turn++; sm.unregisterListener(this); x = 0f; y = 0f; last = 0
        if (!yes) return
        if (!sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: throw Tv.Off("Điện thoại này không có con quay"), SensorManager.SENSOR_DELAY_GAME)) throw Tv.Off("Con quay của điện thoại không chạy")
        val me = turn
        thread(isDaemon = true, name = "chuot-bay") {
            runCatching { while (me == turn) { Thread.sleep(40); take()?.let { (a, b) -> move(a, b) } } } // gửi gộp 25 lần mỗi giây, dày hơn thì TV theo không kịp
            synchronized(this) { if (me == turn) on(false) }
        }
    }

    @Synchronized private fun take(): Pair<Int, Int>? { val a = x.toInt(); val b = y.toInt(); x -= a; y -= b; return if (a == 0 && b == 0) null else a to b }

    // shortcut: tính như đang cầm điện thoại ngửa, đầu máy chĩa về TV; cầm dựng đứng thì chiều ngang kém nhạy, muốn đúng mọi thế thì phải tính thêm hướng trọng lực.
    @Synchronized override fun onSensorChanged(e: SensorEvent) {
        if (last > 0) { val s = (e.timestamp - last) / 1e9f * SPEED; x -= e.values[2] * s; y -= e.values[0] * s }
        last = e.timestamp
    }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    companion object { /** Xoay một radian (57 độ) thì con trỏ đi chừng này điểm ảnh. */ private const val SPEED = 2000f }
}
