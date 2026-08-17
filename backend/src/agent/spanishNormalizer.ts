export function normalizeSpanish(text: string): string {
  return text.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "")
    .replace(/[¿?¡!.,;]+/g, " ").replace(/\s+/g, " ").trim()
    .replace(/\ba m\b/g, "am").replace(/\bp m\b/g, "pm");
}

export function stripPoliteness(text: string): string {
  return normalizeSpanish(text).replace(/^(?:por favor|puedes|podrias)\s+/u, "");
}
