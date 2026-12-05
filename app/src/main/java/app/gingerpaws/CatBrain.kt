package app.gingerpaws

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class Snd { MEOW, PURR, SLEEP, PLAY }

/** One beat of an animation script. Poses are crossfaded; everything else is procedural motion. */
class Step(
    val pose: Pose, val ms: Long,
    val alt: Pose? = null, val altMs: Long = 160L,   // alternate with another pose (gait, licking, scratching)
    val move: Float = 0f,        // horizontal speed in cat-sizes/second along `dir`
    val arc: Float = 0f,         // jump height in cat-sizes (half-sine over the step)
    val bob: Float = 0f,         // gait bounce
    val breathe: Float = 1f,     // breathing amplitude multiplier
    val rock: Float = 0f,        // rocking angle in degrees
    val blink: Boolean = false, val mirror: Boolean? = null, val snd: Snd? = null,
)

enum class Act(val base: Float, val moves: Boolean = false) {
    LOOK(2.2f), GROOM(1.6f), SCRATCH(0.8f), STRETCH(1.1f), WALK(2.6f, true), RUN(0.8f, true),
    JUMP(0.8f, true), PLAY(1.5f), ROLL(0.6f), SLEEP(0.4f)
}

/**
 * Autonomous behaviour engine: weighted random actions, each a script of Steps that always starts and ends
 * in the sitting pose, with bridge poses between (so transitions are never abrupt). Pure logic, no Android deps.
 */
class CatBrain(private val prefs: Prefs, private val onSound: (Snd) -> Unit) {
    private val rnd = Random(System.nanoTime())

    // geometry (pixels), set by the service
    var x = 0f; var baseY = 0f; var maxX = 0f; var maxY = 0f; var size = 1f
    var dir = 1; var mirror = false

    // render state read by CatView
    var pose = Pose.SIT; var prev = Pose.SIT; var fade = 1f
    var scaleX = 1f; var scaleY = 1f; var rot = 0f; var bob = 0f; var arcY = 0f
    var heartsUntil = 0L
    var held = false
    var fast = false          // needs a high frame rate right now
    var asleep = false

    private var steps: List<Step> = listOf(Step(Pose.SIT, 2500, blink = true))
    private var idx = 0
    private var stepStart = 0L
    private var last = 0L
    private var restNext = true
    private val recent = ArrayDeque<Act>()
    private var tired = 0f
    private var blinkUntil = 0L
    private var nextBlink = 0L
    private var lastArc = 0f

    fun start(now: Long) { last = now; stepStart = now; nextBlink = now + 3000 }
    fun resync(now: Long) { last = now }

    private fun show(p: Pose) {
        if (p == pose) return
        val bothSit = (p == Pose.SIT || p == Pose.SIT_BLINK) && (pose == Pose.SIT || pose == Pose.SIT_BLINK)
        prev = pose; pose = p; fade = if (bothSit) 1f else 0f
    }

    /** Advances the simulation. Returns true when the window must move. */
    fun tick(now: Long): Boolean {
        val dt = (now - last).coerceIn(0L, 100L) / 1000f
        last = now
        val t = now / 1000f
        if (held) {
            show(Pose.STAND_UP); fade = min(1f, fade + dt / 0.11f)
            rot = 4f * sin(t * 2 * PI.toFloat() * 2f); bob = 0f; arcY = 0f; scaleX = 1f; scaleY = 1f
            fast = true
            return false
        }
        var s = steps[idx]
        if (now - stepStart >= s.ms) { advance(now); s = steps[idx] }
        val el = now - stepStart

        var want = s.pose
        val alt = s.alt
        if (alt != null && (el / s.altMs) % 2L == 1L) want = alt
        if (s.blink && want == Pose.SIT) {
            if (now >= nextBlink) { blinkUntil = now + 140; nextBlink = now + rnd.nextLong(2200, 6500) }
            if (now < blinkUntil) want = Pose.SIT_BLINK
        }
        show(want)
        fade = min(1f, fade + dt / 0.11f)

        if (!asleep) tired += dt * 0.012f
        val period = if (asleep) 4.2f else 3.0f
        val w = 2f * PI.toFloat() * t / period
        scaleY = 1f + 0.013f * s.breathe * sin(w)
        scaleX = 1f - 0.006f * s.breathe * sin(w)
        val sway = if (asleep) 0f else 0.6f * sin(t * 2f * PI.toFloat() / 5.1f)
        rot = s.rock * sin(t * 2f * PI.toFloat() * 1.3f) + sway
        bob = if (s.bob > 0f) -abs(sin(t * 2f * PI.toFloat() * 2.4f)) * s.bob * size else 0f
        val p = (el.toFloat() / s.ms).coerceIn(0f, 1f)
        arcY = if (s.arc > 0f) -sin(PI.toFloat() * p) * s.arc * size else 0f

        var moved = false
        if (s.move != 0f) {
            val target = x + dir * s.move * size * prefs.speed * dt
            val nx = target.coerceIn(0f, maxX)
            if (nx != x) { x = nx; moved = true }
            if (target < 0f || target > maxX) { dir = -dir; stepStart = now - s.ms }   // hit the edge: turn around
        }
        fast = s.move != 0f || fade < 1f || s.arc > 0f || s.bob > 0f || s.rock > 0f
        val arcChanged = arcY != lastArc
        lastArc = arcY
        return moved || arcChanged
    }

