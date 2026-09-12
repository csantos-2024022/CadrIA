import type { ToolCallRequest, ToolDefinition } from "../../ai/providers/AIProvider.js";
import { normalizeSpanish } from "../../agent/spanishNormalizer.js";
import type { AgentResult } from "../../agent/agent.js";
import { InteractionContext, type ContextEntity } from "../../conversation/InteractionContext.js";

export const presentMusicRecommendationsTool: ToolDefinition = {
  name: "presentMusicRecommendations",
  description: "Presenta una lista breve de canciones recomendadas. Debe usarse para recomendaciones concretas de canciones y conserva title/artist como opciones estructuradas.",
  inputSchema: {
    type: "object",
    properties: {
      songs: {
        type: "array",
        minItems: 2,
        maxItems: 5,
        items: {
          type: "object",
          properties: { title: { type: "string" }, artist: { type: "string" } },
          required: ["title", "artist"],
        },
      },
    },
    required: ["songs"],
  },
};

export type MusicContextResolution = { result?: AgentResult; contextualPrompt?: string };

export class MusicRecommendationContext {
  constructor(private readonly context: InteractionContext) {}

  begin(call: ToolCallRequest): AgentResult | undefined {
    if (call.name !== presentMusicRecommendationsTool.name || !Array.isArray(call.input.songs)) return undefined;
    const songs = call.input.songs.map(parseSong).filter((song): song is ContextEntity => song != null).slice(0, 5);
    if (songs.length < 2) return undefined;
    this.context.set({ domain: "MUSIC", recent: songs });
    return { reply: formatRecommendations(songs), context: snapshot(this.context) };
  }

  resolve(rawMessage: string): MusicContextResolution | undefined {
    const current = this.context.get("MUSIC");
    const songs = current?.recent.filter(entity => entity.type === "SONG") ?? [];
    if (!current || songs.length === 0) return undefined;

    const normalized = normalizeSpanish(rawMessage);
    const action = actionIntent(normalized);
    const reference = stripIntent(normalized);
    const candidates = matchReference(reference, songs, current.selected);
    if (candidates == null) return undefined;
    if (candidates.length !== 1) {
      return { result: { reply: "Encontré más de una canción que coincide. ¿Cuál quieres?", awaitingFollowUp: true, context: snapshot(this.context) } };
    }

    const selected = this.context.selectEntity(candidates[0])!;
    const query = [selected.label, selected.detail].filter(Boolean).join(" ");
    if (action === "PLAY") {
      return { result: { reply: `Buscando ${selected.label} en YouTube Music.`, action: { type: "MEDIA_SEARCH_AND_PLAY", query }, context: snapshot(this.context) } };
    }
    if (action === "SEARCH") {
      return { result: { reply: `Buscando ${selected.label} en YouTube Music.`, action: { type: "MEDIA_SEARCH", query }, context: snapshot(this.context) } };
    }
    if (action === "DESCRIBE") {
      return { contextualPrompt: `${rawMessage}\nContexto inequívoco: la canción es "${selected.label}" de "${selected.detail ?? "artista desconocido"}". Responde sobre esa canción, no sobre otra entidad homónima.` };
    }
    return { result: { reply: describe(selected), context: snapshot(this.context) } };
  }
}

function parseSong(value: unknown, index: number): ContextEntity | undefined {
  if (!value || typeof value !== "object") return undefined;
  const item = value as Record<string, unknown>;
  const title = typeof item.title === "string" ? item.title.trim().slice(0, 120) : "";
  const artist = typeof item.artist === "string" ? item.artist.trim().slice(0, 120) : "";
  if (!title || !artist) return undefined;
  return { id: `song:${index}:${normalizeSpanish(title)}:${normalizeSpanish(artist)}`, label: title, detail: artist, type: "SONG" };
}

function actionIntent(value: string): "PLAY" | "SEARCH" | "DESCRIBE" | "SELECT" {
  if (/^(?:pon|ponme|reproduce|reproduceme)\b/u.test(value) || /^(?:ponla|reproducela)$/u.test(value)) return "PLAY";
  if (/^(?:busca|buscame)\b/u.test(value)) return "SEARCH";
  if (/^(?:cuentame|dime|hablame)\b/u.test(value)) return "DESCRIBE";
  return "SELECT";
}

function stripIntent(value: string): string {
  if (/^(?:ponla|reproducela)$/u.test(value)) return "selected";
  return value
    .replace(/^(?:pon|ponme|reproduce|reproduceme|busca|buscame)\s+(?:la cancion\s+)?/u, "")
    .replace(/^(?:cuentame|dime|hablame)\s+(?:sobre|de)\s+/u, "")
    .trim();
}

function matchReference(value: string, songs: ContextEntity[], selected?: ContextEntity): ContextEntity[] | undefined {
  if (value === "selected" || /^(?:esa|esa cancion|la|la cancion)$/u.test(value)) return selected ? [selected] : [];
  const ordinal = ordinalIndex(value, songs.length);
  if (ordinal != null) return songs[ordinal] ? [songs[ordinal]] : [];
  const artist = value.match(/^(?:la|cancion) de (.+)$/u)?.[1];
  if (artist) return songs.filter(song => normalizeSpanish(song.detail ?? "") === artist || normalizeSpanish(song.detail ?? "").includes(artist));
  const exact = songs.filter(song => normalizeSpanish(song.label) === value);
  if (exact.length) return exact;
  return undefined;
}

function ordinalIndex(value: string, size: number): number | undefined {
  if (/^(?:la |el )?(?:primera|primero)$/u.test(value)) return 0;
  if (/^(?:la |el )?(?:segunda|segundo)$/u.test(value)) return 1;
  if (/^(?:la |el )?(?:tercera|tercero)$/u.test(value)) return 2;
  if (/^(?:la |el )?(?:ultima|ultimo)$/u.test(value)) return size - 1;
  return undefined;
}

const describe = (song: ContextEntity): string => `${song.label}, de ${song.detail ?? "artista desconocido"}.`;

function formatRecommendations(songs: ContextEntity[]): string {
  const descriptions = songs.map(describe);
  const natural = descriptions.length === 2
    ? descriptions.join(" y ")
    : `${descriptions.slice(0, -1).join(" ")} y ${descriptions.at(-1)}`;
  return `Podrías escuchar ${natural}`;
}

function snapshot(context: InteractionContext): AgentResult["context"] {
  const current = context.get("MUSIC")!;
  return { domain: current.domain, options: current.recent, selected: current.selected };
}
