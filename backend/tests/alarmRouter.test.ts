import { describe, expect, it } from "@jest/globals";
import { tryLocalRoute } from "../src/agent/localRouter.js";

describe("enrutado local de alarmas", () => {
  it.each([
    ["pon una alarma a las 7", { type: "SET_ALARM", hour: 7, minute: 0 }],
    ["pon una alarma a las 7:30", { type: "SET_ALARM", hour: 7, minute: 30 }],
    ["alarma mañana a las 6", { type: "SET_ALARM", hour: 6, minute: 0, dayOffset: 1 }],
    ["despiértame mañana a las 8", { type: "SET_ALARM", hour: 8, minute: 0, dayOffset: 1 }],
    ["pon una alarma mañana a las siete y media", { type: "SET_ALARM", hour: 7, minute: 30, dayOffset: 1 }],
    ["alarma a las 6:15 pm", { type: "SET_ALARM", hour: 18, minute: 15 }],
    ["alarma a las 6:15 p. m.", { type: "SET_ALARM", hour: 18, minute: 15 }],
    ["alarma a las 18:30", { type: "SET_ALARM", hour: 18, minute: 30 }],
  ])("interpreta %s", async (command, action) => {
    const result = await tryLocalRoute(command);
    expect(result.handled).toBe(true);
    expect(result.action).toEqual(action);
  });

  it("no inventa una hora cuando falta", async () => {
    const result = await tryLocalRoute("pon una alarma");
    expect(result.handled).toBe(true);
    expect(result.action).toBeUndefined();
    expect(result.reply).toContain("hora");
  });
});

describe("enrutado local de temporizadores", () => {
  it.each([
    ["temporizador de 20 minutos", 1_200],
    ["pon 30 segundos", 30],
    ["temporizador de una hora", 3_600],
    ["cuenta 5 minutos", 300],
    ["temporizador de 1 hora y 20 minutos", 4_800],
  ])("interpreta %s", async (command, durationSeconds) => {
    const result = await tryLocalRoute(command);
    expect(result.handled).toBe(true);
    expect(result.action).toEqual({ type: "SET_TIMER", durationSeconds });
  });

  it("pide duración cuando falta", async () => {
    const result = await tryLocalRoute("pon un temporizador");
    expect(result.handled).toBe(true);
    expect(result.action).toBeUndefined();
  });

  it("no interpreta una orden musical como temporizador", async () => {
    expect(await tryLocalRoute("pon música tranquila")).toMatchObject({
      handled: true,
      action: { type: "MEDIA_SEARCH_AND_PLAY", query: "música tranquila" },
    });
  });

  it("rechaza una duración clara fuera del rango sin usar Gemini", async () => {
    const result = await tryLocalRoute("pon 25 horas");
    expect(result.handled).toBe(true);
    expect(result.action).toBeUndefined();
  });
});
