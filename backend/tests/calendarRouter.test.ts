import { CalendarRouter } from "../src/calendar/CalendarRouter.js";
import type { CalendarEvent, CalendarEventDraft, CalendarGateway } from "../src/calendar/CalendarModels.js";

class FakeCalendar implements CalendarGateway {
  events: CalendarEvent[] = [];
  error?: Error;
  async list(min: string, max: string) { if (this.error) throw this.error; return this.events.filter(e => e.start < max && e.end > min); }
  async create(draft: CalendarEventDraft) { const event = { id: String(this.events.length + 1), ...draft, allDay: !!draft.allDay } as CalendarEvent; this.events.push(event); return event; }
  async update(id: string, changes: Partial<CalendarEventDraft>) { const index = this.events.findIndex(e => e.id === id); this.events[index] = { ...this.events[index], ...changes }; return this.events[index]; }
  async delete(id: string) { this.events = this.events.filter(e => e.id !== id); }
}

const now = () => new Date("2026-08-25T15:00:00.000Z");
const event = (id: string, title: string, start: string, end: string, allDay = false): CalendarEvent => ({ id, title, start, end, allDay });

describe("CalendarRouter", () => {
  test("lists today, tomorrow, weekday and next event in Guatemala timezone", async () => {
    const calendar = new FakeCalendar();
    calendar.events = [
      event("1", "Hoy", "2026-08-25T16:00:00.000Z", "2026-08-25T17:00:00.000Z"),
      event("2", "Mañana", "2026-08-26T16:00:00.000Z", "2026-08-26T17:00:00.000Z"),
      event("3", "Viernes", "2026-08-28T16:00:00.000Z", "2026-08-28T17:00:00.000Z"),
    ];
    const router = new CalendarRouter(calendar, undefined, now);
    expect((await router.route("¿Qué tengo hoy?"))?.reply).toContain("Hoy");
    expect((await router.route("¿Y mañana?"))?.reply).toContain("Mañana");
    expect((await router.route("¿Qué tengo el viernes?"))?.reply).toContain("Viernes");
    expect((await router.route("¿Cuál es mi próximo evento?"))?.reply).toContain("Hoy");
  });

  test("creates after asking only for missing and ambiguous time", async () => {
    const calendar = new FakeCalendar(); const router = new CalendarRouter(calendar, undefined, now);
    const question = await router.route("Agenda dentista mañana");
    expect(question).toMatchObject({ awaitingFollowUp: true });
    expect((await router.route("A las 10 am"))?.reply).toContain("Agregué dentista");
    expect((await router.route("Crea un evento mañana a las 3 para estudiar"))?.reply).toContain("mañana o de la tarde");
    expect((await router.route("de la tarde"))?.reply).toContain("Agregué estudiar");
  });
  test("creates a reminder for a shown event without guessing the reference", async () => {
    const calendar = new FakeCalendar();
    calendar.events = [
      event("1", "Reunión", "2026-08-26T16:00:00.000Z", "2026-08-26T17:00:00.000Z"),
      event("2", "Clase", "2026-08-26T20:00:00.000Z", "2026-08-26T21:00:00.000Z"),
    ];
    const router = new CalendarRouter(calendar, undefined, now);
    await router.route("Qué tengo mañana");
    expect(await router.route("Recuérdame lo primero una hora antes")).toMatchObject({
      action: { type: "CREATE_REMINDER", text: "Reunión", triggerAt: "2026-08-26T15:00:00.000Z" },
    });
    expect((await new CalendarRouter(calendar, undefined, now).route("Recuérdame lo primero una hora antes"))?.reply)
      .toContain("no tengo ese contexto");
  });

  test("supports all-day formatting", async () => {
    const calendar = new FakeCalendar(); calendar.events = [event("1", "Feriado", "2026-08-25", "2026-08-26", true)];
    expect((await new CalendarRouter(calendar, undefined, now).route("Qué tengo hoy"))?.reply).toContain("todo el día");
  });

  test("does not choose arbitrary duplicate for destructive operation", async () => {
    const calendar = new FakeCalendar(); calendar.events = [event("1", "Reunión Carlos", "2026-08-26T16:00:00Z", "2026-08-26T17:00:00Z"), event("2", "Reunión Ana", "2026-08-27T16:00:00Z", "2026-08-27T17:00:00Z")];
    const response = await new CalendarRouter(calendar, undefined, now).route("Cancela mi reunión");
    expect(response?.reply).toContain("¿Cuál"); expect(calendar.events).toHaveLength(2);
  });

  test("modifies, renames and confirms deletion", async () => {
    const calendar = new FakeCalendar(); calendar.events = [event("1", "Estudiar", "2026-08-26T16:00:00Z", "2026-08-26T17:00:00Z")];
    const router = new CalendarRouter(calendar, undefined, now);
    expect((await router.route("Mueve estudiar para mañana a las 4 pm"))?.reply).toContain("Moví");
    expect((await router.route("Renombra estudiar como Preparar examen"))?.reply).toContain("preparar examen");
    expect((await router.route("Elimina el evento preparar examen"))?.awaitingFollowUp).toBe(true);
    expect((await router.route("Sí"))?.reply).toContain("Eliminé"); expect(calendar.events).toHaveLength(0);
  });

  test("turns permission and network errors into human messages", async () => {
    const calendar = new FakeCalendar(); const forbidden = new Error("forbidden") as Error & { status?: number }; forbidden.status = 403; calendar.error = forbidden;
    expect((await new CalendarRouter(calendar, undefined, now).route("Qué tengo hoy"))?.reply).toContain("conectes Google Calendar");
  });
});
