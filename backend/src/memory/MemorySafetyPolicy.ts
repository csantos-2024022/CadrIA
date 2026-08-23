import type { MemoryDraft, MemoryRecord } from "./MemoryModels.js";

const SECRET_TERMS = /\b(?:contrasena|password|passcode|pin|token|api\s*key|clave\s+(?:api|privada|secreta)|credencial(?:es)?|cvv|cvc|cuenta\s+bancaria|documento\s+de\s+identificacion|dpi|pasaporte)\b/iu;
const CARD_NUMBER = /\b(?:\d[ -]*?){13,19}\b/u;

export class MemorySafetyPolicy {
  canStore(memory: MemoryDraft): boolean {
    return !isSensitive(`${memory.key} ${memory.value}`);
  }

  canShareWithProvider(memory: MemoryRecord): boolean {
    return !isSensitive(`${memory.key} ${memory.value}`);
  }
}

function isSensitive(value: string): boolean {
  const normalized = value.normalize("NFD").replace(/[\u0300-\u036f]/g, "");
  return SECRET_TERMS.test(normalized) || CARD_NUMBER.test(normalized);
}