    private fun advance(now: Long) {
        idx++
        if (idx >= steps.size) finish(now) else begin(now)
    }

    private fun begin(now: Long) {
        val s = steps[idx]
        stepStart = now
        s.mirror?.let { mirror = it }
        s.snd?.let(onSound)
        asleep = s.pose == Pose.CURL || s.pose == Pose.SLEEP_SIDE
        if (asleep) tired = 0f
    }

    private fun set(list: List<Step>, now: Long) { steps = list; idx = 0; begin(now) }

    private fun freqFactor() = when (prefs.freq) { 0 -> 1.8f; 2 -> 0.5f; else -> 1f }

    private fun finish(now: Long) {
        if (restNext) {
            restNext = false
            set(listOf(Step(Pose.SIT, (rnd.nextLong(3500, 11000) * freqFactor()).toLong(), blink = true)), now)
        } else {
            val a = pick()
            recent.addLast(a); if (recent.size > 3) recent.removeFirst()
            restNext = true
            set(build(a), now)
        }
    }

    private fun pick(): Act {
        val acts = Act.values()
        val w = FloatArray(acts.size) { i ->
            val a = acts[i]
            var v = a.base
            if (a.moves && !prefs.autoMove) v = 0f
            if (a == Act.SLEEP) v = if (prefs.autoSleep) a.base + tired * 2.5f else 0f
            if (a in recent) v *= 0.15f   // avoid repetition
            v
        }
        var r = rnd.nextFloat() * w.sum()
        for (i in acts.indices) { r -= w[i]; if (r <= 0f) return acts[i] }
        return Act.LOOK
    }

    private fun chooseDir() {
        dir = when { x < maxX * 0.2f -> 1; x > maxX * 0.8f -> -1; else -> if (rnd.nextBoolean()) 1 else -1 }
    }

    private fun build(a: Act): List<Step> = when (a) {
        Act.LOOK -> buildList {
            repeat(2 + rnd.nextInt(2)) {
                add(when (rnd.nextInt(5)) {
                    0 -> Step(Pose.SIT, rnd.nextLong(900, 1800), blink = true, mirror = false)
                    1 -> Step(Pose.SIT, rnd.nextLong(900, 1800), blink = true, mirror = true)
                    2 -> Step(Pose.SIT_UP, rnd.nextLong(1200, 2200), mirror = rnd.nextBoolean())
                    3 -> Step(Pose.LOAF, rnd.nextLong(1200, 2000), mirror = rnd.nextBoolean())
                    else -> Step(Pose.BACK, 1400)
                })
            }
            add(Step(Pose.SIT, 600, blink = true))
        }
        Act.GROOM -> listOf(
            Step(Pose.SIT, 400, blink = true),
            Step(Pose.GROOM, rnd.nextLong(2200, 3400), alt = Pose.SIT, altMs = 750, rock = 1f),
            Step(Pose.GROOM, 1800, rock = 1f), Step(Pose.SIT, 500, blink = true))
        Act.SCRATCH -> listOf(
            Step(Pose.SIT, 300), Step(Pose.SIT_PAW, 2000, alt = Pose.SIT, altMs = 240, rock = 2.5f),
            Step(Pose.SIT, 500, blink = true))
        Act.STRETCH -> listOf(
            Step(Pose.SIT, 300), Step(Pose.CROUCH, 450), Step(Pose.STRETCH, 2800, breathe = 2.5f),
            Step(Pose.CROUCH, 350), Step(Pose.SIT, 500, blink = true))
        Act.WALK -> { chooseDir(); listOf(
            Step(Pose.WALK_FRONT, 300),
            Step(Pose.WALK_SIDE, rnd.nextLong(2500, 6500), move = 0.5f, bob = 0.025f, breathe = 0f),
            Step(Pose.WALK_FRONT, 300), Step(Pose.SIT, 600, blink = true)) }
        Act.RUN -> { chooseDir(); listOf(
            Step(Pose.WALK_FRONT, 200),
            Step(Pose.WALK_SIDE, rnd.nextLong(1800, 3200), alt = Pose.LEAP, altMs = 180, move = 1.6f, bob = 0.05f, breathe = 0f),
            Step(Pose.WALK_FRONT, 250), Step(Pose.SIT, 700, blink = true)) }
        Act.JUMP -> { chooseDir(); listOf(
            Step(Pose.SIT, 250), Step(Pose.POUNCE, 500, rock = 2f),
            Step(Pose.LEAP, 750, move = 1.0f, arc = 0.8f, breathe = 0f),
            Step(Pose.WALK_SIDE, 250, move = 0.3f), Step(Pose.WALK_FRONT, 250), Step(Pose.SIT, 500, blink = true)) }
        Act.PLAY -> if (rnd.nextBoolean()) listOf(
            Step(Pose.SIT, 300), Step(Pose.CROUCH, 500),
            Step(Pose.YARN, 2400, alt = Pose.POUNCE, altMs = 650, rock = 1.5f, snd = Snd.PLAY),
            Step(Pose.YARN, 1800), Step(Pose.SIT_HAPPY, 700), Step(Pose.SIT, 400, blink = true))
        else listOf(
            Step(Pose.SIT, 300), Step(Pose.SIT_PAW, 1100, alt = Pose.STAND_UP, altMs = 320, snd = Snd.PLAY),
            Step(Pose.STAND_UP, 900, arc = 0.1f, rock = 3f), Step(Pose.POUNCE, 600), Step(Pose.SIT, 400, blink = true))
        Act.ROLL -> listOf(
            Step(Pose.SIT, 300), Step(Pose.CROUCH, 400), Step(Pose.ROLL, 2800, rock = 7f, breathe = 1.5f),
            Step(Pose.CROUCH, 400), Step(Pose.SIT, 400, blink = true))
        Act.SLEEP -> listOf(
            Step(Pose.SIT, 300), Step(Pose.LOAF, 1400), Step(Pose.LOAF_SLEEP, 1800, breathe = 1.8f),
            Step(if (rnd.nextBoolean()) Pose.CURL else Pose.SLEEP_SIDE, rnd.nextLong(20000, 55000), breathe = 2.2f, snd = Snd.SLEEP),
            Step(Pose.LOAF_SLEEP, 1200, breathe = 1.8f), Step(Pose.STRETCH, 2800, breathe = 2.5f),
            Step(Pose.SIT, 600, blink = true))
    }

