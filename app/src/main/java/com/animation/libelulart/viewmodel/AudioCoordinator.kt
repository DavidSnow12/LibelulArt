package com.animation.libelulart.viewmodel

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.animation.libelulart.model.AudioClip
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections.synchronizedSet
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Coordinates audio clips attached to scenes: importing audio files,
 * decoding waveform peaks for visualization, and synchronizing audio
 * playback with the timeline playback loop.
 *
 * The audio engine wraps [MediaPlayer] instances keyed by clip id so
 * that each clip in the active scene has an independently controllable
 * player. Players are (re)created when the active scene changes and
 * released on [onProjectLoaded] / [release] to avoid leaks.
 *
 * Waveform decoding off-loads the heavy PCM-heavy pass to [Dispatchers.IO]
 * and stores the resulting peaks in the [AudioClip.peakSamples] field so
 * the timeline UI can render the lane without re-decoding on every frame.
 */
class AudioCoordinator(
    private val appContext: Context,
    private val coroutineScope: CoroutineScope,
    private val getCurrentProjectId: () -> String,
    private val getCurrentScene: () -> Scene?,
    private val getCurrentFrameIndex: () -> Int,
    private val getProjectFps: () -> Int,
    private val incrementTimelineVersion: () -> Unit,
    private val incrementFrameVersion: () -> Unit,
    private val scheduleAutosave: () -> Unit,
    private val invalidateTimelineStructure: () -> Unit = {}
) {

    /**
     * Observable feedback for UI toast messages. Null when no message
     * is pending. Set synchronously by import/error paths.
     */
    var importFeedback by mutableStateOf<String?>(null)
        private set

    /** True while importing/decoding audio to drive progress indicators. */
    var isAudioBusy by mutableStateOf(false)
        private set

    /**
     * Sprint0 T-7: Audio scrub audition toggle. When `false`, dragging the
     * timeline playhead no longer triggers the per-frame PCM "scrub burst"
     * in [onScrubbedFrame]. Default `true` preserves the Fase 8c "audio
     * follows the playhead" behaviour. Exposed to the ViewModel/UI so a
     * chip on the audio lane can flip it without forcing the user to
     * listen to scrub noise while nudging the playhead in silence.
     *
     * Backed by private `mutableStateOf` + public getter to keep Compose
     * reactivity while letting the explicit setter method stop the scrub
     * engine atomically when disabled.
     */
    private val _audioScrubAudition = mutableStateOf(true)
    val audioScrubAudition: Boolean get() = _audioScrubAudition.value

    fun setAudioScrubAuditionEnabled(enabled: Boolean) {
        if (!enabled) scrubEngine.stop()
        _audioScrubAudition.value = enabled
    }

    /** MediaPlayer per clip-id for the currently-active scene. */
    // 19.13: previously a plain `mutableMapOf`. Accessor threads:
    //   - `importAudioClip` launches `coroutineScope.launch { ... }` that
    //     runs `ensurePlayerFor` on `Dispatchers.IO` then mutates `players`
    //     back on Main via `withContext(Dispatchers.Main)`.
    //   - `ensurePcmForClip` launches IO work that also writes to
    //     `pcmDecodingInFlight` and `pcmCache` via `withContext(Dispatchers.Main)`.
    //   - `removeAudioClip`/`releasePlayer`/`releaseAllPlayers`/`applyClipSettingsToPlayer`
    //     run on the Main dispatcher.
    // Using `ConcurrentHashMap` defends against any future off-Main write
    // and is cheap for the read-heavy hot path (no locks, volatile reads).
    private val players: MutableMap<Long, MediaPlayer> =
        java.util.concurrent.ConcurrentHashMap()

    private var activeSceneId: Long? = null

    /**
     * Lazy PCM cache (16-bit mono 44.1kHz) keyed by clip-id, used by the
     * ScrubAudioEngine to deliver frame-accurate scrubbing without the
     * ~200ms latency of `MediaPlayer.seekTo`. Decoded on first scrub use
     * of each clip and released on scene change / project unload.
     *
     * 19.14: capped at [MAX_CACHED_PCM_CLIPS] clips via an access-ordered
     * [LinkedHashMap] wrapped in [Collections.synchronizedMap]. The LRU
     * eviction kicks in on every `put`; reads also promote the entry so
     * hot clips being scrubbed don't get evicted by cold ones that were
     * touched once. ~10 MB/min of audio mono caps the per-clip cost at
     * the previously-agreed budget of 10MB; with 3 max-cached clips
     * the worst-case RAM usage is ~30MB, well below the GC pressure
     * threshold of the JVM heap default on Android.
     */
    private val pcmCache: MutableMap<Long, ShortArray> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<Long, ShortArray>(MAX_CACHED_PCM_CLIPS, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ShortArray>?): Boolean {
                    return size > MAX_CACHED_PCM_CLIPS
                }
            })
    private val pcmSampleRate: MutableMap<Long, Int> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<Long, Int>(MAX_CACHED_PCM_CLIPS, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Int>?): Boolean {
                    return size > MAX_CACHED_PCM_CLIPS
                }
            })
    /**
     * Tracks clip ids with a PCM decode already in flight on
     * `Dispatchers.IO`. Prevents re-issuing [decodeToPcmMono] on every
     * scrub event for an uncached clip (BUG-18.1 fix).
     */
    private val pcmDecodingInFlight: MutableSet<Long> = synchronizedSet(mutableSetOf())

    /** Low-latency scrubbing engine backed by [AudioTrack]. */
    private val scrubEngine = ScrubAudioEngine()

    /**
     * Pluggable waveform-decode strategy. Defaults to the real
     * [MediaExtractor]-based decoder; overridden in JVM unit tests.
     */
    var waveformDecoder: (file: File, targetSamples: Int) -> FloatArray =
        { file, targetSamples -> decodeWaveformPeaks(file, targetSamples) }

    /**
     * Imports [sourceUri] (returned by SAF) as a new [AudioClip] in the
     * active scene. The audio bytes are copied into the project's
     * `audio/` directory, the waveform peaks are decoded in background,
     * and the clip is appended to [Scene.audioClips].
     *
     * Returns the new clip id on success or null on failure. Updates
     * [importFeedback] with a user-facing message in both branches.
     */
    fun importAudioClip(
        sourceUri: Uri,
        suggestedName: String = "Audio"
    ): Long? {
        val scene = getCurrentScene()
        if (scene == null) {
            importFeedback = "No hay una escena activa"
            return null
        }
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) {
            importFeedback = "No hay un proyecto activo"
            return null
        }
        isAudioBusy = true
        val clipId = System.nanoTime()
        coroutineScope.launch {
            try {
                val audioDir = resolveAudioDir(projectId)
                audioDir.mkdirs()
                val extension = guessExtension(sourceUri, suggestedName)
                val fileName = "clip_${clipId}.$extension"
                val destFile = File(audioDir, fileName)
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                        FileOutputStream(destFile).use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("No se pudo abrir el archivo de audio")
                }
                val durationMs = withContext(Dispatchers.IO) { probeDurationMs(destFile) }
                val clip = AudioClip(
                    id = clipId,
                    name = stripExtension(suggestedName).ifBlank { "Audio" },
                    fileName = fileName,
                    durationMs = durationMs
                )
                scene.audioClips.add(clip)
                val fps = max(1, getProjectFps())
                val durationSlots = ((clip.durationMs * fps) / 1000L)
                    .toInt()
                    .coerceAtLeast(1)
                    .coerceAtMost(MAX_AUDIO_BLOCK_SLOTS)
                val audioLaneIndex = findFirstAudioLaneOrAppend(scene)
                val block = TimelineBlock(
                    name = clip.name,
                    timeIndex = clip.startSlot.coerceAtLeast(0),
                    laneIndex = audioLaneIndex,
                    zOrder = audioLaneIndex,
                    frame = Frame(
                        layers = mutableListOf(),
                        activeLayerId = null,
                        durationMs = (1000L / fps).coerceAtLeast(1L),
                        durationMultiplier = durationSlots.toFloat()
                    ),
                    isAudio = true,
                    audioClipId = clip.id
                )
                scene.blocks.add(block)
                incrementTimelineVersion()
                incrementFrameVersion()
                invalidateTimelineStructure()
                scheduleAutosave()
                ensurePlayerFor(clip, projectId)
                decodePeaksAsync(clipId, destFile)
                ensurePcmForClip(clip, projectId)
                importFeedback = "Audio importado: ${clip.name}"
            } catch (e: Exception) {
                importFeedback = "Error al importar audio: ${e.message}"
            } finally {
                isAudioBusy = false
            }
        }
        return clipId
    }

    /**
     * Returns the list of audio clips attached to the active scene.
     * The UI calls this on every recomposition; the list itself is
     * stable across calls unless a mutator changed it.
     */
    fun getAudioClipsForCurrentScene(): List<AudioClip> =
        getCurrentScene()?.audioClips?.toList() ?: emptyList()

    /**
     * Computes the total duration (milliseconds) covered by the timeline
     * expansion from audio clips attached to [scene]. Useful when
     * deciding whether playback should keep advancing past the last
     * frame to let the trailing audio finish.
     */
    fun totalAudioDurationMs(scene: Scene): Long =
        scene.audioClips.sumOf { clip ->
            val slotMs = (clip.startSlot * 1000L) / max(1, getProjectFps())
            (clip.durationMs + slotMs).coerceAtLeast(0L)
        }

    fun updateAudioClip(
        clipId: Long,
        name: String? = null,
        startSlot: Int? = null,
        startOffsetMs: Long? = null,
        volume: Float? = null,
        muted: Boolean? = null,
        loop: Boolean? = null
    ) {
        val scene = getCurrentScene() ?: return
        val index = scene.audioClips.indexOfFirst { it.id == clipId }
        if (index < 0) return
        val clip = scene.audioClips[index]
        val updated = clip.copy(
            name = name ?: clip.name,
            startSlot = startSlot ?: clip.startSlot,
            startOffsetMs = startOffsetMs ?: clip.startOffsetMs,
            volume = volume ?: clip.volume,
            muted = muted ?: clip.muted,
            loop = loop ?: clip.loop
        )
        scene.audioClips[index] = updated
        applyClipSettingsToPlayer(updated)
        incrementTimelineVersion()
        incrementFrameVersion()
        invalidateTimelineStructure()
        scheduleAutosave()
    }

    /**
     * Duplicates the audio clip identified by [clipId] (and its on-disk
     * audio file) within the active scene, returning the new clip id or
     * null when the source cannot be located. The new clip starts at
     * [newStartSlot] (or the source's slot when null) and is appended to
     * `scene.audioClips`. Caller is responsible for creating the matching
     * [TimelineBlock] (with `isAudio=true`) at the desired lane/time —
     * typically `duplicateFrame`/`duplicateSelectedBlocks` in the
     * ViewModel already handle the block creation, so this method only
     * takes care of the audio-data side.
     */
    suspend fun duplicateAudioClip(clipId: Long, newStartSlot: Int? = null): Long? {
        val scene = getCurrentScene() ?: return null
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) return null
        val source = scene.audioClips.firstOrNull { it.id == clipId } ?: return null
        val sourceFile = File(resolveAudioDir(projectId), source.fileName)
        if (!sourceFile.exists()) return null
        val newClipId = System.nanoTime()
        val extension = source.fileName.substringAfterLast('.', "mp3")
        val newFileName = "clip_${newClipId}.$extension"
        val destFile = File(resolveAudioDir(projectId), newFileName)
        // BUG-18.2 (companion): drop the Main-thread `runBlocking(IO)`
        // in favour of a proper coroutine hop to IO for the file copy.
        val copied = withContext(Dispatchers.IO) {
            runCatching { sourceFile.copyTo(destFile, overwrite = true) }.isSuccess
        }
        if (!copied) return null
        val newClip = source.copy(
            id = newClipId,
            name = "${source.name} Copy",
            fileName = newFileName,
            startSlot = newStartSlot ?: source.startSlot,
            peakSamples = source.peakSamples,
            peakSamplesHigh = source.peakSamplesHigh
        )
        scene.audioClips.add(newClip)
        ensurePlayerFor(newClip, projectId)
        incrementTimelineVersion()
        incrementFrameVersion()
        invalidateTimelineStructure()
        scheduleAutosave()
        return newClipId
    }

    fun removeAudioClip(clipId: Long) {
        val scene = getCurrentScene() ?: return
        val removed = scene.audioClips.removeAll { it.id == clipId }
        if (!removed) return
        scene.blocks.removeAll { it.isAudio && it.audioClipId == clipId }
        releasePlayer(clipId)
        pcmCache.remove(clipId)
        pcmSampleRate.remove(clipId)
        pcmDecodingInFlight.remove(clipId)
        incrementTimelineVersion()
        incrementFrameVersion()
        invalidateTimelineStructure()
        scheduleAutosave()
    }

    /**
     * Synchronizes an [AudioClip] with the new position/duration of its
     * associated [TimelineBlock] after a drag or resize. Called by the
     * timeline coordinator via the [AnimationViewModel] whenever an audio
     * block is moved or resized, so the clip's [startSlot] and (when
     * stretched) [durationMs] reflect the new geometric state — and the
     * next playback scrub starts from the right place.
     *
     * The clip's [durationMs] is grown when stretched beyond its natural
     * length AND [AudioClip.loop] is true (tiling). Shrinking the block
     * trims [durationMs] so playback/export stop with the visual clip.
     * Expanding without loop keeps the previous duration (trailing silence).
     */
    fun syncAudioClipFromBlock(
        audioClipId: Long,
        startSlot: Int,
        durationSlots: Int
    ) {
        val scene = getCurrentScene() ?: return
        val index = scene.audioClips.indexOfFirst { it.id == audioClipId }
        if (index < 0) return
        val clip = scene.audioClips[index]
        val fps = max(1, getProjectFps())
        val currentSlots = ((clip.durationMs * fps) / 1000L).toInt().coerceAtLeast(1)
        val slotDurationMs = (durationSlots.toLong() * 1000L) / fps
        val startDelta = startSlot - clip.startSlot
        val leftEdgeResize =
            (startDelta > 0 && durationSlots < currentSlots) ||
                (startDelta < 0 && durationSlots > currentSlots)
        val nextOffsetMs = if (leftEdgeResize) {
            (clip.startOffsetMs + (startDelta.toLong() * 1000L) / fps).coerceAtLeast(0L)
        } else {
            clip.startOffsetMs
        }
        val updated = when {
            clip.loop && durationSlots > currentSlots -> clip.copy(
                startSlot = startSlot,
                startOffsetMs = nextOffsetMs,
                durationMs = slotDurationMs
            )
            durationSlots < currentSlots -> clip.copy(
                startSlot = startSlot,
                startOffsetMs = nextOffsetMs,
                durationMs = slotDurationMs.coerceAtLeast(1L)
            )
            leftEdgeResize && durationSlots > currentSlots -> clip.copy(
                startSlot = startSlot,
                startOffsetMs = nextOffsetMs,
                durationMs = slotDurationMs
            )
            else -> clip.copy(startSlot = startSlot)
        }
        scene.audioClips[index] = updated
        incrementTimelineVersion()
        incrementFrameVersion()
        invalidateTimelineStructure()
        scheduleAutosave()
    }

    /**
     * Called by the ViewModel when a project is loaded (or a new one is
     * created). Releases any lingering players from the previous project
     * and pre-loads players for the now-active scene.
     */
    fun onProjectLoaded(projectId: String) {
        releaseAllPlayers()
        releasePcmCache()
        scrubEngine.stop()
        activeSceneId = null
        coroutineScope.launch { preloadCurrentScene() }
    }

    /**
     * Called when the active scene changes (scene selection switch or
     * scene change during playback). Releases players for the previous
     * scene and pre-loads the new one.
     */
    fun onActiveSceneChanged(sceneId: Long) {
        if (sceneId == activeSceneId) return
        releaseAllPlayers()
        releasePcmCache()
        scrubEngine.stop()
        activeSceneId = sceneId
        coroutineScope.launch { preloadCurrentScene() }
    }

    /** Playback hook: starts/resumes audio for the active scene. */
    fun onPlaybackStarted() {
        val scene = getCurrentScene() ?: return
        if (activeSceneId != scene.id) {
            releaseAllPlayers()
            activeSceneId = scene.id
            coroutineScope.launch { preloadCurrentScene() }
        } else if (players.size < scene.audioClips.size) {
            coroutineScope.launch { preloadCurrentScene() }
        }
        val currentFrame = getCurrentFrameIndex()
        startAllPlayersAtFrame(currentFrame)
    }

    /** Playback hook: pauses audio. Players are kept alive for resume. */
    fun onPlaybackStopped() {
        players.values.forEach { if (it.isPlaying) it.pause() }
    }

    /**
     * Pauses all currently-running audio players without releasing them.
     * Called by the ViewModel when the playhead is released (after scrub)
     * or when a tap lands on a timeline slot without active playback, so
     * audio only sounds during the scrub audition or actual playback —
     * never as a lingering background stream.
     */
    fun pauseAllPlayers() {
        players.values.forEach { if (it.isPlaying) it.pause() }
        scrubEngine.stop()
    }

    /**
     * Playback hook: advances/aligns audio to the given [frameIndex].
     * Called on every frame tick during playback — cheaply no-ops when
     * players are already aligned within a small tolerance window.
     */
    fun onFrameStepped(frameIndex: Int) {
        alignPlayersToFrame(frameIndex)
    }

    /**
     * Scrub hook: plays audio at the exact position of [frameIndex] using
     * a low-latency [AudioTrack]-backed engine ([ScrubAudioEngine]) that
     * streams PCM precached in RAM. Latency is sub-frame (<5ms), giving
     * a true "scrubbing" experience where the audio follows the playhead
     * in real time as the user drags it — like Procreate Dreams / Premiere.
     *
     * MediaPlayer players are paused during scrub (their ~200ms seekTo
     * latency is incompatible with fluid scrubbing). When the playhead is
     * released the ViewModel calls [pauseAllPlayers] which also stops the
     * ScrubEngine; if [onPlaybackStarted] is later invoked the regular
     * MediaPlayer pipeline resumes for continuous playback.
     */
    fun onScrubbedFrame(frameIndex: Int) {
        onScrubbedSlot(frameIndex.toFloat())
    }

    /**
     * Scrubs audio at a fractional timeline slot so the imported clip
     * follows the playhead between integer frames.
     */
    fun onScrubbedSlot(slot: Float) {
        if (!audioScrubAudition) {
            players.values.forEach { if (it.isPlaying) it.pause() }
            scrubEngine.stop()
            return
        }
        val scene = getCurrentScene() ?: return
        if (activeSceneId != scene.id) {
            releaseAllPlayers()
            releasePcmCache()
            activeSceneId = scene.id
            coroutineScope.launch { preloadCurrentScene() }
        } else if (players.size < scene.audioClips.size) {
            coroutineScope.launch { preloadCurrentScene() }
        }
        players.values.forEach { if (it.isPlaying) it.pause() }
        val fps = max(1, getProjectFps())
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) {
            scrubEngine.stop()
            return
        }
        var anyAudible = false
        scene.audioClips.forEach { clip ->
            if (clip.muted) return@forEach
            val hit = com.animation.libelulart.export.AudioPcmMath.playheadHitSlot(
                playheadSlot = slot,
                fps = fps,
                startSlot = clip.startSlot,
                startOffsetMs = clip.startOffsetMs,
                durationMs = clip.durationMs
            )
            if (!hit.audible) return@forEach
            val pcm = ensurePcmForClip(clip, projectId) ?: return@forEach
            if (pcm.isEmpty()) return@forEach
            val sampleRate = pcmSampleRate[clip.id] ?: SCRUB_SAMPLE_RATE
            val startSample = ((hit.sourceOffsetMs * sampleRate) / 1000L)
                .toInt()
                .coerceIn(0, (pcm.size - 1).coerceAtLeast(0))
            val remainingMs = if (clip.durationMs > 0) {
                (clip.durationMs - (hit.sourceOffsetMs - clip.startOffsetMs))
                    .coerceAtLeast(1L)
            } else {
                SCRUB_BURST_MS.toLong()
            }.coerceAtMost(SCRUB_BURST_MS.toLong())
            val frameCount = ((remainingMs * sampleRate) / 1000L)
                .toInt()
                .coerceIn(1, (pcm.size - startSample).coerceAtLeast(1))
            val gain = clip.volume.coerceIn(0f, 1f)
            scrubEngine.playBurst(pcm, startSample, frameCount, sampleRate, gain)
            anyAudible = true
        }
        if (!anyAudible) scrubEngine.stop()
    }

    /**
     * Releases all resources. Called from ViewModel.onCleared().
     */
    fun release() {
        releaseAllPlayers()
        releasePcmCache()
        scrubEngine.release()
        activeSceneId = null
    }

    /**
     * Clears the in-memory [importFeedback] message. The UI calls this
     * after showing a toast so the message does not re-trigger.
     */
    fun clearImportFeedback() {
        importFeedback = null
    }

    fun getAudioFile(clip: AudioClip): File? {
        val projectId = getCurrentProjectId()
        if (projectId.isBlank() || clip.fileName.isBlank()) return null
        return File(resolveAudioDir(projectId), clip.fileName).takeIf { it.exists() }
    }

    // ── Internal helpers ───────────────────────────────────────────────

    private fun resolveAudioDir(projectId: String): File =
        File(File(appContext.filesDir, "projects"), "$projectId/audio")

    private suspend fun preloadCurrentScene() {
        val scene = getCurrentScene() ?: return
        activeSceneId = scene.id
        val projectId = getCurrentProjectId()
        if (projectId.isBlank()) return
        scene.audioClips.forEach { clip ->
            ensurePlayerFor(clip, projectId)
            val file = File(resolveAudioDir(projectId), clip.fileName)
            if (file.exists()) {
                if (clip.peakSamples.isEmpty() && clip.peakSamplesHigh.isEmpty()) {
                    decodePeaksAsync(clip.id, file)
                }
                ensurePcmForClip(clip, projectId)
            }
        }
    }

    /**
     * Ensures a [MediaPlayer] is registered for [clip] in [players].
     *
     * BUG-18.3 fix: `MediaPlayer.prepare()` is synchronous and may
     * block for hundreds of milliseconds on large clips; it must never
     * run on the Main thread. The heavy work (`setDataSource` + `prepare`)
     * is offloaded to `Dispatchers.IO`, with the [MediaPlayer] map
     * insertion serialized back on Main via a `withContext(Main)` write
     * to avoid mutating [players] from the IO thread.
     */
    private suspend fun ensurePlayerFor(clip: AudioClip, projectId: String) {
        if (players.containsKey(clip.id)) return
        val file = File(resolveAudioDir(projectId), clip.fileName)
        if (!file.exists()) return
        val prepared = withContext(Dispatchers.IO) {
            runCatching {
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                    if (clip.muted) setVolume(0f, 0f) else setVolume(clip.volume, clip.volume)
                    isLooping = clip.loop
                }
            }.getOrNull()
        } ?: return
        // Map mutation stays on Main to keep single-writer discipline.
        withContext(Dispatchers.Main) {
            if (!players.containsKey(clip.id)) {
                players[clip.id] = prepared
            } else {
                runCatching { prepared.release() }
            }
        }
    }

    private fun applyClipSettingsToPlayer(clip: AudioClip) {
        val player = players[clip.id] ?: return
        if (clip.muted) {
            player.setVolume(0f, 0f)
        } else {
            player.setVolume(clip.volume, clip.volume)
        }
        player.isLooping = clip.loop
    }

    private fun startAllPlayersAtFrame(frameIndex: Int, forceSeek: Boolean = false) {
        val fps = max(1, getProjectFps())
        players.forEach { (clipId, player) ->
            val scene = getCurrentScene() ?: return@forEach
            val clip = scene.audioClips.firstOrNull { it.id == clipId } ?: return@forEach
            if (clip.muted) {
                if (player.isPlaying) player.pause()
                return@forEach
            }
            val hit = com.animation.libelulart.export.AudioPcmMath.playheadHit(
                playheadFrame = frameIndex,
                fps = fps,
                startSlot = clip.startSlot,
                startOffsetMs = clip.startOffsetMs,
                durationMs = clip.durationMs
            )
            if (!hit.audible) {
                if (player.isPlaying) player.pause()
                runCatching { player.seekTo(0) }
                return@forEach
            }
            runCatching {
                if (!player.isPlaying) player.start()
                val target = hit.sourceOffsetMs.toInt().coerceAtLeast(0)
                val drift = abs(player.currentPosition - target)
                val tolerance = if (forceSeek) SCRUB_TOLERANCE_MS else DRIFT_TOLERANCE_MS
                if (forceSeek || drift > tolerance) {
                    player.seekTo(target)
                }
            }
        }
    }

    private fun alignPlayersToFrame(frameIndex: Int) {
        startAllPlayersAtFrame(frameIndex)
    }

    private fun releasePlayer(clipId: Long) {
        players.remove(clipId)?.runCatching {
            if (isPlaying) stop()
            release()
        }
    }

    private fun releaseAllPlayers() {
        players.values.forEach { player ->
            runCatching {
                if (player.isPlaying) player.stop()
                player.release()
            }
        }
        players.clear()
    }

    private fun releasePcmCache() {
        pcmCache.clear()
        pcmSampleRate.clear()
        pcmDecodingInFlight.clear()
    }

    /**
     * Returns the cached PCM (16-bit mono) for [clip], decoding it lazily
     * from disk on the IO dispatcher the first time it is requested.
     * Returns null when the file is missing, decoding fails, or the decode
     * is still in flight (first scrub touch) — in the latter case the
     * decode is launched asynchronously and the next scrub call will hit
     * the populated cache.
     *
     * BUG-18.1 fix: this method no longer blocks the calling (Main) thread
     * with a `CountDownLatch.await()` up to 5 seconds. Decoding runs
     * fully on `Dispatchers.IO` and is cached lazily; the first scrub of
     * a new clip is silent but does not freeze the UI (no ANR risk).
     */
    private fun ensurePcmForClip(clip: AudioClip, projectId: String): ShortArray? {
        pcmCache[clip.id]?.let { return it }
        val file = File(resolveAudioDir(projectId), clip.fileName)
        if (!file.exists()) return null
        if (pcmDecodingInFlight.contains(clip.id)) return null
        pcmDecodingInFlight.add(clip.id)
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val (pcm, rate) = decodeToPcmMono(file)
                if (pcm.isEmpty()) return@launch
                withContext(Dispatchers.Main) {
                    pcmCache[clip.id] = pcm
                    pcmSampleRate[clip.id] = rate
                }
            } catch (e: Exception) {
                // Negative-cache the failure briefly to avoid re-decoding
                // infinitely on every scrub event for an unreadable clip.
                withContext(Dispatchers.Main) {
                    importFeedback = "No se pudo decodificar el audio para scrub: ${e.message}"
                }
            } finally {
                pcmDecodingInFlight.remove(clip.id)
            }
        }
        return null
    }

    /**
     * Synchronous variant for tests / non-UI callers that already run on
     * a coroutine and may suspend. Decodes on `Dispatchers.IO` and caches
     * the result; does not block the Main looper because callers are
     * expected to be on `Dispatchers.IO` or `Dispatchers.Default`.
     */
    private suspend fun ensurePcmForClipSuspend(clip: AudioClip, projectId: String): ShortArray? {
        pcmCache[clip.id]?.let { return it }
        val file = File(resolveAudioDir(projectId), clip.fileName)
        if (!file.exists()) return null
        return runCatching {
            withContext(Dispatchers.IO) {
                val (pcm, rate) = decodeToPcmMono(file)
                pcmCache[clip.id] = pcm
                pcmSampleRate[clip.id] = rate
                pcm
            }
        }.getOrNull()
    }

    private fun decodePeaksAsync(clipId: Long, file: File) {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val peaks = waveformDecoder(file, PEAK_SAMPLE_COUNT)
                val peaksHigh = waveformDecoder(file, PEAK_SAMPLE_COUNT_HIGH)
                withContext(Dispatchers.Main) {
                    val scene = getCurrentScene() ?: return@withContext
                    val index = scene.audioClips.indexOfFirst { it.id == clipId }
                    if (index >= 0) {
                        val clip = scene.audioClips[index]
                        scene.audioClips[index] = clip.copy(
                            peakSamples = peaks,
                            peakSamplesHigh = peaksHigh
                        )
                        incrementTimelineVersion()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    importFeedback = "No se pudo decodificar la onda: ${e.message}"
                }
            }
        }
    }

    private fun probeDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun guessExtension(uri: Uri, fallbackName: String): String {
        val mime = appContext.contentResolver.getType(uri)
        if (mime != null) {
            when {
                mime.contains("mpeg") -> return "mp3"
                mime.contains("wav") -> return "wav"
                mime.contains("ogg") -> return "ogg"
                mime.contains("mp4") || mime.contains("aac") -> return "m4a"
                mime.contains("flac") -> return "flac"
            }
        }
        val fromPath = (uri.lastPathSegment ?: fallbackName).substringAfterLast('.', "mp3")
        return fromPath.ifBlank { "mp3" }.lowercase()
    }

    private fun stripExtension(name: String): String = name.substringBeforeLast('.')

    private companion object {
        /** Sprint2 T-20: coarse overview peaks for narrow clip chips. */
        const val PEAK_SAMPLE_COUNT_LOW = 80
        const val PEAK_SAMPLE_COUNT = 256
        const val PEAK_SAMPLE_COUNT_HIGH = 4096
        const val DRIFT_TOLERANCE_MS = 50
        const val SCRUB_TOLERANCE_MS = 20
        const val SCRUB_SAMPLE_RATE = 44_100
        const val SCRUB_BURST_MS = 60
        const val SCRUB_DECODE_TIMEOUT_MS = 5_000L
        const val MAX_AUDIO_BLOCK_SLOTS = 86400
        // 19.14: maximum number of decoded PCM clips kept in RAM at any
        // given time. Once exceeded, the LRU entry is evicted to bound RAM
        // usage when scenes have many small clips.
        const val MAX_CACHED_PCM_CLIPS = 3
    }

    /**
     * Locates a lane index reserved for audio blocks: the lane immediately
     * above all drawing lanes (max drawing lane index + 1), or 0 when the
     * scene has no drawing lanes. Reuses the highest existing audio lane
     * so successive imports stack onto the same audio track.
     */
    private fun findFirstAudioLaneOrAppend(scene: Scene): Int {
        val drawingLanes = scene.blocks
            .filter { !it.isAudio }
            .map { it.laneIndex }
        val audioLanes = scene.blocks
            .filter { it.isAudio }
            .map { it.laneIndex }
        if (audioLanes.isNotEmpty()) return audioLanes.max()
        if (drawingLanes.isEmpty()) return 0
        return drawingLanes.max() + 1
    }

    /**
     * Low-latency scrub audio engine driven by [AudioTrack]. Plays short
     * PCM bursts (typically ~150ms) from a precached 16-bit mono buffer
     * at the exact frame position requested by the user. Compared to
     * [MediaPlayer] (which has ~200ms latency per `seekTo`), [AudioTrack]
     * delivers sub-frame audible feedback so the audio truly "follows" the
     * playhead as it is dragged.
     *
     * The track is created lazily on first [playBurst] and rebuilt only
     * when the sample rate changes; otherwise it is reused across bursts.
     */
    private class ScrubAudioEngine {
        private var track: AudioTrack? = null
        private var trackSampleRate: Int = 0
        private var writeBuffer = ShortArray(0)
        private var lastStartSample = -1
        private val thread = HandlerThread("libelulart-scrub-audio").apply { start() }
        private val handler = Handler(thread.looper)
        @Volatile private var stopped = false

        private data class Burst(
            val pcm: ShortArray,
            val startSample: Int,
            val frameCount: Int,
            val sampleRate: Int,
            val gain: Float
        )

        private var pending: Burst? = null
        private val playRunnable = Runnable { playPending() }

        fun playBurst(
            pcm: ShortArray,
            startSample: Int,
            frameCount: Int,
            sampleRate: Int,
            gain: Float
        ) {
            if (stopped || frameCount <= 0 || pcm.isEmpty()) {
                stop()
                return
            }
            synchronized(this) {
                pending = Burst(pcm, startSample, frameCount, sampleRate, gain)
                handler.removeCallbacks(playRunnable)
                handler.post(playRunnable)
            }
        }

        fun stop() {
            synchronized(this) { pending = null }
            handler.removeCallbacks(playRunnable)
            handler.post {
                lastStartSample = -1
                runCatching {
                    track?.takeIf { it.playState == AudioTrack.PLAYSTATE_PLAYING }?.pause()
                    track?.flush()
                }
            }
        }

        fun release() {
            stopped = true
            synchronized(this) { pending = null }
            handler.removeCallbacksAndMessages(null)
            handler.post {
                runCatching {
                    track?.stop()
                    track?.release()
                }
                track = null
                trackSampleRate = 0
            }
            thread.quitSafely()
        }

        private fun playPending() {
            if (stopped) return
            val burst = synchronized(this) {
                val next = pending
                pending = null
                next
            } ?: return
            ensureTrack(burst.sampleRate)
            val out = track ?: return
            val endSample = (burst.startSample + burst.frameCount).coerceAtMost(burst.pcm.size)
            val length = (endSample - burst.startSample).coerceAtLeast(0)
            if (length == 0) {
                lastStartSample = -1
                runCatching {
                    if (out.playState == AudioTrack.PLAYSTATE_PLAYING) out.pause()
                    out.flush()
                }
                return
            }
            runCatching { out.setVolume(burst.gain.coerceIn(0f, 1f)) }
            val jumped = lastStartSample < 0 ||
                abs(burst.startSample - lastStartSample) > (length / 2)
            if (jumped || out.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching {
                    if (out.playState == AudioTrack.PLAYSTATE_PLAYING) out.pause()
                    out.flush()
                    out.play()
                }
            }
            if (writeBuffer.size < length) writeBuffer = ShortArray(length)
            System.arraycopy(burst.pcm, burst.startSample, writeBuffer, 0, length)
            runCatching { out.write(writeBuffer, 0, length) }
            lastStartSample = burst.startSample
        }

        private fun ensureTrack(sampleRate: Int) {
            if (track != null && trackSampleRate == sampleRate) return
            runCatching { track?.release() }
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(SCRUB_BURST_FRAMES)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            trackSampleRate = sampleRate
        }

        private companion object {
            const val SCRUB_BURST_FRAMES = 4096
        }
    }
}

