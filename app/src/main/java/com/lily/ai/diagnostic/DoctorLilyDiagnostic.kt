package com.lily.ai.diagnostic

import android.content.Context
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DoctorLilyDiagnostic {
    private var lastFunction: String = "কোনো ত্রুটি নেই"
    private var lastError: String = "সব ফাংশন স্বাভাবিক আছে।"
    private var lastSolution: String = "কোনো সমাধানের প্রয়োজন নেই।"
    private var lastTime: String = ""

    fun recordError(functionName: String, technicalError: String, solution: String) {
        lastFunction = functionName
        lastError = technicalError
        lastSolution = solution
        lastTime = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
    }

    fun getLastErrorReport(): String {
        return """
ডক্টর লিলি রিপোর্ট ($lastTime):
• কোন ফাংশনে সমস্যা: $lastFunction
• কী সমস্যা হয়েছে: $lastError
• সমাধান করার উপায়: $lastSolution
        """.trimIndent()
    }

    fun saveReportAsNote(context: Context): String {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val file = File(dir, "Lily_Doctor_Report.txt")
        file.writeText(getLastErrorReport(), Charsets.UTF_8)
        return file.absolutePath
    }
}
