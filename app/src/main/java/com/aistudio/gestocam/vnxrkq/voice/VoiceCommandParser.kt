package com.aistudio.gestocam.vnxrkq.voice

import com.aistudio.gestocam.vnxrkq.model.DeviceAction
import com.aistudio.gestocam.vnxrkq.model.VoiceProtectionMode
import com.aistudio.gestocam.vnxrkq.model.WandPointerMode
import java.text.Normalizer
import java.util.Locale

enum class VoiceTabTarget {
  CAMERA,
  CONTROLS,
  GUIDE,
  AUTH,
}

enum class VoiceDetectorCommand {
  PAUSE,
  RESUME,
  START,
  STOP,
  TOGGLE_PAUSE,
}

sealed interface VoiceActionTarget {
  data class SystemAction(val action: DeviceAction) : VoiceActionTarget

  data class SetWandMode(val mode: WandPointerMode) : VoiceActionTarget

  data class LaunchAppQuery(val appQuery: String) : VoiceActionTarget

  data class NavigateTab(val tab: VoiceTabTarget) : VoiceActionTarget

  data class ControlDetector(val command: VoiceDetectorCommand) : VoiceActionTarget
}

data class VoiceWordToken(
  val word: String,
  val confidence: Float,
  val startSec: Float,
  val endSec: Float,
)

data class VoiceRecognitionPayload(
  val text: String,
  val words: List<VoiceWordToken> = emptyList(),
)

data class VoiceCommandIntent(
  val target: VoiceActionTarget,
  val displayLabel: String,
  val confidence: Float,
  val usedWakeWord: Boolean,
  val rawText: String,
)

sealed interface VoiceParseDecision {
  data class Accepted(val intent: VoiceCommandIntent) : VoiceParseDecision

  data class Rejected(val reason: String) : VoiceParseDecision
}

object VoiceTextNormalizer {
  private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val nonAlphaNum = Regex("[^a-z0-9 ]+")
  private val multiSpace = Regex("\\s+")

  fun normalize(raw: String): String {
    if (raw.isBlank()) return ""
    val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    val stripped = combiningMarks.replace(decomposed, "")
    return nonAlphaNum.replace(stripped, " ").replace(multiSpace, " ").trim()
  }
}

object VoiceGrammarBuilder {
  private val wakePrefixes = listOf("", "gesto ", "oye gesto ")

  private val baseCommandPhrases: List<String> =
    listOf(
      "atras",
      "ir atras",
      "para atras",
      "ve atras",
      "volver",
      "volver atras",
      "regresar",
      "retroceder",
      "inicio",
      "menu principal",
      "ir al inicio",
      "pantalla principal",
      "recientes",
      "apps abiertas",
      "aplicaciones abiertas",
      "apps recientes",
      "notificaciones",
      "ver notificaciones",
      "panel rapido",
      "accesos rapidos",
      "bajar",
      "bajar pagina",
      "siguiente video",
      "subir",
      "subir pagina",
      "video anterior",
      "pasar pagina",
      "deslizar derecha",
      "deslizar izquierda",
      "tocar centro",
      "hacer clic",
      "captura",
      "captura de pantalla",
      "hacer captura",
      "bloquear pantalla",
      "pausar video",
      "reanudar video",
      "reproducir",
      "siguiente cancion",
      "cancion anterior",
      "subir volumen",
      "bajar volumen",
      "silenciar",
      "quitar silencio",
      "pausar camara",
      "pausar detector",
      "reanudar camara",
      "reanudar detector",
      "iniciar camara",
      "empezar camara",
      "apagar camara",
      "detener camara",
      "controles",
      "abre controles",
      "guia",
      "abre guia",
      "ayuda",
      "autorizacion",
      "permisos",
      "abre permisos",
      "cerrar panel",
      "visor",
      "modo automatico",
      "activar varita",
      "solo puntero",
      "modo puntero",
      "solo gestos",
      "desactivar varita",
    )

