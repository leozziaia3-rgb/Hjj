import {
  DeviceAction,
  VoiceProtectionMode,
  WandPointerMode,
} from '../model/gestureModels';

export type VoiceTabId = 'camera' | 'controls' | 'guide' | 'auth';

export type VoiceActionTarget =
  | { kind: 'system_action'; action: DeviceAction }
  | { kind: 'set_wand_mode'; mode: WandPointerMode }
  | { kind: 'navigate_tab'; tab: VoiceTabId }
  | { kind: 'launch_app_query'; appQuery: string };

export interface VoiceWordToken {
  word: string;
  confidence: number;
  startSec: number;
  endSec: number;
}

export interface VoiceRecognitionPayload {
  text: string;
  words: VoiceWordToken[];
}

export interface VoiceCommandIntent {
  target: VoiceActionTarget;
  displayLabel: string;
  confidence: number;
  usedWakeWord: boolean;
  rawText: string;
}

export type VoiceParseDecision =
  | { status: 'accepted'; intent: VoiceCommandIntent }
  | { status: 'rejected'; reason: string };

export interface WebVoiceAppEntry {
  id: string;
  spokenAliases: readonly string[];
  displayLabel: string;
  kind: 'panel' | 'web_app';
  tab?: VoiceTabId;
  url?: string;
  androidPackages?: readonly string[];
}

export const WEB_VOICE_APP_CATALOG: readonly WebVoiceAppEntry[] = [
  {
    id: 'panel_camera',
    spokenAliases: ['camara', 'visor'],
    displayLabel: 'Cámara',
    kind: 'panel',
    tab: 'camera',
  },
  {
    id: 'panel_controls',
    spokenAliases: ['controles', 'control', 'ajustes', 'configuracion', 'opciones'],
    displayLabel: 'Controles',
    kind: 'panel',
    tab: 'controls',
  },
  {
    id: 'panel_guide',
    spokenAliases: ['guia', 'ayuda', 'comandos'],
    displayLabel: 'Guía',
    kind: 'panel',
    tab: 'guide',
  },
  {
    id: 'panel_auth',
    spokenAliases: ['autorizacion', 'permisos', 'accesibilidad'],
    displayLabel: 'Autorización',
    kind: 'panel',
    tab: 'auth',
  },
  {
    id: 'app_youtube',
    spokenAliases: ['youtube', 'yutub', 'yu tub', 'yo tuve', 'yutu', 'youtobe', 'lliutub'],
    displayLabel: 'YouTube',
    kind: 'web_app',
    url: 'https://www.youtube.com',
    androidPackages: ['com.google.android.youtube'],
  },
  {
    id: 'app_spotify',
    spokenAliases: ['spotify', 'espotifai', 'spotifai', 'espotify', 'spoty', 'musica'],
    displayLabel: 'Spotify',
    kind: 'web_app',
    url: 'https://open.spotify.com',
    androidPackages: ['com.spotify.music'],
  },
  {
    id: 'app_whatsapp',
    spokenAliases: ['whatsapp', 'wasap', 'guasap', 'guatsap', 'watsap', 'guasa', 'wasa', 'whats app'],
    displayLabel: 'WhatsApp',
    kind: 'web_app',
    url: 'https://web.whatsapp.com',
    androidPackages: ['com.whatsapp'],
  },
  {
    id: 'app_telegram',
    spokenAliases: ['telegram', 'telegran', 'telegra'],
    displayLabel: 'Telegram',
    kind: 'web_app',
    url: 'https://web.telegram.org',
    androidPackages: ['org.telegram.messenger'],
  },
  {
    id: 'app_instagram',
    spokenAliases: ['instagram', 'insta', 'instagran'],
    displayLabel: 'Instagram',
    kind: 'web_app',
    url: 'https://www.instagram.com',
    androidPackages: ['com.instagram.android'],
  },
  {
    id: 'app_tiktok',
    spokenAliases: ['tiktok', 'tik tok', 'tictoc', 'tito'],
    displayLabel: 'TikTok',
    kind: 'web_app',
    url: 'https://www.tiktok.com',
    androidPackages: ['com.zhiliaoapp.musically'],
  },
  {
    id: 'app_facebook',
    spokenAliases: ['facebook', 'feisbuk', 'feisbu', 'feis'],
    displayLabel: 'Facebook',
    kind: 'web_app',
    url: 'https://www.facebook.com',
    androidPackages: ['com.facebook.katana'],
  },
  {
    id: 'app_twitter',
    spokenAliases: ['x', 'equis', 'twitter', 'tuiter'],
    displayLabel: 'X / Twitter',
    kind: 'web_app',
    url: 'https://x.com',
    androidPackages: ['com.twitter.android'],
  },
  {
    id: 'app_netflix',
    spokenAliases: ['netflix', 'neflis', 'netflis'],
    displayLabel: 'Netflix',
    kind: 'web_app',
    url: 'https://www.netflix.com',
    androidPackages: ['com.netflix.mediaclient'],
  },
  {
    id: 'app_twitch',
    spokenAliases: ['twitch', 'tuich'],
    displayLabel: 'Twitch',
    kind: 'web_app',
    url: 'https://www.twitch.tv',
    androidPackages: ['tv.twitch.android.app'],
  },
  {
    id: 'app_discord',
    spokenAliases: ['discord', 'discor'],
    displayLabel: 'Discord',
    kind: 'web_app',
    url: 'https://discord.com/app',
    androidPackages: ['com.discord'],
  },
  {
    id: 'app_maps',
    spokenAliases: ['mapas', 'google maps', 'maps'],
    displayLabel: 'Google Maps',
    kind: 'web_app',
    url: 'https://maps.google.com',
    androidPackages: ['com.google.android.apps.maps'],
  },
  {
    id: 'app_gmail',
    spokenAliases: ['gmail', 'geimeil', 'gemail', 'yimeil', 'correo'],
    displayLabel: 'Gmail',
    kind: 'web_app',
    url: 'https://mail.google.com',
    androidPackages: ['com.google.android.gm'],
  },
  {
    id: 'app_google',
    spokenAliases: ['google', 'gugle', 'gugel', 'navegador', 'chrome', 'crom', 'crome', 'google chrome'],
    displayLabel: 'Google',
    kind: 'web_app',
    url: 'https://www.google.com',
    androidPackages: ['com.android.chrome'],
  },
];

