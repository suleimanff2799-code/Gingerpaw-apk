package app.gingerpaws

import android.content.Context
import android.content.SharedPreferences

/** All user settings. Reads are cheap (in-memory map), so the engine reads them live. */
class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("gingerpaws", Context.MODE_PRIVATE)

    var sizeDp: Int
        get() = sp.getInt("sizeDp", 110)
        set(v) = sp.edit().putInt("sizeDp", v).apply()
    var speed: Float
        get() = sp.getFloat("speed", 1f)
        set(v) = sp.edit().putFloat("speed", v).apply()
    /** 0 = calm, 1 = normal, 2 = lively */
    var freq: Int
        get() = sp.getInt("freq", 1)
        set(v) = sp.edit().putInt("freq", v).apply()
    var autoMove: Boolean
        get() = sp.getBoolean("autoMove", true)
        set(v) = sp.edit().putBoolean("autoMove", v).apply()
    var autoSleep: Boolean
        get() = sp.getBoolean("autoSleep", true)
        set(v) = sp.edit().putBoolean("autoSleep", v).apply()
    var sound: Boolean
        get() = sp.getBoolean("sound", false)
        set(v) = sp.edit().putBoolean("sound", v).apply()
    var posX: Int
        get() = sp.getInt("posX", -1)
        set(v) = sp.edit().putInt("posX", v).apply()
    var posY: Int
        get() = sp.getInt("posY", -1)
        set(v) = sp.edit().putInt("posY", v).apply()
    var appearance: String
        get() = sp.getString("appearance", "classic") ?: "classic"
        set(v) = sp.edit().putString("appearance", v).apply()
}
