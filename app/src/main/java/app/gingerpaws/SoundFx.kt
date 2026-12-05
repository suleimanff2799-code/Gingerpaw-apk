package app.gingerpaws

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock

class SoundFx(ctx: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ids = mapOf(
        Snd.MEOW to pool.load(ctx, R.raw.meow, 1),
        Snd.PURR to pool.load(ctx, R.raw.purr, 1),
        Snd.SLEEP to pool.load(ctx, R.raw.sleep, 1),
        Snd.PLAY to pool.load(ctx, R.raw.play, 1),
    )
    private var lastAt = 0L

    fun play(s: Snd) {
        val now = SystemClock.uptimeMillis()
        if (now - lastAt < 700) return   // never spammy
        lastAt = now
        ids[s]?.let { pool.play(it, 0.6f, 0.6f, 1, 0, 1f) }
    }

    fun release() = pool.release()
}
