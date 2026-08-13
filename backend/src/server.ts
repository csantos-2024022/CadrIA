import "dotenv/config";
import { buildApp } from "./app.js";
import { createProvider } from "./ai/router/createProvider.js";

const PORT = Number(process.env.PORT ?? 3000);

async function main() {
  // El proveedor activo se elige por AI_PROVIDER en .env (gemini | anthropic).
  // Cambiarlo no requiere tocar el agente, las rutas ni las tools.
  const provider = createProvider();
  const app = await buildApp(provider, { logger: true });

  try {
    await app.listen({ port: PORT, host: "0.0.0.0" });
    app.log.info(`CadrIA backend escuchando en el puerto ${PORT}`);
  } catch (err) {
    app.log.error(err);
    process.exit(1);
  }
}

main();