  fun buildGrammarPhrases(appSpokenNames: List<String>): List<String> {
    val phrases = LinkedHashSet<String>()
    for (cmd in baseCommandPhrases) {
      for (prefix in wakePrefixes) {
        phrases.add((prefix + cmd).trim())
      }
    }
    val launchVerbs = listOf("abre", "abrir", "inicia", "iniciar", "pon", "lanza", "ejecuta")
    for (rawApp in appSpokenNames) {
      val cleanApp = VoiceTextNormalizer.normalize(rawApp)
      if (cleanApp.isEmpty()) continue
      for (verb in launchVerbs) {
        phrases.add("$verb $cleanApp")
        phrases.add("gesto $verb $cleanApp")
      }
    }
    phrases.add("[unk]")
    return phrases.toList()
  }

  fun buildGrammarJson(appSpokenNames: List<String>): String {
    val phrases = buildGrammarPhrases(appSpokenNames)
    val sb = StringBuilder(phrases.size * 22 + 8)
    sb.append('[')
    phrases.forEachIndexed { idx, phrase ->
      if (idx > 0) sb.append(',')
      sb.append('"')
      for (ch in phrase) {
        when (ch) {
          '"' -> sb.append("\\\"")
          '\\' -> sb.append("\\\\")
          '\n' -> sb.append(' ')
          '\r' -> sb.append(' ')
          else -> sb.append(ch)
        }
      }
      sb.append('"')
    }
    sb.append(']')
    return sb.toString()
  }
}

object VoiceJsonDecoder {
  private val textFieldRegex = Regex(""""text"\s*:\s*"((?:[^"\\]|\\.)*)"""")
  private val partialFieldRegex = Regex(""""partial"\s*:\s*"((?:[^"\\]|\\.)*)"""")
  private val wordObjectRegex =
    Regex("""\{[^{}]*?"conf"\s*:\s*([0-9.]+)[^{}]*?"end"\s*:\s*([0-9.]+)[^{}]*?"start"\s*:\s*([0-9.]+)[^{}]*?"word"\s*:\s*"((?:[^"\\]|\\.)*)"[^{}]*?\}""")
  private val wordObjectAltRegex =
    Regex("""\{[^{}]*?"word"\s*:\s*"((?:[^"\\]|\\.)*)"[^{}]*?"conf"\s*:\s*([0-9.]+)[^{}]*?\}""")

  fun decodeFinalResult(json: String?): VoiceRecognitionPayload {
    if (json.isNullOrBlank()) return VoiceRecognitionPayload("")
    val text =
      textFieldRegex.find(json)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString).orEmpty()
    val tokens = mutableListOf<VoiceWordToken>()
    for (match in wordObjectRegex.findAll(json)) {
      val conf = match.groupValues[1].toFloatOrNull() ?: 1f
      val endSec = match.groupValues[2].toFloatOrNull() ?: 0f
      val startSec = match.groupValues[3].toFloatOrNull() ?: 0f
      val word = unescapeJsonString(match.groupValues[4])
      tokens.add(VoiceWordToken(word = word, confidence = conf, startSec = startSec, endSec = endSec))
    }
    if (tokens.isEmpty()) {
      for (match in wordObjectAltRegex.findAll(json)) {
        val word = unescapeJsonString(match.groupValues[1])
        val conf = match.groupValues[2].toFloatOrNull() ?: 1f
        tokens.add(VoiceWordToken(word = word, confidence = conf, startSec = 0f, endSec = 0f))
      }
    }
    return VoiceRecognitionPayload(text = text.trim(), words = tokens)
  }

  fun decodePartialText(json: String?): String {
    if (json.isNullOrBlank()) return ""
    return partialFieldRegex.find(json)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString)?.trim().orEmpty()
  }

