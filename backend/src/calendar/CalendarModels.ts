export const GUATEMALA_TIME_ZONE = "America/Guatemala";

export type CalendarEvent = {
  id: string;
  title: string;
  start: string;
  end: string;
  allDay: boolean;
  location?: string;
};

export type CalendarEventDraft = {
  title: string;
  start: string;
  end: string;
  allDay?: boolean;
  location?: string;
};

export interface CalendarGateway {
  list(timeMin: string, timeMax: string, maxResults?: number): Promise<CalendarEvent[]>;
  create(draft: CalendarEventDraft): Promise<CalendarEvent>;
  update(id: string, changes: Partial<CalendarEventDraft>): Promise<CalendarEvent>;
  delete(id: string): Promise<void>;
}
