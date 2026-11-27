package br.com.smartpartyspeaker

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri

/** Reproduz uma faixa escolhida no celular. O Android encaminha o áudio à saída ativa (JBL). */
class MusicController(
    private val context: Context,
    private val onStatus: (String) -> Unit
) {
    private var player: MediaPlayer? = null
    private var prepared = false
    private var sensorPaused = false
    private var level = 100

    fun select(uri: Uri) {
        releasePlayer()
        val next = MediaPlayer()
        player = next
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            next.setDataSource(context, uri)
            next.setOnPreparedListener {
                if (player !== it) return@setOnPreparedListener
                prepared = true
                setVolume(it)
                onStatus("Música pronta. Toque em Reproduzir.")
            }
            next.setOnCompletionListener {
                sensorPaused = false
                onStatus("A música terminou.")
            }
            next.setOnErrorListener { _, _, _ ->
                onStatus("Não foi possível reproduzir este arquivo.")
                releasePlayer()
                true
            }
            next.prepareAsync()
            onStatus("Carregando música...")
        } catch (_: Exception) {
            releasePlayer()
            onStatus("Não foi possível abrir este arquivo de áudio.")
        }
    }

    fun toggle() {
        val current = player
        if (current == null || !prepared) {
            onStatus("Escolha um arquivo de áudio primeiro.")
            return
        }
        if (current.isPlaying) {
            current.pause()
            sensorPaused = false
            onStatus("Pausado por você.")
        } else if (level == 0) {
            onStatus("Copo vazio: reabasteça para reproduzir.")
        } else {
            sensorPaused = false
            current.start()
            onStatus("Reproduzindo no dispositivo de áudio do celular.")
        }
    }

    fun updateLevel(percent: Int) {
        if (percent !in 0..100) return
        level = percent
        val current = player ?: return
        if (!prepared) return
        setVolume(current)
        if (percent == 0 && current.isPlaying) {
            current.pause()
            sensorPaused = true
            onStatus("Copo vazio: música pausada.")
        } else if (percent > 0 && sensorPaused) {
            sensorPaused = false
            current.start()
            onStatus("Copo reabastecido: música retomada.")
        }
    }

    private fun setVolume(current: MediaPlayer) {
        val volume = level / 100f
        current.setVolume(volume, volume)
    }

    private fun releasePlayer() {
        prepared = false
        sensorPaused = false
        player?.release()
        player = null
    }

    fun close() = releasePlayer()
}
