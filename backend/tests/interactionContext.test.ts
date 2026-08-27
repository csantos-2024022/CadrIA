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
});
