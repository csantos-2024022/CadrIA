import { routeWebSearch } from "../src/web/WebSearchRouter.js";

describe("WebSearchRouter", () => {
  test.each([
    ["busca en internet volcanes de Guatemala", "volcanes de Guatemala"],
    ["CadrIA, investiga sobre energía solar", "energía solar"],
    ["averigua información actual sobre Android 15", "Android 15"],
  ])("fuerza búsqueda explícita: %s", (input, query) => expect(routeWebSearch(input)?.query).toBe(query));

  test("clasifica noticias", () => expect(routeWebSearch("qué noticias hay hoy")?.topic).toBe("NEWS"));
  test("detecta preguntas temporales conservadoras", () => expect(routeWebSearch("cuál es el precio actual del bitcoin")).not.toBeNull());
  test.each(["cuándo sale la nueva temporada", "está abierto hoy", "ya salió la nueva versión"])("detecta actualidad: %s", input => {
    expect(routeWebSearch(input)).not.toBeNull();
  });
  test.each(["explica la fotosíntesis", "qué es Kotlin", "enciende la linterna"])("no busca conocimiento estable/local: %s", input => {
    expect(routeWebSearch(input)).toBeNull();
  });
  test("pide ubicación para búsquedas cercanas", () => expect(routeWebSearch("busca farmacias cerca de mí")?.needsLocation).toBe(true));
});
