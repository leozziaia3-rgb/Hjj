package com.aistudio.gestocam.vnxrkq.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.aistudio.gestocam.vnxrkq.control.DeviceActionExecutor
import com.aistudio.gestocam.vnxrkq.model.ActionLifecycleState
import com.aistudio.gestocam.vnxrkq.model.AppProfile
import com.aistudio.gestocam.vnxrkq.model.DetectionSource
import com.aistudio.gestocam.vnxrkq.model.DeviceAction
import com.aistudio.gestocam.vnxrkq.model.GestureEvent
import com.aistudio.gestocam.vnxrkq.model.VoiceProtectionMode
import com.aistudio.gestocam.vnxrkq.model.WandPointerMode
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer

data class VoiceEngineTelemetry(
  val isListening: Boolean = false,
  val isSpeechActive: Boolean = false,
  val isPlaybackGuarded: Boolean = false,
  val lastCommandLabel: String? = null,
  val lastCommandTimestamp: Long = 0L,
  val lastCommandElapsedMs: Long = 0L,
  val inferenceLatencyMs: Float = 0f,
  val errorMessage: String? = null,
)

internal data class PreVadStepResult(
  val shouldFeedRecognizer: Boolean,
  val isSpeechActive: Boolean,
  val flushUtterance: Boolean,
  val continuousSpeechMs: Long,
  val rms: Float,
)

/**
 * Ultra-fast (~0.02 ms) Pre-VAD gate that skips Vosk JNI/Kaldi decoding completely during silence,
 * adapts to ambient background noise, and tracks continuous speech duration to reject video dialogue.
 */
internal class PreVadGate(
  private val minThresholdRms: Float = 175f,
  private val constrainedMinThresholdRms: Float = 260f,
  private val hangoverMs: Long = 700L,
) {
  private var noiseFloorRms = 110f
  private var speechStartedElapsedMs = 0L
  private var lastSpeechEnergyElapsedMs = 0L
  private var wasActive = false

  fun reset() {
    noiseFloorRms = 110f
    speechStartedElapsedMs = 0L
    lastSpeechEnergyElapsedMs = 0L
    wasActive = false
  }

  fun analyzeChunk(
    samples: ShortArray,
    count: Int,
    nowElapsedMs: Long,
    isSpeakerGuarded: Boolean = false,
    isConstrained: Boolean = false,
  ): PreVadStepResult {
    if (count <= 0) {
      return PreVadStepResult(
        shouldFeedRecognizer = false,
        isSpeechActive = false,
        flushUtterance = false,
        continuousSpeechMs = 0L,
        rms = 0f,
      )
    }

    var sumSq = 0.0
    var zeroCrossings = 0
    var prevPositive = samples[0] >= 0
    for (i in 0 until count) {
      val s = samples[i]
      val d = s.toDouble()
      sumSq += d * d
      val curPositive = s >= 0
      if (i > 0 && curPositive != prevPositive) {
        zeroCrossings++
        prevPositive = curPositive
      }
    }

    val rms = sqrt(sumSq / count.toDouble()).toFloat()
    val zcr = zeroCrossings.toFloat() / count.toFloat()

    val baseFloor = if (isConstrained) constrainedMinThresholdRms else minThresholdRms
    val multiplier =
      when {
        isSpeakerGuarded -> 2.55f
        isConstrained -> 2.35f
        else -> 2.05f
      }
    val energyThreshold = maxOf(baseFloor, noiseFloorRms * multiplier)
    val speechLikeZcr = zcr in 0.006f..0.52f
    val hasVoiceEnergy = rms >= energyThreshold && speechLikeZcr

    if (!wasActive && !hasVoiceEnergy) {
      // Adapt ambient noise floor slowly only while quiet
      noiseFloorRms = (noiseFloorRms * 0.94f + rms * 0.06f).coerceIn(60f, 900f)
    }

    if (hasVoiceEnergy) {
      if (!wasActive) {
        speechStartedElapsedMs = nowElapsedMs
      }
      lastSpeechEnergyElapsedMs = nowElapsedMs
      wasActive = true
      val continuousMs = (nowElapsedMs - speechStartedElapsedMs).coerceAtLeast(0L)
      return PreVadStepResult(
        shouldFeedRecognizer = true,
        isSpeechActive = true,
        flushUtterance = false,
        continuousSpeechMs = continuousMs,
        rms = rms,
      )
    }

    if (wasActive) {
      val silenceMs = nowElapsedMs - lastSpeechEnergyElapsedMs
      if (silenceMs <= hangoverMs) {
        val continuousMs = (nowElapsedMs - speechStartedElapsedMs).coerceAtLeast(0L)
        return PreVadStepResult(
          shouldFeedRecognizer = true,
          isSpeechActive = true,
          flushUtterance = false,
          continuousSpeechMs = continuousMs,
          rms = rms,
        )
      }
      val totalSpeechMs = (lastSpeechEnergyElapsedMs - speechStartedElapsedMs).coerceAtLeast(0L)
      wasActive = false
      speechStartedElapsedMs = 0L
      return PreVadStepResult(
        shouldFeedRecognizer = false,
        isSpeechActive = false,
        flushUtterance = true,
        continuousSpeechMs = totalSpeechMs,
        rms = rms,
      )
    }

    return PreVadStepResult(
      shouldFeedRecognizer = false,
      isSpeechActive = false,
      flushUtterance = false,
      continuousSpeechMs = 0L,
      rms = rms,
    )
  }
}

