package com.lily.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Purple = Color(0xFF9B7BFF)
private val Violet = Color(0xFF6B4FE0)
private val CardBg = Color(0xCC15132F)
private val Line = Color(0x33FFFFFF)
private val Muted = Color(0xB3FFFFFF)

private enum class Tab { HOME, CHAT, MOODS, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onStart() { super.onStart(); Bubble.appVisible = true; Bubble.sync(this) }
    override fun onStop() { super.onStop(); Bubble.appVisible = false; Bubble.sync(this); MemoryStore.save(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppState.autoStarted = false
        AppState.mood.value = Prefs.mood(this)
        MemoryStore.restore(this)
        UpdateManager.check(this, false)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Purple, secondary = Color(0xFFD16BFF), onPrimary = Color.White)) {
                LiliApp()
            }
        }
    }
}

// ───────────────────────────── shared helpers ─────────────────────────────

/** The typed chat is shared by the Home ask box and the Chat tab. */
object ChatBus { val busy = MutableStateFlow(false) }

fun sendTyped(ctx: Context, scope: CoroutineScope, text: String) {
    val t = text.trim()
    if (t.isEmpty() || ChatBus.busy.value) return
    val messages = AppState.messages
    if (!Prefs.hasAnyChatKey(ctx)) { messages.add(Msg("model", "⚠ আগে Settings-এ যেকোনো একটি Chat API key দাও।")); return }
    Assistant.resetLive()
    messages.add(Msg("user", t))
    ChatBus.busy.value = true
    val history = messages
        .filter { !it.text.startsWith("⚠") }
        .dropWhile { it.role != "user" }
        .map { it.role to it.text }
    val model = Prefs.textModel(ctx)
    val system = Prefs.systemPrompt(ctx)
    scope.launch {
        val reply = try {
            withContext(Dispatchers.IO) { ApiProviders.chatDual(ctx, system, history) }
        } catch (e: Exception) { "⚠ ${e.message}" }
        messages.add(Msg("model", reply))
        ChatBus.busy.value = false
    }
}

fun pickMood(ctx: Context, id: String) {
    if (id == AppState.mood.value) return
    Prefs.setMood(ctx, id)
    AppState.mood.value = id
    // The mood is part of the setup message, so a running conversation is restarted to use it.
    val m = AppState.mode.value
    if (m == Mode.ACTIVE || m == Mode.CONNECTING) { Assistant.stop(); Assistant.start(ctx); LilyMicYield.watch(ctx) }
}

@Composable
fun rememberBegin(): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) Assistant.start(ctx)
        else AppState.status.value = "⚠ মাইকের অনুমতি ছাড়া ভয়েস চলবে না"
    }
    return remember {
        val f: () -> Unit = {
            val need = buildList {
                add(Manifest.permission.RECORD_AUDIO); add(Manifest.permission.CALL_PHONE)
                add(Manifest.permission.READ_CONTACTS); add(Manifest.permission.ACCESS_FINE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (need.isEmpty()) Assistant.start(ctx) else launcher.launch(need.toTypedArray())
        }
        f
    }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    var m = modifier.fillMaxWidth().clip(shape).background(CardBg).border(1.dp, Line, shape)
    if (onClick != null) m = m.clickable { onClick() }
    Column(m.padding(14.dp), content = content)
}

// ───────────────────────────── root ─────────────────────────────

@Composable
fun LiliApp() {
    val ctx = LocalContext.current
    val savedAppPinHash = remember { Prefs.get(ctx, "app_pin_hash", "") }
    var appUnlocked by remember { mutableStateOf(savedAppPinHash.isBlank()) }
    var appPinInput by remember { mutableStateOf("") }
    var appPinErr by remember { mutableStateOf("") }
    if (!appUnlocked) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF0B0A1E)).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("🔐 Lily AI লক করা আছে", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = appPinInput,
                onValueChange = { appPinInput = it.filter(Char::isDigit).take(6) },
                label = { Text("তোমার PIN দাও") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (appPinErr.isNotBlank()) Text(appPinErr, color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                val h = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(appPinInput.toByteArray()).joinToString("") { "%02x".format(it) }
                if (h == savedAppPinHash) { appUnlocked = true; appPinErr = "" }
                else { appPinErr = "❌ ভুল PIN, আবার চেষ্টা করো" }
            }, modifier = Modifier.fillMaxWidth()) { Text("আনলক করো") }
        }
        return
    }
    var tab by remember { mutableStateOf(Tab.HOME) }
    val begin = rememberBegin()
    var admin by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf("") }
    val panelReq = AppState.openPanel.value
    LaunchedEffect(Unit) { TaskBox.resume(ctx) }   // unfinished Task Box jobs go on
    LaunchedEffect(panelReq) { if (panelReq.isNotEmpty()) { panel = panelReq; AppState.openPanel.value = "" } }

    // The listening starts by itself every time the app is opened.
    LaunchedEffect(Unit) {
        if (!AppState.autoStarted) {
            AppState.autoStarted = true
            if (Prefs.autoListen(ctx) && AppState.mode.value == Mode.IDLE) begin()
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B0A1E))) {
        val bgTick by AppState.bgTick.collectAsState()
        val bgChoice = remember(bgTick) { Prefs.get(ctx, "bg_choice", "circuit") }
        if (bgChoice == "custom" && Prefs.get(ctx, "bg_custom").isNotBlank()) {
            coil.compose.AsyncImage(
                model = Prefs.get(ctx, "bg_custom"), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (bgChoice != "dark") Image(
            painter = painterResource(when (bgChoice) { "logo" -> R.drawable.lily_logo; "main" -> R.drawable.bg_lili; else -> R.drawable.bg_circuit }),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x14000000), Color(0x66000000)))))
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            bottomBar = {
                LiliBottomBar(tab, onTab = { tab = it }, onOrb = {
                    when (AppState.mode.value) {
                        Mode.IDLE, Mode.SLEEPING -> begin()
                        else -> Assistant.toggleMute()
                    }
                })
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    Tab.HOME -> HomeScreen(begin, goChat = { tab = Tab.CHAT })
                    Tab.CHAT -> ChatScreen()
                    Tab.MOODS -> MoodScreen()
                    Tab.SETTINGS -> SettingsScreen(goMoods = { tab = Tab.MOODS }, goAdmin = { admin = true }, goPanel = { panel = it })
                }
            }
        }
        when (panel) {
            "notes" -> NotesScreen { panel = "" }
            "code" -> CodeScreen { panel = "" }
            "taskbox" -> TaskBoxScreen { panel = "" }
            "friends" -> FriendCircleScreen { panel = "" }
            "patch" -> LilyPlus2Screen("patch") { panel = "" }
        }
        if (admin) AdminScreen { admin = false }
    }
}