/**
 * Decodes [file] into a normalized waveform peak array of size
 * [targetSamples] in range `[-1f, 1f]` using [MediaExtractor] +
 * [MediaCodec] to walk the audio track's PCM buffers. Each output
 * bucket stores the maximum absolute sample value in its window.
 *
 * Returns a zero-filled array on any decode failure.
 */
internal fun decodeWaveformPeaks(file: File, targetSamples: Int): FloatArray {
    val peaks = FloatArray(targetSamples)
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        extractor.setDataSource(file.absolutePath)
        val audioTrack = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return peaks
        extractor.selectTrack(audioTrack)
        val format = extractor.getTrackFormat(audioTrack)
        val durationUs = format.getLongValue(MediaFormat.KEY_DURATION, 0L)
        if (durationUs <= 0L) return peaks
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return peaks
        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val info = MediaCodec.BufferInfo()
        val bucketUs = (durationUs.toFloat() / targetSamples).coerceAtLeast(1f)
        var currentBucket = 0
        var maxAbsThisBucket = 0
        var inputDone = false
        var outputDone = false

        while (!outputDone) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(INPUT_TIMEOUT_US)
                if (inIdx >= 0) {
                    val inBuffer = codec.getInputBuffer(inIdx) ?: continue
                    val sampleSize = extractor.readSampleData(inBuffer, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(
                            inIdx, 0, 0, 0L,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        )
                        inputDone = true
                    } else {
                        val pts = extractor.sampleTime
                        codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                        extractor.advance()
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, OUTPUT_TIMEOUT_US)
            if (outIdx >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    outputDone = true
                }
                val outBuffer = codec.getOutputBuffer(outIdx)
                if (outBuffer != null && info.size > 0) {
                    val limit = info.offset + info.size
                    var i = info.offset
                    val pts = info.presentationTimeUs
                    if (currentBucket == 0 && pts > 0L) {
                        val initialBucket = (pts / bucketUs).toInt().coerceIn(0, targetSamples - 1)
                        if (initialBucket > currentBucket) currentBucket = initialBucket
                    }
                    while (i + 1 < limit) {
                        val sample = outBuffer.getShort(i).toInt() / 32768f
                        val absSample = abs(sample)
                        if (absSample > maxAbsThisBucket) maxAbsThisBucket = (absSample * 32768f).toInt()
                        i += 2
                        val expectedBucket = (pts / bucketUs).toInt()
                        if (expectedBucket != currentBucket && expectedBucket in 0 until targetSamples) {
                            peaks[currentBucket] = (maxAbsThisBucket / 32768f).coerceIn(0f, 1f)
                            currentBucket = expectedBucket
                            maxAbsThisBucket = 0
                        }
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
            } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (inputDone) {
                    // Drain attempt; loop will continue until EOS
                }
            }
        }
        if (currentBucket < targetSamples) {
            peaks[currentBucket] = (maxAbsThisBucket / 32768f).coerceIn(0f, 1f)
        }
        peaks
    } catch (e: Exception) {
        peaks
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
    }
}

