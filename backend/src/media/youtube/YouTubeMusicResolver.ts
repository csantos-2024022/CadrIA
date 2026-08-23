export type YouTubeResolution =
  | { status: "RESOLVED"; videoId: string; title: string; confidence: number }
  | { status: "NEEDS_CONFIRMATION"; query: string; candidates: MusicCandidate[] }
  | { status: "AMBIGUOUS" | "NOT_FOUND" | "API_UNAVAILABLE" };

export type MusicCandidate = { videoId: string; title: string; artist: string };
export type YouTubeResolutionDiagnostics = {
  candidate?: MusicCandidate;
  score?: number;
  margin?: number;
  usedVideoMetadata: boolean;
};

export interface YouTubeResolver {
  resolve(query: string): Promise<YouTubeResolution>;
  confirm(query: string, candidate: MusicCandidate): YouTubeResolution;
}

type HttpResponse = { ok: boolean; status: number; json(): Promise<unknown> };
type HttpClient = (url: string, init: { signal: AbortSignal }) => Promise<HttpResponse>;

type Candidate = {
  videoId: string;
  title: string;
  channelTitle: string;
  licensedContent?: boolean;
  categoryId?: string;
  durationSeconds?: number;
};

type RankedCandidate = Candidate & {
  score: number;
  coverage: number;
  trustedMusicEvidence: boolean;
};

type CachedResolution = { expiresAt: number; value: Extract<YouTubeResolution, { status: "RESOLVED" }> };

const VIDEO_ID_PATTERN = /^[A-Za-z0-9_-]{11}$/;
const MAX_QUERY_LENGTH = 160;
const DEFAULT_TTL_MS = 6 * 60 * 60 * 1000;
const CONFIRMED_TTL_MS = 24 * 60 * 60 * 1000;
const DEFAULT_TIMEOUT_MS = 5_000;
const MAX_CACHE_ENTRIES = 100;

export class YouTubeMusicResolver implements YouTubeResolver {
  private readonly cache = new Map<string, CachedResolution>();
  private readonly confirmedCache = new Map<string, CachedResolution>();
  private diagnostics: YouTubeResolutionDiagnostics = { usedVideoMetadata: false };

  constructor(
    private readonly apiKey = process.env.YOUTUBE_API_KEY?.trim() ?? "",
    private readonly http: HttpClient = (url, init) => fetch(url, init) as Promise<HttpResponse>,
    private readonly now: () => number = Date.now,
    private readonly ttlMs = DEFAULT_TTL_MS,
    private readonly timeoutMs = DEFAULT_TIMEOUT_MS,
  ) {}

