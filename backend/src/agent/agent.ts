import type { AIProvider, AIMessage } from "../ai/providers/AIProvider.js";
import { toolDefinitions, executeTool } from "../tools/registry.js";
import { tryLocalRoute } from "./localRouter.js";
import { semanticActionTool, validateSemanticAction } from "./semanticAction.js";
import { YouTubeMusicResolver, type YouTubeResolver } from "../media/youtube/YouTubeMusicResolver.js";
import { MusicClarificationContext } from "../media/youtube/MusicClarificationContext.js";
import { MemoryService } from "../memory/MemoryService.js";
import type { MemoryRetriever } from "../memory/MemoryRetriever.js";
import { DeterministicMemoryRetriever } from "../memory/DeterministicMemoryRetriever.js";
import { formatMemoryContext } from "../memory/MemoryContextFormatter.js";
import { MemorySuggestionEngine } from "../memory/MemorySuggestionEngine.js";
import { MemoryInteractionContext } from "../memory/MemoryInteractionContext.js";
import { isExplicitWebSearch, routeWebSearch } from "../web/WebSearchRouter.js";
import { WebSearchService, type WebSearchCapability } from "../web/WebSearchService.js";
import { formatWebContext } from "../web/WebSearchContextFormatter.js";
import type { WebSearchDecision, WebSource } from "../web/WebSearchModels.js";
import { resolveSafeMemoryPreference } from "../memory/SafeMemoryPreferenceResolver.js";
import { MemoryConversationContext } from "../memory/MemoryConversationContext.js";
import { InteractionContext } from "../conversation/InteractionContext.js";
import { MusicRecommendationContext, presentMusicRecommendationsTool } from "../media/youtube/MusicRecommendationContext.js";
import { normalizeSpanish } from "./spanishNormalizer.js";

const SYSTEM_PROMPT = `Eres CadrIA, un asistente personal para Android.
Respondes de forma breve, clara y natural, como en una conversación hablada.
Usa las Tools disponibles cuando la pregunta lo requiera; no inventes datos
que una Tool podría darte con certeza (hora, batería, notificaciones, etc).
El router local ya se ejecutó. Usa proposeDeviceAction solo si hay una intención
Android permitida y parámetros explícitos. No elijas contactos ambiguos ni
inventes destinatarios. Para conversación normal o frases ambiguas usa UNKNOWN
y responde de forma conversacional después del resultado de la Tool.
Puedes proponer WEB_SEARCH solo cuando una pregunta no detectada localmente
necesite información actual; incluye únicamente una consulta mínima y pública.
Prioridad de información: petición actual, datos actuales de Tools/APIs,
contexto vigente, recuerdos relevantes y finalmente conocimiento general.
Para comandos y consultas directas responde en una o dos frases, sin adornos ni
preguntas genéricas. Para conversación abierta responde de forma natural, cercana
y sobria. Recomienda ayuda solo si es concreta y útil. Recomendar nunca autoriza
ejecutar una acción: no llames, envíes, navegues, borres, programes ni modifiques
nada sin petición o confirmación explícita. Para recomendar canciones concretas
usa siempre presentMusicRecommendations con título y artista; no escribas una
lista de canciones solo como prosa. No repitas el nombre del usuario ni
termines cada respuesta con una oferta de ayuda.`;

/**
 * Límite de rondas de Tool Calling en un mismo turno. Es una salvaguarda:
 * si un modelo entrara en un ciclo pidiendo Tools sin avanzar, esto corta
 * la ejecución en vez de dejarla correr indefinidamente (ver sección 11
 * del documento: control de acciones, límites explícitos).
 */
const MAX_TOOL_ROUNDS = 5;

/**
 * Ciclo del agente (ver sección 8 del documento): el modelo decide si
 * responde directo o pide una o varias Tools; nosotros las ejecutamos y
 * le devolvemos el resultado en el formato nativo del proveedor, hasta
 * que el modelo dé una respuesta final en texto.
 */

export type AgentResult = {
  reply: string;
  sources?: WebSource[];
  awaitingFollowUp?: boolean;
  context?: {
    domain: string;
    options: Array<{ id: string; label: string; detail?: string; type?: string }>;
    selected?: { id: string; label: string; detail?: string; type?: string };
  };
  action?: {
    type: string;
    target?: string;
    query?: string;
    number?: string;
    phoneLabel?: string;
    hour?: number;
    minute?: number;
    dayOffset?: number;
    durationSeconds?: number;
    label?: string;
    videoId?: string;
    text?: string;
    triggerAt?: string;
  };
};