/**
 * Background low-CPU Vosk voice command engine with hardware AEC, AudioPlaybackCallback guard,
 * grammar-constrained decoding, and dynamic installed app launcher integration.
 */
class VoiceCommandEngine(
  context: Context,
  private val protectionModeProvider: () -> VoiceProtectionMode,
  private val hapticEnabledProvider: () -> Boolean,
  private val isSystemConstrainedProvider: () -> Boolean,
  private val onCommandExecuted: (VoiceCommandIntent, GestureEvent?) -> Unit,
  private val onSetWandMode: (WandPointerMode) -> Unit,
  private val onToggleDetectorPause: () -> Unit,
  private val onNavigateTab: (VoiceTabTarget) -> Boolean = { false },
  private val onControlDetector: (VoiceDetectorCommand) -> Boolean = { false },
  private val onInAppBackIfSheetOpen: () -> Boolean = { false },
  private val isUiInForegroundProvider: () -> Boolean = { false },
) {
  companion object {
    private const val TAG = "VoiceCommandEngine"
    private const val SAMPLE_RATE_HZ = 16_000
    private const val CHUNK_SAMPLES = 1_600 // 100 ms @ 16 kHz mono PCM16
    private const val COMMAND_COOLDOWN_MS = 900L
    private const val POST_ACTION_SUPPRESS_MS = 280L
    private const val PREFIX_STITCH_WINDOW_MS = 3_500L
    private const val PRE_ROLL_FRAME_COUNT = 2
    private const val GUARD_HINT_COOLDOWN_MS = 2_600L
    private const val SILENT_ZERO_CHUNK_THRESHOLD = 25

    @Volatile private var voskLogInitialized = false

    private fun ensureVoskLogLevel() {
      if (!voskLogInitialized) {
        voskLogInitialized = true
        runCatching { LibVosk.setLogLevel(LogLevel.WARNINGS) }
      }
    }
  }

  private val appContext = context.applicationContext
  private val playbackGuard = VoicePlaybackGuard(appContext)
  private val appLaunchResolver = AppLaunchResolver(appContext)
  private val preVadGate = PreVadGate()

  private val lifecycleLock = Any()
  private val running = AtomicBoolean(false)
  private val sessionGen = AtomicLong(0L)
  private val workerThreadRef = AtomicReference<Thread?>(null)
  private val activeAudioRecordRef = AtomicReference<AudioRecord?>(null)

  private val _telemetry = MutableStateFlow(VoiceEngineTelemetry())
  val telemetry: StateFlow<VoiceEngineTelemetry> = _telemetry.asStateFlow()

  @Volatile private var lastCommandTriggerElapsedMs = -1L
  @Volatile private var lastGuardHintElapsedMs = -1L
  @Volatile private var pendingPrefixText: String? = null
  @Volatile private var pendingPrefixWords: List<VoiceWordToken> = emptyList()
  @Volatile private var pendingPrefixElapsedMs = 0L

  fun start(): Boolean {
    synchronized(lifecycleLock) {
      if (running.get()) return true
      val hasMicPermission =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
          PackageManager.PERMISSION_GRANTED
      if (!hasMicPermission) {
        _telemetry.value =
          VoiceEngineTelemetry(
            isListening = false,
            errorMessage = "Permiso de micrófono requerido",
          )
        return false
      }
      if (!VoiceModelManager.hasUsableModel(appContext)) {
        _telemetry.value =
          VoiceEngineTelemetry(
            isListening = false,
            errorMessage = "Descarga el modelo de voz en Autorización",
          )
        return false
      }

      // If a previous worker survived a short stop() join, finish draining it before opening AudioRecord.
      val staleThread = workerThreadRef.getAndSet(null)
      if (staleThread != null && staleThread !== Thread.currentThread() && staleThread.isAlive) {
        activeAudioRecordRef.getAndSet(null)?.let { rec ->
          runCatching {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
              rec.stop()
            }
          }
        }
        staleThread.interrupt()
        runCatching { staleThread.join(1_200L) }
      }

      val myGen = sessionGen.incrementAndGet()
      running.set(true)
      preVadGate.reset()
      pendingPrefixText = null
      pendingPrefixWords = emptyList()
      pendingPrefixElapsedMs = 0L
      playbackGuard.start()
      appLaunchResolver.startWatching()

      val thread =
        Thread(
          {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runCaptureLoop(myGen)
          },
          "GestoCam-Voice",
        )
      workerThreadRef.set(thread)
      thread.start()
      return true
    }
  }

  fun stop() {
    synchronized(lifecycleLock) {
      sessionGen.incrementAndGet()
      running.set(false)
      activeAudioRecordRef.getAndSet(null)?.let { record ->
        runCatching {
          if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            record.stop()
          }
        }
      }
      val thread = workerThreadRef.get()
      if (thread != null && thread !== Thread.currentThread()) {
        thread.interrupt()
        runCatching { thread.join(900L) }
        if (!thread.isAlive) {
          workerThreadRef.compareAndSet(thread, null)
        }
      } else {
        workerThreadRef.compareAndSet(thread, null)
      }
      playbackGuard.stop()
      appLaunchResolver.stopWatching()
      _telemetry.value =
        _telemetry.value.copy(
          isListening = false,
          isSpeechActive = false,
          isPlaybackGuarded = false,
        )
    }
  }

  private fun isCurrentSession(myGen: Long): Boolean =
    running.get() && sessionGen.get() == myGen

  private fun runCaptureLoop(myGen: Long) {
    ensureVoskLogLevel()
    var model: Model? = null
    var recognizer: Recognizer? = null
    var loadedGeneration = -1
    var audioRecord: AudioRecord? = null
    var aec: AcousticEchoCanceler? = null
    var ns: NoiseSuppressor? = null
    var agc: AutomaticGainControl? = null

    val shortBuf = ShortArray(CHUNK_SAMPLES)
    val byteBuf = ByteArray(CHUNK_SAMPLES * 2)
    val preRollBytes = ArrayDeque<Pair<ByteArray, Int>>(PRE_ROLL_FRAME_COUNT + 1)
    var wasFeedingVad = false
    var lastTelemetryUiMs = 0L
    var consecutiveZeroChunks = 0

    try {
      if (!isCurrentSession(myGen)) return
      audioRecord = openAudioRecord()
      if (!isCurrentSession(myGen)) return
      if (audioRecord == null) {
        if (sessionGen.get() == myGen) {
          _telemetry.value =
            VoiceEngineTelemetry(
              isListening = false,
              errorMessage = "No se pudo abrir el micrófono",
            )
        }
        return
      }
      activeAudioRecordRef.set(audioRecord)

      val sessionId = audioRecord.audioSessionId
      if (AcousticEchoCanceler.isAvailable()) {
        aec = runCatching { AcousticEchoCanceler.create(sessionId)?.apply { enabled = true } }.getOrNull()
      }
      if (NoiseSuppressor.isAvailable()) {
        ns = runCatching { NoiseSuppressor.create(sessionId)?.apply { enabled = true } }.getOrNull()
      }
      if (AutomaticGainControl.isAvailable()) {
        agc = runCatching { AutomaticGainControl.create(sessionId)?.apply { enabled = true } }.getOrNull()
      }

      if (!isCurrentSession(myGen)) return
      audioRecord.startRecording()
      if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
        if (sessionGen.get() == myGen) {
          _telemetry.value =
            VoiceEngineTelemetry(
              isListening = false,
              errorMessage = "El micrófono está ocupado por otra app",
            )
        }
        return
      }

      if (sessionGen.get() == myGen) {
        _telemetry.value = _telemetry.value.copy(isListening = true, errorMessage = null)
      }

      while (isCurrentSession(myGen)) {
        if (
          ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
          if (sessionGen.get() == myGen) {
            _telemetry.value =
              _telemetry.value.copy(
                isListening = false,
                errorMessage = "Permiso de micrófono revocado",
              )
          }
          break
        }

        val currentGen = VoiceModelManager.modelGeneration
        if (model == null || loadedGeneration != currentGen) {
          runCatching { recognizer?.close() }
          recognizer = null
          runCatching { model?.close() }
          model = null

          if (!VoiceModelManager.hasUsableModel(appContext)) {
            if (sessionGen.get() == myGen) {
              _telemetry.value =
                _telemetry.value.copy(
                  isListening = false,
                  errorMessage = "Modelo de voz no disponible",
                )
            }
            break
          }
          model =
            runCatching { Model(VoiceModelManager.modelRootDir(appContext).absolutePath) }
              .onFailure { Log.e(TAG, "Failed to load Vosk model", it) }
              .getOrNull()
          if (model == null) {
            if (sessionGen.get() == myGen) {
              _telemetry.value =
                _telemetry.value.copy(
                  isListening = false,
                  errorMessage = "Error cargando modelo de voz",
                )
            }
            break
          }
          loadedGeneration = currentGen
        }

        if (recognizer == null) {
          recognizer = createConfiguredRecognizer(model)
          if (recognizer == null) {
            if (sessionGen.get() == myGen) {
              _telemetry.value =
                _telemetry.value.copy(
                  isListening = false,
                  errorMessage = "No se pudo iniciar el reconocedor de voz",
                )
            }
            break
          }
        }

        val samplesRead = audioRecord.read(shortBuf, 0, shortBuf.size)
        if (!isCurrentSession(myGen)) break
        if (samplesRead <= 0) {
          if (samplesRead == AudioRecord.ERROR_INVALID_OPERATION || samplesRead == AudioRecord.ERROR_DEAD_OBJECT) {
            if (sessionGen.get() == myGen) {
              _telemetry.value =
                _telemetry.value.copy(
                  isListening = false,
                  errorMessage = "Captura de micrófono interrumpida",
                )
            }
            break
          }
          continue
        }

        var hasNonZeroSample = false
        for (i in 0 until samplesRead) {
          if (shortBuf[i].toInt() != 0) {
            hasNonZeroSample = true
            break
          }
        }
        if (hasNonZeroSample) {
          consecutiveZeroChunks = 0
        } else {
          consecutiveZeroChunks++
        }
        val isZeroAudioBlocked = consecutiveZeroChunks >= SILENT_ZERO_CHUNK_THRESHOLD

        val nowElapsed = SystemClock.elapsedRealtime()
        val guardSnap = playbackGuard.currentSnapshot(nowElapsed)
        val isConstrained = isSystemConstrainedProvider()
        val protectionMode = protectionModeProvider()
        val vad =
          preVadGate.analyzeChunk(
            samples = shortBuf,
            count = samplesRead,
            nowElapsedMs = nowElapsed,
            isSpeakerGuarded = guardSnap.isSpeakerBleedRisk,
            isConstrained = isConstrained,
          )

        val lastActionElapsed = DeviceActionExecutor.lastActionExecutedElapsedMs()
        val insideHapticWindow =
          lastActionElapsed > 0L && nowElapsed - lastActionElapsed < POST_ACTION_SUPPRESS_MS

        var inferenceMs = 0f
        if (recognizer != null) {
          if (vad.flushUtterance) {
            wasFeedingVad = false
            preRollBytes.clear()
            val t0 = SystemClock.elapsedRealtimeNanos()
            val rawJson = recognizer.finalResult
            inferenceMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
            handleRecognizedJson(
              rawJson = rawJson,
              continuousSpeechMs = vad.continuousSpeechMs,
              guardSnap = guardSnap,
              protectionMode = protectionMode,
              nowElapsedMs = nowElapsed,
              inferenceMs = inferenceMs,
            )
            runCatching { recognizer.reset() }
          } else if (vad.shouldFeedRecognizer && !insideHapticWindow) {
            val t0 = SystemClock.elapsedRealtimeNanos()
            if (!wasFeedingVad) {
              while (preRollBytes.isNotEmpty()) {
                val (rollBytes, rollCount) = preRollBytes.removeFirst()
                recognizer.acceptWaveForm(rollBytes, rollCount)
              }
            }
            wasFeedingVad = true
            shortsToLittleEndianBytes(shortBuf, samplesRead, byteBuf)
            val accepted = recognizer.acceptWaveForm(byteBuf, samplesRead * 2)
            inferenceMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
            if (accepted) {
              val rawJson = recognizer.result
              handleRecognizedJson(
                rawJson = rawJson,
                continuousSpeechMs = vad.continuousSpeechMs,
                guardSnap = guardSnap,
                protectionMode = protectionMode,
                nowElapsedMs = nowElapsed,
                inferenceMs = inferenceMs,
              )
            }
          } else if (!vad.shouldFeedRecognizer) {
            wasFeedingVad = false
            if (!insideHapticWindow) {
              val frameCopy = ByteArray(samplesRead * 2)
              shortsToLittleEndianBytes(shortBuf, samplesRead, frameCopy)
              if (preRollBytes.size >= PRE_ROLL_FRAME_COUNT) {
                preRollBytes.removeFirst()
              }
              preRollBytes.addLast(frameCopy to (samplesRead * 2))
            }
          }
        } else if (!vad.isSpeechActive) {
          wasFeedingVad = false
        }

        val desiredListening = !isZeroAudioBlocked
        val desiredError =
          if (isZeroAudioBlocked) "Micrófono sin audio (bloqueado o silenciado)" else null
        val curState = _telemetry.value
        val stateChanged =
          curState.isSpeechActive != vad.isSpeechActive ||
            curState.isPlaybackGuarded != guardSnap.isSpeakerBleedRisk ||
            curState.isListening != desiredListening ||
            curState.errorMessage != desiredError
        if (
          (stateChanged || (vad.isSpeechActive && nowElapsed - lastTelemetryUiMs >= 250L)) &&
            isCurrentSession(myGen)
        ) {
          lastTelemetryUiMs = nowElapsed
          _telemetry.value =
            curState.copy(
              isListening = desiredListening,
              isSpeechActive = vad.isSpeechActive && desiredListening,
              isPlaybackGuarded = guardSnap.isSpeakerBleedRisk,
              inferenceLatencyMs =
                if (inferenceMs > 0f) inferenceMs else curState.inferenceLatencyMs,
              errorMessage = desiredError,
            )
        }
      }
    } catch (_: InterruptedException) {
      // Expected on clean stop()
    } catch (t: Throwable) {
      if (sessionGen.get() == myGen) {
        Log.e(TAG, "Unexpected voice capture error", t)
        _telemetry.value =
          _telemetry.value.copy(
            isListening = false,
            isSpeechActive = false,
            errorMessage = "Error en motor de voz",
          )
      }
    } finally {
      activeAudioRecordRef.compareAndSet(audioRecord, null)
      workerThreadRef.compareAndSet(Thread.currentThread(), null)
      runCatching { aec?.release() }
      runCatching { ns?.release() }
      runCatching { agc?.release() }
      runCatching {
        if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
          audioRecord.stop()
        }
      }
      runCatching { audioRecord?.release() }
      runCatching { recognizer?.close() }
      runCatching { model?.close() }
      if (sessionGen.get() == myGen) {
        running.set(false)
        playbackGuard.stop()
        appLaunchResolver.stopWatching()
        _telemetry.value =
          _telemetry.value.copy(
            isListening = false,
            isSpeechActive = false,
            isPlaybackGuarded = false,
          )
      }
    }
  }

  private fun createConfiguredRecognizer(model: Model): Recognizer? {
    // Use unconstrained small Spanish LM behind Pre-VAD so brand/English apps & natural phrasing
    // (WhatsApp/YouTube/Spotify/etc. + beyond 55 installed apps) never get pruned by closed-FST OOV rules.
    return runCatching {
      Recognizer(model, SAMPLE_RATE_HZ.toFloat()).apply {
        setWords(true)
        setPartialWords(false)
      }
    }.getOrNull()
  }

  private fun handleRecognizedJson(
    rawJson: String?,
    continuousSpeechMs: Long,
    guardSnap: VoiceGuardSnapshot,
    protectionMode: VoiceProtectionMode,
    nowElapsedMs: Long,
    inferenceMs: Float,
  ) {
    val decoded = VoiceJsonDecoder.decodeFinalResult(rawJson)
    if (decoded.text.isBlank()) return

    val stitchedPayload =
      pendingPrefixText?.let { prefix ->
        if (nowElapsedMs - pendingPrefixElapsedMs <= PREFIX_STITCH_WINDOW_MS) {
          pendingPrefixText = null
          val mergedWords =
            if (pendingPrefixWords.isNotEmpty() && decoded.words.isNotEmpty()) {
              pendingPrefixWords + decoded.words
            } else {
              emptyList()
            }
          pendingPrefixWords = emptyList()
          VoiceRecognitionPayload(text = "$prefix ${decoded.text}", words = mergedWords)
        } else {
          pendingPrefixText = null
          pendingPrefixWords = emptyList()
          decoded
        }
      } ?: decoded

    if (VoiceCommandParser.isPrefixOnly(stitchedPayload.text)) {
      pendingPrefixText = stitchedPayload.text
      pendingPrefixWords = stitchedPayload.words
      pendingPrefixElapsedMs = nowElapsedMs
      return
    }

    if (
      lastCommandTriggerElapsedMs >= 0L &&
        nowElapsedMs - lastCommandTriggerElapsedMs < COMMAND_COOLDOWN_MS
    ) return

    when (
      val decision =
        VoiceCommandParser.evaluate(
          payload = stitchedPayload,
          protectionMode = protectionMode,
          isSpeakerMediaPlaying = guardSnap.isMediaPlaying,
          hasHeadphones = guardSnap.hasHeadphonesConnected,
          continuousSpeechMs = continuousSpeechMs,
        )
    ) {
      is VoiceParseDecision.Rejected -> {
        if (
          decision.reason.contains("gesto", ignoreCase = true) &&
            (lastGuardHintElapsedMs < 0L ||
              nowElapsedMs - lastGuardHintElapsedMs >= GUARD_HINT_COOLDOWN_MS)
        ) {
          lastGuardHintElapsedMs = nowElapsedMs
          _telemetry.value =
            _telemetry.value.copy(
              lastCommandLabel = "Di «gesto» antes del comando",
              lastCommandTimestamp = System.currentTimeMillis(),
              lastCommandElapsedMs = nowElapsedMs,
              inferenceLatencyMs = inferenceMs,
            )
        }
      }
      is VoiceParseDecision.Accepted -> {
        lastCommandTriggerElapsedMs = nowElapsedMs
        val event = dispatchIntent(decision.intent)
        val isTerminalFailure =
          event != null &&
            (event.lifecycleState == ActionLifecycleState.REJECTED ||
              event.lifecycleState == ActionLifecycleState.CANCELLED ||
              (event.lifecycleState == null && !event.executedGlobally))
        val bannerLabel =
          if (isTerminalFailure) {
            event?.statusMessage?.takeIf { it.isNotBlank() } ?: decision.intent.displayLabel
          } else {
            event?.gestureLabel?.takeIf { it.isNotBlank() } ?: decision.intent.displayLabel
          }
        val nowWall = System.currentTimeMillis()
        _telemetry.value =
          _telemetry.value.copy(
            lastCommandLabel = bannerLabel,
            lastCommandTimestamp = nowWall,
            lastCommandElapsedMs = nowElapsedMs,
            inferenceLatencyMs = inferenceMs,
          )
        onCommandExecuted(decision.intent, event)
      }
    }
  }

  private fun localVoiceEvent(
    action: DeviceAction,
    gestureLabel: String,
    confidence: Float,
    executedGlobally: Boolean,
    statusMessage: String,
  ): GestureEvent =
    GestureEvent(
      id = -SystemClock.elapsedRealtimeNanos(),
      gestureLabel = gestureLabel,
      gestureType = null,
      action = action,
      source = DetectionSource.VOSK_VOICE,
      confidence = confidence,
      timestampMs = System.currentTimeMillis(),
      executedGlobally = executedGlobally,
      statusMessage = statusMessage,
      activeProfile = AppProfile.GENERAL,
      countsTowardSandboxNav = false,
      lifecycleState =
        if (executedGlobally) ActionLifecycleState.COMPLETED else ActionLifecycleState.REJECTED,
    )

  private fun dispatchIntent(intent: VoiceCommandIntent): GestureEvent? {
    val haptic = hapticEnabledProvider()
    return when (val target = intent.target) {
      is VoiceActionTarget.SystemAction -> {
        if (
          target.action == DeviceAction.GLOBAL_BACK &&
            isUiInForegroundProvider() &&
            onInAppBackIfSheetOpen()
        ) {
          DeviceActionExecutor.triggerFeedbackHaptic(appContext, haptic)
          return localVoiceEvent(
            action = DeviceAction.GLOBAL_BACK,
            gestureLabel = intent.displayLabel,
            confidence = intent.confidence,
            executedGlobally = true,
            statusMessage = intent.displayLabel,
          )
        }
        if (target.action == DeviceAction.TOGGLE_DETECTOR_PAUSE) {
          onToggleDetectorPause()
        }
        DeviceActionExecutor.execute(
          context = appContext,
          gesture = null,
          gestureLabel = intent.displayLabel,
          action = target.action,
          source = DetectionSource.VOSK_VOICE,
          confidence = intent.confidence,
          hapticEnabled = haptic,
        )
      }

      is VoiceActionTarget.SetWandMode -> {
        onSetWandMode(target.mode)
        DeviceActionExecutor.triggerFeedbackHaptic(appContext, haptic)
        localVoiceEvent(
          action = DeviceAction.NONE,
          gestureLabel = intent.displayLabel,
          confidence = intent.confidence,
          executedGlobally = true,
          statusMessage = intent.displayLabel,
        )
      }

      is VoiceActionTarget.NavigateTab -> {
        val handled = onNavigateTab(target.tab)
        if (handled) {
          DeviceActionExecutor.triggerFeedbackHaptic(appContext, haptic)
        }
        localVoiceEvent(
          action = DeviceAction.NONE,
          gestureLabel = intent.displayLabel,
          confidence = intent.confidence,
          executedGlobally = handled,
          statusMessage =
            if (handled) intent.displayLabel else "Abre GestoCam para cambiar de pestaña",
        )
      }

      is VoiceActionTarget.ControlDetector -> {
        val handled = onControlDetector(target.command)
        if (handled) {
          DeviceActionExecutor.triggerFeedbackHaptic(appContext, haptic)
        }
        localVoiceEvent(
          action = DeviceAction.NONE,
          gestureLabel = intent.displayLabel,
          confidence = intent.confidence,
          executedGlobally = handled,
          statusMessage =
            if (handled) intent.displayLabel else "No disponible en este momento",
        )
      }

      is VoiceActionTarget.LaunchAppQuery -> {
        val resolved = appLaunchResolver.resolveLaunchIntent(target.appQuery)
        if (resolved == null) {
          localVoiceEvent(
            action = DeviceAction.LAUNCH_APP,
            gestureLabel = intent.displayLabel,
            confidence = intent.confidence,
            executedGlobally = false,
            statusMessage = "No encuentro la app «${target.appQuery}»",
          )
        } else {
          val (appCandidate, launchIntent) = resolved
          DeviceActionExecutor.executeLaunchApp(
            context = appContext,
            appLabel = appCandidate.displayLabel,
            launchIntent = launchIntent,
            confidence = intent.confidence,
            hapticEnabled = haptic,
            gestureLabel = "Abrir ${appCandidate.displayLabel}",
            allowDirectStartFallback = isUiInForegroundProvider(),
          )
        }
      }
    }
  }

  @SuppressLint("MissingPermission")
  private fun openAudioRecord(): AudioRecord? {
    val minBuf =
      AudioRecord.getMinBufferSize(
        SAMPLE_RATE_HZ,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
      )
    if (minBuf <= 0) return null
    val bufBytes = maxOf(minBuf * 2, CHUNK_SAMPLES * 4)
    val sources =
      intArrayOf(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        MediaRecorder.AudioSource.MIC,
      )
    for (src in sources) {
      val record =
        runCatching {
            AudioRecord(
              src,
              SAMPLE_RATE_HZ,
              AudioFormat.CHANNEL_IN_MONO,
              AudioFormat.ENCODING_PCM_16BIT,
              bufBytes,
            )
          }
          .getOrNull()
      if (record != null && record.state == AudioRecord.STATE_INITIALIZED) {
        return record
      }
      runCatching { record?.release() }
    }
    return null
  }

  @VisibleForTesting
  internal fun analyzePreVadForTest(
    samples: ShortArray,
    nowElapsedMs: Long,
    isSpeakerGuarded: Boolean = false,
  ): PreVadStepResult =
    preVadGate.analyzeChunk(
      samples = samples,
      count = samples.size,
      nowElapsedMs = nowElapsedMs,
      isSpeakerGuarded = isSpeakerGuarded,
      isConstrained = false,
    )

  private fun shortsToLittleEndianBytes(
    samples: ShortArray,
    count: Int,
    outBytes: ByteArray,
  ) {
    var bi = 0
    for (i in 0 until count) {
      val v = samples[i].toInt()
      outBytes[bi++] = (v and 0xFF).toByte()
      outBytes[bi++] = ((v ushr 8) and 0xFF).toByte()
    }
  }
}
