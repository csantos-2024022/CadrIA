export type ClockRouteResult = {
  handled: boolean;
  reply: string;
  action?: {
    type: "SET_ALARM" | "SET_TIMER";
    hour?: number;
    minute?: number;
    dayOffset?: number;
    durationSeconds?: number;
    label?: string;
  };
};

export function routeAlarmOrTimer(userMessage: string): ClockRouteResult | null {
  const message = normalizeSpanish(userMessage);
  return routeAlarm(message) ?? routeTimer(message);
}

function routeAlarm(message: string): ClockRouteResult | null {
  const match = message.match(
    /^(?:pon(?:me)? una alarma|alarma|despiertame)(?: (hoy|manana))?(?: a las?| para las?)?(?: (.*))?$/u,
  );
  if (!match) return null;

  const expression = match[2]?.trim();
  if (!expression) {
    return { handled: true, reply: "No entendí para qué hora quieres la alarma." };
  }

  const time = parseTime(expression);
  if (!time) {
    return { handled: true, reply: "No entendí para qué hora quieres la alarma." };
  }

  return {
    handled: true,
    reply: "Preparando la alarma.",
    action: {
      type: "SET_ALARM",
      hour: time.hour,
      minute: time.minute,
      ...(match[1] ? { dayOffset: match[1] === "manana" ? 1 : 0 } : {}),
    },
  };
}

function routeTimer(message: string): ClockRouteResult | null {
  let expression: string | undefined;
  const explicit = message.match(/^(?:(?:pon|dame|ponme) )?(?:un )?temporizador(?: de)?(?: (.*))?$/u);
  if (explicit) {
    expression = explicit[1]?.trim();
    if (!expression) {
      return { handled: true, reply: "No entendí cuánto debe durar el temporizador." };
    }
  } else {
    const short = message.match(/^(?:ponme|dame|pon|cuenta|avisame en|recuerdame en) (.+)$/u);
    if (!short) return null;
    expression = short[1].trim();
  }

  const durationSeconds = parseDuration(expression);
  if (durationSeconds == null) {
    const looksLikeDuration = /\b(?:horas?|minutos?|segundos?)\b/u.test(expression);
    return explicit || looksLikeDuration
      ? { handled: true, reply: "La duración del temporizador no es válida." }
      : null;
  }

  return {
    handled: true,
    reply: "Preparando el temporizador.",
    action: { type: "SET_TIMER", durationSeconds },
  };
}

export function parseTime(expression: string): { hour: number; minute: number } | null {
  let value = expression
    .replace(/\b(?:de la )?(manana|tarde|noche)\b/u, " $1 ")
    .replace(/\s+/g, " ")
    .trim();
  const period = value.match(/\b(am|pm|manana|tarde|noche)\b/u)?.[1];
  value = value.replace(/\b(?:am|pm|manana|tarde|noche)\b/gu, "").trim();

  let hour: number | null = null;
  let minute = 0;
  const numeric = value.match(/^(\d{1,2})(?::(\d{1,2}))?$/u);
  if (numeric) {
    hour = Number(numeric[1]);
    minute = numeric[2] == null ? 0 : Number(numeric[2]);
  } else {
    const half = value.match(/^(.+?) y media$/u);
    const quarter = value.match(/^(.+?) y cuarto$/u);
    const plain = half?.[1] ?? quarter?.[1] ?? value;
    hour = parseSpanishNumber(plain);
    minute = half ? 30 : quarter ? 15 : 0;
  }

  if (hour == null || !inRange(minute, 0, 59)) return null;
  if (period) {
    if (!inRange(hour, 1, 12)) return null;
    if ((period === "pm" || period === "tarde" || period === "noche") && hour < 12) hour += 12;
    if ((period === "am" || period === "manana") && hour === 12) hour = 0;
  }
  if (!inRange(hour, 0, 23)) return null;
  return { hour, minute };
}

export function parseDuration(expression: string): number | null {
  const idiomatic = expression
    .replace(/^media hora$/u, "30 minutos")
    .replace(/^(?:un )?cuarto de hora$/u, "15 minutos")
    .replace(/^una? hora y media$/u, "1 hora 30 minutos");
  const cleaned = idiomatic.replace(/\by\b/gu, " ").replace(/\s+/g, " ").trim();
  const part = /(\d+|[a-z]+)\s*(horas?|minutos?|segundos?)/gu;
  let seconds = 0;
  let consumed = "";
  for (const match of cleaned.matchAll(part)) {
    const amount = /^\d+$/u.test(match[1]) ? Number(match[1]) : parseSpanishNumber(match[1]);
    if (amount == null || amount <= 0) return null;
    const unit = match[2];
    seconds += amount * (unit.startsWith("hora") ? 3600 : unit.startsWith("minuto") ? 60 : 1);
    consumed += `${match[0]} `;
  }
  const normalizedConsumed = consumed.trim().replace(/\s+/g, " ");
  if (!seconds || normalizedConsumed !== cleaned || seconds > 86_400) return null;
  return seconds;
}

function parseSpanishNumber(value: string): number | null {
  const numbers: Record<string, number> = {
    cero: 0, un: 1, uno: 1, una: 1, dos: 2, tres: 3, cuatro: 4, cinco: 5,
    seis: 6, siete: 7, ocho: 8, nueve: 9, diez: 10, once: 11, doce: 12,
    trece: 13, catorce: 14, quince: 15, dieciseis: 16, diecisiete: 17,
    dieciocho: 18, diecinueve: 19, veinte: 20, veintiuno: 21, veintidos: 22,
    veintitres: 23, veinticuatro: 24, treinta: 30, cuarenta: 40,
    cincuenta: 50, sesenta: 60, noventa: 90,
  };
  return numbers[value.trim()] ?? null;
}

function inRange(value: number, min: number, max: number): boolean {
  return value >= min && value <= max;
}
import { normalizeSpanish } from "./spanishNormalizer.js";
