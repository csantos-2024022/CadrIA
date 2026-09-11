import { normalizeSpanish } from "../agent/spanishNormalizer.js";
import { InteractionContext } from "../conversation/InteractionContext.js";
import type { CalendarEvent, CalendarEventDraft, CalendarGateway } from "./CalendarModels.js";
import { GUATEMALA_TIME_ZONE } from "./CalendarModels.js";

export type CalendarRouteResult = {
  handled: true; reply: string; awaitingFollowUp?: boolean;
  action?: { type: "CREATE_REMINDER"; text: string; triggerAt: string };
};
type Pending = { kind: "CREATE"; title: string; date: string; location?: string; proposedTime?: ParsedTime } |
  { kind: "MOVE"; event: CalendarEvent; date: string; proposedTime?: ParsedTime } |
  { kind: "DELETE"; event: CalendarEvent };

export class CalendarRouter {
  private pending?: Pending;
  constructor(
    private readonly calendar: CalendarGateway,
    private readonly context = new InteractionContext(),
    private readonly now: () => Date = () => new Date(),
  ) {}

  async route(input: string): Promise<CalendarRouteResult | null> {
    const message = normalizeSpanish(input).replace(/^cadria\s+/u, "");
    try {
      const followUp = await this.pendingFollowUp(message); if (followUp) return followUp;
      const contextualReminder = await this.reminderForShownEvent(message);
      if (contextualReminder) return contextualReminder;
      const ordinal = ordinalIndex(message);
      if (ordinal != null && this.context.get("CALENDAR")) {
        const selected = this.context.select(ordinal);
        return selected ? { handled: true, reply: `Te refieres a ${selected.label}${selected.detail ? `, ${selected.detail}` : ""}.` } : { handled: true, reply: "No hay una opción con ese número." };
      }
      const detail = message.match(/^(?:a que hora es|cuando es)\s+(.+)$/u);
      if (detail) return await this.detail(detail[1]);
      const create = parseCreate(message, this.now()); if (create) return await this.create(create);
      const remove = parseDelete(message, !!this.context.get("CALENDAR")); if (remove) return await this.remove(remove);
      const move = parseMove(message, this.now()); if (move) return await this.move(move.query, move.date, move.time);
      const rename = parseRename(message); if (rename) return await this.rename(rename.query, rename.title);
      const range = queryRange(message, this.now(), this.context);
      if (range) return await this.list(range.start, range.end, range.label, range.nextOnly);
      return null;
    } catch (error) { return { handled: true, reply: calendarError(error) }; }
  }

  private async list(start: Date, end: Date, label: string, nextOnly = false): Promise<CalendarRouteResult> {
    const events = await this.calendar.list(start.toISOString(), end.toISOString(), nextOnly ? 1 : 20);
    this.remember(events, start.toISOString());
    if (!events.length) return { handled: true, reply: `No tienes eventos ${label}.` };
    const shown = events.slice(0, 5).map(describeEvent).join(". ");
    const prefix = nextOnly ? "Tu próximo evento es" : `Tienes ${events.length} evento${events.length === 1 ? "" : "s"} ${label}. ${events.length > 5 ? "Los próximos son" : "Son"}`;
    return { handled: true, reply: `${prefix}: ${shown}.` };
  }

  private async create(parsed: { title: string; date: string; time?: ParsedTime; location?: string }): Promise<CalendarRouteResult> {
    if (!parsed.time) { this.pending = { kind: "CREATE", title: parsed.title, date: parsed.date, location: parsed.location }; return { handled: true, reply: "¿A qué hora?", awaitingFollowUp: true }; }
    if (parsed.time.ambiguous) { this.pending = { kind: "CREATE", title: parsed.title, date: parsed.date, location: parsed.location, proposedTime: parsed.time }; return { handled: true, reply: "¿A esa hora de la mañana o de la tarde?", awaitingFollowUp: true }; }
    const event = await this.calendar.create(draft(parsed.title, parsed.date, parsed.time, parsed.location)); this.remember([event], parsed.date);
    return { handled: true, reply: `Agregué ${event.title} al calendario, ${describeWhen(event)}.` };
  }

  private async remove(query: string): Promise<CalendarRouteResult> {
    const matches = await this.find(query);
    if (!matches.length) return { handled: true, reply: "No encontré un evento que coincida." };
    if (matches.length > 1) return this.options(matches, "¿Cuál quieres eliminar?");
    this.pending = { kind: "DELETE", event: matches[0] };
    return { handled: true, reply: `¿Confirmas que elimine ${matches[0].title}, ${describeWhen(matches[0])}?`, awaitingFollowUp: true };
  }

