package com.example.util

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * 轻量本地录音/回放工具（AAC / m4a，低码率 48kbps 单声道）。
 * 音频统一持久化至 filesDir/audio_notes/，不依赖 cacheDir。
 */
class AudioNoteRecorder(private val context: Context) {
  private var recorder: MediaRecorder? = null
  var currentFilePath: String? = null
    private set
  private var startTimeMs: Long = 0L

  val isRecording: Boolean
    get() = recorder != null

  fun startRecording(): Result<String> = runCatching {
    stopRecordingAndGetDurationSec()
    val dir = File(context.filesDir, "audio_notes").apply { mkdirs() }
    val outFile = File(dir, "order_${System.currentTimeMillis()}.m4a")
    val mr =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        MediaRecorder(context)
      } else {
        @Suppress("DEPRECATION") MediaRecorder()
      }
    mr.setAudioSource(MediaRecorder.AudioSource.MIC)
    mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
    mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
    mr.setAudioEncodingBitRate(48_000)
    mr.setAudioSamplingRate(24_000)
    mr.setAudioChannels(1)
    mr.setOutputFile(outFile.absolutePath)
    mr.prepare()
    mr.start()

    recorder = mr
    currentFilePath = outFile.absolutePath
    startTimeMs = System.currentTimeMillis()
    outFile.absolutePath
  }

  /**
   * 停止并立即释放 MediaRecorder，返回录音时长（秒）。
   */
  fun stopRecordingAndGetDurationSec(): Int {
    val mr = recorder ?: return 0
    val durationSec = (((System.currentTimeMillis() - startTimeMs) / 1000L).toInt()).coerceAtLeast(1)
    runCatching { mr.stop() }
    runCatching { mr.reset() }
    runCatching { mr.release() }
    recorder = null
    return durationSec
  }

  fun cancelAndDelete() {
    val path = currentFilePath
    stopRecordingAndGetDurationSec()
    currentFilePath = null
    if (path != null) {
      runCatching { File(path).delete() }
    }
  }

  fun release() {
    val mr = recorder ?: return
    runCatching { mr.stop() }
    runCatching { mr.reset() }
    runCatching { mr.release() }
    recorder = null
  }
}

class AudioNotePlayer {
  private var player: MediaPlayer? = null
  var playingPath: String? = null
    private set

  fun play(path: String, onCompletion: () -> Unit): Result<Unit> = runCatching {
    stop()
    val file = File(path)
    require(file.exists()) { "录音文件不存在" }
    val mp = MediaPlayer()
    mp.setDataSource(file.absolutePath)
    mp.setOnCompletionListener {
      stop()
      onCompletion()
    }
    mp.prepare()
    mp.start()
    player = mp
    playingPath = path
  }

  fun stop() {
    val mp = player ?: return
    runCatching {
      if (mp.isPlaying) mp.stop()
    }
    runCatching { mp.reset() }
    runCatching { mp.release() }
    player = null
    playingPath = null
  }
}

fun formatDurationSeconds(seconds: Int): String {
  val safe = seconds.coerceAtLeast(0)
  val m = safe / 60
  val s = safe % 60
  return "%02d:%02d".format(m, s)
}
