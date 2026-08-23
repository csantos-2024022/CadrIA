import type { ToolDefinition, ToolCallRequest } from "../ai/providers/AIProvider.js";
import type { AgentResult } from "./agent.js";

const ALLOWED_INTENTS = [
  "TORCH_ON", "TORCH_OFF", "VOLUME_UP", "VOLUME_DOWN", "VOLUME_MUTE", "GET_BATTERY",
  "OPEN_APP", "CALL_CONTACT", "CALL_NUMBER", "SET_TIMER", "SET_ALARM",
  "MEDIA_PLAY", "MEDIA_PAUSE", "MEDIA_NEXT", "MEDIA_PREVIOUS",
  "MEDIA_SEARCH_AND_PLAY", "MEDIA_SEARCH", "MEDIA_PLAY_ARTIST", "MEDIA_PLAY_PLAYLIST", "UNKNOWN",
  "WEB_SEARCH",
  "CREATE_REMINDER", "LIST_REMINDERS", "CANCEL_REMINDER",
] as const;

export const semanticActionTool: ToolDefinition = {
  name: "proposeDeviceAction",
  description: "Propone una acción Android conocida cuando la frase expresa claramente esa intención. No ejecuta nada. Usa UNKNOWN para conversación normal o ambigua.",
  inputSchema: {
    type: "object",
    properties: {
      intent: { type: "string", enum: ALLOWED_INTENTS },
      target: { type: "string" }, query: { type: "string" }, number: { type: "string" },
      phoneLabel: { type: "string" }, hour: { type: "integer" }, minute: { type: "integer" },
      dayOffset: { type: "integer" }, durationSeconds: { type: "integer" }, label: { type: "string" },
      text: { type: "string" }, triggerAt: { type: "string" },
    }, required: ["intent"],
  },
};

export function validateSemanticAction(call: ToolCallRequest): AgentResult | null {
  if (call.name !== semanticActionTool.name) return null;
  const input = call.input;
  const intent = typeof input.intent === "string" ? input.intent : "";
  if (!(ALLOWED_INTENTS as readonly string[]).includes(intent) || intent === "UNKNOWN") return null;
  const stringValue = (name: string) => typeof input[name] === "string" && input[name].trim() ? input[name].trim() : undefined;
  const intValue = (name: string) => Number.isInteger(input[name]) ? input[name] as number : undefined;
  const action = {
    type: intent, target: stringValue("target"), query: stringValue("query"), number: stringValue("number"),
    phoneLabel: stringValue("phoneLabel"), hour: intValue("hour"), minute: intValue("minute"),
    dayOffset: intValue("dayOffset"), durationSeconds: intValue("durationSeconds"), label: stringValue("label"),
    text: stringValue("text"), triggerAt: stringValue("triggerAt"),
  };
  if (intent === "CALL_CONTACT" && !action.query) return null;
  if (intent === "CALL_NUMBER" && !action.number) return null;
  if (intent === "OPEN_APP" && !action.target) return null;
  if (["MEDIA_SEARCH_AND_PLAY", "MEDIA_SEARCH", "MEDIA_PLAY_ARTIST", "MEDIA_PLAY_PLAYLIST"].includes(intent) && !action.query) return null;
  if (intent === "WEB_SEARCH" && (!action.query || action.query.length > 200)) return null;
  if (intent === "CREATE_REMINDER" && (!action.text || action.text.length > 200 || !action.triggerAt || Number.isNaN(Date.parse(action.triggerAt)))) return null;
  if (intent === "CANCEL_REMINDER" && (!action.query || action.query.length > 200)) return null;
  if (intent === "SET_TIMER" && (!action.durationSeconds || action.durationSeconds < 1 || action.durationSeconds > 86_400)) return null;
  if (intent === "SET_ALARM" && (action.hour == null || action.hour < 0 || action.hour > 23 || action.minute == null || action.minute < 0 || action.minute > 59)) return null;
  return { reply: semanticReply(intent), action };
}

function semanticReply(intent: string): string {
  const replies: Record<string, string> = {
    TORCH_ON: "Encendiendo la linterna.", TORCH_OFF: "Apagando la linterna.", VOLUME_UP: "Subiendo el volumen.",
    VOLUME_DOWN: "Bajando el volumen.", VOLUME_MUTE: "Silenciando el volumen.", GET_BATTERY: "Consultando batería.",
    OPEN_APP: "Abriendo la aplicación.", CALL_CONTACT: "Buscando el contacto.", CALL_NUMBER: "Preparando la llamada.",
    SET_TIMER: "Preparando el temporizador.", SET_ALARM: "Preparando la alarma.", MEDIA_PLAY: "Continuando la música.",
    MEDIA_PAUSE: "Pausando la música.", MEDIA_NEXT: "Cambiando a la siguiente canción.",
    MEDIA_PREVIOUS: "Volviendo a la canción anterior.",
    MEDIA_SEARCH_AND_PLAY: "Buscando en YouTube Music.", MEDIA_SEARCH: "Buscando en YouTube Music.",
    MEDIA_PLAY_ARTIST: "Buscando al artista en YouTube Music.", MEDIA_PLAY_PLAYLIST: "Buscando la playlist en YouTube Music.",
  };
  return replies[intent] ?? "Preparando la acción.";
}