  private async move(query: string, date: string, time?: ParsedTime): Promise<CalendarRouteResult> {
    const matches = await this.find(query);
    if (!matches.length) return { handled: true, reply: "No encontré ese evento." };
    if (matches.length > 1) return this.options(matches, "¿Cuál quieres mover?");
    if (!time || time.ambiguous) { this.pending = { kind: "MOVE", event: matches[0], date, proposedTime: time }; return { handled: true, reply: !time ? "¿A qué hora quieres moverlo?" : "¿A esa hora de la mañana o de la tarde?", awaitingFollowUp: true }; }
    return this.applyMove(matches[0], date, time);
  }

  private async rename(query: string, title: string): Promise<CalendarRouteResult> {
    const matches = await this.find(query);
    if (!matches.length) return { handled: true, reply: "No encontré ese evento." };
    if (matches.length > 1) return this.options(matches, "¿Cuál quieres renombrar?");
    const updated = await this.calendar.update(matches[0].id, { title }); this.remember([updated]);
    return { handled: true, reply: `Renombré el evento como ${updated.title}.` };
  }

  private async detail(query: string): Promise<CalendarRouteResult> {
    const matches = await this.find(query);
    if (!matches.length) return { handled: true, reply: "No encontré ese evento." };
    if (matches.length > 1) return this.options(matches, "¿De cuál quieres saber la hora?");
    this.remember(matches);
    return { handled: true, reply: `${matches[0].title} es ${describeWhen(matches[0])}.` };
  }

  private async reminderForShownEvent(message: string): Promise<CalendarRouteResult | null> {
    const match = message.match(/^recuerdame (?:lo|el evento) (primero|segundo) una hora antes$/u);
    if (!match) return null;
    const current = this.context.get("CALENDAR");
    if (!current) return { handled: true, reply: "Ya no tengo ese contexto. Muéstrame de nuevo los eventos." };
    const index = match[1] === "primero" ? 0 : 1;
    const reference = current.recent[index];
    if (!reference) return { handled: true, reply: "No hay un evento con ese número." };
    const events = await this.calendar.list(this.now().toISOString(), addDays(this.now(), 365).toISOString(), 100);
    const selected = events.find(event => event.id === reference.id);
    if (!selected) return { handled: true, reply: "Ese evento ya no está disponible." };
    if (selected.allDay) return { handled: true, reply: "Ese evento dura todo el día. Dime a qué hora quieres el recordatorio." };
    const trigger = new Date(new Date(selected.start).getTime() - 60 * 60_000);
    if (trigger <= this.now()) return { handled: true, reply: "Ya pasó el momento de avisarte una hora antes." };
    return {
      handled: true,
      reply: `Preparando un recordatorio una hora antes de ${selected.title}.`,
      action: { type: "CREATE_REMINDER", text: selected.title, triggerAt: trigger.toISOString() },
    };
  }

  private async pendingFollowUp(message: string): Promise<CalendarRouteResult | null> {
    const pending = this.pending; if (!pending) return null;
    if (pending.kind === "DELETE") {
      if (/^(?:si|confirmo|eliminalo|elimina)$/u.test(message)) { this.pending = undefined; await this.calendar.delete(pending.event.id); this.context.clear(); return { handled: true, reply: "Eliminé el evento del calendario." }; }
      if (/^(?:no|cancela)$/u.test(message)) { this.pending = undefined; return { handled: true, reply: "No eliminé el evento." }; }
      return null;
    }
    const period = /^(?:de la )?(manana|tarde|noche)$/u.exec(message)?.[1];
    const time = period && pending.proposedTime
      ? parsedTime(String(pending.proposedTime.hour), String(pending.proposedTime.minute), period === "manana" ? "am" : "pm")
      : parseStandaloneTime(message);
    if (!time || time.ambiguous) return null;
    this.pending = undefined;
    return pending.kind === "CREATE" ? this.create({ ...pending, time }) : this.applyMove(pending.event, pending.date, time);
  }

  private async applyMove(event: CalendarEvent, date: string, time: ParsedTime): Promise<CalendarRouteResult> {
    const duration = Math.max(30 * 60_000, new Date(event.end).getTime() - new Date(event.start).getTime());
    const start = zonedIso(date, time.hour, time.minute); const end = new Date(new Date(start).getTime() + duration).toISOString();
    const updated = await this.calendar.update(event.id, { start, end, allDay: false }); this.remember([updated], date);
    return { handled: true, reply: `Moví ${updated.title}, ${describeWhen(updated)}.` };
  }

