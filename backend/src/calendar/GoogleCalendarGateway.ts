import { getValidAccessToken } from "../oauth/googleClient.js";
import type { CalendarEvent, CalendarEventDraft, CalendarGateway } from "./CalendarModels.js";
import { GUATEMALA_TIME_ZONE } from "./CalendarModels.js";

type GoogleEvent = {
  id?: string; summary?: string; location?: string;
  start?: { dateTime?: string; date?: string };
  end?: { dateTime?: string; date?: string };
};

export class GoogleCalendarGateway implements CalendarGateway {
  constructor(
    private readonly http: typeof fetch = fetch,
    private readonly token: () => Promise<string> = getValidAccessToken,
  ) {}

  async list(timeMin: string, timeMax: string, maxResults = 20): Promise<CalendarEvent[]> {
    const params = new URLSearchParams({ timeMin, timeMax, maxResults: String(maxResults), orderBy: "startTime", singleEvents: "true", timeZone: GUATEMALA_TIME_ZONE });
    const data = await this.request<{ items?: GoogleEvent[] }>(`/events?${params}`);
    return (data.items ?? []).map(toEvent).filter((event): event is CalendarEvent => event != null);
  }

  async create(draft: CalendarEventDraft): Promise<CalendarEvent> {
    return required(await this.request<GoogleEvent>("/events", "POST", toGoogleDraft(draft)));
  }

  async update(id: string, changes: Partial<CalendarEventDraft>): Promise<CalendarEvent> {
    return required(await this.request<GoogleEvent>(`/events/${encodeURIComponent(id)}`, "PATCH", toGoogleDraft(changes)));
  }

  async delete(id: string): Promise<void> { await this.request(`/events/${encodeURIComponent(id)}`, "DELETE"); }

  private async request<T = unknown>(path: string, method = "GET", body?: unknown): Promise<T> {
    const response = await this.http(`https://www.googleapis.com/calendar/v3/calendars/primary${path}`, {
      method, headers: { Authorization: `Bearer ${await this.token()}`, ...(body ? { "Content-Type": "application/json" } : {}) },
      body: body ? JSON.stringify(body) : undefined,
      signal: AbortSignal.timeout(10_000),
    });
    if (!response.ok) {
      const error = new Error(`CALENDAR_HTTP_${response.status}`) as Error & { status?: number };
      error.status = response.status;
      throw error;
    }
    if (response.status === 204) return undefined as T;
    return response.json() as Promise<T>;
  }
}

function toEvent(value: GoogleEvent): CalendarEvent | null {
  const start = value.start?.dateTime ?? value.start?.date;
  const end = value.end?.dateTime ?? value.end?.date;
  if (!value.id || !start || !end) return null;
  return { id: value.id, title: value.summary?.trim() || "Sin título", start, end, allDay: !!value.start?.date, location: value.location };
}
function required(value: GoogleEvent): CalendarEvent { const event = toEvent(value); if (!event) throw new Error("CALENDAR_INVALID_RESPONSE"); return event; }
function toGoogleDraft(value: Partial<CalendarEventDraft>) {
  const result: Record<string, unknown> = {};
  if (value.title != null) result.summary = value.title;
  if (value.location != null) result.location = value.location;
  if (value.start != null) result.start = value.allDay ? { date: value.start.slice(0, 10) } : { dateTime: value.start, timeZone: GUATEMALA_TIME_ZONE };
  if (value.end != null) result.end = value.allDay ? { date: value.end.slice(0, 10) } : { dateTime: value.end, timeZone: GUATEMALA_TIME_ZONE };
  return result;
}
