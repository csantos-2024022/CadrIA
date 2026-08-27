import { executeTool } from "../tools/registry.js";
import { routeAlarmOrTimer } from "./alarmRouter.js";
import { routeMediaControl } from "./mediaRouter.js";
import { ReminderRouter } from "./reminderRouter.js";
import { normalizeSpanish } from "./spanishNormalizer.js";
import { CalendarRouter } from "../calendar/CalendarRouter.js";
import { GoogleCalendarGateway } from "../calendar/GoogleCalendarGateway.js";

export type LocalRouteResult = {
  handled: boolean;
  reply?: string;
  awaitingFollowUp?: boolean;
  action?: {
    type: string;
    target?: string;
    query?: string;
    number?: string;
    phoneLabel?: string;
    hour?: number;
    minute?: number;
    dayOffset?: number;
    durationSeconds?: number;
    label?: string;
    text?: string;
    triggerAt?: string;
  };
};

const reminderRouter = new ReminderRouter();
const calendarRouter = new CalendarRouter(new GoogleCalendarGateway());

/**
 * Intenta resolver comandos simples sin utilizar IA.
 *
 * IMPORTANTE:
 * Si no reconoce con suficiente certeza la intención,
 * devuelve handled: false y deja que Gemini se encargue.
 */
export async function tryLocalRoute(
  userMessage: string
): Promise<LocalRouteResult> {
  const message = normalizeSpanish(userMessage);

  // Calendar es determinista y precede a Gemini. El router conserva solo IDs,
  // etiquetas resumidas y aclaraciones durante unos minutos.
  const calendarRoute = await calendarRouter.route(userMessage);
  if (calendarRoute) return calendarRoute;

  // Las conversaciones y sus mensajes viven únicamente en el dispositivo.
  // Un cliente actual resuelve estas frases antes de llamar /chat; esta barrera
  // evita que clientes antiguos envíen la consulta o un nombre al proveedor IA.
  if (isPrivateMessageQuery(message)) {
    return { handled: true, reply: "No tengo mensajes recientes disponibles." };
  }
  if (isPrivateContactFollowUp(message)) {
    return { handled: true, reply: "Necesito resolver esa referencia con tus contactos en el dispositivo." };
  }

  const callRoute = routeCall(userMessage);
  if (callRoute) return callRoute;

  const reminderRoute = reminderRouter.route(userMessage);
  if (reminderRoute) return reminderRoute;

  const clockRoute = routeAlarmOrTimer(userMessage);
  if (clockRoute) return clockRoute;

  const mediaRoute = routeMediaControl(userMessage);
  if (mediaRoute) return mediaRoute;

  // ─────────────────────────────────────────────
  // HORA
  // ─────────────────────────────────────────────

  const timePatterns = [
    "que hora es",
    "que hora es?",
    "dime la hora",
    "dame la hora",
    "hora actual",
    "que horas son",
    "que hora tenemos",
  ];

  if (matchesAny(message, timePatterns)) {
    const result = (await executeTool("getTime", {})) as {
      iso: string;
      readable: string;
    };

    return {
      handled: true,
      reply: `Son las ${formatGuatemalaTime(result.iso)}.`,
    };
  }


  // ─────────────────────────────────────────────
// FECHA
// ─────────────────────────────────────────────

const datePatterns = [
  "que fecha es",
  "que dia es",
  "que dia es hoy",
  "dime la fecha",
  "dame la fecha",
  "fecha actual",
  "cual es la fecha",
  "cual es la fecha de hoy",
];

if (matchesAny(message, datePatterns)) {
  const now = new Date();

  const date = new Intl.DateTimeFormat("es-GT", {
    timeZone: "America/Guatemala",
    weekday: "long",
    day: "numeric",
    month: "long",
    year: "numeric",
  }).format(now);

  return {
    handled: true,
    reply: `Hoy es ${date}.`,
  };
}

  // No conocemos esta intención.
  // Dejamos que el agente de IA la procese.
  // ─────────────────────────────────────────────
// NOTIFICACIONES
// ─────────────────────────────────────────────

const notificationPatterns = [
  "lee mis notificaciones",
  "leeme mis notificaciones",
  "leer mis notificaciones",
  "dime mis notificaciones",
  "que notificaciones tengo",
  "tengo notificaciones",
  "cuales son mis notificaciones",
  "dime que notificaciones tengo",
  "muestrame mis notificaciones",
  "ultimas notificaciones",
  "mis notificaciones",
];

if (matchesAny(message, notificationPatterns)) {
  const result = (await executeTool("getRecentNotifications", {
    limit: 5,
  })) as Array<{
    app: string;
    title?: string | null;
    body?: string | null;
    postedAt: string;
  }>;

  if (result.length === 0) {
    return {
      handled: true,
      reply: "No tienes notificaciones recientes.",
    };
  }

  const notifications = result
    .map((notification) => {
      const app = notification.app || "una aplicación";
      const title = notification.title?.trim();
      const body = notification.body?.trim();

      if (title && body) {
        return `${app}: ${title}. ${body}`;
      }

      if (body) {
        return `${app}: ${body}`;
      }

      if (title) {
        return `${app}: ${title}`;
      }

      return `${app}: tienes una notificación nueva`;
    })
    .join(". ");

  return {
    handled: true,
    reply: `Estas son tus notificaciones más recientes. ${notifications}`,
  };
}

// ─────────────────────────────────────────────
// CORREO / GMAIL
// ─────────────────────────────────────────────

const mailPatterns = [
  "lee mis correos",
  "leeme mis correos",
  "que correos tengo",
  "que emails tengo",
  "tengo correos nuevos",
  "tengo emails nuevos",
  "revisa mi correo",
  "consulta mi correo",
  "muestrame mis correos",
  "ultimos correos",
  "mis correos",
];

if (matchesAny(message, mailPatterns)) {
  const result = (await executeTool("listMessages", {
    maxResults: 5,
  })) as Array<{
    from: string;
    subject: string;
    snippet?: string;
  }>;

  if (result.length === 0) {
    return {
      handled: true,
      reply: "No encontré correos recientes.",
    };
  }

  const emails = result
    .map((mail) => {
      const from = mail.from || "remitente desconocido";
      const subject = mail.subject || "sin asunto";
      const snippet = mail.snippet?.trim();

      if (snippet) {
        return `${from}: ${subject}. ${snippet}`;
      }

      return `${from}: ${subject}`;
    })
    .join(". ");

  return {
    handled: true,
    reply: `Estos son tus correos más recientes. ${emails}`,
  };
}

// ─────────────────────────────────────────────
// CALENDARIO
// ─────────────────────────────────────────────

const calendarPatterns = [
  "que tengo en mi calendario",
  "que tengo en el calendario",
  "consulta mi calendario",
  "revisa mi calendario",
  "que eventos tengo",
  "tengo eventos",
  "proximos eventos",
  "mis eventos",
  "que tengo en mi agenda",
  "revisa mi agenda",
  "consulta mi agenda",
];

if (matchesAny(message, calendarPatterns)) {
  const result = (await executeTool("listEvents", {
    maxResults: 5,
  })) as Array<{
    title: string;
    start: string;
  }>;

  if (result.length === 0) {
    return {
      handled: true,
      reply: "No tienes eventos próximos en tu calendario.",
    };
  }

  const events = result
    .map((event) => {
      const date = formatCalendarDate(event.start);
      return `${event.title}, ${date}`;
    })
    .join(". ");

  return {
    handled: true,
    reply: `Tus próximos eventos son: ${events}.`,
  };
}

// ─────────────────────────────────────────────
// ABRIR APLICACIONES
// ─────────────────────────────────────────────

const openAppPatterns: Record<string, string[]> = {

    
    youtube_music: [
  "abre youtube music",
  "abrir youtube music",
  "inicia youtube music",
  "abre youtube música",
  "abrir youtube música",
],
  youtube: [
    "abre youtube",
    "abrir youtube",
    "inicia youtube",
  ],

  spotify: [
    "abre spotify",
    "abrir spotify",
    "inicia spotify",
  ],

  whatsapp: [
    "abre whatsapp",
    "abrir whatsapp",
    "inicia whatsapp",
  ],
};

for (const [target, patterns] of Object.entries(openAppPatterns)) {
  if (matchesAny(message, patterns)) {
    return {
      handled: true,
      reply: `Abriendo ${capitalize(target)}.`,
      action: {
        type: "OPEN_APP",
        target,
      },
    };
  }
}

// ─────────────────────────────────────────────
// BATERÍA
// ─────────────────────────────────────────────

const batteryPatterns = [
  "cuanta carga tengo",
  "cuanta cargaa tengo",
  "que porcentaje de bateria tengo",
  "que porcentaje de batería tengo",
  "como esta mi bateria",
  "como está mi batería",
  "nivel de bateria",
  "nivel de batería",
  "dime mi bateria",
  "dime mi batería",
];

if (matchesAny(message, batteryPatterns)) {
  return {
    handled: true,
    reply: "Consultando batería.",
    action: {
      type: "GET_BATTERY",
    },
  };
}

// ─────────────────────────────────────────────
// VOLUMEN
// ─────────────────────────────────────────────

const volumeUpPatterns = [
  "sube el volumen",
  "aumenta el volumen",
  "sube volumen",
  "mas volumen",
  "sube la musica",
];

if (matchesAny(message, volumeUpPatterns)) {
  return {
    handled: true,
    reply: "Subiendo el volumen.",
    action: {
      type: "VOLUME_UP",
    },
  };
}

const volumeDownPatterns = [
  "baja el volumen",
  "disminuye el volumen",
  "baja volumen",
  "menos volumen",
  "baja la musica",
];

if (matchesAny(message, volumeDownPatterns)) {
  return {
    handled: true,
    reply: "Bajando el volumen.",
    action: {
      type: "VOLUME_DOWN",
    },
  };
}

const volumeMutePatterns = [
  "silencia el volumen",
  "quita el sonido",
  "silencia el telefono",
  "pon el telefono en silencio",
];

if (matchesAny(message, volumeMutePatterns)) {
  return {
    handled: true,
    reply: "Silenciando el volumen.",
    action: {
      type: "VOLUME_MUTE",
    },
  };
}

// ─────────────────────────────────────────────
// LINTERNA
// ─────────────────────────────────────────────

const torchOnPatterns = [
  "enciende la linterna",
  "enciendeme la linterna",
  "enciendeme la luz",
  "prende la linterna",
  "prendeme la linterna",
  "prende la luz",
  "prendeme la luz",
  "activa la linterna",
  "enciende el flash",
  "prende el flash",
];

if (matchesAny(message, torchOnPatterns)) {
  return {
    handled: true,
    reply: "Encendiendo la linterna.",
    action: {
      type: "TORCH_ON",
    },
  };
}

const torchOffPatterns = [
  "apaga la linterna",
  "apaga la luz",
  "desactiva la linterna",
  "apaga el flash",
];

if (matchesAny(message, torchOffPatterns)) {
  return {
    handled: true,
    reply: "Apagando la linterna.",
    action: {
      type: "TORCH_OFF",
    },
  };
}
  
  return {
    handled: false,
  };
}