@Composable
private fun LiliBottomBar(tab: Tab, onTab: (Tab) -> Unit, onOrb: () -> Unit) {
    val mode by AppState.mode.collectAsState()
    val muted by AppState.muted.collectAsState()
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(62.dp).clip(shape).background(CardBg).border(1.dp, Line, shape),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavItem("🏠", "Home", tab == Tab.HOME, Modifier.weight(1f)) { onTab(Tab.HOME) }
            NavItem("☰", "Tasks", tab == Tab.CHAT, Modifier.weight(1f)) { onTab(Tab.CHAT) }
            Spacer(Modifier.weight(1f))
            NavItem("★", "Files", tab == Tab.MOODS, Modifier.weight(1f)) { onTab(Tab.MOODS) }
            NavItem("👤", "Profile", tab == Tab.SETTINGS, Modifier.weight(1f)) { onTab(Tab.SETTINGS) }
        }
        Box(
            Modifier.align(Alignment.TopCenter).offset(y = (-22).dp).size(62.dp).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF7DE3D6), Violet)))
                .border(2.dp, Color(0x66FFFFFF), CircleShape)
                .clickable { onOrb() },
            contentAlignment = Alignment.Center
        ) {
            val icon = when {
                mode == Mode.ACTIVE && muted -> "🔇"
                mode == Mode.ACTIVE -> "🎤"
                mode == Mode.CONNECTING -> "⏳"
                mode == Mode.SLEEPING -> "😴"
                else -> "🎙"
            }
            Text(icon, fontSize = 26.sp)
        }
    }
}