  async resolve(rawQuery: string): Promise<YouTubeResolution> {
    this.diagnostics = { usedVideoMetadata: false };
    const query = rawQuery.trim();
    if (!this.apiKey || !query || query.length > MAX_QUERY_LENGTH) return { status: "API_UNAVAILABLE" };

    const cacheKey = normalize(query);
    const confirmed = readCache(this.confirmedCache, cacheKey, this.now());
    if (confirmed) return confirmed;
    const cached = this.cache.get(cacheKey);
    if (cached && cached.expiresAt > this.now()) return cached.value;
    if (cached) this.cache.delete(cacheKey);

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), this.timeoutMs);
    try {
      const params = new URLSearchParams({
        part: "snippet",
        type: "video",
        q: query,
        maxResults: "8",
        key: this.apiKey,
      });
      const response = await this.http(`https://www.googleapis.com/youtube/v3/search?${params}`, {
        signal: controller.signal,
      });
      if (!response.ok) return { status: "API_UNAVAILABLE" };
      const candidates = parseCandidates(await response.json());
      let ranked = rankCandidates(query, candidates);
      let resolution = selectCandidate(ranked);
      if (resolution.status === "AMBIGUOUS" && shouldLoadVideoMetadata(ranked)) {
        const enriched = await loadVideoMetadata(ranked.slice(0, 3), this.apiKey, this.http, controller.signal);
        if (enriched) {
          this.diagnostics.usedVideoMetadata = true;
          ranked = rankCandidates(query, candidates.map((candidate) => enriched.get(candidate.videoId) ?? candidate));
          resolution = selectCandidate(ranked);
        }
      }
      this.diagnostics = {
        candidate: ranked[0] ? {
          videoId: ranked[0].videoId,
          title: ranked[0].title,
          artist: displayArtist(ranked[0].channelTitle),
        } : undefined,
        score: ranked[0]?.score,
        margin: ranked[0] && ranked[1] ? ranked[0].score - ranked[1].score : undefined,
        usedVideoMetadata: this.diagnostics.usedVideoMetadata,
      };
      if (resolution.status === "RESOLVED") {
        if (this.cache.size >= MAX_CACHE_ENTRIES) {
          const oldestKey = this.cache.keys().next().value as string | undefined;
          if (oldestKey) this.cache.delete(oldestKey);
        }
        this.cache.set(cacheKey, { expiresAt: this.now() + this.ttlMs, value: resolution });
      }
      if (resolution.status === "AMBIGUOUS") {
        const candidates = confirmationCandidates(ranked);
        if (candidates.length) return { status: "NEEDS_CONFIRMATION", query, candidates };
      }
      return resolution;
    } catch {
      return { status: "API_UNAVAILABLE" };
    } finally {
      clearTimeout(timeout);
    }
  }

  confirm(query: string, candidate: MusicCandidate): YouTubeResolution {
    if (!VIDEO_ID_PATTERN.test(candidate.videoId)) return { status: "AMBIGUOUS" };
    const value = { status: "RESOLVED" as const, videoId: candidate.videoId, title: candidate.title, confidence: 1 };
    putCache(this.confirmedCache, normalize(query), value, this.now() + CONFIRMED_TTL_MS);
    return value;
  }

  getLastDiagnostics(): YouTubeResolutionDiagnostics {
    return { ...this.diagnostics };
  }
}

function readCache(cache: Map<string, CachedResolution>, key: string, now: number) {
  const entry = cache.get(key);
  if (entry && entry.expiresAt > now) return entry.value;
  if (entry) cache.delete(key);
  return undefined;
}

function putCache(cache: Map<string, CachedResolution>, key: string, value: CachedResolution["value"], expiresAt: number) {
  if (cache.size >= MAX_CACHE_ENTRIES) {
    const oldestKey = cache.keys().next().value as string | undefined;
    if (oldestKey) cache.delete(oldestKey);
  }
  cache.set(key, { expiresAt, value });
}

function confirmationCandidates(ranked: RankedCandidate[]): MusicCandidate[] {
  const plausible = ranked.filter((candidate) => candidate.score >= 45 && candidate.coverage >= 0.6).slice(0, 3);
  return plausible.map((candidate) => ({
    videoId: candidate.videoId,
    title: candidate.title,
    artist: displayArtist(candidate.channelTitle),
  }));
}

function displayArtist(channel: string): string {
  return channel.replace(/\s*-?\s*(?:VEVO|Topic)$/iu, "").trim() || channel;
}

function parseCandidates(value: unknown): Candidate[] {
  if (!isRecord(value) || !Array.isArray(value.items)) return [];
  return value.items.flatMap((item): Candidate[] => {
    if (!isRecord(item) || !isRecord(item.id) || !isRecord(item.snippet)) return [];
    const videoId = item.id.videoId;
    const title = item.snippet.title;
    const channelTitle = item.snippet.channelTitle;
    if (typeof videoId !== "string" || !VIDEO_ID_PATTERN.test(videoId) ||
        typeof title !== "string" || typeof channelTitle !== "string") return [];
    return [{ videoId, title: decodeEntities(title), channelTitle: decodeEntities(channelTitle) }];
  });
}