function capitalize(value: string): string {
  return value.charAt(0).toUpperCase() + value.slice(1);
}

function formatCalendarDate(value: string): string {
  const date = new Date(value);

  if (Number.isNaN(date.getTime())) {
    return value;
  }

  return new Intl.DateTimeFormat("es-GT", {
    timeZone: "America/Guatemala",
    dateStyle: "medium",
    timeStyle: value.includes("T") ? "short" : undefined,
  }).format(date);
}

function matchesAny(message: string, patterns: string[]): boolean {
  return patterns.some(
    (pattern) =>
      message === normalizeSpanish(pattern) ||
      message.startsWith(`${normalizeSpanish(pattern)} `)
  );
}

function formatGuatemalaTime(iso: string): string {
  const date = new Date(iso);

  return new Intl.DateTimeFormat("es-GT", {
    timeZone: "America/Guatemala",
    hour: "numeric",
    minute: "2-digit",
    hour12: true,
  }).format(date);
}

function isPrivateMessageQuery(message: string): boolean {
  return /^(?:quien me (?:ha )?escribio|quien me mando (?:un )?mensaje|tengo mensajes(?: nuevos| de whatsapp)?|quien me escribio por whatsapp)$/u.test(message) ||
    /^(?:que (?:me )?(?:escribio|dijo)|que mensaje (?:mando|envio)|lee (?:el )?mensaje de)\s+.+$/u.test(message) ||
    /^(?:lee|leeme) (?:mis (?:ultimos mensajes|mensajes recientes|mensajes)|los mensajes de whatsapp)$/u.test(message) ||
    /^(?:que mensajes tengo|que me perdi|cuantos mensajes(?: nuevos)? tengo|tengo algo importante|hay algo importante)$/u.test(message);
}

