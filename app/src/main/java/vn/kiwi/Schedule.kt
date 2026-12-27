package vn.kiwi

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Lời hẹn: {id, text, secs, on, daily, time:"21:30"} nếu lặp hằng ngày,
 * hoặc {id, text, secs, on, daily:false, at:<mốc thời gian ms>} nếu một lần.
 */
object Schedule {
    fun list(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }

    /** Lời hẹn đầu tiên rơi vào khoảng (from, to]. */
    fun due(items: JSONArray, from: Long, to: Long): JSONObject? = list(items).firstOrNull { i ->
        i.optBoolean("on") && (if (i.optBoolean("daily")) atClock(i.optString("time"), to) else i.optLong("at")).let { it != null && it > from && it <= to }
    }

    /** Giờ gần nhất sau [now] trong các lời hẹn đang bật, null nếu không có. */
    fun soonest(items: JSONArray, now: Long): Long? = list(items).filter { it.optBoolean("on") }
        .mapNotNull { i -> if (i.optBoolean("daily")) next(i.optString("time"), now) else i.optLong("at").takeIf { it > now } }.minOrNull()

    fun secs(i: JSONObject) = i.optInt("secs", 10).coerceIn(5, 600)

    /** Mốc HH:mm trong ngày của [day], null nếu giờ sai. */
    fun atClock(time: String, day: Long): Long? {
        val m = Regex("([01]?\\d|2[0-3]):([0-5]\\d)").matchEntire(time) ?: return null
        return Calendar.getInstance().apply {
            timeInMillis = day
            set(Calendar.HOUR_OF_DAY, m.groupValues[1].toInt()); set(Calendar.MINUTE, m.groupValues[2].toInt())
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Lần tới đồng hồ chỉ HH:mm, tính từ [now]. */
    fun next(time: String, now: Long): Long? = atClock(time, now)?.let { t ->
        if (t > now) t else Calendar.getInstance().apply { timeInMillis = t; add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
    }
}
