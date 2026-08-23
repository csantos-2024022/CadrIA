import { parseDuration, parseTime } from "./alarmRouter.js";
import { normalizeSpanish } from "./spanishNormalizer.js";

export type ReminderRouteResult = {
  handled: true;
  reply: string;
  awaitingFollowUp?: boolean;
  action?: { type: "CREATE_REMINDER" | "LIST_REMINDERS" | "CANCEL_REMINDER"; text?: string; triggerAt?: string; query?: string };
};

type PendingReminder = { text: string; day: DaySpec; expiresAt: number };
type DaySpec = { kind: "TODAY" | "TOMORROW" | "WEEKDAY"; weekday?: number };

export class ReminderRouter {
  private pending?: PendingReminder;
  constructor(private readonly now: () => Date = () => new Date(), private readonly ttlMs = 5 * 60_000) {}

  route(input: string): ReminderRouteResult | null {
    const message = normalizeSpanish(input).replace(/[?!.]+$/u, "").trim();
    const followUp = this.handleFollowUp(message);
    if (followUp) return followUp;

    if (/^(?:que|cuales) recordatorios tengo$|^(?:lista|muestra|dime) (?:mis )?recordatorios$/u.test(message)) {
      return { handled: true, reply: "Consultando tus recordatorios.", action: { type: "LIST_REMINDERS" } };
    }
    const cancellation = message.match(/^(?:cancela|borra|elimina)(?: mi| el)? recordatorio(?: de)? (.+)$/u);
    if (cancellation) return {
      handled: true, reply: "Buscando ese recordatorio.",
      action: { type: "CANCEL_REMINDER", query: cancellation[1].trim() },
    };

    if (!message.includes("recuerdame")) return null;
    const relative = message.match(/\ben ((?:\d+|[a-z]+)(?:\s+(?:horas?|minutos?|segundos?))(?:\s+y\s+(?:\d+|[a-z]+)\s+(?:horas?|minutos?|segundos?))?|media hora|(?:un )?cuarto de hora|una? hora y media)\b/u);
    if (relative) {
      const seconds = parseDuration(relative[1]);
      const text = cleanText(message.replace(relative[0], ""));
      if (!seconds || !text) return { handled: true, reply: "No entendí qué recordatorio quieres crear." };
      const trigger = new Date(this.now().getTime() + seconds * 1_000);
      return create(text, trigger);
    }

    const day = parseDay(message);
    const timeMatch = extractTime(message);
    const text = cleanText(message.replace(timeMatch?.raw ?? "", "").replace(/\b(?:hoy|manana|el (?:lunes|martes|miercoles|jueves|viernes|sabado|domingo))\b/gu, ""));
    if (!text) return { handled: true, reply: "No entendí qué quieres que te recuerde." };
    if (!timeMatch) {
      this.pending = { text, day: day ?? { kind: "TODAY" }, expiresAt: this.now().getTime() + this.ttlMs };
      return { handled: true, reply: "¿A qué hora quieres que te lo recuerde?", awaitingFollowUp: true };
    }
    if (isAmbiguousHour(timeMatch.expression)) {
      this.pending = { text, day: day ?? { kind: "TODAY" }, expiresAt: this.now().getTime() + this.ttlMs };
      return { handled: true, reply: "¿A esa hora de la mañana o de la tarde?", awaitingFollowUp: true };
    }
    const time = parseTime(timeMatch.expression);
    if (!time) return { handled: true, reply: "No entendí la hora del recordatorio." };
    return createForDay(text, day ?? { kind: "TODAY" }, time, this.now());
  }

  private handleFollowUp(message: string): ReminderRouteResult | null {
    const pending = this.pending;
    if (!pending) return null;
    if (pending.expiresAt <= this.now().getTime()) { this.pending = undefined; return null; }
    const expression = message.replace(/^a las? /u, "");
    if (isAmbiguousHour(expression)) return { handled: true, reply: "¿De la mañana o de la tarde?", awaitingFollowUp: true };
    const time = parseTime(expression);
    if (!time) return null;
    this.pending = undefined;
    return createForDay(pending.text, pending.day, time, this.now());
  }
}

function createForDay(text: string, day: DaySpec, time: { hour: number; minute: number }, now: Date): ReminderRouteResult {
  const parts = guatemalaParts(now);
  const base = new Date(`${parts.date}T${pad(time.hour)}:${pad(time.minute)}:00-06:00`);
  let days = day.kind === "TOMORROW" ? 1 : 0;
  if (day.kind === "WEEKDAY") {
    days = ((day.weekday! - parts.weekday + 7) % 7) || 7;
  }
  const trigger = new Date(base.getTime() + days * 86_400_000);
  if (trigger.getTime() <= now.getTime()) return { handled: true, reply: "Esa hora ya pasó. Dime otra hora o fecha." };
  return create(text, trigger);
}

function create(text: string, trigger: Date): ReminderRouteResult {
  return { handled: true, reply: "Preparando el recordatorio.", action: { type: "CREATE_REMINDER", text, triggerAt: trigger.toISOString() } };
}
function cleanText(value: string): string {
  return value.replace(/\brecuerdame\b/gu, "").replace(/\s+/g, " ").trim();
}
function parseDay(message: string): DaySpec | null {
  if (/(?:^|\s)manana(?:\s|$)/u.test(message.replace(/de la manana/gu, ""))) return { kind: "TOMORROW" };
  if (/\bhoy\b/u.test(message)) return { kind: "TODAY" };
  const names = ["domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado"];
  const index = names.findIndex(name => new RegExp(`\\bel ${name}\\b`, "u").test(message));
  return index >= 0 ? { kind: "WEEKDAY", weekday: index } : null;
}
function extractTime(message: string): { raw: string; expression: string } | null {
  const marker = /\ba las? /u.exec(message);
  if (!marker) return null;
  const remainder = message.slice(marker.index + marker[0].length);
  const tokens = remainder.split(/\s+/u);
  let expression: string | null = null;
  for (let count = 1; count <= Math.min(tokens.length, 6); count++) {
    const candidate = tokens.slice(0, count).join(" ");
    if (parseTime(candidate)) expression = candidate;
  }
  return expression ? { raw: `${marker[0]}${expression}`, expression } : null;
}
function isAmbiguousHour(value: string): boolean {
  if (/\b(am|pm|manana|tarde|noche)\b/u.test(value)) return false;
  const parsed = parseTime(value);
  return parsed != null && parsed.hour >= 1 && parsed.hour <= 7;
}
function guatemalaParts(date: Date): { date: string; weekday: number } {
  const values = new Intl.DateTimeFormat("en-CA", { timeZone: "America/Guatemala", year: "numeric", month: "2-digit", day: "2-digit", weekday: "short" }).formatToParts(date);
  const get = (type: string) => values.find(value => value.type === type)?.value ?? "";
  const weekdays: Record<string, number> = { Sun: 0, Mon: 1, Tue: 2, Wed: 3, Thu: 4, Fri: 5, Sat: 6 };
  return { date: `${get("year")}-${get("month")}-${get("day")}`, weekday: weekdays[get("weekday")] };
}
function pad(value: number): string { return value.toString().padStart(2, "0"); }
