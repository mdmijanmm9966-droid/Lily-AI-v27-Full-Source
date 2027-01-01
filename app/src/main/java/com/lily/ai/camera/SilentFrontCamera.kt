package com.lily.ai.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * স্ক্রিনে প্রিভিউ না দেখিয়ে ও কোনো ছবি/ভিডিও জমা না রেখে
 * শুধু প্রয়োজনের মুহূর্তে সামনের ক্যামেরা দিয়ে ১টি ফ্রেম নেওয়ার সিস্টেম।
 */
class SilentFrontCamera(private val context: Context) {

    private val executor = Executors.newSingleThreadExecutor()

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * অনুমতি নিয়ে সামনের ক্যামেরা চালু করে ১টি ছবি (Bitmap) নেয় এবং
     * কাজ শেষ হওয়া মাত্রই ক্যামেরা বন্ধ করে দেয় (ফোনে সেভ করে না)।
     */
    fun captureSingleFrameSilently(
        lifecycleOwner: LifecycleOwner,
        onFrameCaptured: (Bitmap) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasCameraPermission()) {
            onError("মিজান বস, দেখার জন্য আগে ক্যামেরার অনুমতি দিতে হবে।")
            return
        }

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                val selector = CameraSelector.DEFAULT_FRONT_CAMERA

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                var captured = false
                imageAnalysis.setAnalyzer(executor) { imageProxy ->
                    if (!captured) {
                        captured = true
                        val bitmap = imageProxyToBitmap(imageProxy)
                        imageProxy.close()

                        // কাজ শেষে সাথে সাথে ক্যামেরা বন্ধ করে দেওয়া
                        ContextCompat.getMainExecutor(context).execute {
                            cameraProvider.unbindAll()
                            if (bitmap != null) {
                                onFrameCaptured(bitmap)
                            } else {
                                onError("ক্যামেরা থেকে ছবিটা ঠিকমতো পড়া যায়নি।")
                            }
                        }
                    } else {
                        imageProxy.close()
                    }
                }

                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, imageAnalysis)
            } catch (e: Exception) {
                onError("ক্যামেরা চালু করতে সমস্যা হয়েছে: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun imageProxyToBitmap(image: androidx.camera.core.ImageProxy): Bitmap? {
        return try {
            val yBuffer = image.planes[0].buffer
            val uBuffer = image.planes[1].buffer
            val vBuffer = image.planes[2].buffer

            val ySize = yBuffer.remaining()
            val uSize = uBuffer.remaining()
            val vSize = vBuffer.remaining()

            val nv21 = ByteArray(ySize + uSize + vSize)
            yBuffer.get(nv21, 0, ySize)
            vBuffer.get(nv21, ySize, vSize)
            uBuffer.get(nv21, ySize + vSize, uSize)

            val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
            val out = ByteArrayOutputStream()
            yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 70, out)
            val bytes = out.toByteArray()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
