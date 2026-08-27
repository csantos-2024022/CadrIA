export type MediaRouteResult = {
  handled: true;
  reply: string;
  action: { type: string; query?: string };
};

export function routeMediaControl(userMessage: string): MediaRouteResult | null {
  const message = normalizeSpanish(userMessage);

  const routes: Array<{ phrases: string[]; type: string; reply: string }> = [
    {
      phrases: ["pausa", "pon pausa", "pausa la musica", "para la musica", "para la musica un momento", "deten la musica", "deten la musica un momento"],
      type: "MEDIA_PAUSE",
      reply: "Pausando la música.",
    },
    {
      phrases: ["reanuda", "reanuda la musica", "continua la musica", "continua lo que estaba escuchando", "sigue con la musica", "pon la musica", "pon musica", "reproduce musica"],
      type: "MEDIA_PLAY",
      reply: "Continuando la música.",
    },
    {
      phrases: ["siguiente cancion", "siguiente", "pasa la cancion"],
      type: "MEDIA_NEXT",
      reply: "Cambiando a la siguiente canción.",
    },
    {
      phrases: ["cancion anterior", "anterior", "regresa la cancion"],
      type: "MEDIA_PREVIOUS",
      reply: "Volviendo a la canción anterior.",
    },
    {
      phrases: ["reproduce o pausa la musica", "pausa o reanuda la musica"],
      type: "MEDIA_PLAY_PAUSE",
      reply: "Controlando la reproducción.",
    },
  ];

  const route = routes.find(({ phrases }) => phrases.includes(message));
  if (route) return { handled: true, reply: route.reply, action: { type: route.type } };

  const search = matchSearchCommand(userMessage);
  if (!search) return null;
  return {
    handled: true,
    reply: `Buscando ${search.query} en YouTube Music.`,
    action: { type: search.type, query: search.query },
  };
}

function matchSearchCommand(userMessage: string): { type: string; query: string } | null {
  const text = userMessage.trim().replace(/[.!?]+$/u, "").trim();
  const patterns: Array<{ regex: RegExp; type: string; prefix?: string }> = [
    { regex: /^busca(?:me)?\s+(.+?)(?:\s+en\s+youtube\s+m[uú]sic)?$/iu, type: "MEDIA_SEARCH" },
    { regex: /^(?:pon(?:me)?|reproduce)\s+m[uú]sica\s+de\s+(.+)$/iu, type: "MEDIA_PLAY_ARTIST" },
    { regex: /^quiero\s+(?:escuchar|o[ií]r)\s+a\s+(.+)$/iu, type: "MEDIA_PLAY_ARTIST" },
    { regex: /^(?:pon(?:me)?|reproduce)\s+(mi\s+playlist(?:\s+de|\s+para)?\s+.+)$/iu, type: "MEDIA_PLAY_PLAYLIST" },
    { regex: /^(?:pon(?:me)?|reproduce)\s+(?:la\s+canci[oó]n\s+)?(.+)$/iu, type: "MEDIA_SEARCH_AND_PLAY" },
    { regex: /^quiero\s+(?:escuchar|o[ií]r)\s+(.+)$/iu, type: "MEDIA_SEARCH_AND_PLAY" },
  ];

  for (const { regex, type } of patterns) {
    const query = text.match(regex)?.[1]?.trim();
    if (query && !isReservedNonMusicQuery(query)) return { type, query };
  }
  return null;
}

function isReservedNonMusicQuery(query: string): boolean {
  const normalized = normalizeSpanish(query);
  return /^(?:(?:un|una|el|la)\s+)?(?:alarma|temporizador|timer|linterna|luz|flash)(?:\s|$)/u.test(normalized) ||
    /^(?:pausa|la musica|musica|siguiente|cancion anterior)$/u.test(normalized);
}

import { normalizeSpanish } from "./spanishNormalizer.js";
