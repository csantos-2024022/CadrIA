import { normalizeSpanish } from "../agent/spanishNormalizer.js";
import { MemorySafetyPolicy } from "./MemorySafetyPolicy.js";
import type { MemoryService } from "./MemoryService.js";

export type SafePreferenceAction = {
  reply: string;
  action: { type: "OPEN_APP"; target: "youtube_music" | "spotify" };
};

const GENERIC_MUSIC = new Set(["pon musica", "reproduce musica", "quiero escuchar musica"]);
const MUSIC_APPS = new Map<string, { target: "youtube_music" | "spotify"; name: string }>([
  ["youtube music", { target: "youtube_music", name: "YouTube Music" }],
  ["spotify", { target: "spotify", name: "Spotify" }],
]);

export async function resolveSafeMemoryPreference(
  service: Pick<MemoryService, "listForRetrieval">,
  rawMessage: string,
  safety = new MemorySafetyPolicy(),
): Promise<SafePreferenceAction | null> {
  if (!GENERIC_MUSIC.has(normalizeSpanish(rawMessage))) return null;
  const started = Date.now();
  let memories;
  try {
    memories = await service.listForRetrieval(50);
  } catch {
    console.debug("memory preference", {
      attempted: true, candidates: 0, selected: 0, category: "preference",
      durationMs: Date.now() - started, failed: true,
    });
    return null;
  }
  const candidates = memories.filter((memory) => memory.category === "preference" && safety.canShareWithProvider(memory));
  const matches = candidates.map((memory) => MUSIC_APPS.get(normalizeSpanish(memory.value))).filter(Boolean);
  const unique = [...new Map(matches.map((match) => [match!.target, match!])).values()];
  console.debug("memory preference", {
    attempted: true, candidates: candidates.length, selected: unique.length === 1 ? 1 : 0,
    category: "preference", durationMs: Date.now() - started, failed: false,
  });
  if (unique.length !== 1) return null;
  const selected = unique[0]!;
  return { reply: `Abriendo ${selected.name}.`, action: { type: "OPEN_APP", target: selected.target } };
}