export const VoiceTextNormalizer = {
  normalize(raw: string): string {
    if (!raw || !raw.trim()) return '';
    return raw
      .toLowerCase()
      .normalize('NFD')
      .replace(/[\u0300-\u036f]+/g, '')
      .replace(/[^a-z0-9 ]+/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
  },
};

const WAKE_PREFIXES_FOR_GRAMMAR = ['', 'gesto ', 'oye gesto '] as const;

const BASE_COMMAND_PHRASES: readonly string[] = [
  'atras',
  'ir atras',
  'volver',
  'volver atras',
  'regresar',
  'inicio',
  'menu principal',
  'ir al inicio',
  'pantalla principal',
  'recientes',
  'apps abiertas',
  'aplicaciones abiertas',
  'apps recientes',
  'notificaciones',
  'ver notificaciones',
  'bajar notificaciones',
  'panel rapido',
  'ajustes rapidos',
  'accesos rapidos',
  'bajar',
  'bajar pagina',
  'siguiente video',
  'subir',
  'subir pagina',
  'video anterior',
  'pasar pagina',
  'deslizar derecha',
  'deslizar izquierda',
  'tocar centro',
  'hacer clic',
  'captura',
  'captura de pantalla',
  'hacer captura',
  'bloquear pantalla',
  'pausar video',
  'reanudar video',
  'reproducir',
  'siguiente cancion',
  'cancion anterior',
  'subir volumen',
  'bajar volumen',
  'silenciar',
  'quitar silencio',
  'pausar camara',
  'pausar detector',
  'reanudar camara',
  'reanudar detector',
  'modo automatico',
  'activar varita',
  'solo puntero',
  'modo puntero',
  'solo gestos',
  'desactivar varita',
];

export const VoiceGrammarBuilder = {
  getDefaultAppSpokenNames(): string[] {
    const names = new Set<string>();
    for (const entry of WEB_VOICE_APP_CATALOG) {
      for (const alias of entry.spokenAliases) {
        const normalized = VoiceTextNormalizer.normalize(alias);
        if (normalized.length >= 2) {
          names.add(normalized);
        }
      }
    }
    return Array.from(names);
  },

  buildGrammarPhrases(
    appSpokenNames: readonly string[] = VoiceGrammarBuilder.getDefaultAppSpokenNames(),
  ): string[] {
    const phrases = new Set<string>();
    for (const cmd of BASE_COMMAND_PHRASES) {
      for (const prefix of WAKE_PREFIXES_FOR_GRAMMAR) {
        phrases.add(`${prefix}${cmd}`.trim());
      }
    }
    const launchVerbs = ['abre', 'abrir', 'inicia', 'iniciar', 'pon'] as const;
    for (const rawApp of appSpokenNames) {
      const cleanApp = VoiceTextNormalizer.normalize(rawApp);
      if (cleanApp.length < 2) continue;
      for (const verb of launchVerbs) {
        phrases.add(`${verb} ${cleanApp}`);
        phrases.add(`gesto ${verb} ${cleanApp}`);
      }
    }
    phrases.add('[unk]');
    return Array.from(phrases);
  },

  buildGrammarJson(
    appSpokenNames: readonly string[] = VoiceGrammarBuilder.getDefaultAppSpokenNames(),
  ): string {
    return JSON.stringify(VoiceGrammarBuilder.buildGrammarPhrases(appSpokenNames));
  },
};

export interface VoskRawWordItem {
  word?: unknown;
  conf?: unknown;
  start?: unknown;
  end?: unknown;
}

export interface VoskRawResultObject {
  text?: unknown;
  result?: unknown;
}

export const VoiceJsonDecoder = {
  decodeResult(input: string | VoskRawResultObject | null | undefined): VoiceRecognitionPayload {
    if (!input) return { text: '', words: [] };
    let parsed: VoskRawResultObject | null = null;
    if (typeof input === 'string') {
      if (!input.trim()) return { text: '', words: [] };
      try {
        parsed = JSON.parse(input) as VoskRawResultObject;
      } catch {
        return { text: '', words: [] };
      }
    } else if (typeof input === 'object') {
      parsed = input;
    }

    if (!parsed) return { text: '', words: [] };
    const text = typeof parsed.text === 'string' ? parsed.text.trim() : '';
    const words: VoiceWordToken[] = [];
    if (Array.isArray(parsed.result)) {
      for (const item of parsed.result) {
        if (!item || typeof item !== 'object') continue;
        const wObj = item as VoskRawWordItem;
        const word = typeof wObj.word === 'string' ? wObj.word : '';
        const confidence =
          typeof wObj.conf === 'number' && Number.isFinite(wObj.conf) ? wObj.conf : 1;
        const startSec =
          typeof wObj.start === 'number' && Number.isFinite(wObj.start) ? wObj.start : 0;
        const endSec =
          typeof wObj.end === 'number' && Number.isFinite(wObj.end) ? wObj.end : 0;
        words.push({ word, confidence, startSec, endSec });
      }
    }
    return { text, words };
  },
};

const BASE_MIN_MEAN_CONF = 0.5;
const BASE_MIN_WORD_CONF = 0.34;
const SPEAKER_GUARD_MIN_MEAN_CONF = 0.58;
const SPEAKER_GUARD_MIN_WORD_CONF = 0.42;
const MAX_DIRECT_CONTINUOUS_SPEECH_MS = 2_800;

const WAKE_WORDS = ['oye gesto ', 'hola gesto ', 'ok gesto ', 'gestos ', 'gesto ', 'esto '] as const;
const OPEN_PREFIXES = [
  'abre ',
  'habre ',
  'abrir ',
  'inicia ',
  'iniciar ',
  'arranca ',
  'arrancar ',
  'ejecuta ',
  'ejecutar ',
  'ponme ',
  'pon ',
  'poner ',
  'lanza ',
  'lanzar ',
  'entra en ',
  'entra a ',
  'ir a ',
  'ir al ',
  've a ',
  've al ',
  'vete a ',
] as const;
const LEADING_ARTICLES = [
  'la app de ',
  'la aplicacion de ',
  'app de ',
  'aplicacion de ',
  'la aplicacion ',
  'la app ',
  'aplicacion ',
  'app ',
  'por favor ',
  'el ',
  'la ',
  'los ',
  'las ',
  'un ',
  'una ',
  'mi ',
  'mis ',
  'del ',
  'de ',
  'al ',
  'a ',
] as const;
const FILLER_CONF_TOKENS = new Set([
  'el',
  'la',
  'los',
  'las',
  'un',
  'una',
  'de',
  'del',
  'a',
  'al',
  'en',
  'mi',
  'para',
  'hacia',
  'por',
  'favor',
]);

function stripNoiseTokens(rawText: string): string {
  if (!rawText) return '';
  const withoutMarkers = rawText.replace(/\[unk\]|<unk>/gi, ' ');
  return VoiceTextNormalizer.normalize(withoutMarkers);
}

function stripLeadingArticles(query: string): string {
  let current = query.trim();
  let changed = true;
  while (changed && current.length > 0) {
    changed = false;
    for (const prefix of LEADING_ARTICLES) {
      if (current.startsWith(prefix)) {
        const rest = current.slice(prefix.length).trim();
        if (rest.length > 0) {
          current = rest;
          changed = true;
          break;
        }
      }
    }
  }
  return current.replace(/\s+por favor$/, '').trim();
}

export function resolveWebVoiceLaunchTarget(query: string): WebVoiceAppEntry | null {
  const normalizedQuery = stripLeadingArticles(VoiceTextNormalizer.normalize(query));
  if (!normalizedQuery || (normalizedQuery.length < 2 && normalizedQuery !== 'x')) return null;

  for (const entry of WEB_VOICE_APP_CATALOG) {
    for (const alias of entry.spokenAliases) {
      if (VoiceTextNormalizer.normalize(alias) === normalizedQuery) {
        return entry;
      }
    }
  }
  if (normalizedQuery.length >= 3) {
    for (const entry of WEB_VOICE_APP_CATALOG) {
      for (const alias of entry.spokenAliases) {
        const cleanAlias = VoiceTextNormalizer.normalize(alias);
        if (cleanAlias.length < 3) continue;
        if (normalizedQuery.includes(cleanAlias) || cleanAlias.includes(normalizedQuery)) {
          return entry;
        }
      }
    }
  }
  return null;
}

function mapCommandToTarget(
  commandText: string,
): { target: VoiceActionTarget; displayLabel: string } | null {
  const trimmed = commandText
    .replace(/^por favor\s+/, '')
    .replace(/\s+por favor$/, '')
    .trim();
  const canonical = trimmed
    .replace(/\ba tras\b/g, 'atras')
    .replace(/\batrasar\b/g, 'atras')
    .trim();

  switch (canonical) {
    case 'atras':
    case 'ir atras':
    case 'ir para atras':
    case 'ir hacia atras':
    case 'para atras':
    case 'hacia atras':
    case 've atras':
    case 've para atras':
    case 'vete atras':
    case 'vete para atras':
    case 'dale atras':
    case 'tira atras':
    case 'tira para atras':
    case 'echa para atras':
    case 'volver':
    case 'vuelve':
    case 'volver atras':
    case 'vuelve atras':
    case 'devolver':
    case 'regresar':
    case 'regresa':
    case 'retroceder':
    case 'retrocede':
    case 'pagina atras':
    case 'pantalla atras':
    case 'pagina anterior':
    case 'ir a la pagina anterior':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_BACK },
        displayLabel: 'Voz: Ir atrás',
      };
    case 'inicio':
    case 'menu':
    case 'menu principal':
    case 'ir al inicio':
    case 'volver al inicio':
    case 'pantalla principal':
    case 'pantalla de inicio':
    case 'ir a inicio':
    case 'escritorio':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_HOME },
        displayLabel: 'Voz: Menú principal',
      };
    case 'recientes':
    case 'apps abiertas':
    case 'aplicaciones abiertas':
    case 'apps recientes':
    case 'aplicaciones recientes':
    case 'multitarea':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_RECENTS },
        displayLabel: 'Voz: Apps abiertas',
      };
    case 'notificaciones':
    case 'ver notificaciones':
    case 'abre notificaciones':
    case 'abrir notificaciones':
    case 'bajar notificaciones':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_NOTIFICATIONS },
        displayLabel: 'Voz: Notificaciones',
      };
    case 'panel rapido':
    case 'ajustes rapidos':
    case 'accesos rapidos':
    case 'abre panel rapido':
    case 'abrir panel rapido':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_QUICK_SETTINGS },
        displayLabel: 'Voz: Panel rápido',
      };
    case 'bajar':
    case 'baja':
    case 'bajar pagina':
    case 'bajar pantalla':
    case 'siguiente video':
    case 'abajo':
      return {
        target: { kind: 'system_action', action: DeviceAction.TOUCH_SCROLL_DOWN },
        displayLabel: 'Voz: Bajar página',
      };
    case 'subir':
    case 'sube':
    case 'subir pagina':
    case 'subir pantalla':
    case 'video anterior':
    case 'arriba':
      return {
        target: { kind: 'system_action', action: DeviceAction.TOUCH_SCROLL_UP },
        displayLabel: 'Voz: Subir página',
      };
    case 'pasar pagina':
    case 'siguiente pagina':
    case 'deslizar izquierda':
    case 'desliza izquierda':
      return {
        target: { kind: 'system_action', action: DeviceAction.TOUCH_SWIPE_LEFT },
        displayLabel: 'Voz: Pasar página',
      };
    case 'deslizar derecha':
    case 'desliza derecha':
      return {
        target: { kind: 'system_action', action: DeviceAction.TOUCH_SWIPE_RIGHT },
        displayLabel: 'Voz: Deslizar derecha',
      };
    case 'tocar centro':
    case 'toca centro':
    case 'hacer clic':
    case 'clic':
    case 'pulsa centro':
      return {
        target: { kind: 'system_action', action: DeviceAction.TOUCH_CENTER_TAP },
        displayLabel: 'Voz: Tocar centro',
      };
    case 'captura':
    case 'captura de pantalla':
    case 'hacer captura':
    case 'tomar captura':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_SCREENSHOT },
        displayLabel: 'Voz: Captura',
      };
    case 'bloquear pantalla':
    case 'bloquea pantalla':
    case 'apagar pantalla':
      return {
        target: { kind: 'system_action', action: DeviceAction.GLOBAL_LOCK_SCREEN },
        displayLabel: 'Voz: Bloquear pantalla',
      };
    case 'pausar video':
    case 'pausa video':
    case 'pausa el video':
    case 'reanudar video':
    case 'reanuda video':
    case 'reproducir':
    case 'pausa':
    case 'play':
      return {
        target: { kind: 'system_action', action: DeviceAction.MEDIA_PLAY_PAUSE },
        displayLabel: 'Voz: Pausar / Reanudar',
      };
    case 'siguiente cancion':
    case 'pasa cancion':
      return {
        target: { kind: 'system_action', action: DeviceAction.MEDIA_NEXT },
        displayLabel: 'Voz: Siguiente',
      };
    case 'cancion anterior':
      return {
        target: { kind: 'system_action', action: DeviceAction.MEDIA_PREVIOUS },
        displayLabel: 'Voz: Anterior',
      };
    case 'subir volumen':
    case 'sube volumen':
    case 'sube el volumen':
    case 'mas volumen':
      return {
        target: { kind: 'system_action', action: DeviceAction.VOLUME_UP },
        displayLabel: 'Voz: Subir volumen',
      };
    case 'bajar volumen':
    case 'baja volumen':
    case 'baja el volumen':
    case 'menos volumen':
      return {
        target: { kind: 'system_action', action: DeviceAction.VOLUME_DOWN },
        displayLabel: 'Voz: Bajar volumen',
      };
    case 'silenciar':
    case 'silencia':
    case 'quitar silencio':
      return {
        target: { kind: 'system_action', action: DeviceAction.VOLUME_MUTE },
        displayLabel: 'Voz: Silencio',
      };
    case 'pausar camara':
    case 'pausa camara':
    case 'pausar detector':
    case 'reanudar camara':
    case 'reanuda camara':
    case 'reanudar detector':
      return {
        target: { kind: 'system_action', action: DeviceAction.TOGGLE_DETECTOR_PAUSE },
        displayLabel: 'Voz: Pausa / Reanudar cámara',
      };
    case 'modo automatico':
    case 'activar varita':
    case 'activa varita':
      return {
        target: { kind: 'set_wand_mode', mode: WandPointerMode.AUTO_WAND },
        displayLabel: 'Voz: Modo Automático',
      };
    case 'solo puntero':
    case 'modo puntero':
      return {
        target: { kind: 'set_wand_mode', mode: WandPointerMode.ALWAYS_ON },
        displayLabel: 'Voz: Solo puntero',
      };
    case 'solo gestos':
    case 'desactivar varita':
    case 'desactiva varita':
      return {
        target: { kind: 'set_wand_mode', mode: WandPointerMode.OFF },
        displayLabel: 'Voz: Solo gestos',
      };
    case 'controles':
    case 'ver controles':
      return {
        target: { kind: 'navigate_tab', tab: 'controls' },
        displayLabel: 'Abrir Controles',
      };
    case 'guia':
    case 'ver guia':
    case 'ayuda':
      return {
        target: { kind: 'navigate_tab', tab: 'guide' },
        displayLabel: 'Abrir Guía',
      };
    case 'autorizacion':
    case 'permisos':
      return {
        target: { kind: 'navigate_tab', tab: 'auth' },
        displayLabel: 'Abrir Autorización',
      };
    case 'camara':
    case 'visor':
      return {
        target: { kind: 'navigate_tab', tab: 'camera' },
        displayLabel: 'Abrir Cámara',
      };
  }

  for (const prefix of OPEN_PREFIXES) {
    if (trimmed.startsWith(prefix)) {
      const rawQuery = trimmed.slice(prefix.length).trim();
      const query = stripLeadingArticles(rawQuery);
      if (query.length >= 2 || query === 'x') {
        const resolved = resolveWebVoiceLaunchTarget(query);
        if (resolved?.kind === 'panel' && resolved.tab) {
          return {
            target: { kind: 'navigate_tab', tab: resolved.tab },
            displayLabel: `Abrir ${resolved.displayLabel}`,
          };
        }
        return {
          target: { kind: 'launch_app_query', appQuery: query },
          displayLabel: resolved ? `Abrir ${resolved.displayLabel}` : `Abrir ${query}`,
        };
      }
    }
  }

  return null;
}

