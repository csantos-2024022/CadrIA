import { describe, expect, it, jest } from "@jest/globals";
import { MemoryInteractionContext } from "../src/memory/MemoryInteractionContext.js";

describe("MemoryInteractionContext", () => {
  it("exige confirmación fuerte para borrar todo", async () => {
    const service = { deleteAll: jest.fn(async () => 3), saveDraft: jest.fn(async () => ({}) as never) };
    const context = new MemoryInteractionContext(service, { reject: jest.fn() });
    context.beginDeleteAll("confirmar");
    expect(await context.handle("sí")).toMatchObject({ awaitingFollowUp: true });
    expect(service.deleteAll).not.toHaveBeenCalled();
    expect(await context.handle("sí, borra todo")).toMatchObject({ awaitingFollowUp: false });
    expect(service.deleteAll).toHaveBeenCalledTimes(1);
  });

  it("solo guarda una sugerencia después de confirmación", async () => {
    const service = { deleteAll: jest.fn(async () => 0), saveDraft: jest.fn(async () => ({}) as never) };
    const context = new MemoryInteractionContext(service, { reject: jest.fn() });
    const draft = { key: "música", normalizedKey: "musica", value: "jazz", category: "preference" as const };
    context.beginSuggestion(draft, "¿Lo recuerdo?");
    expect(service.saveDraft).not.toHaveBeenCalled();
    await context.handle("sí");
    expect(service.saveDraft).toHaveBeenCalledWith(draft);
  });
});
