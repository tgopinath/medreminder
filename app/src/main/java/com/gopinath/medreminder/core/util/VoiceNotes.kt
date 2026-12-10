package com.gopinath.medreminder.core.util

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * A short voice message recorded by a family member ("Amma, BP mathirai saapidunga") that plays
 * when a medicine is due. One clip per medicine, kept in app-private storage and never synced.
 * The file name is derived from the medicine id, so no database column is needed.
 */
object VoiceNotes {
    const val MAX_SECONDS = 20

    private fun dir(context: Context) = File(context.filesDir, "voice").apply { mkdirs() }

    fun file(context: Context, medicineId: String) = File(dir(context), "$medicineId.m4a")
    fun draft(context: Context, medicineId: String) = File(dir(context), "$medicineId.draft.m4a")

    fun exists(context: Context, medicineId: String) = file(context, medicineId).let { it.exists() && it.length() > 0 }

    /** Moves a finished draft into place, replacing any earlier clip. */
    fun commitDraft(context: Context, medicineId: String): Boolean {
        val d = draft(context, medicineId)
        if (!d.exists() || d.length() == 0L) return false
        val f = file(context, medicineId)
        f.delete()
        return d.renameTo(f)
    }

    fun discardDraft(context: Context, medicineId: String) { draft(context, medicineId).delete() }
    fun delete(context: Context, medicineId: String) { file(context, medicineId).delete(); discardDraft(context, medicineId) }
    fun deleteAll(context: Context) { dir(context).deleteRecursively() }

    /** Starts recording into the draft file. The caller must hold RECORD_AUDIO and call stop(). */
    fun startRecording(context: Context, medicineId: String): MediaRecorder {
        val out = draft(context, medicineId).apply { delete() }
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(64_000)
        r.setAudioSamplingRate(44_100)
        r.setMaxDuration(MAX_SECONDS * 1000)
        r.setOutputFile(out.absolutePath)
        r.prepare()
        r.start()
        return r
    }

    /** Stops a recorder; returns false if the clip was too short to keep. */
    fun stop(recorder: MediaRecorder): Boolean = runCatching { recorder.stop(); true }.getOrDefault(false).also { recorder.release() }

    /** Plays a clip once for preview. */
    fun preview(path: File, onDone: () -> Unit): MediaPlayer? = runCatching {
        MediaPlayer().apply {
            setDataSource(path.absolutePath)
            setOnCompletionListener { it.release(); onDone() }
            prepare()
            start()
        }
    }.getOrNull()
}