  private fun unescapeJsonString(raw: String): String {
    if (!raw.contains('\\')) return raw
    val sb = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
      val c = raw[i]
      if (c == '\\' && i + 1 < raw.length) {
        val next = raw[i + 1]
        when (next) {
          '"', '\\', '/' -> {
            sb.append(next)
            i += 2
          }
          'u' -> {
            if (i + 5 < raw.length) {
              val hex = raw.substring(i + 2, i + 6).toIntOrNull(16)
              if (hex != null) {
                sb.append(hex.toChar())
                i += 6
              } else {
                sb.append(c)
                i++
              }
            } else {
              sb.append(c)
              i++
            }
          }
          else -> {
            sb.append(next)
            i += 2
          }
        }
      } else {
        sb.append(c)
        i++
      }
    }
    return sb.toString()
  }
}

object VoiceCommandParser {
  private const val BASE_MIN_MEAN_CONF = 0.50f
  private const val BASE_MIN_WORD_CONF = 0.34f
  private const val SPEAKER_GUARD_MIN_MEAN_CONF = 0.58f
  private const val SPEAKER_GUARD_MIN_WORD_CONF = 0.42f
  private const val MAX_DIRECT_CONTINUOUS_SPEECH_MS = 2_800L

  private val wakeWords = listOf("oye gesto ", "hola gesto ", "gesto ", "ok gesto ")
  private val openPrefixes =
    listOf(
      "abre ",
      "abreme ",
      "habre ",
      "abrir ",
      "quiero abrir ",
      "puedes abrir ",
      "inicia ",
      "iniciar ",
      "arranca ",
      "arrancar ",
      "ejecuta ",
      "ejecutar ",
      "ponme ",
      "pon ",
      "poner ",
      "lanza ",
      "lanzar ",
      "entra en ",
      "entra a ",
      "ir a ",
      "ir al ",
      "ve a ",
      "ve al ",
      "vete a ",
    )
  private val leadingArticles =
    listOf("la app de ", "la aplicacion de ", "la aplicacion ", "la app ", "el ", "la ", "los ", "las ", "un ", "una ", "mi ", "mis ", "al ", "a ")
  private val fillerConfTokens =
    setOf("el", "la", "los", "las", "un", "una", "de", "del", "a", "al", "en", "mi", "para", "hacia", "por", "favor")

  private fun stripNoiseTokens(rawText: String): String {
    if (rawText.isBlank()) return ""
    val withoutMarkers =
      rawText
        .replace("[unk]", " ", ignoreCase = true)
        .replace("<unk>", " ", ignoreCase = true)
    return VoiceTextNormalizer.normalize(withoutMarkers)
  }

  private fun stripLeadingArticles(query: String): String {
    var current = query.trim()
    var changed = true
    while (changed && current.isNotEmpty()) {
      changed = false
      for (prefix in leadingArticles) {
        if (current.startsWith(prefix)) {
          val rest = current.removePrefix(prefix).trim()
          if (rest.isNotEmpty()) {
            current = rest
            changed = true
            break
          }
        }
      }
    }
    return current
  }

  fun isPrefixOnly(rawText: String): Boolean {
    val cleaned = stripNoiseTokens(rawText)
    if (cleaned.isBlank()) return false
    if (cleaned in setOf("gesto", "oye gesto", "hola gesto", "ok gesto")) return true
    val withoutWake =
      wakeWords.firstOrNull { cleaned.startsWith(it) }?.let { cleaned.removePrefix(it).trim() } ?: cleaned
    return openPrefixes.any { it.trim() == withoutWake }
  }

