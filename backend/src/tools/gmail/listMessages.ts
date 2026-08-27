import type { ToolDefinition } from "../../ai/providers/AIProvider.js";
import { getValidAccessToken } from "../../oauth/googleClient.js";

export const listMessagesDefinition: ToolDefinition = {
  name: "listMessages",
  description:
    "Lista los correos más recientes de Gmail del usuario, con remitente, asunto y un resumen breve. " +
    "Úsala cuando el usuario pregunte por su correo, mensajes nuevos, o quién le escribió por email.",
  inputSchema: {
    type: "object",
    properties: {
      maxResults: {
        type: "number",
        description: "Cuántos correos devolver como máximo (por defecto 10).",
      },
      query: {
        type: "string",
        description: "Búsqueda opcional en formato Gmail, ej. 'is:unread' para solo no leídos.",
      },
    },
  },
};

export async function listMessages(input: { maxResults?: number; query?: string }) {
  const accessToken = await getValidAccessToken();
  const maxResults = input.maxResults ?? 10;

  const params = new URLSearchParams({ maxResults: String(maxResults) });
  if (input.query) params.set("q", input.query);

  const listResponse = await fetch(
    `https://gmail.googleapis.com/gmail/v1/users/me/messages?${params}`,
    { headers: { Authorization: `Bearer ${accessToken}` }, signal: AbortSignal.timeout(10_000) }
  );

  if (!listResponse.ok) {
    throw new Error(`Error listando correos: ${listResponse.status} ${await listResponse.text()}`);
  }

  const listData = await listResponse.json();
  const messageIds: string[] = (listData.messages ?? []).map((m: { id: string }) => m.id);

  // Gmail no da asunto/remitente en el listado; hay que pedir cada mensaje
  // individualmente con formato "metadata" para no traer el cuerpo completo.
  const messages = await Promise.all(
    messageIds.map(async (id) => {
      const msgResponse = await fetch(
        `https://gmail.googleapis.com/gmail/v1/users/me/messages/${id}?format=metadata&metadataHeaders=From&metadataHeaders=Subject`,
        { headers: { Authorization: `Bearer ${accessToken}` }, signal: AbortSignal.timeout(10_000) }
      );
      if (!msgResponse.ok) return null;
      const msgData = await msgResponse.json();
      const headers: { name: string; value: string }[] = msgData.payload?.headers ?? [];
      const from = headers.find((h) => h.name === "From")?.value ?? "Desconocido";
      const subject = headers.find((h) => h.name === "Subject")?.value ?? "(sin asunto)";
      return { from, subject, snippet: msgData.snippet };
    })
  );

  return messages.filter(Boolean);
}