export const VoiceCommandParser = {
  isPrefixOnly(rawText: string): boolean {
    const cleaned = stripNoiseTokens(rawText);
    if (!cleaned) return false;
    if (
      cleaned === 'gesto' ||
      cleaned === 'gestos' ||
      cleaned === 'oye gesto' ||
      cleaned === 'hola gesto' ||
      cleaned === 'ok gesto'
    ) {
      return true;
    }
    let withoutWake = cleaned;
    for (const prefix of WAKE_WORDS) {
      if (withoutWake.startsWith(prefix)) {
        withoutWake = withoutWake.slice(prefix.length).trim();
        break;
      }
    }
    return OPEN_PREFIXES.some((p) => p.trim() === withoutWake);
  },

  evaluate(params: {
    payload: VoiceRecognitionPayload;
    protectionMode: VoiceProtectionMode;
    isSpeakerMediaPlaying: boolean;
    hasHeadphones: boolean;
    continuousSpeechMs: number;
  }): VoiceParseDecision {
    const {
      payload,
      protectionMode,
      isSpeakerMediaPlaying,
      hasHeadphones,
      continuousSpeechMs,
    } = params;

    const cleanNormalized = stripNoiseTokens(payload.text);
    if (!cleanNormalized || cleanNormalized === 'unk') {
      return { status: 'rejected', reason: 'Silencio o texto vacío' };
    }

    const speakerBleedRisk = isSpeakerMediaPlaying && !hasHeadphones;
    const minMeanConf = speakerBleedRisk ? SPEAKER_GUARD_MIN_MEAN_CONF : BASE_MIN_MEAN_CONF;
    const minWordConf = speakerBleedRisk ? SPEAKER_GUARD_MIN_WORD_CONF : BASE_MIN_WORD_CONF;

    const validWords = payload.words.filter((w) => {
      const norm = VoiceTextNormalizer.normalize(w.word);
      return norm !== '' && norm !== 'unk' && w.word.trim().toLowerCase() !== '[unk]';
    });
    let meanConf = 0.82;
    if (validWords.length > 0) {
      let sum = 0;
      for (const w of validWords) {
        sum += w.confidence;
      }
      const avg = sum / validWords.length;
      const substantive = validWords.filter(
        (w) => !FILLER_CONF_TOKENS.has(VoiceTextNormalizer.normalize(w.word)),
      );
      const checked = substantive.length > 0 ? substantive : validWords;
      let worst = Infinity;
      for (const w of checked) {
        if (w.confidence < worst) worst = w.confidence;
      }
      if (avg < minMeanConf || worst < minWordConf) {
        return {
          status: 'rejected',
          reason: `Confianza insuficiente (${avg.toFixed(2)} / ${worst.toFixed(2)})`,
        };
      }
      meanConf = avg;
    }

    let usedWakeWord = false;
    let commandText = cleanNormalized;
    for (const prefix of WAKE_WORDS) {
      if (commandText.startsWith(prefix)) {
        usedWakeWord = true;
        commandText = commandText.slice(prefix.length).trim();
        break;
      }
    }

    const requiresWakeWord =
      protectionMode === VoiceProtectionMode.ALWAYS_WAKE_WORD
        ? true
        : protectionMode === VoiceProtectionMode.ADAPTIVE_SPEAKER_GUARD
          ? speakerBleedRisk
          : false;

    const mapped = mapCommandToTarget(commandText);
    if (!mapped) {
      return { status: 'rejected', reason: `Comando no reconocido: ${commandText}` };
    }

    if (requiresWakeWord && !usedWakeWord) {
      return { status: 'rejected', reason: 'Palabra clave «gesto» requerida' };
    }

    if (!usedWakeWord && continuousSpeechMs > MAX_DIRECT_CONTINUOUS_SPEECH_MS) {
      return { status: 'rejected', reason: 'Discurso continuo prolongado descartado' };
    }

    return {
      status: 'accepted',
      intent: {
        target: mapped.target,
        displayLabel: mapped.displayLabel,
        confidence: meanConf,
        usedWakeWord,
        rawText: payload.text,
      },
    };
  },
};
