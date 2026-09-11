import { InteractionContext } from "../src/conversation/InteractionContext.js";

describe("InteractionContext", () => {
  test("keeps compact typed references and ordinal selection", () => {
    const context = new InteractionContext();
    context.set({ domain: "CALENDAR", recent: [{ id: "1", label: "Uno" }, { id: "2", label: "Dos" }] });
    expect(context.select(1)?.id).toBe("2");
    expect(context.get("CALENDAR")?.selected?.label).toBe("Dos");
  });
  test("expires without persistence", () => {
    let now = 0; const context = new InteractionContext(100, () => now);
    context.set({ domain: "WEB", recent: [], topic: "Android" }); now = 101;
    expect(context.get()).toBeUndefined();
  });
  test("domain mismatch is not guessed", () => {
    const context = new InteractionContext(); context.set({ domain: "NOTIFICATIONS", recent: [] });
    expect(context.get("CALENDAR")).toBeUndefined();
  });
  test("keeps at most four short conversational turns and expires them", () => {
    let now = 0; const context = new InteractionContext(1_000, () => now, 100);
    for (let index = 0; index < 6; index++) {
      context.rememberTurn(`usuario ${index}`, `respuesta ${index}`); now++;
    }
    expect(context.conversationHistory()).toHaveLength(4);
    expect(context.conversationHistory()[0].user).toBe("usuario 2");
    now = 200;
    expect(context.conversationHistory()).toEqual([]);
  });
  test("clears conversation without deleting typed action context", () => {
    const context = new InteractionContext();
    context.set({ domain: "WEB", topic: "Android", recent: [] });
    context.rememberTurn("hola", "hola");
    context.clearConversation();
    expect(context.conversationHistory()).toEqual([]);
    expect(context.get("WEB")?.topic).toBe("Android");
  });
});