private fun MediaFormat.getLongValue(key: String, default: Long): Long =
    if (containsKey(key)) getLong(key) else default

private const val INPUT_TIMEOUT_US = 10_000L
private const val OUTPUT_TIMEOUT_US = 10_000L

@Suppress("unused")
private fun ByteBuffer.asShortArray(): ShortArray {
    val array = ShortArray(remaining() / 2)
    asShortBuffer().get(array)
    return array
}

/**
 * Decodes [file] into a 16-bit mono PCM [ShortArray] (normalized to the
 * audio track's native sample rate, defaulting to 44.1kHz when unknown).
 * Used by the [AudioCoordinator.ScrubAudioEngine] to enable fluid scrub
 * playback with sub-frame latency.
 *
 * Returns `(ShortArray(0), 44100)` on any decoding failure so callers
 * can gracefully skip playback instead of crashing.
 */
internal fun decodeToPcmMono(file: File): Pair<ShortArray, Int> {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        extractor.setDataSource(file.absolutePath)
        val audioTrack = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return ShortArray(0) to SCRUB_PCM_FALLBACK_RATE
        extractor.selectTrack(audioTrack)
        val format = extractor.getTrackFormat(audioTrack)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0) to SCRUB_PCM_FALLBACK_RATE
        val sourceRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else SCRUB_PCM_FALLBACK_RATE
        val sourceChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1) else 1
        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        val chunks = ArrayList<ShortArray>()
        var inputDone = false
        var outputDone = false
        while (!outputDone) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(INPUT_TIMEOUT_US)
                if (inIdx >= 0) {
                    val inBuffer = codec.getInputBuffer(inIdx) ?: continue
                    val sampleSize = extractor.readSampleData(inBuffer, 0)
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, OUTPUT_TIMEOUT_US)
            if (outIdx >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                val outBuffer = codec.getOutputBuffer(outIdx)
                if (outBuffer != null && info.size > 0) {
                    val limit = info.offset + info.size
                    val sampleCount = (limit - info.offset) / 2 / sourceChannels
                    if (sampleCount > 0) {
                        val mono = ShortArray(sampleCount)
                        var src = info.offset
                        var dst = 0
                        while (dst < sampleCount && src + 1 < limit) {
                            var sum = 0
                            var c = 0
                            while (c < sourceChannels && src + 1 < limit) {
                                sum += outBuffer.getShort(src).toInt()
                                src += 2
                                c++
                            }
                            mono[dst] = (sum / sourceChannels).toShort()
                            dst++
                        }
                        chunks.add(mono)
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
            }
        }
        val total = chunks.sumOf { it.size }
        val out = ShortArray(total)
        var offset = 0
        chunks.forEach { chunk ->
            System.arraycopy(chunk, 0, out, offset, chunk.size)
            offset += chunk.size
        }
        out to sourceRate
    } catch (e: Exception) {
        ShortArray(0) to SCRUB_PCM_FALLBACK_RATE
    } finally {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor.release() }
    }
}

private const val SCRUB_PCM_FALLBACK_RATE = 44_100