  fun evaluate(
    payload: VoiceRecognitionPayload,
    protectionMode: VoiceProtectionMode,
    isSpeakerMediaPlaying: Boolean,
    hasHeadphones: Boolean,
    continuousSpeechMs: Long,
  ): VoiceParseDecision {
    val cleanNormalized = stripNoiseTokens(payload.text)
    if (cleanNormalized.isBlank() || cleanNormalized == "unk") {
      return VoiceParseDecision.Rejected("Silencio o texto vacío")
    }

    val speakerBleedRisk = isSpeakerMediaPlaying && !hasHeadphones
    val minMeanConf = if (speakerBleedRisk) SPEAKER_GUARD_MIN_MEAN_CONF else BASE_MIN_MEAN_CONF
    val minWordConf = if (speakerBleedRisk) SPEAKER_GUARD_MIN_WORD_CONF else BASE_MIN_WORD_CONF

    val validWords =
      payload.words.filter {
        val norm = VoiceTextNormalizer.normalize(it.word)
        norm.isNotBlank() && norm != "unk" && !it.word.equals("[unk]", ignoreCase = true)
      }
    val meanConf =
      if (validWords.isNotEmpty()) {
        val avg = validWords.map { it.confidence }.average().toFloat()
        val substantiveWords =
          validWords.filter { VoiceTextNormalizer.normalize(it.word) !in fillerConfTokens }
        val checkedWords = substantiveWords.ifEmpty { validWords }
        val worst = checkedWords.minOf { it.confidence }
        if (avg < minMeanConf || worst < minWordConf) {
          return VoiceParseDecision.Rejected(
            "Confianza insuficiente (${"%.2f".format(Locale.US, avg)} / ${"%.2f".format(Locale.US, worst)})"
          )
        }
        avg
      } else {
        0.82f
      }

    var usedWakeWord = false
    var commandText = cleanNormalized
    for (prefix in wakeWords) {
      if (commandText.startsWith(prefix)) {
        usedWakeWord = true
        commandText = commandText.removePrefix(prefix).trim()
        break
      }
    }

    val requiresWakeWord =
      when (protectionMode) {
        VoiceProtectionMode.ALWAYS_WAKE_WORD -> true
        VoiceProtectionMode.ADAPTIVE_SPEAKER_GUARD -> speakerBleedRisk
        VoiceProtectionMode.DIRECT -> false
      }

    val mapped =
      mapCommandToTarget(commandText)
        ?: return VoiceParseDecision.Rejected("Comando no reconocido: $commandText")

    if (requiresWakeWord && !usedWakeWord) {
      return VoiceParseDecision.Rejected("Palabra clave «gesto» requerida")
    }

    // Reject sustained monologue (e.g. a person speaking inside a video without silence gaps)
    if (!usedWakeWord && continuousSpeechMs > MAX_DIRECT_CONTINUOUS_SPEECH_MS) {
      return VoiceParseDecision.Rejected("Discurso continuo prolongado descartado")
    }

    return VoiceParseDecision.Accepted(
      VoiceCommandIntent(
        target = mapped.first,
        displayLabel = mapped.second,
        confidence = meanConf,
        usedWakeWord = usedWakeWord,
        rawText = payload.text,
      )
    )
  }

  private fun mapCommandToTarget(commandText: String): Pair<VoiceActionTarget, String>? {
    val trimmed =
      commandText
        .removePrefix("por favor ")
        .removeSuffix(" por favor")
        .trim()
    val canonical =
      trimmed
        .replace("a tras", "atras")
        .replace("atrasar", "atras")
        .trim()

    when (canonical) {
      "atras",
      "ir atras",
      "ir para atras",
      "ir hacia atras",
      "para atras",
      "hacia atras",
      "ve atras",
      "ve para atras",
      "vete atras",
      "vete para atras",
      "dale atras",
      "tira atras",
      "tira para atras",
      "echa para atras",
      "volver",
      "vuelve",
      "volver atras",
      "vuelve atras",
      "devolver",
      "regresar",
      "regresa",
      "retroceder",
      "retrocede",
      "pagina atras",
      "pantalla atras",
      "pagina anterior",
      "ir a la pagina anterior" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_BACK) to "Voz: Ir atrás"

      "inicio",
      "menu",
      "menu principal",
      "ir al inicio",
      "ir a inicio",
      "volver al inicio",
      "vete al inicio",
      "pantalla principal",
      "pantalla de inicio",
      "escritorio" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_HOME) to "Voz: Menú principal"

