import { normalizeSpanish } from "../agent/spanishNormalizer.js";
import {
  MAX_MEMORY_KEY_LENGTH, MAX_MEMORY_VALUE_LENGTH,
  type MemoryCategory, type MemoryCommand, type MemoryDraft,
} from "./MemoryModels.js";

export function parseMemoryCommand(rawMessage: string): MemoryCommand | null {
  const message = rawMessage.trim().replace(/^[¿¡\s]+/u, "").replace(/[.!?]+$/u, "").trim();
  const save = message.match(/^(?:cadria[,:]?\s*)?(?:recuerda(?:\s+que)?|quiero\s+que\s+recuerdes(?:\s+que)?|guarda(?:\s+que)?|acu[eé]rdate\s+de(?:\s+que)?)\s+(.+)$/iu);
  if (save) return parseDraft(save[1]);

  const explicitPreference = message.match(/^(?:cadria[,:]?\s*)?(?:ahora\s+)?prefiero\s+(.+)$/iu);
  if (explicitPreference) return parseDraft(`prefiero ${explicitPreference[1]}`);

  const update = message.match(/^(?:cadria[,:]?\s*)?cambia\s+(?:ahora\s+)?(.+?)\s+a\s+(.+)$/iu);
  if (update) return commandFromParts(update[1], update[2], "general");

  if (/^(?:cadria[,:]?\s*)?(?:borra\s+toda\s+mi\s+memoria|olvida\s+todo\s+lo\s+que\s+recuerdas\s+de\s+mi)$/iu.test(message)) {
    return { type: "DELETE_ALL_REQUEST" };
  }
  if (/^(?:cadria[,:]?\s*)?qu[eé]\s+recuerdas\s+de\s+m[ií]$/iu.test(message)) return { type: "LIST" };

  const deletion = matchSubject(message, [
    /^(?:cadria[,:]?\s*)?olvida\s+(.+)$/iu,
    /^(?:cadria[,:]?\s*)?borra\s+lo\s+que\s+recuerdas\s+sobre\s+(.+)$/iu,
    /^(?:cadria[,:]?\s*)?ya\s+no\s+recuerdes\s+(.+)$/iu,
  ]);
  if (deletion) return queryCommand("DELETE", deletion);

  const query = matchSubject(message, [
    /^(?:cadria[,:]?\s*)?qu[eé]\s+recuerdas\s+(?:sobre|de)\s+(.+)$/iu,
    /^(?:cadria[,:]?\s*)?qu[eé]\s+tengo\s+guardado\s+sobre\s+(.+)$/iu,
    /^(?:cadria[,:]?\s*)?cu[aá]l\s+es\s+(?:mi|mis)\s+(.+)$/iu,
    /^(?:cadria[,:]?\s*)?c[oó]mo\s+se\s+llama\s+(?:mi|mis|el|la)\s+(.+)$/iu,
    /^(?:cadria[,:]?\s*)?qu[eé]\s+(aplicaci[oó]n\s+de\s+m[uú]sica)\s+prefiero$/iu,
  ]);
  if (/^(?:cadria[,:]?\s*)?(?:c[oó]mo\s+me\s+llamo|cu[aá]l\s+es\s+mi\s+nombre|qu[eé]\s+nombre\s+tienes\s+guardado)$/iu.test(message)) {
    return queryCommand("QUERY", "nombre preferido");
  }
  return query ? queryCommand("QUERY", query) : null;
}

function parseDraft(rawFact: string): MemoryCommand | null {
  const fact = rawFact.replace(/^ahora\s+/iu, "").trim();
  const profile = parseProfileFact(fact);
  if (profile) return profile;
  let match = fact.match(/^(?:mi\s+)?(.+?)\s+es\s+(?:el|la)?\s*(.+)$/iu);
  if (match) return commandFromParts(match[1], match[2], "general");

  match = fact.match(/^(?:mi|el|la)\s+(.+?)\s+se\s+llama\s+(.+)$/iu);
  if (match) return commandFromParts(match[1], match[2], classifySubject(match[1]));

  match = fact.match(/^prefiero\s+(.+)$/iu);
  if (match) {
    const value = match[1].trim();
    const normalized = normalizeSpanish(value);
    const key = normalized === "youtube music" || normalized === "spotify" ? "aplicación de música" : value;
    return commandFromParts(key, value, "preference");
  }

  match = fact.match(/^me\s+gusta(?:n)?\s+(.+)$/iu);
  if (match) {
    const preference = match[1].trim();
    const key = looksLikeProperName(preference) ? "artista preferido" : preference;
    return commandFromParts(key, preference, "preference");
  }
  return null;
}

