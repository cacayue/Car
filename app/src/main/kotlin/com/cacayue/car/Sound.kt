package com.cacayue.car

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

class GameSound(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ids = listOf(R.raw.motor, R.raw.drop, R.raw.depart, R.raw.clear, R.raw.jam)
        .associateWith { pool.load(context, it, 1) }

    fun play(sound: Int, pitch: Float = 1f) {
        val volume = if (sound == R.raw.drop) .32f else .72f
        pool.play(ids.getValue(sound), volume, volume, 1, 0, pitch)
    }
    fun silence() = pool.autoPause()
    fun close() = pool.release()
}
