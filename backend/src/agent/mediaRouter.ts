export type MediaRouteResult = {
  handled: true;
  reply: string;
  action: { type: string };
};

export function routeMediaControl(userMessage: string): MediaRouteResult | null {
  const message = normalize(userMessage);

  const routes: Array<{ phrases: string[]; type: string; reply: string }> = [
    {
      phrases: ["pausa", "pausa la musica", "deten la musica"],
      type: "MEDIA_PAUSE",
      reply: "Pausando la música.",
    },
    {
      phrases: ["reanuda", "reanuda la musica", "continua la musica", "pon la musica"],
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

function normalize(value: string): string {
  return value.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "")
    .replace(/[¿?¡!.,]/g, "").replace(/\s+/g, " ").trim();
}
