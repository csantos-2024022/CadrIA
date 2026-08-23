import type { MemoryRecord } from "./MemoryModels.js";

export interface MemoryRetriever {
  retrieve(query: string, limit?: number): Promise<MemoryRecord[]>;
}

export type MemoryRetrievalDiagnostics = {
  attempted: true;
  candidates: number;
  selected: number;
  durationMs: number;
  failed: boolean;
};