  private async find(query: string): Promise<CalendarEvent[]> {
    const selected = this.context.get("CALENDAR")?.selected;
    if (/^(?:ese|esa|el evento|la reunion|lo)$/u.test(query) && selected) {
      const all = await this.calendar.list(this.now().toISOString(), addDays(this.now(), 90).toISOString(), 50); return all.filter(event => event.id === selected.id);
    }
    const requestedDate = parseDate(query, this.now());
    const events = await this.calendar.list(addDays(this.now(), -1).toISOString(), addDays(this.now(), 90).toISOString(), 50);
    const normalized = normalizeSpanish(query).replace(/\b(?:mi|evento|reunion|de|del|para|manana|hoy)\b/gu, " ").replace(/\s+/g, " ").trim();
    return events.filter(event =>
      (!requestedDate || calendarEventDate(event) === requestedDate) &&
      (!normalized || normalizeSpanish(event.title).includes(normalized))
    );
  }
  private options(events: CalendarEvent[], prompt: string): CalendarRouteResult { this.remember(events); return { handled: true, reply: `${prompt} ${events.slice(0, 5).map((e, i) => `${i + 1}, ${describeEvent(e)}`).join(". ")}.`, awaitingFollowUp: true }; }
  private remember(events: CalendarEvent[], date?: string) { this.context.set({ domain: "CALENDAR", recent: events.map(event => ({ id: event.id, label: event.title, detail: describeWhen(event) })), selected: events.length === 1 ? { id: events[0].id, label: events[0].title, detail: describeWhen(events[0]) } : undefined, relevantDate: date }); }
}

