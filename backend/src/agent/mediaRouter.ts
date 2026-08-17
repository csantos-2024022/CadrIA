export type MediaRouteResult = {
  handled: true;
  reply: string;
  action: { type: string };
};

export function routeMediaControl(userMessage: string): MediaRouteResult | null {
  const message = normalizeSpanish(userMessage);

  const routes: Array<{ phrases: string[]; type: string; reply: string }> = [
    {
      phrases: ["pausa", "pon pausa", "pausa la musica", "para la musica", "para la musica un momento", "deten la musica", "deten la musica un momento"],
      type: "MEDIA_PAUSE",
      reply: "Pausando la música.",
    },
    {
      phrases: ["reanuda", "reanuda la musica", "continua la musica", "continua lo que estaba escuchando", "sigue con la musica", "pon la musica"],
      type: "MEDIA_PLAY",
      reply: "Continuando la música.",
    },
    {
      phrases: ["siguiente cancion", "siguiente", "pasa la cancion"],
      type: "MEDIA_NEXT",
      reply: "Cambiando a la siguiente canción.",
    },
    {
      phrases: ["cancion anterior", "anterior", "regresa la cancion"],
      type: "MEDIA_PREVIOUS",
      reply: "Volviendo a la canción anterior.",
    },
    {
      phrases: ["reproduce o pausa la musica", "pausa o reanuda la musica"],
      type: "MEDIA_PLAY_PAUSE",
      reply: "Controlando la reproducción.",
    },
  ];

  const route = routes.find(({ phrases }) => phrases.includes(message));
  return route ? { handled: true, reply: route.reply, action: { type: route.type } } : null;
}

import { normalizeSpanish } from "./spanishNormalizer.js";
