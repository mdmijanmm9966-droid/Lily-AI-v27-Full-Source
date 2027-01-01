package com.lily.ai.gallery

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.security.MessageDigest
import java.util.Calendar

data class GalleryImage(
    val id: Long,
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val relativePath: String
)

/**
 * ৫. হুবহু ডুপ্লিকেট ছবি খোঁজা (বড় সাইজের ১টি রেখে ছোটগুলো বাছাই)
 * ৬. শুধু আজকের স্ক্রিনশট বাছাই
 * ৭. ডিলিটের আগে কনফার্মেশন ও Trash (রিসাইকেল বিন)-এ পাঠানো
 */
class LilyGalleryCleaner(private val context: Context) {

    /**
     * গ্যালারিতে হুবহু এক ছবির কপি খুঁজে সবচেয়ে বড় সাইজের ১টি বাদে
     * বাকি ছোট কপিগুলোর লিস্ট রিটার্ন করে।
     */
    fun findExactDuplicatesToTrash(): List<GalleryImage> {
        val allImages = queryAllImages()
        val hashGroups = mutableMapOf<String, MutableList<GalleryImage>>()

        for (img in allImages) {
            val hash = computeSha256(img.uri) ?: continue
            hashGroups.getOrPut(hash) { mutableListOf() }.add(img)
        }

        val toDelete = mutableListOf<GalleryImage>()
        for ((_, group) in hashGroups) {
            if (group.size > 1) {
                // সবচেয়ে বড় সাইজের ছবিটা প্রথমে রেখে বাকিগুলো ডিলিটের লিস্টে নেওয়া
                val sorted = group.sortedByDescending { it.sizeBytes }
                toDelete.addAll(sorted.drop(1))
            }
        }
        return toDelete
    }

    /**
     * শুধু আজকের তারিখে তোলা স্ক্রিনশটগুলো খুঁজে বের করে।
     */
    fun findTodaysScreenshots(): List<GalleryImage> {
        val startOfTodaySec = getStartOfTodaySeconds()
        return queryAllImages().filter { img ->
            val pathLower = img.relativePath.lowercase()
            val nameLower = img.name.lowercase()
            val isScreenshot = pathLower.contains("screenshot") || nameLower.contains("screenshot")
            isScreenshot && img.dateAddedSec >= startOfTodaySec
        }
    }

    /**
     * ইউজারের "হ্যাঁ" পাওয়ার পর ছবিগুলো পার্মানেন্টলি ডিলিট না করে
     * ফোনের Trash / Bin (ডিলিট ফাইল)-এ পাঠানোর রিকোয়েস্ট তৈরি করে।
     */
    fun createTrashRequestIntent(images: List<GalleryImage>): IntentSender? {
        if (images.isEmpty()) return null
        val uris = images.map { it.uri }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender
        } else {
            null
        }
    }

    private fun queryAllImages(): List<GalleryImage> {
        val list = mutableListOf<GalleryImage>()
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.RELATIVE_PATH
        )

        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                list.add(
                    GalleryImage(
                        id = id,
                        uri = uri,
                        name = cursor.getString(nameCol) ?: "unknown",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        relativePath = cursor.getString(pathCol) ?: ""
                    )
                )
            }
        }
        return list
    }

    private fun computeSha256(uri: Uri): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(8192)
                var read = input.read(buffer)
                while (read != -1) {
                    digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun getStartOfTodaySeconds(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis / 1000L
    }
}
