export const DEFAULT_MEMORY_SCOPE = "default-installation";
export const MAX_MEMORY_KEY_LENGTH = 120;
export const MAX_MEMORY_VALUE_LENGTH = 1_000;

export type MemoryCategory = "general" | "preference" | "person" | "pet" | "project" | "place" | "routine";

export type MemoryRecord = {
  id: number;
  scope: string;
  key: string;
  normalizedKey: string;
  value: string;
  category: MemoryCategory;
  createdAt: string;
  updatedAt: string;
};

export type MemoryDraft = Pick<MemoryRecord, "key" | "normalizedKey" | "value" | "category">;

export type MemoryCommand =
  | { type: "SAVE"; draft: MemoryDraft }
  | { type: "QUERY"; query: string; normalizedQuery: string }
  | { type: "DELETE"; query: string; normalizedQuery: string }
  | { type: "LIST" }
  | { type: "DELETE_ALL_REQUEST" };

export type MemoryRouteResult = {
  handled: boolean;
  reply?: string;
  confirmation?: { type: "DELETE_ALL" };
  memory?: MemoryRecord;
};

export type MemoryPublicDto = Pick<MemoryRecord, "id" | "key" | "value" | "category" | "updatedAt">;