// Stable keys make equivalent explicit statements upsert the same Memory V1 record.
function parseProfileFact(fact: string): MemoryCommand | null {
  const patterns: [RegExp, string, MemoryCategory][] = [
    [/^(?:me llamo|mi nombre es|puedes llamarme|ll[aá]mame|mi nombre preferido es)\s+(.+)$/iu, "nombre preferido", "person"],
    [/^mi aplicaci[oó]n de m[uú]sica (?:favorita|preferida) es\s+(.+)$/iu, "aplicación de música", "preference"],
    [/^prefiero\s+(respuestas?\s+.+)$/iu, "preferencias de respuesta", "preference"],
    [/^mi proyecto principal (?:se llama|es)\s+(.+)$/iu, "proyecto principal", "project"],
  ];
  for (const [pattern, key, category] of patterns) {
    const match = fact.match(pattern);
    if (match) return commandFromParts(key, match[1], category);
  }
  return null;
}

function classifySubject(subject: string): MemoryCategory {
  const normalized = normalizeSpanish(subject);
  if (/\b(?:perro|perra|gato|gata|mascota)\b/u.test(normalized)) return "pet";
  if (/\b(?:proyecto|aplicacion|app)\b/u.test(normalized)) return "project";
  if (/\b(?:persona|amigo|amiga|pareja|esposo|esposa)\b/u.test(normalized)) return "person";
  if (/\b(?:lugar|direccion|casa|trabajo|oficina)\b/u.test(normalized)) return "place";
  return "general";
}

function looksLikeProperName(value: string): boolean {
  const words = value.split(/\s+/u);
  return words.length <= 4 && words.every((word) => /^\p{Lu}[\p{L}\p{M}'’-]*$/u.test(word));
}

function commandFromParts(rawKey: string, rawValue: string, category: MemoryCategory): MemoryCommand | null {
  const key = cleanSubject(rawKey);
  const value = rawValue.trim();
  const normalizedKey = normalizeMemoryKey(key);
  const profileCategories: Record<string, MemoryCategory> = {
    "nombre preferido": "person", "aplicacion musica": "preference",
    "preferencias respuesta": "preference", "proyecto principal": "project",
  };
  category = profileCategories[normalizedKey] ?? category;
  if (!key || !value || !normalizedKey || key.length > MAX_MEMORY_KEY_LENGTH || value.length > MAX_MEMORY_VALUE_LENGTH) return null;
  const draft: MemoryDraft = { key, normalizedKey, value, category };
  return { type: "SAVE", draft };
}

function queryCommand(type: "QUERY" | "DELETE", rawQuery: string): MemoryCommand | null {
  const query = cleanSubject(rawQuery);
  const normalizedQuery = normalizeMemoryKey(query);
  return query && normalizedQuery && query.length <= MAX_MEMORY_KEY_LENGTH ? { type, query, normalizedQuery } : null;
}

function matchSubject(message: string, patterns: RegExp[]): string | null {
  for (const pattern of patterns) {
    const match = message.match(pattern);
    if (match?.[1]) return match[1].trim();
  }
  return null;
}

function cleanSubject(value: string): string {
  return value.trim().replace(/^(?:ahora\s+)?(?:mi|mis|el|la|los|las)\s+/iu, "").trim();
}

export function normalizeMemoryKey(value: string): string {
  return normalizeSpanish(cleanSubject(value)).replace(/\b(?:que|sobre|del|de|lo)\b/gu, " ").replace(/\s+/g, " ").trim();
}

export function isExplicitMemoryIntent(value: string): boolean {
  return /^(?:[¿¡]\s*)?(?:cadria[,:]?\s*)?(?:recuerda|quiero\s+que\s+recuerdes|guarda|acu[eé]rdate|olvida|borra\s+lo\s+que\s+recuerdas|ya\s+no\s+recuerdes|qu[eé]\s+recuerdas|qu[eé]\s+tengo\s+guardado)/iu.test(value.trim());
}