    // ---- reactions (interrupt whatever is happening, then fall back into the normal rest/act cycle) ----
    private fun interrupt(list: List<Step>, now: Long) {
        held = false; restNext = true; set(list, now)
    }

    private fun sleeping() = steps[idx].pose.let { it == Pose.CURL || it == Pose.SLEEP_SIDE || it == Pose.LOAF_SLEEP }

    private fun wake(now: Long) {
        interrupt(listOf(Step(Pose.LOAF_SLEEP, 500), Step(Pose.STRETCH, 1800, breathe = 2f),
            Step(Pose.SIT_HAPPY, 900, arc = 0.08f)), now)
    }

    fun happy(now: Long, snd: Snd) {
        if (sleeping()) return wake(now)
        heartsUntil = now + 1800
        interrupt(listOf(Step(Pose.SIT_HAPPY, 300, arc = 0.12f, snd = snd),
            Step(Pose.SIT_HAPPY, 1500, breathe = 2.2f, rock = 1.5f), Step(Pose.SIT, 400, blink = true)), now)
    }

    fun playful(now: Long) {
        if (sleeping()) return wake(now)
        interrupt(listOf(Step(Pose.STAND_UP, 500, arc = 0.2f, snd = Snd.PLAY),
            Step(Pose.SIT_PAW, 900, alt = Pose.STAND_UP, altMs = 250, rock = 2f),
            Step(Pose.POUNCE, 500), Step(Pose.YARN, 1500, alt = Pose.POUNCE, altMs = 500),
            Step(Pose.SIT, 400, blink = true)), now)
    }

    fun excited(now: Long) {
        if (sleeping()) return wake(now)
        heartsUntil = now + 2200
        chooseDir()
        interrupt(listOf(Step(Pose.STAND_UP, 400, arc = 0.25f, snd = Snd.PLAY),
            Step(Pose.LEAP, 450, move = 0.5f, arc = 0.5f), Step(Pose.SIT_PAW, 600, alt = Pose.STAND_UP, altMs = 200, rock = 3f),
            Step(Pose.STAND_UP, 500, arc = 0.2f), Step(Pose.SIT_HAPPY, 900, arc = 0.12f)), now)
    }

    fun roll(now: Long) {
        if (sleeping()) return wake(now)
        interrupt(build(Act.ROLL), now)
    }

    fun pounce(now: Long) {
        if (sleeping()) return wake(now)
        interrupt(listOf(Step(Pose.CROUCH, 400), Step(Pose.POUNCE, 500, rock = 2f, snd = Snd.PLAY),
            Step(Pose.YARN, 1400, alt = Pose.POUNCE, altMs = 450), Step(Pose.SIT, 400, blink = true)), now)
    }

    fun run(sign: Int, now: Long) {
        dir = if (sign < 0) -1 else 1
        interrupt(listOf(Step(Pose.WALK_FRONT, 150),
            Step(Pose.WALK_SIDE, 1300, alt = Pose.LEAP, altMs = 170, move = 1.9f, bob = 0.05f, breathe = 0f),
            Step(Pose.WALK_FRONT, 250), Step(Pose.SIT, 300, blink = true)), now)
    }

    fun grab() { held = true; asleep = false }
    fun release(now: Long) {
        interrupt(listOf(Step(Pose.CROUCH, 500), Step(Pose.SIT_HAPPY, 600), Step(Pose.SIT, 300, blink = true)), now)
    }

    fun napNow(now: Long) = interrupt(build(Act.SLEEP), now)
    fun playNow(now: Long) = interrupt(build(Act.PLAY), now)
}
