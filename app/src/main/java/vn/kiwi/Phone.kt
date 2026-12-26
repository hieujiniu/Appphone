package vn.kiwi

import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.ContactsContract.CommonDataKinds.Phone as Tel
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.provider.MediaStore
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipFile

/** Điểm giống nhau giữa tên nói ra và tên trong máy, 0 = không khớp. */
fun match(said: String, name: String): Int {
    val a = plain(said).replace(Regex("[^a-z0-9 ]"), " ").trim()
    val b = plain(name).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    if (a.isEmpty() || b.isEmpty()) return 0
    val exact = if (name.lowercase().contains(said.trim().lowercase())) 5 else 0 // đúng cả dấu thì hơn: "Lan" khác "Lân"
    return when {
        a == b -> 100
        " $b ".contains(" $a ") -> 70 - (b.length - a.length).coerceAtMost(30)
        a.replace(" ", "") == b.replace(" ", "") -> 60
        " $a ".contains(" $b ") && b.length > 3 -> 30
        else -> return 0
    } + exact
}

class Contact(val name: String, val number: String, val id: Long = 0)

/** Những việc Kiwi làm trên chính điện thoại. */
class Phone(private val a: Activity) {
    fun can(p: String) = a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun contact(said: String): Contact? {
        val digits = said.filter { it.isDigit() || it == '+' }
        if (digits.length >= 3 && said.none { it.isLetter() }) return Contact(digits, digits)
        if (!can(android.Manifest.permission.READ_CONTACTS)) return null
        val all = ArrayList<Contact>()
        a.contentResolver.query(Tel.CONTENT_URI, arrayOf(Tel.DISPLAY_NAME, Tel.NUMBER, Tel.CONTACT_ID), null, null, "${Tel.IS_SUPER_PRIMARY} DESC")?.use { while (it.moveToNext()) all += Contact(it.getString(0) ?: "", it.getString(1) ?: "", it.getLong(2)) }
        return all.filter { it.number.isNotBlank() }.maxByOrNull { match(said, it.name) }?.takeIf { match(said, it.name) > 0 }
    }

    /** placeCall chứ không mở màn hình gọi, vì máy đang khoá thì không mở được màn hình của app khác. */
    fun call(number: String) {
        val tel = Uri.fromParts("tel", number, null)
        if (can(android.Manifest.permission.CALL_PHONE)) a.getSystemService(TelecomManager::class.java).placeCall(tel, null) else go(Intent(Intent.ACTION_DIAL, tel))
    }