const rankCandidates = (query: string, candidates: Candidate[]): RankedCandidate[] => candidates
  .map((candidate) => ({ ...candidate, ...scoreCandidate(query, candidate) }))
  .sort((a, b) => b.score - a.score);

function selectCandidate(ranked: RankedCandidate[]): YouTubeResolution {
  if (!ranked.length) return { status: "NOT_FOUND" };
  const best = ranked[0];
  const second = ranked[1];
  const requiredMargin = best.trustedMusicEvidence && best.coverage >= 0.95 ? 8 : 14;
  if (best.score < 60 || (second && best.score - second.score < requiredMargin)) return { status: "AMBIGUOUS" };
  return {
    status: "RESOLVED",
    videoId: best.videoId,
    title: best.title,
    confidence: Math.min(1, best.score / 100),
  };
}

function scoreCandidate(query: string, candidate: Candidate): Pick<RankedCandidate, "score" | "coverage" | "trustedMusicEvidence"> {
  const wanted = normalize(query);
  const title = normalize(candidate.title);
  const channel = normalize(candidate.channelTitle);
  const coreTitle = title
    .replace(/\b(?:official(?: music)? video|official audio|video oficial|audio oficial|audio|lyrics?|visuali[sz]er)\b/gu, " ")
    .replace(/\s+/g, " ")
    .trim();
  const coverage = tokenSimilarity(wanted, `${coreTitle} ${channel}`);
  const sameUnorderedTokens = equalTokenSets(wanted, coreTitle);
  const vevo = /vevo$/u.test(channel.replace(/\s+/g, ""));
  const topic = /\btopic\b/u.test(channel);
  const officialMedia = /\bofficial(?: music)? video\b|\bofficial audio\b|\bvideo oficial\b|\baudio oficial\b/u.test(title);
  const inferredOfficialArtist = channelMatchesTitleArtist(candidate.title, channel);
  const nonMusic = /\bpelicula\b|\btrailer\b|\bhistoria\b|\bresumen\b|\breview\b|\breaccion\b|\breaction\b|\bdocumental\b|\bentrevista\b|\breflexion\b|\bexplicacion\b/u.test(title);
  let score = 0;
  if (coreTitle === wanted || title === wanted || sameUnorderedTokens) score += 70;
  else if (coreTitle.startsWith(`${wanted} `) || title.startsWith(`${wanted} `)) score += 48;
  else if (title.includes(wanted)) score += 35;
  score += tokenSimilarity(wanted, coreTitle) * 25;
  if (officialMedia && inferredOfficialArtist) score += 12;
  if (vevo) score += 16;
  if (topic) score += 12;
  if (inferredOfficialArtist) score += 8;
  if (candidate.licensedContent) score += 10;
  if (candidate.categoryId === "10") score += 6;
  if (candidate.durationSeconds && candidate.durationSeconds >= 75 && candidate.durationSeconds <= 720) score += 4;
  if (candidate.durationSeconds && candidate.durationSeconds > 1_200) score -= 25;
  if (nonMusic) score -= 65;
  if (/\bcover\b|\bkaraoke\b|\btribute\b/u.test(title)) score -= 30;
  if (!/\blive\b/u.test(wanted) && /\blive\b/u.test(title)) score -= 18;
  if (!/\bremix\b/u.test(wanted) && /\bremix\b/u.test(title)) score -= 18;
  if (!/\binstrumental\b/u.test(wanted) && /\binstrumental\b/u.test(title)) score -= 18;
  if (!/\bslowed\b/u.test(wanted) && /\bslowed\b/u.test(title)) score -= 18;
  if (!/\breverb\b/u.test(wanted) && /\breverb\b/u.test(title)) score -= 18;
  if (!/\blyrics?\b/u.test(wanted) && /\blyrics?\b/u.test(title)) score -= 10;
  return { score, coverage, trustedMusicEvidence: !nonMusic && (vevo || topic || inferredOfficialArtist) };
}