@Composable
private fun NavItem(emoji: String, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable { onClick() }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 20.sp)
        Text(label, fontSize = 11.sp, color = if (selected) Purple else Muted, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

// ───────────────────────────── Home ─────────────────────────────

private class Quick(val emoji: String, val title: String, val example: String)

private val QUICK = listOf(
    Quick("📱", "Open an app", "ইউটিউব খোলো"),
    Quick("📞", "Call someone", "মাম্মিকে কল করো"),
    Quick("💬", "Send a message", "বাবাকে হোয়াটসঅ্যাপ করো"),
    Quick("📍", "Share location", "লোকেশন শেয়ার করো"),
    Quick("🔦", "Flashlight", "ফ্ল্যাশলাইট জ্বালাও"),
    Quick("🔆", "Brightness", "ব্রাইটনেস কমাও"),
    Quick("📰", "Today's news", "আজকের হেডলাইন শোনাও"),
    Quick("🔒", "Lock phone", "ফোন লক করো")
)

@Composable
fun HomeScreen(begin: () -> Unit, goChat: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by AppState.mode.collectAsState()
    val muted by AppState.muted.collectAsState()
    val status by AppState.status.collectAsState()
    val level by AppState.level.collectAsState()
    val mood by AppState.mood.collectAsState()
    var ask by remember { mutableStateOf("") }
    var accOn by remember { mutableStateOf(AccessibilityStatus.isEnabled(ctx)) }
    var ovl by remember { mutableStateOf(Bubble.canDraw(ctx)) }
    LaunchedEffect(Unit) { while (true) { accOn = AccessibilityStatus.isEnabled(ctx); ovl = Bubble.canDraw(ctx); delay(1000) } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val glow by androidx.compose.animation.core.rememberInfiniteTransition(label = "glow")
                .animateFloat(0.35f, 1f, androidx.compose.animation.core.infiniteRepeatable(
                    androidx.compose.animation.core.tween(900),
                    androidx.compose.animation.core.RepeatMode.Reverse), label = "glowA")
            Image(painter = painterResource(R.drawable.lily_avatar), contentDescription = "Lily",
                modifier = Modifier.size(60.dp).clip(CircleShape)
                    .border(3.dp, Color(0xFFFF6FD8).copy(alpha = glow), CircleShape),
                contentScale = ContentScale.Crop)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            Text(when { hour < 12 -> "শুভ সকাল, বস!"; hour < 17 -> "শুভ দুপুর, বস!"
                        hour < 20 -> "শুভ বিকেল, বস!"; else -> "শুভ সন্ধ্যা, বস!" },
                fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("● Lily প্রস্তুত", color = Color(0xFF7DFFCB), fontSize = 14.sp)
            }
            LilyMenuDots(apiKey = { Prefs.apiKey(ctx) })
        }

        // News bubble: REAL headlines (BD politics + AI), auto-rotates every 15 min
        var newsItem by remember { mutableStateOf<LilyNews.Item?>(null) }
        var newsList by remember { mutableStateOf<List<LilyNews.Item>>(emptyList()) }
        LaunchedEffect(Unit) {
            while (true) {
                newsItem = withContext(Dispatchers.IO) { LilyNews.current() }
                newsList = withContext(Dispatchers.IO) { LilyNews.headlines().take(3) }
                // Breaking alert: only a NEW headline, respecting quiet hours
                newsItem?.let { item ->
                    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                    val quietNow = Prefs.get(ctx, "news_quiet", "0") == "1" && (hour >= 23 || hour < 7)
                    if (Prefs.get(ctx, "news_breaking", "1") == "1" && !quietNow &&
                        Prefs.get(ctx, "news_last_alert") != item.title) {
                        Prefs.put(ctx, "news_last_alert", item.title)
                        lilyNotifyDone(ctx, "📰 ${item.topic} খবর", item.title)
                    }
                }
                delay(60_000)   // re-check each minute; headline changes on the 15-min slot
            }
        }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x55000000))
                .clickable {
                    val askNews = "আজকের পুরা খবর শোনাও — বাংলাদেশের রাজনৈতিক খবর আর AI মডেলের খবর বিস্তারিত বলো। " +
                        "এই হেডলাইনগুলো থেকে শুরু করো: " +
                        (newsItem?.title ?: "")
                    if (mode == Mode.ACTIVE) {
                        AppState.messages.add(Msg("user", "আজকের পুরা খবর শোনাও"))
                        Assistant.sendText(askNews)
                    } else begin()
                }.padding(16.dp)
        ) {
            Column {
                Text("📰 আজকের খবর  " + (newsItem?.topic ?: ""), color = Color.White,
                    fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (newsList.isEmpty()) Text("খবর লোড হচ্ছে...", color = Color.White, fontSize = 15.sp)
                newsList.forEach { n ->
                    var taps by remember(n.title) { mutableStateOf(0) }
                    var lastT by remember(n.title) { mutableStateOf(0L) }
                    Text("• [${n.topic}] ${n.title}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clickable {
                            val now = System.currentTimeMillis()
                            taps = if (now - lastT < 600) taps + 1 else 1; lastT = now
                            if (taps >= 3) { taps = 0
                                val ask = "এই হেডলাইনের পুরা ডিটেইলস A to Z বাংলায় পড়ে শোনাও, ব্যাকগ্রাউন্ডে কাজ চললেও শোনাবে: [${n.topic}] ${n.title}"
                                if (mode == Mode.ACTIVE) { AppState.messages.add(Msg("user", n.title)); Assistant.sendText(ask) } else begin()
                            }
                        })
                    Spacer(Modifier.height(6.dp))
                }
                Text("প্রতি ১০ মিনিটে auto বদলাবে · যেকোনো খবরে ৩ ট্যাপ = পুরা ডিটেইলস শোনাবে",
                    color = Color(0xFF33506E), fontSize = 12.sp)
            }
        }

        // Quick tiles like the screenshot (existing actions only)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("🎤" to "Voice", "💬" to "Chat", "▦" to "Apps", "🎵" to "Music").forEach { (icon, label) ->
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(CardBg)
                        .border(1.dp, Line, RoundedCornerShape(18.dp))
                        .clickable {
                            when (label) {
                                "Chat" -> goChat()
                                "Apps" -> if (mode == Mode.ACTIVE) {
                                    AppState.messages.add(Msg("user", "ইউটিউব খোলো"))
                                    Assistant.sendText("ইউটিউব খোলো")
                                } else begin()
                                "Music" -> if (mode == Mode.ACTIVE) {
                                    AppState.messages.add(Msg("user", "গান চালাও"))
                                    Assistant.sendText("গান চালাও")
                                } else begin()
                                else -> if (mode == Mode.IDLE || mode == Mode.SLEEPING) begin()
                                        else Assistant.toggleMute()
                            }
                        }.padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(icon, fontSize = 22.sp)
                        Text(label, fontSize = 13.sp)
                    }
                }
            }
        }

        // The orb
        val lv = level.coerceIn(0f, 1f)
        val scale by animateFloatAsState(1f + lv * 0.18f, label = "orb")
        Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(200.dp).scale(scale).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0x669B7BFF), Color.Transparent))))
            Box(
                Modifier.size(140.dp).clip(CircleShape).border(2.dp, Purple, CircleShape)
                    .background(Brush.radialGradient(listOf(Color(0xFF3A2A7A), Color(0xFF14102E))))
                    .clickable { if (mode == Mode.IDLE || mode == Mode.SLEEPING) begin() else Assistant.toggleMute() },
                contentAlignment = Alignment.Center
            ) { Text(if (muted && mode == Mode.ACTIVE) "🔇" else "🎤", fontSize = 46.sp) }
        }
        Text(status, fontSize = 16.sp, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(36.dp)) {
            listOf(.3f, .5f, .8f, .6f, 1f, .7f, .4f, .9f, .6f, .35f, .75f, .5f, .3f).forEach { p ->
                Box(Modifier.width(4.dp).height((4 + 30 * lv * p).dp).clip(RoundedCornerShape(2.dp)).background(Purple))
            }
        }

        // Controls
        when (mode) {
            Mode.IDLE -> Button(onClick = { begin() }, modifier = Modifier.fillMaxWidth()) { Text("🎤 কথা শুরু করো") }
            Mode.SLEEPING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { begin() }, modifier = Modifier.weight(1f)) { Text("☀ জাগাও") }
                OutlinedButton(onClick = { Assistant.stop() }, modifier = Modifier.weight(1f)) { Text("⏹ স্টপ") }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { Assistant.toggleMute() }, modifier = Modifier.weight(1f)) { Text(if (muted) "🔊 আনমিউট" else "🔇 মিউট") }
                OutlinedButton(onClick = { Assistant.sleep() }, modifier = Modifier.weight(1f)) { Text("😴 স্লিপ") }
                Button(onClick = { Assistant.stop() }, modifier = Modifier.weight(1f)) { Text("⏹ স্টপ") }
            }
        }

        // Mood chips
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Moods.ALL.forEach { m ->
                if (m.id == mood) Button(onClick = { pickMood(ctx, m.id) }) { Text(m.label, fontSize = 13.sp) }
                else OutlinedButton(onClick = { pickMood(ctx, m.id) }) { Text(m.label, fontSize = 13.sp) }
            }
        }

        if (!accOn) {
            GlassCard(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text("♿ Accessibility বন্ধ", fontWeight = FontWeight.Bold)
                Text("ফোন লক, ট্যাপ ও স্ক্রিন পড়ার জন্য এখানে চেপে Lili চালু করো", color = Muted, fontSize = 12.sp)
            }
        }

        if (!ovl) {
            GlassCard(onClick = { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))) }) {
                Text("🫧 Floating bubble বন্ধ", fontWeight = FontWeight.Bold)
                Text("এখানে চেপে অনুমতি দিলে অ্যাপ থেকে বের হলেও পাশে গোল হয়ে Lili থাকবে", color = Muted, fontSize = 12.sp)
            }
        }

        // Ask box
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = ask, onValueChange = { ask = it },
                placeholder = { Text("Lily-কে কিছু বলুন...") },
                singleLine = true, shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f)
            )
            Button(onClick = { sendTyped(ctx, scope, ask); if (ask.isNotBlank()) { ask = ""; goChat() } }, modifier = Modifier.padding(start = 8.dp)) { Text("➤") }
        }

        // Quick action cards
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            QUICK.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { q ->
                        GlassCard(Modifier.weight(1f), onClick = {
                            if (mode == Mode.ACTIVE) {
                                AppState.messages.add(Msg("user", q.example))
                                Assistant.sendText(q.example)
                            } else begin()
                        }) {
                            Text(q.emoji, fontSize = 22.sp)
                            Text(q.title, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
                            Text("\"${q.example}\"", color = Muted, fontSize = 12.sp)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

// ───────────────────────────── Chat ─────────────────────────────

@Composable
fun ChatScreen() {
    val ctx = LocalContext.current
    val messages = AppState.messages
    val busy by ChatBus.busy.collectAsState()
    var input by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val lastText = messages.lastOrNull()?.text

    LaunchedEffect(messages.size, lastText) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
    }

    Column(Modifier.fillMaxSize().imePadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Chat", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages) { m ->
                val mine = m.role == "user"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Box(
                        Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (mine) Color(0xCC6B4FE0) else CardBg).padding(12.dp)
                    ) { Text(m.text) }
                }
            }
        }
        if (busy) Text("Lili ভাবছে...", Modifier.padding(4.dp), color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
                placeholder = { Text("কিছু লেখো...") }
            )
            Button(onClick = { sendTyped(ctx, scope, input); input = "" }, enabled = !busy, modifier = Modifier.padding(start = 8.dp)) { Text("➤") }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ───────────────────────────── Moods ─────────────────────────────