    /** true = đã gửi luôn, false = mở sẵn tin nhắn để người dùng bấm gửi. */
    fun sms(number: String, text: String): Boolean {
        if (can(android.Manifest.permission.SEND_SMS)) {
            val m = if (Build.VERSION.SDK_INT >= 31) a.getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
            m.sendMultipartTextMessage(number, null, m.divideMessage(text), null, null)
            return true
        }
        go(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", text))
        return false
    }

    /** Zalo không cho app khác gửi thay: mở đúng khung chat, chép sẵn lời nhắn để dán. */
    fun zalo(number: String, text: String) {
        if (text.isNotEmpty()) a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Kiwi", text))
        val chat = Intent(Intent.ACTION_VIEW, Uri.parse("https://zalo.me/" + number.filter { it.isDigit() }))
        try { go(Intent(chat).setPackage(ZALO)) } catch (_: ActivityNotFoundException) { go(chat) }
    }

    /** Dòng "Gọi điện Zalo" mà Zalo tự thêm vào danh bạ máy: mở dòng đó là Zalo gọi luôn. null = người này chưa có dòng đó. */
    fun zaloCall(c: Contact): Intent? {
        if (c.id == 0L) return null
        a.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID, Data.MIMETYPE, Data.DATA2, Data.DATA3), "${Data.CONTACT_ID}=? AND (${RawContacts.ACCOUNT_TYPE} LIKE '%zalo%' OR ${Data.MIMETYPE} LIKE '%zalo%')", arrayOf("${c.id}"), null)?.use {
            while (it.moveToNext()) if (voiceRow(it.getString(1), it.getString(2), it.getString(3)))
                return Intent(Intent.ACTION_VIEW).setDataAndType(ContentUris.withAppendedId(Data.CONTENT_URI, it.getLong(0)), it.getString(1)).setPackage(ZALO)
        }
        return null
    }

    fun app(said: String): Pair<String, Intent>? {
        val pm = a.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
            .maxByOrNull { match(said, it.first) }?.takeIf { match(said, it.first) > 0 }
            ?.let { (label, pkg) -> pm.getLaunchIntentForPackage(pkg)?.let { label to it } }
    }

    fun canFiles() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else can(android.Manifest.permission.READ_EXTERNAL_STORAGE)

    fun files(q: String, where: String) = search(Environment.getExternalStorageDirectory(), q, where)

    fun open(f: File) {
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        go(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(a, a.packageName + ".files", f), type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    fun drive(q: String) {
        try { go(Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.apps.docs").putExtra(SearchManager.QUERY, q)) }
        catch (_: ActivityNotFoundException) { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/drive/search?q=" + Uri.encode(q)))) }
    }

    fun youtube(q: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(if (q.isEmpty()) "https://www.youtube.com/" else "https://www.youtube.com/results?search_query=" + Uri.encode(q))))

    /** Có tên chỗ thì tìm luôn trên bản đồ, hoặc bắt đầu chỉ đường; [mode]: l = xe máy, w = đi bộ, trống = để Maps tự chọn. */
    fun map(q: String, go: Boolean, mode: String) {
        val e = Uri.encode(q)
        val i = if (q.isEmpty()) a.packageManager.getLaunchIntentForPackage(MAPS) else Intent(Intent.ACTION_VIEW, Uri.parse(if (go) "google.navigation:q=$e" + (if (mode in setOf("l", "w")) "&mode=$mode" else "") else "geo:0,0?q=$e")).setPackage(MAPS)
        try { go(i ?: throw ActivityNotFoundException()) }
        catch (_: ActivityNotFoundException) { go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/" + if (go) "dir/?api=1&destination=$e" else "search/?api=1&query=$e"))) }
    }

    fun camera(locked: Boolean) = go(Intent(if (locked) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
    fun go(i: Intent) = a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    companion object {
        val READABLE = setOf("txt", "docx")
        private const val ZALO = "com.zing.zalo"
        /** Zalo không công bố tên các loại dòng, nên dò theo chữ: phải là gọi, không phải gọi video hay nhắn tin. */
        fun voiceRow(vararg t: String?) = plain(t.joinToString(" ")).let { Regex("call|voice|voip|\\bgoi\\b").containsMatchIn(it) && "video" !in it }
        private const val MAPS = "com.google.android.apps.maps"

        fun source(path: String) = when { path.contains("/zalo", true) -> "Zalo"; path.contains("/download", true) -> "Tải về"; path.contains("drive", true) -> "Drive"; else -> "Trong máy" }

        /** File có đủ các từ trong tên, mới nhất trước. */
        fun search(root: File, q: String, where: String): List<File> {
            val need = plain(q).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            return root.walkTopDown().maxDepth(9).onEnter { it == root || !it.name.startsWith(".") && it.path != root.path + "/Android" }
                .filter { f -> f.isFile && !f.name.startsWith(".") && plain(f.name).let { n -> need.all { it in n } } && (where != "zalo" || source(f.path.removePrefix(root.path)) == "Zalo") }
                .sortedByDescending { it.lastModified() }.take(40).toList()
        }

        /** Chữ trong file để đọc thành tiếng; null nếu loại file này chưa đọc được. */
        fun read(f: File): String? = when (f.extension.lowercase()) {
            "txt" -> f.inputStream().use { String(it.readNBytesCompat(200_000)) }
            "docx" -> ZipFile(f).use { z ->
                val xml = z.getInputStream(z.getEntry("word/document.xml") ?: return null).use { String(it.readNBytesCompat(3_000_000)) }
                xml.replace(Regex("</w:p>|<w:br[^>]*/>"), "\n").replace(Regex("<[^>]+>"), "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&").trim()
            }
            else -> null
        }

        private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream(); val b = ByteArray(16384)
            while (out.size() < max) { val r = read(b, 0, minOf(b.size, max - out.size())); if (r < 0) break; out.write(b, 0, r) }
            return out.toByteArray()
        }
    }
}
