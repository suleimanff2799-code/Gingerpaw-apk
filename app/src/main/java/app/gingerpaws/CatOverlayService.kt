package app.gingerpaws

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.random.Random

/**
 * Foreground service that owns the floating cat: one small TYPE_APPLICATION_OVERLAY window (just big enough
 * for the cat, so everything outside it reaches the app underneath), one adaptive-rate ticker.
 */
class CatOverlayService : Service(), CatView.Callbacks {

    companion object {
        val running = MutableStateFlow(false)
        val hidden = MutableStateFlow(false)
        const val ACT_TOGGLE_HIDE = "app.gingerpaws.TOGGLE_HIDE"
        const val ACT_STOP = "app.gingerpaws.STOP"
        const val ACT_RESET = "app.gingerpaws.RESET"
        private const val CH = "gingerpaws"
        private const val NID = 1
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private var sprites: Sprites? = null
    private var sound: SoundFx? = null
    private var brain: CatBrain? = null
    private var view: CatView? = null
    private var menu: View? = null
    private lateinit var lp: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var ticking = false
    private var screenW = 0
    private var screenH = 0
    private var ready = false

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            step()
            val b = brain ?: return
            handler.postDelayed(this, if (b.fast) 33L else if (b.asleep) 250L else 100L)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> stopTicking()          // zero CPU while the screen is off
                Intent.ACTION_SCREEN_ON -> if (!hidden.value) startTicking()
            }
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "sizeDp" || key == "appearance") handler.post { buildView() }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
        createChannel()
        ServiceCompat.startForeground(
            this, NID, notif(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        sound = SoundFx(this)
        brain = CatBrain(prefs) { s -> if (prefs.sound) sound?.play(s) }
        hidden.value = false
        buildView()
        ContextCompat.registerReceiver(
            this, screenReceiver,
            IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        prefs.sp.registerOnSharedPreferenceChangeListener(prefListener)
        ready = true
        running.value = true
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            ACT_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACT_TOGGLE_HIDE -> if (ready) setHidden(!hidden.value)
            ACT_RESET -> if (ready) placeDefault()
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (ready) { computeBounds(); clampAndApply() }
    }

    override fun onTrimMemory(level: Int) { sprites?.trim() }

    override fun onDestroy() {
        stopTicking()
        if (ready) {
            savePos()
            prefs.sp.unregisterOnSharedPreferenceChangeListener(prefListener)
            try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        }
        hideMenu()
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        view = null
        sound?.release()
        running.value = false
        hidden.value = false
        super.onDestroy()
    }

    // ---------- window ----------
    private fun computeBounds() {
        val b = brain ?: return
        var navBottom = 0
        if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            screenW = m.bounds.width(); screenH = m.bounds.height()
            navBottom = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
            screenW = dm.widthPixels; screenH = dm.heightPixels
        }
        b.maxX = (screenW - lp.width).toFloat().coerceAtLeast(0f)
        b.maxY = (screenH - navBottom - lp.height).toFloat().coerceAtLeast(0f)
    }

    private fun buildView() {
        val b = brain ?: return
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        sprites = Sprites(this, prefs.appearance)
        val d = resources.displayMetrics.density
        val size = prefs.sizeDp * d
        b.size = size
        lp = WindowManager.LayoutParams(
            (size * 1.4f).toInt(), (size * 1.25f).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        computeBounds()
        if (prefs.posX < 0) placeDefaultValues() else { b.x = prefs.posX.toFloat(); b.baseY = prefs.posY.toFloat() }
        b.x = b.x.coerceIn(0f, b.maxX); b.baseY = b.baseY.coerceIn(0f, b.maxY)
        lp.x = b.x.toInt(); lp.y = b.baseY.toInt()
        val v = CatView(this, sprites!!, b, this).apply { scale = size / 250f }
        v.visibility = if (hidden.value) View.GONE else View.VISIBLE
        wm.addView(v, lp)
        view = v
        b.start(SystemClock.uptimeMillis())
        if (!hidden.value) { stopTicking(); startTicking() }
    }

    private fun placeDefaultValues() {
        val b = brain ?: return
        b.x = b.maxX - 8 * resources.displayMetrics.density
        b.baseY = b.maxY - 96 * resources.displayMetrics.density
    }

    private fun placeDefault() { placeDefaultValues(); clampAndApply(); savePos() }

    private fun clampAndApply() {
        val b = brain ?: return
        b.x = b.x.coerceIn(0f, b.maxX); b.baseY = b.baseY.coerceIn(0f, b.maxY)
        applyPos()
    }

    private fun applyPos() {
        val b = brain ?: return
        val v = view ?: return
        val nx = b.x.toInt(); val ny = (b.baseY + b.arcY).toInt().coerceAtLeast(0)
        if (nx != lp.x || ny != lp.y) { lp.x = nx; lp.y = ny; wm.updateViewLayout(v, lp) }
    }

    private fun savePos() { brain?.let { prefs.posX = it.x.toInt(); prefs.posY = it.baseY.toInt() } }

    // ---------- ticking (adaptive rate: 30fps moving, 10fps idle, 4fps asleep, 0 when screen off/hidden) ----------
    private fun startTicking() {
        if (ticking) return
        ticking = true
        brain?.resync(SystemClock.uptimeMillis())
        handler.post(tick)
    }

    private fun stopTicking() { ticking = false; handler.removeCallbacks(tick) }

    private fun step() {
        val b = brain ?: return
        b.tick(SystemClock.uptimeMillis())
        applyPos()
        view?.invalidate()
    }

    private fun kick() { if (ticking) { handler.removeCallbacks(tick); handler.post(tick) } }

    private fun setHidden(h: Boolean) {
        hidden.value = h
        hideMenu()
        view?.visibility = if (h) View.GONE else View.VISIBLE
        if (h) stopTicking() else startTicking()
        getSystemService(NotificationManager::class.java).notify(NID, notif())
    }

    // ---------- gestures ----------
    private val now get() = SystemClock.uptimeMillis()

    override fun onTap(part: Int) {
        val b = brain ?: return
        hideMenu()
        when (part) {
            0 -> b.happy(now, if (Random.nextBoolean()) Snd.PURR else Snd.MEOW)
            1 -> if (Random.nextFloat() < 0.3f) b.roll(now) else b.happy(now, Snd.MEOW)
            else -> b.pounce(now)
        }
        kick()
    }

    override fun onDoubleTap() { brain?.playful(now); kick() }
    override fun onExcited() { brain?.excited(now); kick() }
    override fun onLongPress() { showMenu() }
    override fun onDragStart() { hideMenu(); brain?.grab(); kick() }

    override fun onDragBy(dx: Float, dy: Float) {
        val b = brain ?: return
        b.x = (b.x + dx).coerceIn(0f, b.maxX)
        b.baseY = (b.baseY + dy).coerceIn(0f, b.maxY)
        b.arcY = 0f
        applyPos()
    }

    override fun onDragEnd() { brain?.release(now); savePos(); kick() }
    override fun onFling(sign: Int) { brain?.let { it.held = false; it.run(sign, now) }; savePos(); kick() }

    // ---------- long-press menu (a second tiny overlay window) ----------
    private fun showMenu() {
        val b = brain ?: return
        hideMenu()
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xF5FFF8F0.toInt()); cornerRadius = 20 * d; setStroke((1 * d).toInt(), 0x44E8833A)
            }
            val p = (6 * d).toInt(); setPadding(p, p, p, p)
            elevation = 8 * d
        }
        fun item(label: String, action: () -> Unit) {
            col.addView(TextView(this).apply {
                text = label; textSize = 15f; setTextColor(0xFF35271C.toInt())
                setPadding((18 * d).toInt(), (11 * d).toInt(), (18 * d).toInt(), (11 * d).toInt())
                setOnClickListener { hideMenu(); action(); kick() }
            })
        }
        item("Pet") { b.happy(now, Snd.PURR) }
        item("Play") { b.playNow(now) }
        item("Nap") { b.napNow(now) }
        item(if (prefs.sound) "Sound: on" else "Sound: off") { prefs.sound = !prefs.sound }
        item("Hide for now") { setHidden(true) }
        item("Settings") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        col.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val mw = col.measuredWidth; val mh = col.measuredHeight
        val mp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (b.x + lp.width / 2f - mw / 2f).toInt().coerceIn(0, (screenW - mw).coerceAtLeast(0))
            val above = (b.baseY - mh).toInt()
            y = if (above > 0) above else (b.baseY + lp.height).toInt().coerceAtMost((screenH - mh).coerceAtLeast(0))
        }
        col.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_OUTSIDE) { hideMenu(); true } else false }
        wm.addView(col, mp)
        menu = col
        handler.postDelayed({ hideMenu() }, 7000)
    }

    private fun hideMenu() {
        menu?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        menu = null
    }

    // ---------- notification ----------
    private fun createChannel() {
        val ch = NotificationChannel(CH, "Floating cat", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun notif(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun act(a: String, req: Int) = PendingIntent.getService(
            this, req, Intent(this, CatOverlayService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_paw)
            .setContentTitle("Ginger is living on your screen")
            .setContentText(if (hidden.value) "Hiding for now" else "Tap to open settings")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, if (hidden.value) "Show" else "Hide", act(ACT_TOGGLE_HIDE, 1))
            .addAction(0, "Stop", act(ACT_STOP, 2))
            .build()
    }
}
