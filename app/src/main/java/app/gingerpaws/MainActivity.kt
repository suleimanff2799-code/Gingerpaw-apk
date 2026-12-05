package app.gingerpaws

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private val Cream = Color(0xFFFAF5EE)
private val Sand = Color(0xFFF1E8DB)
private val Ginger = Color(0xFFE8833A)
private val GingerDeep = Color(0xFFC4631F)
private val Ink = Color(0xFF35271C)
private val Muted = Color(0xFF8A7868)
private val Line = Color(0xFFEADFD0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Ginger, background = Cream, surface = Color.White, onSurface = Ink)) {
                GingerApp()
            }
        }
    }
}

private fun startCat(ctx: Context) =
    ContextCompat.startForegroundService(ctx, Intent(ctx, CatOverlayService::class.java))

private fun stopCat(ctx: Context) { ctx.stopService(Intent(ctx, CatOverlayService::class.java)) }

private fun sendToService(ctx: Context, action: String) {
    ctx.startService(Intent(ctx, CatOverlayService::class.java).setAction(action))
}

@Composable
fun GingerApp() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var tab by remember { mutableIntStateOf(0) }
    var canDraw by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) canDraw = Settings.canDrawOverlays(ctx) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val running by CatOverlayService.running.collectAsState()
    val hidden by CatOverlayService.hidden.collectAsState()

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startCat(ctx) }
    fun activate() {
        if (!Settings.canDrawOverlays(ctx)) {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) else startCat(ctx)
    }

    Column(Modifier.fillMaxSize().background(Cream)) {
        Box(Modifier.weight(1f)) {
            if (tab == 0) HomeScreen(running, hidden, canDraw, onToggle = { if (running) stopCat(ctx) else activate() },
                onHide = { sendToService(ctx, CatOverlayService.ACT_TOGGLE_HIDE) }, onSettings = { tab = 1 })
            else SettingsScreen(prefs, running)
        }
        BottomNav(tab) { tab = it }
    }
}

@Composable
private fun HomeScreen(running: Boolean, hidden: Boolean, canDraw: Boolean, onToggle: () -> Unit, onHide: () -> Unit, onSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("GingerPaws", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 32.sp, color = Ink)
        Text("a small ginger cat for your screen", color = Muted, fontSize = 15.sp)
        Spacer(Modifier.height(22.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(36.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFFCE9D3), Sand)))
                .border(1.dp, Line, RoundedCornerShape(36.dp)).padding(vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) { CatPreview(Modifier.size(230.dp)) }
        Spacer(Modifier.height(10.dp))
        Text(
            when { !running -> "Tap the cat to say hello"; hidden -> "Ginger is hiding for now"; else -> "Ginger is out and about" },
            color = Muted, fontSize = 14.sp
        )
        Spacer(Modifier.height(22.dp))
        if (!canDraw && !running) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White)
                    .border(1.dp, Line, RoundedCornerShape(24.dp)).padding(18.dp)
            ) {
                Text("One permission needed", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Text("To walk above your other apps, GingerPaws needs “Display over other apps”. Nothing else is accessed, and there is no network use.",
                    color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
            }
            Spacer(Modifier.height(16.dp))
        }
        PrimaryButton(
            if (running) "Let Ginger rest" else if (canDraw) "Wake Ginger up" else "Allow & wake Ginger up",
            filled = !running, onClick = onToggle
        )
        if (running) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallButton(if (hidden) "Show cat" else "Hide for now", Modifier.weight(1f), onHide)
                SmallButton("Settings", Modifier.weight(1f), onSettings)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text("Drag to move  ·  double-tap to play  ·  long-press for the menu  ·  flick to make her run",
            color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 19.sp)
    }
}

@Composable
private fun CatPreview(modifier: Modifier) {
    val ctx = LocalContext.current
    val bmps = remember {
        listOf("sit", "sit_blink", "sit_happy").associateWith { n ->
            ctx.assets.open("cat/classic/$n.png").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
        }
    }
    var key by remember { mutableStateOf("sit") }
    val hop = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5500))
            if (key == "sit") { key = "sit_blink"; delay(140); if (key == "sit_blink") key = "sit" }
        }
    }
    val breathe by rememberInfiniteTransition(label = "breathe").animateFloat(
        1f, 1.02f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b"
    )
    Image(
        bitmap = bmps.getValue(key), contentDescription = "Ginger the cat", contentScale = ContentScale.Fit,
        modifier = modifier.graphicsLayer {
            scaleY = breathe; scaleX = 2f - breathe; translationY = -hop.value
            transformOrigin = TransformOrigin(0.5f, 1f)
        }.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
            scope.launch {
                key = "sit_happy"
                hop.animateTo(46f, tween(150)); hop.animateTo(0f, tween(240))
                delay(900); key = "sit"
            }
        }
    )
}