function isPrivateContactFollowUp(message: string): boolean {
  return /^(?:cuantos? .+ tengo|cuales .+ tengo)$/u.test(message) ||
    /^(?:cuales son|quienes son|cuales son sus numeros|que numeros tienen|que numero tiene(?: .+)?|cual es el numero (?:de|del|tiene) .+)$/u.test(message) ||
    /^(?:el|la)? ?(?:primero|primera|segundo|segunda|tercero|tercera|ultimo|ultima)$/u.test(message) ||
    /^(?:el del trabajo|el de casa|el movil|el celular|llamalo|llamala|llamale|marcale|mandale un whatsapp|enviale un whatsapp|escribele)$/u.test(message);
}

function routeCall(userMessage: string): LocalRouteResult | null {
  const command = userMessage.trim().match(
    /^(?:(?:por favor|puedes|podr[ií]as)\s+)?(?:llama(?:r)?|ll[aá]male|marca(?:r)?|m[aá]rcale|quiero hablar con)(?:\s+(?:a|al))?\s+(.+?)\s*[.!?]*$/iu
  );
  if (!command) return null;

  let requested = command[1].trim();
  if (isPhoneNumber(requested)) {
    return {
      handled: true,
      reply: "Preparando la llamada.",
      action: {
        type: "CALL_NUMBER",
        number: normalizePhoneNumber(requested),
      },
    };
  }

  let phoneLabel: string | undefined;
  const labelMatch = requested.match(/\s+(?:al|a la)\s+(trabajo|oficina|m[oó]vil|celular|casa|hogar)$/iu);
  if (labelMatch) {
    requested = requested.slice(0, labelMatch.index).trim();
    phoneLabel = normalizePhoneLabel(labelMatch[1]);
  }
  if (!requested) return null;

  return {
    handled: true,
    reply: "Buscando el contacto.",
    action: {
      type: "CALL_CONTACT",
      query: requested,
      ...(phoneLabel ? { phoneLabel } : {}),
    },
  };
}

function isPhoneNumber(value: string): boolean {
  return /^\+?[\d\s()-]+$/.test(value) && value.replace(/\D/g, "").length >= 4;
}

function normalizePhoneNumber(value: string): string {
  const prefix = value.trim().startsWith("+") ? "+" : "";
  return prefix + value.replace(/\D/g, "");
}

function normalizePhoneLabel(value: string): string {
  const label = normalizeSpanish(value);
  if (label === "oficina") return "trabajo";
  if (label === "celular") return "movil";
  if (label === "hogar") return "casa";
  return label;
}
