package com.lily.assistant

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val SB_TOTAL_PAGES = 60

private class SbPageTheme(
    val top: Color, val bottom: Color, val ink: Color, val accent: Color, val ornament: String
)

// ৬টা ডিজাইন ঘুরে ঘুরে ৬০ পাতায় বসে
private val sbThemes = listOf(
    SbPageTheme(Color(0xFFFFF8E7), Color(0xFFF6E7C1), Color(0xFF3B2A1A), Color(0xFFB8860B), "❦"),
    SbPageTheme(Color(0xFFFFEFF3), Color(0xFFF8D7E2), Color(0xFF4A1F33), Color(0xFFC2185B), "❀"),
    SbPageTheme(Color(0xFFEAF6F1), Color(0xFFCDE9DD), Color(0xFF1B3A2E), Color(0xFF2E7D5B), "✿"),
    SbPageTheme(Color(0xFFEEF0FF), Color(0xFFD5D9F7), Color(0xFF24285A), Color(0xFF5C6BC0), "✦"),
    SbPageTheme(Color(0xFFFFF1E6), Color(0xFFFAD9BD), Color(0xFF4A2A12), Color(0xFFE65100), "❁"),
    SbPageTheme(Color(0xFFF3EAFB), Color(0xFFDFCBF3), Color(0xFF331B4D), Color(0xFF8E44AD), "✧"),
)

private fun sbBn(n: Int): String {
    val d = "০১২৩৪৫৬৭৮৯"
    return n.toString().map { d[it - '0'] }.joinToString("")
}

/**
 * শায়রি/কবিতার বই: ৬০ পাতা, প্রতি পাতায় আলাদা ডিজাইন।
 * লেখা ফোনেই (SharedPreferences) নিজে নিজে সেভ হয়।
 * পাতা উল্টাতে ডানে-বামে সোয়াইপ করুন অথবা নিচের বোতাম চাপুন।
 */
@Composable
fun ShayariBook(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("lily_shayari_book", Context.MODE_PRIVATE) }
    var page by remember { mutableStateOf(prefs.getInt("last_page", 0).coerceIn(0, SB_TOTAL_PAGES - 1)) }
    var drag by remember { mutableStateOf(0f) }
    val theme = sbThemes[page % sbThemes.size]

    fun goTo(p: Int) {
        page = p.coerceIn(0, SB_TOTAL_PAGES - 1)
        prefs.edit().putInt("last_page", page).apply()
    }

    var title by remember(page) { mutableStateOf(prefs.getString("t_$page", "") ?: "") }
    var body by remember(page) { mutableStateOf(prefs.getString("b_$page", "") ?: "") }

    val lineH = 30.sp
    val lineHPx = with(LocalDensity.current) { lineH.toPx() }
    val onePx = with(LocalDensity.current) { 1.dp.toPx() }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF2B1B12)).imePadding()
            .pointerInput(page) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (drag > 140) goTo(page - 1) else if (drag < -140) goTo(page + 1)
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f }
                ) { _, d -> drag += d }
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText("📖 আমার শায়রি", style = TextStyle(color = Color(0xFFFFE8C2), fontSize = 18.sp, fontWeight = FontWeight.Bold))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF4A3426)).clickable { onClose() }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                BasicText("✕ বন্ধ", style = TextStyle(color = Color.White, fontSize = 14.sp))
            }
        }

        // পাতা
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Brush.verticalGradient(listOf(theme.top, theme.bottom)))
                .border(3.dp, theme.accent, RoundedCornerShape(18.dp))
                .padding(7.dp)
                .border(1.dp, theme.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(14.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(theme.ornament, style = TextStyle(color = theme.accent, fontSize = 24.sp))
                    Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        BasicTextField(
                            value = title,
                            onValueChange = { title = it; prefs.edit().putString("t_$page", it).apply() },
                            singleLine = true,
                            textStyle = TextStyle(color = theme.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                            cursorBrush = SolidColor(theme.accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.Center) {
                                    if (title.isEmpty()) BasicText("শিরোনাম", style = TextStyle(color = theme.ink.copy(alpha = 0.35f), fontSize = 22.sp, fontWeight = FontWeight.Bold))
                                    inner()
                                }
                            }
                        )
                    }
                    BasicText(theme.ornament, style = TextStyle(color = theme.accent, fontSize = 24.sp))
                }
                Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().heightIn(min = 2.dp).background(theme.accent.copy(alpha = 0.6f)).padding(vertical = 0.5.dp))

                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    BasicTextField(
                        value = body,
                        onValueChange = { body = it; prefs.edit().putString("b_$page", it).apply() },
                        textStyle = TextStyle(color = theme.ink, fontSize = 18.sp, lineHeight = lineH),
                        cursorBrush = SolidColor(theme.accent),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 380.dp).drawBehind {
                            var y = lineHPx
                            while (y < size.height) {
                                drawLine(theme.accent.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), onePx)
                                y += lineHPx
                            }
                        },
                        decorationBox = { inner ->
                            Box {
                                if (body.isEmpty()) BasicText("এখানে তোমার শায়রি বা কবিতা লেখো...", style = TextStyle(color = theme.ink.copy(alpha = 0.35f), fontSize = 18.sp, lineHeight = lineH))
                                inner()
                            }
                        }
                    )
                }

                BasicText(
                    "— ${sbBn(page + 1)} —",
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = TextStyle(color = theme.accent, fontSize = 14.sp, textAlign = TextAlign.Center)
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            SbNavBtn("◀ আগের", page > 0, Modifier.weight(1f)) { goTo(page - 1) }
            BasicText("${sbBn(page + 1)} / ${sbBn(SB_TOTAL_PAGES)}", style = TextStyle(color = Color(0xFFFFE8C2), fontSize = 15.sp))
            SbNavBtn("পরের ▶", page < SB_TOTAL_PAGES - 1, Modifier.weight(1f)) { goTo(page + 1) }
        }
    }
}

@Composable
private fun SbNavBtn(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Color(0xFF8E5B3C) else Color(0xFF4A3426))
            .clickable(enabled = enabled) { onClick() }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(label, style = TextStyle(color = Color.White.copy(alpha = if (enabled) 1f else 0.4f), fontSize = 15.sp))
    }
}
