import type { WebSearchDecision } from "./WebSearchModels.js";

const EXPLICIT = /^(?:cadria[,:]?\s*)?(?:busca(?:me)?|investiga|averigua)(?:\s+(?:en\s+)?(?:internet|la\s+web))?(?:\s+(?:informaci[oó]n\s+(?:actual\s+)?sobre|sobre))?\s+(.+)$/iu;
const NEWS = /\b(noticias?|qu[eé]\s+pas[oó]|[uú]ltimas?\s+noticias?|actualidad)\b/iu;
const CURRENT = /\b(hoy|ayer|ahora|actual(?:es|mente)?|reciente(?:s|mente)?|[uú]ltim[oa]s?|esta\s+(?:semana|mañana|tarde)|este\s+mes|precio\s+(?:de|actual)|cotizaci[oó]n|marcador|resultado\s+(?:de|del)|qui[eé]n\s+gan[oó]|clima|acaba\s+de|ya\s+sali[oó]|sigue\s+disponible|nueva\s+(?:versi[oó]n|temporada)|cu[aá]ndo\s+sale)\b/iu;
const QUESTION = /^(?:cadria[,:]?\s*)?(?:qu[eé]|cu[aá]l|cu[aá]nto|cu[aá]ndo|qui[eé]n|c[oó]mo|d[oó]nde|est[aá]|hay)(?:\s|$)/iu;
const STRONG_CURRENT = /(acaba\s+de|ya\s+sali[oó]|sigue\s+disponible)/iu;
const NEARBY = /(cerca\s+de\s+m[ií]|cercan[oa]s?|a\s+mi\s+alrededor)/iu;

export function isExplicitWebSearch(message: string): boolean { return EXPLICIT.test(message.trim()); }

export function routeWebSearch(message: string): WebSearchDecision | null {
  const text = message.trim()
    .replace(/^[¿¡]+/, "")
    .replace(/^((?:cadria[,:]?\s*)?)[¿¡]+/iu, "$1");
  const explicit = EXPLICIT.exec(text);
  if (explicit) return decision(explicit[1], NEWS.test(text), NEARBY.test(text));
  if (NEWS.test(text) || (CURRENT.test(text) && (QUESTION.test(text) || STRONG_CURRENT.test(text)))) {
    return decision(text.replace(/^(?:cadria[,:]?\s*)/iu, ""), NEWS.test(text), NEARBY.test(text));
  }
  return null;
}

function decision(query: string, news: boolean, needsLocation: boolean): WebSearchDecision {
  return { query: query.trim().slice(0, 200), topic: news ? "NEWS" : "GENERAL", needsLocation };
}
