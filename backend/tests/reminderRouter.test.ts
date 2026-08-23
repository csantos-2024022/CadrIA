import { describe, expect, it } from "@jest/globals";
import { ReminderRouter } from "../src/agent/reminderRouter.js";
import { tryLocalRoute } from "../src/agent/localRouter.js";
import { runAgent } from "../src/agent/agent.js";
import { MockProvider } from "./mocks/MockProvider.js";

const fixedNow = new Date("2026-08-23T16:00:00.000Z"); // 10:00 Guatemala

describe("recordatorios locales", () => {
  it("crea un recordatorio relativo", () => {
    const result = new ReminderRouter(() => fixedNow).route("recuérdame en diez minutos sacar la ropa");
    expect(result?.action).toMatchObject({ type: "CREATE_REMINDER", text: "sacar la ropa" });
    expect(result?.action?.triggerAt).toBe("2026-08-23T16:10:00.000Z");
  });

  it("crea mañana a las 8", () => {
    const result = new ReminderRouter(() => fixedNow).route("recuérdame mañana a las 8 entregar el trabajo");
    expect(result?.action).toMatchObject({ type: "CREATE_REMINDER", text: "entregar el trabajo", triggerAt: "2026-08-24T14:00:00.000Z" });
  });

  it("pide hora y completa la aclaración", () => {
    const router = new ReminderRouter(() => fixedNow);
    expect(router.route("recuérdame mañana entregar el trabajo")).toMatchObject({ awaitingFollowUp: true });
    expect(router.route("a las 8 de la mañana")?.action).toMatchObject({ type: "CREATE_REMINDER", text: "entregar el trabajo" });
  });

  it("rechaza una hora pasada hoy", () => {
    const result = new ReminderRouter(() => fixedNow).route("recuérdame hoy a las 8 de la mañana desayunar");
    expect(result?.action).toBeUndefined(); expect(result?.reply).toContain("ya pasó");
  });

  it("lista y cancela", () => {
    const router = new ReminderRouter(() => fixedNow);
    expect(router.route("qué recordatorios tengo")?.action).toEqual({ type: "LIST_REMINDERS" });
    expect(router.route("cancela el recordatorio de comprar pan")?.action).toEqual({ type: "CANCEL_REMINDER", query: "comprar pan" });
  });

  it("una frase clara no llama Gemini", async () => {
    const provider = new MockProvider([]);
    const result = await runAgent(provider, "recuérdame en diez minutos sacar la ropa");
    expect(result.action?.type).toBe("CREATE_REMINDER"); expect(provider.calls).toHaveLength(0);
  });

  it("memoria explícita sigue en memoria", async () => {
    const result = await runAgent(new MockProvider([]), "recuerda que mi color favorito es morado");
    expect(result.action?.type).not.toBe("CREATE_REMINDER");
  });

  it("alarmas y temporizadores conservan sus rutas", async () => {
    expect((await tryLocalRoute("pon una alarma a las 18:30")).action?.type).toBe("SET_ALARM");
    expect((await tryLocalRoute("pon un temporizador de diez minutos")).action?.type).toBe("SET_TIMER");
  });
});