let defaultYouTubeResolver: YouTubeResolver | undefined;
let defaultMemoryService: MemoryService | undefined;
let defaultWebSearchService: WebSearchService | undefined;
const musicContexts = new WeakMap<YouTubeResolver, MusicClarificationContext>();
const memoryInteractions = new WeakMap<MemoryService, {
  suggestions: MemorySuggestionEngine;
  context: MemoryInteractionContext;
}>();
const memoryConversationContexts = new WeakMap<MemoryService, MemoryConversationContext>();
const sharedInteractionContext = new InteractionContext();
const sharedRecommendationContext = new MusicRecommendationContext(sharedInteractionContext);


export async function runAgent(
  provider: AIProvider,
  userMessage: string,
  dependencies: {
    youtubeResolver?: YouTubeResolver;
    musicContext?: MusicClarificationContext;
    memoryService?: MemoryService;
    memoryRetriever?: MemoryRetriever;
    memorySuggestionEngine?: MemorySuggestionEngine;
    memoryInteractionContext?: MemoryInteractionContext;
    webSearchService?: WebSearchCapability;
    interactionContext?: InteractionContext;
    recommendationContext?: MusicRecommendationContext;
  } = {},
): Promise<AgentResult> {
  const interactionContext = dependencies.interactionContext ?? sharedInteractionContext;
  const normalizedTurn = normalizeSpanish(userMessage);
  if (isConversationEnding(normalizedTurn)) {
    interactionContext.clearConversation();
    return { reply: "Listo." };
  }
  const memoryService = dependencies.memoryService ?? (defaultMemoryService ??= new MemoryService());
  let memoryConversationContext = memoryConversationContexts.get(memoryService);
  if (!memoryConversationContext) {
    memoryConversationContext = new MemoryConversationContext();
    memoryConversationContexts.set(memoryService, memoryConversationContext);
  }
  const explicitConversationReference = memoryConversationContext.observe(userMessage);
  let interaction = memoryInteractions.get(memoryService);
  const suggestionEngine = dependencies.memorySuggestionEngine ?? interaction?.suggestions ??
    new MemorySuggestionEngine(memoryService);
  const memoryInteractionContext = dependencies.memoryInteractionContext ?? interaction?.context ??
    new MemoryInteractionContext(memoryService, suggestionEngine);
  if (!interaction) {
    interaction = { suggestions: suggestionEngine, context: memoryInteractionContext };
    memoryInteractions.set(memoryService, interaction);
  }
  const pendingMemoryInteraction = await memoryInteractionContext.handle(userMessage);
  if (pendingMemoryInteraction) return pendingMemoryInteraction;
  const memoryResult = await memoryService.route(userMessage);
  if (memoryResult.handled) {
    if (memoryResult.memory) memoryConversationContext.remember(memoryResult.memory);
    const reply = memoryResult.reply ?? "No pude procesar ese recuerdo.";
    return memoryResult.confirmation?.type === "DELETE_ALL"
      ? memoryInteractionContext.beginDeleteAll(reply)
      : { reply };
  }
  const safePreference = await resolveSafeMemoryPreference(memoryService, userMessage);
  if (safePreference) return safePreference;

  const resolver = dependencies.youtubeResolver ??
    (defaultYouTubeResolver ??= new YouTubeMusicResolver());
  let musicContext = dependencies.musicContext ?? musicContexts.get(resolver);
  if (!musicContext) {
    musicContext = new MusicClarificationContext(resolver);
    musicContexts.set(resolver, musicContext);
  }
  const clarification = musicContext.handle(userMessage);
  if (clarification) return clarification;
  const recommendationContext = dependencies.recommendationContext ??
    (interactionContext === sharedInteractionContext
      ? sharedRecommendationContext
      : new MusicRecommendationContext(interactionContext));
  const recommendationFollowUp = recommendationContext.resolve(userMessage);
  if (recommendationFollowUp?.result) {
    const result = recommendationFollowUp.result;
    if (result.action?.type === "MEDIA_SEARCH_AND_PLAY" && result.action.query) {
      const resolution = await resolver.resolve(result.action.query);
      if (resolution.status === "RESOLVED") return { ...result, action: { ...result.action, videoId: resolution.videoId } };
      if (resolution.status === "NEEDS_CONFIRMATION") return { ...musicContext.begin(resolution.query, resolution.candidates), context: result.context };
    }
    return result;
  }
  const contextualUserMessage = recommendationFollowUp?.contextualPrompt ?? userMessage;
  const generalFollowUp = resolveGeneralFollowUp(userMessage, interactionContext);
  if (generalFollowUp?.action) return { reply: "Abriendo el resultado.", action: generalFollowUp.action };
  if (generalFollowUp?.web) return performWebSearch(provider, generalFollowUp.web, interactionContext, dependencies.webSearchService);
  // Las búsquedas web explícitas deben preceder al router multimedia, cuyo
  // vocabulario también incluye "busca". Las inferidas siguen detrás de las
  // funciones locales para que hora, batería, etc. nunca usen Internet.
  const explicitWebDecision = isExplicitWebSearch(userMessage) ? routeWebSearch(userMessage) : null;
  if (explicitWebDecision) {
    if (explicitWebDecision.needsLocation) return { reply: "¿En qué ciudad o zona quieres que busque?" };
    return performWebSearch(provider, explicitWebDecision, interactionContext, dependencies.webSearchService);
  }
  // ─────────────────────────────────────────────
  // 1. Intentar resolver localmente
  // ─────────────────────────────────────────────

  const localResult = await tryLocalRoute(userMessage);

if (localResult.handled && localResult.reply) {
  const action = localResult.action;
  if (action?.type === "MEDIA_SEARCH_AND_PLAY" && action.query) {
    const resolution = await resolver.resolve(action.query);
    if (resolution.status === "RESOLVED") {
      return {
        reply: `Abriendo ${action.query} en YouTube Music.`,
        action: { ...action, videoId: resolution.videoId },
      };
    }
    if (resolution.status === "NEEDS_CONFIRMATION") {
      return musicContext.begin(resolution.query, resolution.candidates);
    }
  }
  return {
    reply: localResult.reply,
    action,
    awaitingFollowUp: localResult.awaitingFollowUp,
  };
}

  const webDecision = routeWebSearch(userMessage);
  if (webDecision) {
    if (webDecision.needsLocation) return { reply: "¿En qué ciudad o zona quieres que busque?" };
    return performWebSearch(provider, webDecision, interactionContext, dependencies.webSearchService);
  }

  const suggestion = dependencies.memorySuggestionEngine || process.env.DATABASE_URL
    ? await suggestionEngine.suggest(userMessage).catch(() => null)
    : null;
  if (suggestion) return memoryInteractionContext.beginSuggestion(suggestion.draft, suggestion.prompt);

  // ─────────────────────────────────────────────
  // 2. Si no es un comando local, usar IA
  // ─────────────────────────────────────────────

  const memoryRetriever = dependencies.memoryRetriever ??
    (process.env.DATABASE_URL ? new DeterministicMemoryRetriever(memoryService) : undefined);
  const contextualMemories = memoryConversationContext.relevantMemory(userMessage);
  const relevantMemories = contextualMemories ?? (memoryRetriever
    ? await memoryRetriever.retrieve(userMessage, 5).catch(() => {
      console.debug("memory retrieval", { attempted: true, candidates: 0, selected: 0, durationMs: 0, failed: true });
      return [];
    })
    : []);
  if (!explicitConversationReference && relevantMemories.length === 1) {
    memoryConversationContext.remember(relevantMemories[0]);
  }
  const memoryContext = formatMemoryContext(relevantMemories);
  const conversationalReference = memoryConversationContext.prompt(userMessage);

  const history: AIMessage[] = shouldUseConversationHistory(normalizedTurn)
    ? interactionContext.conversationHistory().flatMap(turn => [
      { role: "user" as const, content: turn.user },
      { role: "assistant" as const, content: turn.assistant },
    ])
    : [];
  const messages: AIMessage[] = [...history, { role: "user", content: contextualUserMessage }];

  for (let round = 0; round < MAX_TOOL_ROUNDS; round++) {
    const response = await provider.complete({
      messages,
      systemPrompt: SYSTEM_PROMPT + memoryContext + conversationalReference,
      tools: [presentMusicRecommendationsTool, semanticActionTool, ...toolDefinitions],
    });

    if (response.stopReason !== "tool_use" || !response.toolCalls?.length) {
      const result = { reply: response.text ?? "(sin respuesta)" };
      interactionContext.rememberTurn(userMessage, result.reply);
      return result;
    }

    for (const call of response.toolCalls) {
      const recommendations = recommendationContext.begin(call);
      if (recommendations) return recommendations;
      const proposed = validateSemanticAction(call);
      if (proposed?.action?.type === "WEB_SEARCH" && proposed.action.query) {
        return performWebSearch(provider, { query: proposed.action.query, topic: "GENERAL" }, interactionContext, dependencies.webSearchService);
      }
      if (proposed) return proposed;
    }

    // Registramos el turno del asistente (lo que dijo + qué Tools pidió).
    messages.push({
      role: "assistant",
      content: response.text,
      toolCalls: response.toolCalls,
    });

    // Ejecutamos cada Tool solicitada y devolvemos el resultado en formato
    // tool_result nativo, no como texto plano.
    for (const call of response.toolCalls) {
      if (call.name === semanticActionTool.name) {
        messages.push({
          role: "tool_result", toolCallId: call.id, toolName: call.name,
          content: JSON.stringify({ accepted: false, reason: "UNKNOWN_OR_INVALID" }), isError: true,
        });
        continue;
      }
      try {
        const result = await executeTool(call.name, call.input);
        messages.push({
          role: "tool_result",
          toolCallId: call.id,
          toolName: call.name,
          content: JSON.stringify(result),
        });
      } catch (err) {
        messages.push({
          role: "tool_result",
          toolCallId: call.id,
          toolName: call.name,
          content: JSON.stringify({ error: (err as Error).message }),
          isError: true,
        });
      }
    }
  }

return {
  reply:
    "No pude completar la solicitud tras varios intentos con herramientas. Intenta reformular tu pregunta.",
};}

