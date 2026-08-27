import { timingSafeEqual } from "node:crypto";
import type { FastifyReply, FastifyRequest } from "fastify";

export function matchesBearerToken(header: string | undefined, expected: string): boolean {
  const prefix = "Bearer ";
  if (!header?.startsWith(prefix)) return false;
  const actual = Buffer.from(header.slice(prefix.length), "utf8");
  const wanted = Buffer.from(expected, "utf8");
  return actual.length === wanted.length && timingSafeEqual(actual, wanted);
}

export function appAuthHook(expected: string) {
  return async (request: FastifyRequest, reply: FastifyReply) => {
    if (request.url.split("?", 1)[0] === "/health") return;
    if (!matchesBearerToken(request.headers.authorization, expected)) {
      return reply.status(401).send({ error: "No autorizado." });
    }
  };
}
