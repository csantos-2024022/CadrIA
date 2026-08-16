import type { ToolDefinition } from "../../ai/providers/AIProvider.js";
import { getValidAccessToken } from "../../oauth/googleClient.js";

export const listEventsDefinition: ToolDefinition = {
  name: "listEvents",
  description:
    "Lista los próximos eventos del calendario de Google del usuario, con título, fecha y hora. " +
    "Úsala cuando el usuario pregunte por su agenda, reuniones o eventos próximos.",
  inputSchema: {
    type: "object",
    properties: {
      maxResults: {
        type: "number",
        description: "Cuántos eventos devolver como máximo (por defecto 10).",
      },
    },
  },
};

export async function listEvents(input: { maxResults?: number }) {
  const accessToken = await getValidAccessToken();
  const maxResults = input.maxResults ?? 10;

  const params = new URLSearchParams({
    maxResults: String(maxResults),
    orderBy: "startTime",
    singleEvents: "true",
    timeMin: new Date().toISOString(),
  });

  const response = await fetch(
    `https://www.googleapis.com/calendar/v3/calendars/primary/events?${params}`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );

  if (!response.ok) {
    throw new Error(`Error listando eventos: ${response.status} ${await response.text()}`);
  }

  const data = await response.json();
  const events: Array<{
    summary?: string;
    start?: { dateTime?: string; date?: string };
  }> = data.items ?? [];

  return events.map((e) => ({
    title: e.summary ?? "(sin título)",
    start: e.start?.dateTime ?? e.start?.date ?? "fecha desconocida",
  }));
}