private val MOOD_NOTE = mapOf(
    "friendly" to "বন্ধুর মতো হাসিখুশি, আড্ডার ভঙ্গিতে কথা বলে।",
    "love" to "মিষ্টি, যত্নশীল গার্লফ্রেন্ডের মতো — জান বলে ডাকে।",
    "angry" to "মজার ছলে রাগী ও ঝাঁঝালো, কাজ কিন্তু ঠিকই করে।",
    "assistant" to "নরমাল ভদ্র অ্যাসিস্ট্যান্ট, সংক্ষেপে কাজের কথা।"
)

@Composable
fun MoodScreen() {
    val ctx = LocalContext.current
    val mood by AppState.mood.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Personality", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Lili কেমন মেজাজে কথা বলবে বেছে নাও। মুখে বললেও বদলায়: \"লিলি, রাগী মুড\"।", color = Muted, fontSize = 13.sp)
        Moods.ALL.forEach { m ->
            val sel = m.id == mood
            GlassCard(
                Modifier.border(if (sel) 2.dp else 0.dp, if (sel) Purple else Color.Transparent, RoundedCornerShape(18.dp)),
                onClick = { pickMood(ctx, m.id) }
            ) {
                Text(m.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(MOOD_NOTE[m.id].orEmpty(), color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                if (sel) Text("✓ এখন চালু", color = Purple, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Text("⚡ Quick Tools", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        var plusKind by remember { mutableStateOf<String?>(null) }
        if (plusKind != null) { if (plusKind!! in listOf("browser","queue","perm","newsalert","gmail","codex")) LilyPlus2Screen(plusKind!!) { plusKind = null } else LilyPlusScreen(plusKind!!) { plusKind = null } }
        listOf(
            "💻" to ("Coding Expert" to "codex"), "🌐" to ("Lily Browser" to "browser"),
            "📧" to ("Gmail" to "gmail"), "🤖" to ("Auto Mode" to "auto"),
            "⬇" to ("Download" to "download"), "🖼" to ("Background" to "bg")
        ).chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (icon, pair) ->
                    GlassCard(Modifier.weight(1f), onClick = { plusKind = pair.second }) {
                        Text(icon, fontSize = 22.sp); Text(pair.first, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
}

// ───────────────────────────── Settings ─────────────────────────────

@Composable
private fun SettingRow(emoji: String, title: String, sub: String, onClick: () -> Unit) {
    GlassCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x339B7BFF)), contentAlignment = Alignment.Center) {
                Text(emoji, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
            }
            Text("›", color = Muted, fontSize = 22.sp)
        }
    }
}

@Composable
private fun SwitchRow(emoji: String, title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x339B7BFF)), contentAlignment = Alignment.Center) {
                Text(emoji, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun SectionLabel(t: String) {
    Text(t, color = Purple, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
}

@Composable
fun OptionRow(selected: Boolean, title: String, note: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }, verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title)
            if (note.isNotEmpty()) Text(note, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun SettingsScreen(goMoods: () -> Unit, goAdmin: () -> Unit, goPanel: (String) -> Unit) {
    val ctx = LocalContext.current
    var page by remember { mutableStateOf("") }
    var key by remember { mutableStateOf(Prefs.key1(ctx)) }
    var prov1 by remember { mutableStateOf(Prefs.provider1(ctx)) }
    var prov2 by remember { mutableStateOf(Prefs.provider2(ctx)) }
    var key2 by remember { mutableStateOf(Prefs.key2(ctx)) }
    var elevenKey by remember { mutableStateOf(Prefs.get(ctx, "elevenlabs_api_key")) }
    var codeAgentKey by remember { mutableStateOf(Prefs.get(ctx, "code_agent_api_key")) }
    var elevenVoiceId by remember { mutableStateOf(Prefs.get(ctx, "elevenlabs_voice_id")) }
    var model2 by remember { mutableStateOf(Prefs.model2(ctx)) }
    var textModel by remember { mutableStateOf(Prefs.textModel(ctx)) }
    var liveId by remember { mutableStateOf(Prefs.liveModelChoice(ctx)) }
    var custom by remember { mutableStateOf(Prefs.customLive(ctx)) }
    var voice by remember { mutableStateOf(Prefs.voice(ctx)) }
    var voiceDirDo by remember { mutableStateOf(Prefs.voiceDirectionDo(ctx)) }
    var voiceDirDont by remember { mutableStateOf(Prefs.voiceDirectionDont(ctx)) }
    var strictYield by remember { mutableStateOf(Prefs.get(ctx, "strict_mic_yield", "0") == "1") }
    var name by remember { mutableStateOf(Prefs.userName(ctx)) }
    var gate by remember { mutableStateOf(Prefs.duplexGate(ctx)) }
    var auto by remember { mutableStateOf(Prefs.autoListen(ctx)) }
    var bubbleOn by remember { mutableStateOf(Prefs.bubbleOn(ctx)) }
    var ovl by remember { mutableStateOf(Bubble.canDraw(ctx)) }
    var accOn by remember { mutableStateOf(AccessibilityStatus.isEnabled(ctx)) }
    LaunchedEffect(Unit) { while (true) { accOn = AccessibilityStatus.isEnabled(ctx); ovl = Bubble.canDraw(ctx); delay(1000) } }
    var list by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val mood by AppState.mood.collectAsState()
    var permTick by remember { mutableStateOf(0) }
    val allPerms = remember {
        buildList {
            add(Manifest.permission.RECORD_AUDIO); add(Manifest.permission.CAMERA)
            add(Manifest.permission.CALL_PHONE); add(Manifest.permission.SEND_SMS)
            add(Manifest.permission.READ_CONTACTS); add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val grantAll = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permTick++ }
    fun battOk(): Boolean = try { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) } catch (_: Exception) { false }
    LaunchedEffect(Unit) { while (true) { permTick++; delay(1500) } }

    fun save() {
        Prefs.put(ctx, "key", key.trim())
        Prefs.put(ctx, "prov1", prov1); Prefs.put(ctx, "prov2", prov2)
        Prefs.put(ctx, "key2", key2.trim()); Prefs.put(ctx, "model2", model2.trim())
        Prefs.put(ctx, "elevenlabs_api_key", elevenKey.trim())
        Prefs.put(ctx, "code_agent_api_key", codeAgentKey.trim())
        Prefs.put(ctx, "elevenlabs_voice_id", elevenVoiceId.trim())
        Prefs.put(ctx, "model", textModel.trim())
        Prefs.put(ctx, "live_model", liveId)
        Prefs.put(ctx, "live_custom", custom.trim())
        Prefs.put(ctx, "voice", voice)
        Prefs.put(ctx, "voice_dir_do", voiceDirDo.trim())
        Prefs.put(ctx, "voice_dir_dont", voiceDirDont.trim())
        Prefs.put(ctx, "user_name", name.trim())
        Assistant.stop()   // new settings are used the next time the voice is started
        page = ""
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (page.isNotEmpty()) {
            OutlinedButton(onClick = { page = "" }) { Text("‹ Back") }
        }
        when (page) {
            "conn" -> {
                Text("Connections — Dual API", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("দুইটা API slot: একটা ব্যর্থ হলে অন্যটা চলবে। Live ভয়েসের জন্য যেকোনো একটাতে Gemini key রাখুন।",
                    color = Muted, fontSize = 13.sp)
                GlassCard {
                    Text("API 1", fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ApiProviders.ALL.forEach { pr ->
                            if (pr == prov1) Button(onClick = { prov1 = pr; textModel = ApiProviders.defaultModel(pr) }) { Text(pr, fontSize = 12.sp) }
                            else OutlinedButton(onClick = { prov1 = pr; textModel = ApiProviders.defaultModel(pr) }) { Text(pr, fontSize = 12.sp) }
                        }
                    }
                    OutlinedTextField(
                        value = key, onValueChange = { key = it }, label = { Text("$prov1 API key") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = textModel, onValueChange = { textModel = it }, label = { Text("Model") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    OutlinedButton(onClick = {
                        list = "Model Check হচ্ছে..."
                        scope.launch {
                            list = try { withContext(Dispatchers.IO) { ApiProviders.modelCheck(prov1, key.trim()) } }
                                   catch (e: Exception) { "⚠ ${e.message}" }
                        }
                    }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("🔍 Model Check — কোন মডেল চলবে") }
                }
                GlassCard {
                    Text("API 2 (backup)", fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ApiProviders.ALL.forEach { pr ->
                            if (pr == prov2) Button(onClick = { prov2 = pr; model2 = ApiProviders.defaultModel(pr) }) { Text(pr, fontSize = 12.sp) }
                            else OutlinedButton(onClick = { prov2 = pr; model2 = ApiProviders.defaultModel(pr) }) { Text(pr, fontSize = 12.sp) }
                        }
                    }
                    OutlinedTextField(
                        value = key2, onValueChange = { key2 = it }, label = { Text("$prov2 API key") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = model2, onValueChange = { model2 = it }, label = { Text("Model") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    OutlinedButton(onClick = {
                        list = "Model Check হচ্ছে..."
                        scope.launch {
                            list = try { withContext(Dispatchers.IO) { ApiProviders.modelCheck(prov2, key2.trim()) } }
                                   catch (e: Exception) { "⚠ ${e.message}" }
                        }
                    }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("🔍 Model Check — কোন মডেল চলবে") }
                }
                GlassCard {
                    Text("🧑‍💻 Coding Agent API", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = codeAgentKey, onValueChange = { codeAgentKey = it },
                        label = { Text("Coding Agent Gemini API key (optional separate key)") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("এই key শুধু Coding Agent-এর code planning, file generation ও review কাজে ব্যবহার হবে। খালি রাখলে API 1/2-তে থাকা Gemini key ব্যবহার করবে। Save চাপলে key ফোনের app preferences-এ থাকবে; ZIP/source code-এ রাখা হবে না।",
                        color = Muted, fontSize = 12.sp)
                }
                GlassCard {
                    Text("ElevenLabs Voice API", fontWeight = FontWeight.Bold)
                    OutlinedTextField(elevenKey, { elevenKey = it }, label = { Text("ElevenLabs API key") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(elevenVoiceId, { elevenVoiceId = it }, label = { Text("ElevenLabs Voice ID") },
                        singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text("API key ও Voice ID শুধু ফোনের app preferences-এ থাকবে; source ZIP-এ নয়। অডিও তৈরি হলে share sheet খুলবে, পাঠানোর অ্যাপ তুমি নিজে বেছে নেবে।", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    var elevenStatus by remember { mutableStateOf("") }
                    var elevenVoices by remember { mutableStateOf(listOf<com.lily.ai.voice.com.lily.ai.voice.ElevenLabsVoiceItem>()) }
                    var showVoiceList by remember { mutableStateOf(false) }
                    val elevenScope = rememberCoroutineScope()

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                elevenStatus = "চেক করা হচ্ছে..."
                                elevenScope.launch {
                                    val res = com.lily.ai.api.ElevenLabsKeyChecker.checkApiKey(elevenKey)
                                    elevenStatus = res.message
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("API চেক", fontSize = 12.sp) }

                        Button(
                            onClick = {
                                elevenStatus = "ভয়েস লিস্ট লোড হচ্ছে..."
                                elevenScope.launch {
                                    val picker = com.lily.ai.voice.ElevenLabsVoicePicker(ctx)
                                    val (ok, list) = picker.fetchBanglaVoices(elevenKey)
                                    if (ok && list.isNotEmpty()) {
                                        elevenVoices = list
                                        showVoiceList = true
                                        elevenStatus = "মোট ${list.size} টি ভয়েস পাওয়া গেছে। নিচে থেকে ট্যাপ করে বেছে নিন:"
                                    } else {
                                        elevenStatus = "ভয়েস আনা যায়নি। API Key চেক করুন।"
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("ভয়েস বাছুন", fontSize = 12.sp) }
                    }

                    if (elevenStatus.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(elevenStatus, fontSize = 12.sp)
                    }

                    if (showVoiceList && elevenVoices.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            elevenVoices.take(25).forEach { v ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            if (v.previewUrl.isNotBlank()) {
                                                try {
                                                    val mp = android.media.MediaPlayer()
                                                    mp.setDataSource(v.previewUrl)
                                                    mp.setOnPreparedListener { it.start() }
                                                    mp.setOnCompletionListener { it.release() }
                                                    mp.prepareAsync()
                                                    elevenStatus = "শোনানো হচ্ছে: ${v.name}..."
                                                } catch (e: Exception) {
                                                    elevenStatus = "চালানো যায়নি: ${e.localizedMessage}"
                                                }
                                            } else {
                                                elevenStatus = "এই ভয়েসের প্রিভিউ নেই।"
                                            }
                                        },
                                        modifier = Modifier.weight(0.35f)
                                    ) {
                                        Text("▶ শুনুন", fontSize = 11.sp)
                                    }
                                    Button(
                                        onClick = {
                                            elevenVoiceId = v.voiceId
                                            Prefs.put(ctx, "elevenlabs_voice_id", v.voiceId)
                                            com.lily.ai.voice.ElevenLabsVoicePicker(ctx).saveSelectedVoice(v)
                                            elevenStatus = "সিলেক্ট হয়েছে: ${v.name} (${v.gender})"
                                            showVoiceList = false
                                        },
                                        modifier = Modifier.weight(0.65f)
                                    ) {
                                        Text("${v.name} (${v.gender})", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                }
                if (list.isNotEmpty()) Text(list, color = Muted, fontSize = 12.sp)
                Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            }
            "voice" -> {
                Text("Voice & language", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                GlassCard {
                    Text("🎙 Voice model", fontWeight = FontWeight.Bold)
                    for (m in LiliLiveModels.ALL) OptionRow(liveId == m.id, m.label, m.note) { liveId = m.id }
                    OutlinedTextField(
                        value = custom, onValueChange = { custom = it },
                        label = { Text("Custom Live model (ঐচ্ছিক)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                }
                GlassCard {
                    Text("🗣 Gemini voice", fontWeight = FontWeight.Bold)
                    for (v in LiliVoice.ALL) OptionRow(voice == v, v) { voice = v }
                }
                Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
                OutlinedButton(onClick = { page = "voice_dir" }, modifier = Modifier.fillMaxWidth()) { Text("📝 কথার নির্দেশনা (কীভাবে কথা বলবে / বলবে না)") }
                OutlinedButton(onClick = { page = "voice2" }, modifier = Modifier.fillMaxWidth()) { Text("🎧 Advanced Voice Settings · Natural Bengali") }
            }
            "voice_dir" -> {
                Text("কথার নির্দেশনা (Voice Direction)", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("এখানে তুমি লিখবে লিলি (AudioKit/AI) কীভাবে তোমার সাথে কথা বলবে এবং কীভাবে কথা বলবে না। Save চাপলেই সাথে সাথে কার্যকর হবে।",
                    color = Muted, fontSize = 13.sp)
                GlassCard {
                    Text("✅ কীভাবে কথা বলবে (Do's)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = voiceDirDo,
                        onValueChange = { voiceDirDo = it },
                        placeholder = { Text("উদাহরণ: আমাকে বস বলে ডাকবে, সংক্ষেপে বাংলায় বলবে, মিষ্টি ও নরম স্বরে কথা বলবে...") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                }
                GlassCard {
                    Text("🚫 কীভাবে কথা বলবে না (Don'ts)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = voiceDirDont,
                        onValueChange = { voiceDirDont = it },
                        placeholder = { Text("উদাহরণ: অতিরিক্ত লম্বা বক্তৃতা দিবে না, কঠিন ইংরেজি বলবে না, রোবটিক স্বরে বলবে না...") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    )
                }
                GlassCard {
                    Text("⚡ দ্রুত প্রিসেট (এক ট্যাপে বসাও)", fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            voiceDirDo = "আমাকে বস বলে ডাকবে। সংক্ষেপে, সহজ বাংলায়, হাসিখুশি ও বন্ধুত্বপূর্ণ স্বরে উত্তর দিবে।"
                            voiceDirDont = "লম্বা বক্তৃতা দিবে না, অপ্রয়োজনীয় ইংরেজি বা রোবটিক ভাষা ব্যবহার করবে না।"
                        }) { Text("বসের বন্ধু") }
                        OutlinedButton(onClick = {
                            voiceDirDo = "কাজের কথা ১-২ লাইনে পরিষ্কারভাবে বলবে। আগে কাজ করবে, কম কথা বলবে।"
                            voiceDirDont = "গল্প, অতিরিক্ত ভূমিকা বা অপ্রয়োজনীয় প্রশ্ন করবে না।"
                        }) { Text("সংক্ষিপ্ত ও কাজের") }
                        OutlinedButton(onClick = {
                            voiceDirDo = "নরম, মিষ্টি ও যত্নশীল স্বরে কথা বলবে। মাঝেমধ্যে আমার খোঁজ নিবে।"
                            voiceDirDont = "কর্কশ, রাগী বা যান্ত্রিক স্বরে কথা বলবে না।"
                        }) { Text("মিষ্টি ও যত্নশীল") }
                        OutlinedButton(onClick = {
                            voiceDirDo = ""
                            voiceDirDont = ""
                        }) { Text("রিসেট") }
                    }
                }
                Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("💾 Save ও সাথে সাথে চালু করো") }
            }
            "voice2" -> {
                VoiceSettingsScreen(onClose = { page = "voice" })
            }
            "phone" -> {
                Text("Phone control", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                GlassCard {
                    Text(AccessibilityStatus.statusLabel(ctx) + if (accOn) " — Lili স্ক্রিন দেখতে, ট্যাপ করতে ও লিখতে পারবে" else " — স্ক্রিন দেখা, ট্যাপ ও ফোন লক কাজ করবে না", fontWeight = FontWeight.Bold)
                    Text("চালু করার ধাপ:\n১) \"অ্যাপ ইনফো\" বাটন চেপে ডানে ওপরের ⋮ (তিন ডট) চাপো, \"Allow restricted settings\" থাকলে ওটা দাও।\n২) তারপর \"Accessibility সেটিং\" বাটন চেপে Installed apps (বা Downloaded apps) থেকে Lili খুলে চালু করো।\n৩) ফিরে এসে এখানে ✅ দেখো।", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                    }, modifier = Modifier.fillMaxWidth()) { Text("অ্যাপ ইনফো খোলো") }
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Accessibility সেটিং খোলো") }
                }
                GlassCard {
                    Text("🔆 ব্রাইটনেস", fontWeight = FontWeight.Bold)
                    Text("ব্রাইটনেস বদলাতে \"Modify system settings\" অনুমতি লাগে। প্রথমবার বললে পাতাটা নিজে খুলবে।", color = Muted, fontSize = 12.sp)
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                    }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("অনুমতি দাও") }
                }
                SwitchRow("🎙", "সব অ্যাপেই মাইক ছেড়ে দাও", "বন্ধ রাখলে শুধু কল/ক্যামেরা/WhatsApp-এ গেলে মাইক ছাড়বে; অন্যান্য অ্যাপে Lily ভয়েস চালু থাকবে।", strictYield) {
                    strictYield = it
                    Prefs.put(ctx, "strict_mic_yield", if (it) "1" else "0")
                }
            }
            "bubble" -> {
                Text("Floating bubble", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                GlassCard {
                    Text(if (ovl) "✅ অনুমতি দেওয়া আছে" else "❌ অনুমতি নেই", fontWeight = FontWeight.Bold)
                    Text("অ্যাপ মিনিমাইজ করলে Messenger-এর মতো পাশে গোল বাবল থাকবে। চাপলে অ্যাপ খুলবে, চেপে ধরলে মিউট/আনমিউট, টানলে সরানো যায়। ভয়েস চালু থাকলেই বাবল দেখা যায়।", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp))
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
                    }, modifier = Modifier.fillMaxWidth()) { Text("অনুমতি দাও (Display over other apps)") }
                    Text("Xiaomi/Oppo/Vivo ফোনে অ্যাপ ইনফোতে \"Display pop-up windows while running in background\" ও চালু করো।", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
                SwitchRow("🫧", "Show floating bubble", "", bubbleOn) { bubbleOn = it; Prefs.put(ctx, "bubble", if (it) "1" else "0"); Bubble.sync(ctx) }
            }
            "bg" -> {
                Text("Background ও সব অনুমতি", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                val tick = permTick   // re-reads the ticks below every 1.5 s
                val missing = allPerms.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                GlassCard {
                    Text("১) সাধারণ অনুমতি (মাইক, ক্যামেরা, কল, SMS, কন্টাক্ট, লোকেশন, নোটিফিকেশন)", fontWeight = FontWeight.Bold)
                    Text(if (missing.isEmpty()) "✅ সব দেওয়া আছে" else "❌ বাকি: ${missing.size}টা", color = Muted, fontSize = 13.sp,
                        modifier = Modifier.padding(vertical = 6.dp))
                    Button(onClick = { grantAll.launch(allPerms.toTypedArray()) }, enabled = missing.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("সবগুলো একবারে দাও") }
                }
                GlassCard {
                    Text("২) ব্যাটারি: Unrestricted", fontWeight = FontWeight.Bold)
                    Text(if (battOk()) "✅ চালু আছে (স্ক্রিন বন্ধ থাকলেও লিলি চলবে)" else "❌ বন্ধ আছে: ব্যাকগ্রাউন্ডে ফোন লিলিকে বন্ধ করে দিতে পারে",
                        color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                    OutlinedButton(onClick = {
                        try {
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
                        } catch (_: Exception) {
                            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("ব্যাটারি অনুমতি দাও") }
                    Text("Xiaomi/Oppo/Vivo/Samsung ফোনে অ্যাপ ইনফো > Battery > Unrestricted, আর \"Autostart\" ও চালু করো।", color = Muted, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp))
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                    }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("অ্যাপের সেটিং খোলো") }
                }
                GlassCard {
                    Text("৩) Accessibility (স্ক্রিন দেখা, ট্যাপ, টাইপ)", fontWeight = FontWeight.Bold)
                    Text(if (accOn) "✅ চালু" else "❌ বন্ধ", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        modifier = Modifier.fillMaxWidth()) { Text("Accessibility খোলো") }
                    Text("তালিকায় শুধু \"Lili\" service চালু করো। না চাপা গেলে আগে অ্যাপ ইনফো > ⋮ > Allow restricted settings।", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
                GlassCard {
                    Text("৪) অন্য অ্যাপের উপরে দেখানো (ভাসমান বাবল)", fontWeight = FontWeight.Bold)
                    Text(if (ovl) "✅ চালু" else "❌ বন্ধ", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName)))
                    }, modifier = Modifier.fillMaxWidth()) { Text("অনুমতি দাও") }
                }
                GlassCard {
                    Text("৫) ফোনের সেটিং বদলানো (ব্রাইটনেস)", fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                    }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("অনুমতি দাও") }
                }
                GlassCard {
                    Text("ব্যাকগ্রাউন্ডে ওয়েবের কাজ", fontWeight = FontWeight.Bold)
                    Text("ইন্টারনেট (Wi-Fi বা মোবাইল ডেটা) থাকলে লিলি স্ক্রিন না ছুঁয়েই ওয়েবসাইট পড়তে (web_fetch) আর লাইভ তথ্য খুঁজতে (web_ask) পারে। এতে Accessibility লাগে না। কিন্তু অন্য অ্যাপ চালানো বা ট্যাপ করা কাজের জন্য ফোন আনলক ও স্ক্রিন অন লাগে।",
                        color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            "name" -> {
                Text("Your name", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                GlassCard {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, label = { Text("Lili তোমাকে যে নামে ডাকবে") },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Text("লিলি জানে তার ডেভেলপার মিজান (Mizan)।", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
                Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            }
            else -> {
                Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Customize your Lili experience", color = Muted, fontSize = 13.sp)
                GlassCard {
                    Text("লিলি (Lili)", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Your Personal AI Assistant · v2.5 (Patched)", color = Muted, fontSize = 12.sp)
                    Text("Developer: Mizan", color = Muted, fontSize = 12.sp)
                }
                SectionLabel("AI SETTINGS")
                SettingRow("🔑", "Connections", if (Prefs.apiKey(ctx).isBlank()) "Gemini key দাও" else "Gemini key · Ready") { page = "conn" }
                SettingRow("🗣", "Voice & language", "$voice · ${LiliLiveModels.rules(Prefs.liveModel(ctx)).label}") { page = "voice" }
                SettingRow("📝", "কথার নির্দেশনা (Voice Direction)", if (voiceDirDo.isBlank() && voiceDirDont.isBlank()) "কীভাবে কথা বলবে / বলবে না লিখে দাও" else "কাস্টম নির্দেশনা চালু ✅") { page = "voice_dir" }
                SettingRow("🎭", "Personality", Moods.find(mood).label) { goMoods() }
                SectionLabel("LISTENING")
                SwitchRow("🎧", "Listen when the app opens", "অ্যাপ খুললেই Lili শোনা শুরু করবে", auto) { auto = it; Prefs.put(ctx, "auto_listen", if (it) "1" else "0") }
                SwitchRow("🔇", "Mute mic while Lili speaks", "ইকো কমায়, তবে চালু থাকলে কথা বলে Lily-কে থামানো যাবে না। Barge-in-এর জন্য বন্ধ রাখো।", gate) { gate = it; Prefs.put(ctx, "gate", if (it) "1" else "0") }
                SectionLabel("APP SETTINGS")
                SettingRow("📱", "Phone control", if (accOn) "Accessibility চালু ✅" else "Accessibility বন্ধ ❌") { page = "phone" }
                SettingRow("🫧", "Floating bubble", if (!ovl) "অনুমতি দাও ❌" else if (bubbleOn) "চালু ✅" else "বন্ধ") { page = "bubble" }
                SettingRow("🔋", "Background ও সব অনুমতি", "একবারে সব দেখো ও দাও") { page = "bg" }
                SettingRow("👤", "Your name", name) { page = "name" }
                SettingRow("📦", "Task Box", "ব্যাকগ্রাউন্ডে কাজ · ছবি এডিট · SMS · ডিজাইন") { goPanel("taskbox") }
                SettingRow("📝", "Notes", "নোট প্যাড") { goPanel("notes") }
                SettingRow("💻", "Code files", "লিলির লেখা কোড") { goPanel("code") }
                var ghUrl by remember { mutableStateOf(Prefs.get(ctx, "github_update_url", "")) }
                OutlinedTextField(ghUrl, { ghUrl = it; Prefs.put(ctx, "github_update_url", it.trim()) }, label = { Text("GitHub update link (version.json)") }, modifier = Modifier.fillMaxWidth())
                SettingRow("⚡", "ইন-অ্যাপ ছোট আপডেট (Patch Hub)", "APK ছাড়াই রুলস, কমান্ড ও মডেল আপডেট · ভার্সন: ${LivePatchManager.patchVersion(ctx)}") { goPanel("patch") }
                SettingRow("⬆️", "App update (APK)", "GitHub থেকে নতুন APK ভার্সন দেখো") { (ctx as? android.app.Activity)?.let { UpdateManager.check(it, true) } }
                SettingRow("🛠", "Admin & Page Studio", "PIN · Preview · Code Editor · Restore") { goAdmin() }
                SettingRow("👥", "Friend Circle", "Private voice · Group channel · Walkie-Talkie") { goPanel("friends") }
                Spacer(Modifier.height(40.dp))
            }
        }
        if (page.isNotEmpty()) Spacer(Modifier.height(40.dp))
    }
}