      "recientes",
      "apps abiertas",
      "aplicaciones abiertas",
      "apps recientes",
      "aplicaciones recientes",
      "multitarea" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_RECENTS) to "Voz: Apps abiertas"

      "notificaciones",
      "ver notificaciones",
      "abre notificaciones",
      "abrir notificaciones",
      "bajar notificaciones" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_NOTIFICATIONS) to "Voz: Notificaciones"

      "panel rapido",
      "ajustes rapidos",
      "accesos rapidos",
      "abre panel rapido",
      "abrir panel rapido" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_QUICK_SETTINGS) to "Voz: Panel rápido"

      "bajar",
      "baja",
      "bajar pagina",
      "bajar pantalla",
      "siguiente video",
      "video siguiente",
      "abajo" ->
        return VoiceActionTarget.SystemAction(DeviceAction.TOUCH_SCROLL_DOWN) to "Voz: Bajar página"

      "subir",
      "sube",
      "subir pagina",
      "subir pantalla",
      "video anterior",
      "arriba" ->
        return VoiceActionTarget.SystemAction(DeviceAction.TOUCH_SCROLL_UP) to "Voz: Subir página"

      "pasar pagina",
      "pasa pagina",
      "siguiente pagina",
      "deslizar izquierda",
      "desliza izquierda",
      "deslizar a la izquierda",
      "desliza a la izquierda" ->
        return VoiceActionTarget.SystemAction(DeviceAction.TOUCH_SWIPE_LEFT) to "Voz: Pasar página"

      "deslizar derecha",
      "desliza derecha",
      "deslizar a la derecha",
      "desliza a la derecha" ->
        return VoiceActionTarget.SystemAction(DeviceAction.TOUCH_SWIPE_RIGHT) to "Voz: Deslizar derecha"

      "tocar centro",
      "toca centro",
      "toca en el centro",
      "tocar en el centro",
      "hacer clic",
      "clic",
      "pulsa centro",
      "pulsa en el centro" ->
        return VoiceActionTarget.SystemAction(DeviceAction.TOUCH_CENTER_TAP) to "Voz: Tocar centro"

      "captura",
      "captura de pantalla",
      "hacer captura",
      "tomar captura" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_SCREENSHOT) to "Voz: Captura"

      "bloquear pantalla",
      "bloquea pantalla",
      "apagar pantalla" ->
        return VoiceActionTarget.SystemAction(DeviceAction.GLOBAL_LOCK_SCREEN) to "Voz: Bloquear pantalla"

      "pausar video",
      "pausa video",
      "pausa el video",
      "para el video",
      "reanudar video",
      "reanuda video",
      "continua video",
      "reproducir",
      "dale al play",
      "pausa",
      "play" ->
        return VoiceActionTarget.SystemAction(DeviceAction.MEDIA_PLAY_PAUSE) to "Voz: Pausar / Reanudar"

      "siguiente cancion",
      "pasa cancion",
      "siguiente tema",
      "otra cancion" ->
        return VoiceActionTarget.SystemAction(DeviceAction.MEDIA_NEXT) to "Voz: Siguiente"

      "cancion anterior",
      "tema anterior" ->
        return VoiceActionTarget.SystemAction(DeviceAction.MEDIA_PREVIOUS) to "Voz: Anterior"

      "subir volumen",
      "sube volumen",
      "sube el volumen",
      "sube un poco",
      "sube el sonido",
      "mas volumen",
      "mas alto" ->
        return VoiceActionTarget.SystemAction(DeviceAction.VOLUME_UP) to "Voz: Subir volumen"

      "bajar volumen",
      "baja volumen",
      "baja el volumen",
      "baja un poco",
      "baja el sonido",
      "menos volumen",
      "mas bajo" ->
        return VoiceActionTarget.SystemAction(DeviceAction.VOLUME_DOWN) to "Voz: Bajar volumen"

      "silenciar",
      "silencia",
      "silencio",
      "quitar silencio",
      "quita silencio",
      "activa sonido",
      "activar sonido",
      "pon sonido",
      "devuelve sonido" ->
        return VoiceActionTarget.SystemAction(DeviceAction.VOLUME_MUTE) to "Voz: Silencio"

      "controles",
      "ver controles",
      "abre controles",
      "abreme controles",
      "abrir controles",
      "abre los controles",
      "panel controles",
      "panel de controles",
      "ir a controles",
      "ve a controles" ->
        return VoiceActionTarget.NavigateTab(VoiceTabTarget.CONTROLS) to "Voz: Controles"

      "guia",
      "ver guia",
      "abre guia",
      "abreme guia",
      "abrir guia",
      "abre la guia",
      "ir a guia",
      "ve a guia",
      "ayuda",
      "abre ayuda",
      "abrir ayuda",
      "ver ayuda",
      "comandos",
      "ver comandos" ->
        return VoiceActionTarget.NavigateTab(VoiceTabTarget.GUIDE) to "Voz: Guía"

      "autorizacion",
      "ver autorizacion",
      "abre autorizacion",
      "abrir autorizacion",
      "ir a autorizacion",
      "permisos",
      "ver permisos",
      "abre permisos",
      "abreme permisos",
      "abrir permisos",
      "abre los permisos",
      "ir a permisos",
      "ve a permisos" ->
        return VoiceActionTarget.NavigateTab(VoiceTabTarget.AUTH) to "Voz: Autorización"

      "camara",
      "ver camara",
      "visor",
      "ir a camara",
      "volver a camara",
      "cerrar panel",
      "cierra panel",
      "cerrar ventana",
      "cierra esto" ->
        return VoiceActionTarget.NavigateTab(VoiceTabTarget.CAMERA) to "Voz: Cámara"

      "pausar camara",
      "pausa camara",
      "pausa la camara",
      "pausar detector",
      "pausa detector" ->
        return VoiceActionTarget.ControlDetector(VoiceDetectorCommand.PAUSE) to "Voz: Cámara en pausa"

      "reanudar camara",
      "reanuda camara",
      "reanuda la camara",
      "reanudar detector",
      "reanuda detector" ->
        return VoiceActionTarget.ControlDetector(VoiceDetectorCommand.RESUME) to "Voz: Cámara reanudada"

      "iniciar camara",
      "inicia camara",
      "empezar camara",
      "empezar",
      "activar camara",
      "activa camara",
      "encender camara",
      "enciende camara" ->
        return VoiceActionTarget.ControlDetector(VoiceDetectorCommand.START) to "Voz: Iniciar cámara"

      "apagar camara",
      "apaga camara",
      "detener camara",
      "deten camara",
      "parar camara",
      "para camara" ->
        return VoiceActionTarget.ControlDetector(VoiceDetectorCommand.STOP) to "Voz: Apagar cámara"

      "modo automatico",
      "activar varita",
      "activa varita" ->
        return VoiceActionTarget.SetWandMode(WandPointerMode.AUTO_WAND) to "Voz: Modo Automático"

      "solo puntero",
      "modo puntero" ->
        return VoiceActionTarget.SetWandMode(WandPointerMode.ALWAYS_ON) to "Voz: Solo puntero"

      "solo gestos",
      "desactivar varita",
      "desactiva varita" ->
        return VoiceActionTarget.SetWandMode(WandPointerMode.OFF) to "Voz: Solo gestos"
    }

    for (prefix in openPrefixes) {
      if (trimmed.startsWith(prefix)) {
        val rawQuery = trimmed.removePrefix(prefix).trim()
        val cleanedQuery = stripLeadingArticles(rawQuery)
        if (cleanedQuery.length >= 2 || cleanedQuery == "x") {
          return VoiceActionTarget.LaunchAppQuery(cleanedQuery) to "Abrir $cleanedQuery"
        }
      }
    }

    return null
  }
}
