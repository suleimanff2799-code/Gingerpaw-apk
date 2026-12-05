package app.gingerpaws

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Poses cut from the 20-pose sheet (+ a generated blink frame). Files live in assets/cat/<set>/. */
enum class Pose(val file: String, val faceRight: Boolean = false) {
    SIT("sit"), SIT_BLINK("sit_blink"), LOAF_SLEEP("loaf_sleep"), STRETCH("stretch"),
    GROOM("groom"), WALK_FRONT("walk_front"), ROLL("roll"), CROUCH("crouch"),
    SIT_UP("sit_up"), CURL("curl"), LIE_HEAD("lie_head"), WALK_SIDE("walk_side", true),
    SIT_PAW("sit_paw"), LOAF("loaf"), STAND_UP("stand_up"), LEAP("leap", true),
    SIT_HAPPY("sit_happy"), POUNCE("pounce"), BACK("back"), SLEEP_SIDE("sleep_side"), YARN("yarn")
}

/** Lazy bitmap cache: only poses actually used are decoded; trim() frees them under memory pressure. */
class Sprites(private val ctx: Context, private val set: String) {
    private val cache = arrayOfNulls<Bitmap>(Pose.values().size)

    fun get(p: Pose): Bitmap = cache[p.ordinal] ?: load(p).also { cache[p.ordinal] = it }

    private fun load(p: Pose): Bitmap =
        ctx.assets.open("cat/$set/${p.file}.png").use { BitmapFactory.decodeStream(it) }!!

    fun trim() { for (i in cache.indices) cache[i] = null }
}
