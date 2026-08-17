export type IntentSource = "LOCAL" | "GEMINI";
export type IntentDisposition = "LOCAL_HIGH_CONFIDENCE" | "NEEDS_CLARIFICATION" | "SEMANTIC_FALLBACK";

export type IntentResult = {
  disposition: IntentDisposition;
  intent?: string;
  source: IntentSource;
  confidence: number;
  parameters: Record<string, string | number | boolean | undefined>;
  requiresConfirmation: boolean;
  clarification?: string;
  originalText: string;
};
