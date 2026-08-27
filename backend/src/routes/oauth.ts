import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { exchangeCodeForTokens } from "../oauth/googleClient.js";
import { saveTokens } from "../oauth/repository.js";

const authCodeSchema = z.object({
  code: z.string().min(1),
});

export async function oauthRoutes(app: FastifyInstance) {
  app.post("/oauth/google/exchange", async (request, reply) => {
    const parsed = authCodeSchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.status(400).send({
        error: "Cuerpo inválido.",
        details: parsed.error.flatten().fieldErrors,
      });
    }

    try {
      const tokens = await exchangeCodeForTokens(parsed.data.code);
      const expiresAt = new Date(Date.now() + tokens.expires_in * 1000);

      await saveTokens({
        accessToken: tokens.access_token,
        refreshToken: tokens.refresh_token ?? null,
        expiresAt,
        scope: tokens.scope,
      });

      return { connected: true, scope: tokens.scope };
    } catch (err) {
      request.log.warn("Falló la autorización de Google");
      return reply.status(500).send({ error: "Error autorizando con Google." });
    }
  });
}