function shouldLoadVideoMetadata(ranked: RankedCandidate[]): boolean {
  if (ranked.length < 2) return false;
  const margin = ranked[0].score - ranked[1].score;
  const sameWellCoveredIntent = ranked[0].coverage >= 0.95 && ranked[1].coverage >= 0.95;
  return ranked[0].score >= 55 && margin < 14 && (margin >= 4 || sameWellCoveredIntent);
}

async function loadVideoMetadata(
  candidates: RankedCandidate[], apiKey: string, http: HttpClient, signal: AbortSignal,
): Promise<Map<string, Candidate> | null> {
  const params = new URLSearchParams({
    part: "snippet,contentDetails",
    id: candidates.map(({ videoId }) => videoId).join(","),
    key: apiKey,
  });
  try {
    const response = await http(`https://www.googleapis.com/youtube/v3/videos?${params}`, { signal });
    if (!response.ok) return null;
    const body = await response.json();
    if (!isRecord(body) || !Array.isArray(body.items)) return null;
    const byId = new Map(candidates.map((candidate) => [candidate.videoId, candidate]));
    for (const item of body.items) {
      if (!isRecord(item) || typeof item.id !== "string" || !VIDEO_ID_PATTERN.test(item.id)) continue;
      const original = byId.get(item.id);
      if (!original) continue;
      const snippet = isRecord(item.snippet) ? item.snippet : {};
      const details = isRecord(item.contentDetails) ? item.contentDetails : {};
      byId.set(item.id, {
        ...original,
        categoryId: typeof snippet.categoryId === "string" ? snippet.categoryId : undefined,
        licensedContent: typeof details.licensedContent === "boolean" ? details.licensedContent : undefined,
        durationSeconds: typeof details.duration === "string" ? parseIsoDuration(details.duration) : undefined,
      });
    }
    return byId;
  } catch {
    return null;
  }
}

function equalTokenSets(left: string, right: string): boolean {
  const meaningfulTokens = (value: string) => value.split(" ").filter((token) => token && token !== "x");
  const a = new Set(meaningfulTokens(left));
  const b = new Set(meaningfulTokens(right));
  return a.size === b.size && [...a].every((token) => b.has(token));
}

function channelMatchesTitleArtist(rawTitle: string, normalizedChannel: string): boolean {
  const titlePrefix = rawTitle.split(/\s[-–—]\s/u, 1)[0] ?? "";
  const artist = normalize(titlePrefix.split(/\s+x\s+|,|&/iu, 1)[0] ?? "");
  return artist.length >= 4 && artist.split(" ").every((token) => normalizedChannel.includes(token));
}

function parseIsoDuration(value: string): number | undefined {
  const match = value.match(/^PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$/u);
  if (!match) return undefined;
  return Number(match[1] ?? 0) * 3_600 + Number(match[2] ?? 0) * 60 + Number(match[3] ?? 0);
}

function tokenSimilarity(left: string, right: string): number {
  const expected = new Set(left.split(" ").filter(Boolean));
  const actual = new Set(right.split(" ").filter(Boolean));
  if (!expected.size) return 0;
  let matching = 0;
  for (const token of expected) if (actual.has(token)) matching++;
  return matching / expected.size;
}

const normalize = (value: string): string => value
  .normalize("NFD")
  .replace(/[\u0300-\u036f]/g, "")
  .toLocaleLowerCase("es")
  .replace(/[^a-z0-9]+/g, " ")
  .trim()
  .replace(/\s+/g, " ");

const decodeEntities = (value: string): string => value
  .replace(/&amp;/g, "&")
  .replace(/&#39;|&apos;/g, "'")
  .replace(/&quot;/g, '"')
  .replace(/&lt;/g, "<")
  .replace(/&gt;/g, ">");

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === "object" && value !== null;

export const isValidYouTubeVideoId = (value: string): boolean => VIDEO_ID_PATTERN.test(value);
