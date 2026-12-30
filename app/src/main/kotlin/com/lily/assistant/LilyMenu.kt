package com.lily.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * "Hi, I'm Lili" লেখার পাশে বসান। ৩ ডটে ট্যাপ করলে ব্যানার খোলে:
 *   📷 ক্যামেরা কিট   |   📖 শায়রির বই
 *
 * ব্যবহার: LilyMenuDots(apiKey = { আপনার Gemini key })
 */
@Composable
fun LilyMenuDots(apiKey: () -> String, modifier: Modifier = Modifier) {
    // 0 = বন্ধ, 1 = ব্যানার, 2 = ক্যামেরা, 3 = বই
    var screen by remember { mutableStateOf(0) }
    var plusKind by remember { mutableStateOf("auto") }

    Box(
        modifier.size(44.dp).clip(CircleShape).background(Color(0x33FFFFFF))
            .clickable { screen = 1 },
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            repeat(3) { Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White)) }
        }
    }

    val full = DialogProperties(usePlatformDefaultWidth = false)

    when (screen) {
        1 -> Dialog(onDismissRequest = { screen = 0 }, properties = full) {
            LmBanner(
                onCamera = { screen = 2 },
                onBook = { screen = 3 },
                onClose = { screen = 0 },
                onPlus = { plusKind = it; screen = 4 }
            )
        }
        2 -> Dialog(onDismissRequest = { screen = 1 }, properties = full) {
            Box(Modifier.fillMaxSize()) { LilyCameraScreen(apiKey = apiKey(), onClose = { screen = 1 }) }
        }
        3 -> Dialog(onDismissRequest = { screen = 1 }, properties = full) {
            Box(Modifier.fillMaxSize()) { ShayariBook(onClose = { screen = 1 }) }
        }
        4 -> Dialog(onDismissRequest = { screen = 1 }, properties = full) {
            Box(Modifier.fillMaxSize()) {
                if (plusKind in listOf("browser", "queue", "perm", "newsalert", "gmail", "codex"))
                    LilyPlus2Screen(plusKind) { screen = 1 }
                else LilyPlusScreen(plusKind) { screen = 1 }
            }
        }
    }
}

@Composable
private fun LmBanner(onCamera: () -> Unit, onBook: () -> Unit, onClose: () -> Unit, onPlus: (String) -> Unit = {}) {
    Column(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)).background(Color(0xFF1B1235)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BasicText(
            "Lily টুলস",
            style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LmTile("📷", "ক্যামেরা কিট", "ছবি তুলে ডিজাইন আইডিয়া", Modifier.weight(1f), onCamera)
            LmTile("📖", "শায়রির বই", "৬০ পাতা, নিজের লেখা", Modifier.weight(1f), onBook)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LmTile("🤖", "Auto Mode", "বড় কাজ ধাপে ধাপে", Modifier.weight(1f)) { onPlus("auto") }
            LmTile("⬇", "Download", "লিংক থেকে ডাউনলোড", Modifier.weight(1f)) { onPlus("download") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LmTile("🛍", "Product Price", "দাম খোঁজা", Modifier.weight(1f)) { onPlus("product") }
            LmTile("🖼", "Background", "ছবি বদলাও", Modifier.weight(1f)) { onPlus("bg") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LmTile("🌐", "Lily Browser", "ক্লিক-বাই-টেক্সট", Modifier.weight(1f)) { onPlus("browser") }
            LmTile("📋", "Task Queue", "checkpoint সহ", Modifier.weight(1f)) { onPlus("queue") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LmTile("🔐", "Permission/PIN", "নিরাপত্তা", Modifier.weight(1f)) { onPlus("perm") }
            LmTile("📰", "News Alert", "breaking নিয়ম", Modifier.weight(1f)) { onPlus("newsalert") }
            LmTile("📧", "Gmail", "মেইল চেক ও ডিলিট", Modifier.weight(1f)) { onPlus("gmail") }
            LmTile("💻", "Coding Expert", "A-Z চেক, Preview, ZIP", Modifier.weight(1f)) { onPlus("codex") }
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF3A2D5E))
                .clickable { onClose() }.padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText("বন্ধ করো", style = TextStyle(color = Color.White, fontSize = 15.sp))
        }
    }
}

@Composable
private fun LmTile(icon: String, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF8E7CF3))
            .clickable { onClick() }.padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BasicText(icon, style = TextStyle(fontSize = 34.sp))
        BasicText(title, style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        BasicText(sub, style = TextStyle(color = Color(0xFFEDE9FF), fontSize = 12.sp, textAlign = TextAlign.Center))
    }
}
