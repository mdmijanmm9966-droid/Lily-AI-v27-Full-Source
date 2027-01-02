package com.lily.ai.gallery

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.lily.ai.diagnostic.DoctorLilyDiagnostic
import java.util.Calendar

object LilyGalleryCleaner {

    /**
     * আজকের তোলা স্ক্রিনশটগুলোর URI খুঁজে বের করে।
     */
    fun getTodayScreenshots(context: Context): List<Uri> {
        val uris = mutableListOf<Uri>()
        try {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startOfDaySec = cal.timeInMillis / 1000L

            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.DATE_ADDED
            )
            val selection = "${MediaStore.Images.Media.DATE_ADDED} >= ?"
            val selectionArgs = arrayOf(startOfDaySec.toString())

            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: ""
                    val path = cursor.getString(pathCol) ?: ""
                    if (name.contains("screenshot", ignoreCase = true) || path.contains("screenshot", ignoreCase = true)) {
                        uris.add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id))
                    }
                }
            }
        } catch (e: Exception) {
            DoctorLilyDiagnostic.recordError(
                "LilyGalleryCleaner.getTodayScreenshots",
                e.localizedMessage ?: e.toString(),
                "অ্যাপের Settings থেকে Photos/Storage পারমিশন Allow করে দিন।"
            )
        }
        return uris
    }

    /**
     * Android 11+ এ নিরাপদভাবে Trash-এ পাঠানোর জন্য পারমিশন পপআপ চালু করে।
     */
    fun moveToTrash(activity: Activity, uris: List<Uri>, requestCode: Int = 9001): String {
        if (uris.isEmpty()) return "আজকের কোনো স্ক্রিনশট বা ডিলিট করার মতো ছবি পাওয়া যায়নি।"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent = MediaStore.createTrashRequest(activity.contentResolver, uris, true)
                activity.startIntentSenderForResult(pendingIntent.intentSender, requestCode, null, 0, 0, 0)
                "মোট ${uris.size} টি ছবি/স্ক্রিনশট Trash-এ পাঠানোর অনুমতি চাওয়া হয়েছে।"
            } else {
                var deleted = 0
                uris.forEach { uri ->
                    if (activity.contentResolver.delete(uri, null, null) > 0) deleted++
                }
                "মোট $deleted টি ছবি ডিলিট করা হয়েছে।"
            }
        } catch (e: Exception) {
            val err = e.localizedMessage ?: e.toString()
            DoctorLilyDiagnostic.recordError("LilyGalleryCleaner.moveToTrash", err, "ফোনের Storage/Media পারমিশন চেক করুন।")
            "ডিলিট করা যায়নি: $err"
        }
    }
}
