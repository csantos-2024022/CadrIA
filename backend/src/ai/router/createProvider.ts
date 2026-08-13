import type { AIProvider } from "../providers/AIProvider.js";
import { GeminiProvider } from "../providers/GeminiProvider.js";
import { AnthropicProvider } from "../providers/AnthropicProvider.js";

/**
 * Selecciona el proveedor activo según AI_PROVIDER en .env.
 * Este es el único lugar del sistema que sabe qué proveedores existen;
 * el agente y las rutas solo conocen la interfaz AIProvider.
 */
export function createProvider(): AIProvider {
  const selected = (process.env.AI_PROVIDER ?? "gemini").toLowerCase();

  switch (selected) {
    case "gemini":
      return new GeminiProvider(process.env.GEMINI_API_KEY ?? "");
    case "anthropic":
      return new AnthropicProvider(process.env.ANTHROPIC_API_KEY ?? "");
    default:
      throw new Error(
        `AI_PROVIDER="${selected}" no reconocido. Usa "gemini" o "anthropic".`
      );
  }
}