type ParsedTime = { hour: number; minute: number; ambiguous: boolean };
function parseCreate(message: string, now: Date) {
  const match = message.match(/^(?:crea un evento|agrega(?: al calendario)?|agenda)\s+(.+)$/u); if (!match) return null;
  let rest = match[1]; const date = parseDate(rest, now); if (!date) return null;
  const time = parseTimeIn(rest); const location = rest.match(/\ben (?!el |la |los |las )(.*?)(?=\s+a las|$)/u)?.[1]?.trim();
  rest = rest.replace(/\b(?:hoy|manana|el (?:lunes|martes|miercoles|jueves|viernes|sabado|domingo)|el \d{1,2} de [a-z]+)\b/gu, " ").replace(/\ba las?\s+\d{1,2}(?::\d{2})?\s*(?:am|pm|de la manana|de la tarde|de la noche)?/u, " ").replace(/\s+/g, " ").trim().replace(/^para\s+/u, "");
  return { title: rest || "Evento", date, time, location };
}
function parseDelete(message: string, hasCalendarContext: boolean): string | null {
  const match = message.match(/^(?:cancela|elimina|borra)\s+(?:el evento |mi )?(.+)$/u); if (!match) return null;
  const query = match[1].trim();
  return /\b(evento|reunion|cita)\b/u.test(message) || (hasCalendarContext && /^(?:ese|esa|lo)$/u.test(query)) ? query : null;
}
function parseMove(message: string, now: Date) { const m = message.match(/^(?:mueve|cambia)\s+(.+?)\s+(?:para|a)\s+(.+)$/u); if (!m) return null; return { query: m[1], date: parseDate(m[2], now) ?? parseDate(m[1], now) ?? localDate(now), time: parseTimeIn(`a ${m[2]}`) ?? parseStandaloneTime(m[2]) }; }
function parseRename(message: string) { const m = message.match(/^renombra (?:el evento )?(.+?) como (.+)$/u); return m ? { query: m[1], title: m[2].trim() } : null; }
function queryRange(message: string, now: Date, context: InteractionContext): { start: Date; end: Date; label: string; nextOnly?: boolean } | null {
  if (/^(?:cual es )?mi proximo evento$|^proximo evento$/u.test(message)) return { start: now, end: addDays(now, 365), label: "próximamente", nextOnly: true };
  if (!/(?:que tengo|eventos|calendario|agenda)/u.test(message) && !/^y (?:hoy|manana|el )/u.test(message)) return null;
  if (/esta semana/u.test(message)) { const start = startOfDay(now); return { start, end: addDays(start, 7), label: "esta semana" }; }
  const date = parseDate(message, now) ?? (message.startsWith("y ") ? context.get("CALENDAR")?.relevantDate?.slice(0, 10) : null);
  if (!date) return { start: now, end: addDays(now, 30), label: "próximamente" };
  const start = dateAt(date, 0, 0); return { start, end: addDays(start, 1), label: date === localDate(now) ? "hoy" : date === localDate(addDays(now, 1)) ? "mañana" : `el ${formatDate(start)}` };
}
function parseDate(message: string, now: Date): string | null {
  if (/\bhoy\b/u.test(message)) return localDate(now); if (/\bmanana\b/u.test(message.replace(/de la manana/gu, ""))) return localDate(addDays(now, 1));
  const weekdays = ["domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado"];
  const weekday = weekdays.findIndex(value => new RegExp(`\\b(?:el )?${value}\\b`, "u").test(message));
  if (weekday >= 0) { const current = Number(new Intl.DateTimeFormat("en-US", { timeZone: GUATEMALA_TIME_ZONE, weekday: "short" }).format(now).replace(/Sun|Mon|Tue|Wed|Thu|Fri|Sat/, value => String(["Sun","Mon","Tue","Wed","Thu","Fri","Sat"].indexOf(value)))); return localDate(addDays(now, ((weekday - current + 7) % 7) || 7)); }
  const explicit = message.match(/\b(?:el )?(\d{1,2}) de (enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|octubre|noviembre|diciembre)(?: de (\d{4}))?/u);
  if (explicit) { const month = ["enero","febrero","marzo","abril","mayo","junio","julio","agosto","septiembre","octubre","noviembre","diciembre"].indexOf(explicit[2]) + 1; return `${explicit[3] ?? guatemalaYear(now)}-${pad(month)}-${pad(Number(explicit[1]))}`; }
  return null;
}
function parseTimeIn(message: string): ParsedTime | undefined { const value = message.match(/\ba las?\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm|de la manana|de la tarde|de la noche)?/u); return value ? parsedTime(value[1], value[2], value[3]) : undefined; }
function parseStandaloneTime(message: string): ParsedTime | undefined { const value = message.match(/^(?:a las?\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm|de la manana|de la tarde|de la noche)?$/u); return value ? parsedTime(value[1], value[2], value[3]) : undefined; }
function parsedTime(hourValue: string, minuteValue?: string, marker?: string): ParsedTime { let hour = Number(hourValue); const minute = Number(minuteValue ?? 0); const ambiguous = !marker && hour >= 1 && hour <= 7; if ((marker === "pm" || marker?.includes("tarde") || marker?.includes("noche")) && hour < 12) hour += 12; if ((marker === "am" || marker?.includes("manana")) && hour === 12) hour = 0; return { hour, minute, ambiguous }; }
function draft(title: string, date: string, time: ParsedTime, location?: string): CalendarEventDraft { const start = zonedIso(date, time.hour, time.minute); return { title, start, end: new Date(new Date(start).getTime() + 60 * 60_000).toISOString(), location }; }
function zonedIso(date: string, hour: number, minute: number) { return `${date}T${pad(hour)}:${pad(minute)}:00-06:00`; }
function dateAt(date: string, hour: number, minute: number) { return new Date(zonedIso(date, hour, minute)); }
function startOfDay(date: Date) { return dateAt(localDate(date), 0, 0); }
function localDate(date: Date) { return new Intl.DateTimeFormat("en-CA", { timeZone: GUATEMALA_TIME_ZONE, year: "numeric", month: "2-digit", day: "2-digit" }).format(date); }
function calendarEventDate(event: CalendarEvent) { return event.allDay ? event.start.slice(0, 10) : localDate(new Date(event.start)); }
function guatemalaYear(date: Date) { return new Intl.DateTimeFormat("en", { timeZone: GUATEMALA_TIME_ZONE, year: "numeric" }).format(date); }
function addDays(date: Date, days: number) { return new Date(date.getTime() + days * 86_400_000); }
function describeEvent(event: CalendarEvent) { return `${event.title}, ${describeWhen(event)}`; }
function describeWhen(event: CalendarEvent) { if (event.allDay) return `todo el día el ${formatDate(new Date(`${event.start}T12:00:00-06:00`))}`; const date = new Date(event.start); return `${formatDate(date)} a las ${new Intl.DateTimeFormat("es-GT", { timeZone: GUATEMALA_TIME_ZONE, hour: "numeric", minute: "2-digit" }).format(date)}`; }
function formatDate(date: Date) { return new Intl.DateTimeFormat("es-GT", { timeZone: GUATEMALA_TIME_ZONE, weekday: "long", day: "numeric", month: "long" }).format(date); }
function ordinalIndex(message: string): number | null { const values: Record<string, number> = { "el primero": 0, "la primera": 0, "el segundo": 1, "la segunda": 1, "el ultimo": -1, "la ultima": -1 }; return values[message] ?? null; }
function pad(value: number) { return String(value).padStart(2, "0"); }
function calendarError(error: unknown) { const status = (error as { status?: number }).status; if (status === 401 || status === 403 || String((error as Error)?.message).includes("tokens")) return "Necesito que conectes Google Calendar de nuevo para usar esa función."; if (status === 404) return "Ese evento ya no está disponible."; return "Google Calendar no está disponible temporalmente. Inténtalo de nuevo en un momento."; }