@Composable
private fun PrimaryButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Box(
        Modifier.fillMaxWidth().height(62.dp).clip(shape)
            .background(if (filled) Brush.verticalGradient(listOf(Ginger, GingerDeep)) else Brush.verticalGradient(listOf(Color.White, Color.White)))
            .border(if (filled) 0.dp else 1.5.dp, if (filled) Color.Transparent else Ginger, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (filled) Color.White else GingerDeep, fontWeight = FontWeight.SemiBold, fontSize = 18.sp) }
}

@Composable
private fun SmallButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.height(48.dp).clip(shape).background(Color.White).border(1.dp, Line, shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Ink, fontWeight = FontWeight.Medium, fontSize = 15.sp) }
}

@Composable
private fun BottomNav(tab: Int, onTab: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 12.dp).clip(RoundedCornerShape(28.dp))
            .background(Sand).padding(5.dp)
    ) {
        listOf("Home", "Settings").forEachIndexed { i, label ->
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(23.dp))
                    .background(if (tab == i) Color.White else Color.Transparent).clickable { onTab(i) },
                contentAlignment = Alignment.Center
            ) { Text(label, color = if (tab == i) GingerDeep else Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
        }
    }
}

@Composable
private fun SettingsScreen(prefs: Prefs, running: Boolean) {
    val ctx = LocalContext.current
    var size by remember { mutableFloatStateOf(prefs.sizeDp.toFloat()) }
    var speed by remember { mutableFloatStateOf(prefs.speed) }
    var freq by remember { mutableIntStateOf(prefs.freq) }
    var autoMove by remember { mutableStateOf(prefs.autoMove) }
    var autoSleep by remember { mutableStateOf(prefs.autoSleep) }
    var sound by remember { mutableStateOf(prefs.sound) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Settings", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = Ink,
            modifier = Modifier.padding(start = 4.dp))

        Card("Personality") {
            Text("How lively is she?", color = Ink, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Calm", "Normal", "Lively").forEachIndexed { i, l ->
                    Chip(l, freq == i, Modifier.weight(1f)) { freq = i; prefs.freq = i }
                }
            }
            Spacer(Modifier.height(8.dp))
            ToggleRow("Wander on her own", "Walk, run and jump across the screen", autoMove) { autoMove = it; prefs.autoMove = it }
            ToggleRow("Sleep automatically", "Naps when things are quiet", autoSleep) { autoSleep = it; prefs.autoSleep = it }
        }

        Card("Size & speed") {
            LabeledSlider("Size", "${size.toInt()} dp", size, 70f..180f,
                onChange = { size = it }, onFinish = { prefs.sizeDp = size.toInt() })
            LabeledSlider("Walking speed", String.format("%.1f×", speed), speed, 0.5f..2f,
                onChange = { speed = it }, onFinish = { prefs.speed = speed })
        }

        Card("Sound") {
            ToggleRow("Cat sounds", "Meows, purrs and snoozes. Off by default.", sound) { sound = it; prefs.sound = it }
        }

        Card("Appearance") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Classic ginger", true, Modifier.weight(1f)) {}
                Chip("Tabby · soon", false, Modifier.weight(1f), enabled = false) {}
                Chip("Cream · soon", false, Modifier.weight(1f), enabled = false) {}
            }
        }

        Card("Position") {
            SmallButton("Reset position", Modifier.fillMaxWidth()) {
                prefs.posX = -1; prefs.posY = -1
                if (running) sendToService(ctx, CatOverlayService.ACT_RESET)
                Toast.makeText(ctx, "Ginger is back in her corner", Toast.LENGTH_SHORT).show()
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color.White).border(1.dp, Line, shape).padding(20.dp)) {
        Text(title.uppercase(), color = GingerDeep, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(sub, color = Muted, fontSize = 13.sp)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Ginger, checkedThumbColor = Color.White,
            uncheckedTrackColor = Sand, uncheckedThumbColor = Color.White, uncheckedBorderColor = Line))
    }
}

@Composable
private fun LabeledSlider(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
                          onChange: (Float) -> Unit, onFinish: () -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row {
            Text(label, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(valueText, color = GingerDeep, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(value, onChange, valueRange = range, onValueChangeFinished = onFinish,
            colors = SliderDefaults.colors(thumbColor = Ginger, activeTrackColor = Ginger, inactiveTrackColor = Sand))
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.height(42.dp).clip(shape).background(if (selected) Ginger else Cream)
            .border(1.dp, if (selected) Ginger else Line, shape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) Color.White else if (enabled) Ink else Muted, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}
