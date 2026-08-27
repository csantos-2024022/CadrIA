import { describe, expect, it } from "@jest/globals";
import { tryLocalRoute } from "../src/agent/localRouter.js";

describe("lenguaje natural local", () => {
  it.each([
    ["pon pausa", "MEDIA_PAUSE"], ["para la música un momento", "MEDIA_PAUSE"],
    ["sigue con la música", "MEDIA_PLAY"], ["continúa lo que estaba escuchando", "MEDIA_PLAY"],
    ["préndeme la luz", "TORCH_ON"], ["apaga la luz", "TORCH_OFF"],
  ])("interpreta %s", async (phrase, intent) => {
    expect((await tryLocalRoute(phrase)).action?.type).toBe(intent);
  });

  it.each([
    ["avísame en diez minutos", 600], ["ponme diez minutos", 600],
    ["dame media hora", 1800], ["dame un minuto", 60],
    ["temporizador de un cuarto de hora", 900], ["ponme una hora y media", 5400],
    ["dame 90 segundos", 90], ["ponme dos horas", 7200],
  ])("convierte %s localmente", async (phrase, seconds) => {
    expect((await tryLocalRoute(phrase)).action).toEqual({ type: "SET_TIMER", durationSeconds: seconds });
  });

  it.each(["llama a mi mamá", "llámale a mamá", "márcale a mamá", "quiero hablar con mamá"])(
    "enruta contacto sin decidir la coincidencia: %s", async (phrase) => {
      const action = (await tryLocalRoute(phrase)).action;
      expect(action?.type).toBe("CALL_CONTACT");
      expect(action?.query).toContain("mamá");
    },
  );

  it("intercepta pronombres sin referente sin ejecutar ni delegar a Gemini", async () => {
    const result = await tryLocalRoute("llámalo");
    expect(result.handled).toBe(true);
    expect(result.action).toBeUndefined();
    expect(result.reply).toContain("dispositivo");
  });
});