async function performWebSearch(
  provider: AIProvider,
  decision: WebSearchDecision,
  interactionContext: InteractionContext,
  injected?: WebSearchCapability,
): Promise<AgentResult> {
  const service = injected ?? (defaultWebSearchService ??= new WebSearchService());
  try {
    const response = await service.search({ query: decision.query, topic: decision.topic, maxResults: 5 });
    if (!response.results.length) return { reply: "No encontré fuentes suficientes para responder con seguridad." };
    const context = formatWebContext(response);
    interactionContext.set({
      domain: "WEB",
      topic: decision.query,
      recent: response.results.slice(0, 5).map(result => ({ id: result.url, label: result.title, detail: result.source })),
    });
    const synthesis = await provider.complete({
      messages: [{ role: "user", content: decision.query }],
      systemPrompt: SYSTEM_PROMPT + context.prompt,
      tools: [],
    });
    return {
      reply: synthesis.text?.trim() || "Encontré fuentes, pero no pude resumirlas en este momento.",
      sources: context.sources,
    };
  } catch {
    return { reply: "No pude consultar Internet en este momento. Intenta de nuevo más tarde." };
  }
}

function resolveGeneralFollowUp(message: string, interactionContext: InteractionContext): { web?: WebSearchDecision; action?: AgentResult["action"] } | null {
  const normalized = normalizeSpanish(message);
  const current = interactionContext.get("WEB");
  if (!current) return null;
  if (/^(?:busca mas sobre eso|investiga mas sobre eso|y despues|cuanto falta)$/u.test(normalized) && current.topic) {
    const prefix = normalized === "cuanto falta" ? "cuánto falta para " : "más información sobre ";
    return { web: { query: prefix + current.topic, topic: "GENERAL" } };
  }
  const ordinal = /^(?:abrelo|abre el primero|el primero)$/u.test(normalized) ? 0 : /^(?:abre el segundo|el segundo)$/u.test(normalized) ? 1 : null;
  if (ordinal != null) {
    const selected = interactionContext.select(ordinal);
    if (selected?.id.startsWith("https://")) return { action: { type: "OPEN_URL", target: selected.id } };
  }
  return null;
}

function isConversationEnding(message: string): boolean {
  return /^(?:gracias(?: cadria)?|eso es todo|listo|terminamos|puedes dejar de escuchar|deja de escuchar)$/u.test(message);
}

function shouldUseConversationHistory(message: string): boolean {
  return /^(?:y\b|entonces\b|pero\b|ademas\b|sobre eso\b|que dijiste\b|esa?\b|ese\b|eso\b|lo\b|mmm?\b)/u.test(message) ||
    /\b(?:eso|ese|esa|anterior|primero|segundo|entonces)\b/u.test(message);
}
