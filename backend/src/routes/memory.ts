import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { MemoryService } from "../memory/MemoryService.js";
import type { MemorySettingsStore } from "../memory/MemorySettingsRepository.js";
import { MemorySettingsRepository } from "../memory/MemorySettingsRepository.js";
import type { MemoryRecord } from "../memory/MemoryModels.js";

const idSchema = z.object({ id: z.coerce.number().int().positive() });
const updateSchema = z.object({ value: z.string().trim().min(1).max(1_000) });
const settingSchema = z.object({ memorySuggestionsEnabled: z.boolean() });
const deleteAllSchema = z.object({ confirmation: z.literal("BORRAR TODA MI MEMORIA") });

export async function memoryRoutes(
  app: FastifyInstance,
  service = new MemoryService(),
  settings: MemorySettingsStore = new MemorySettingsRepository(),
) {
  app.get("/memory", async (_request, reply) => {
    try {
      return { memories: (await service.listActive()).map(toDto) };
    } catch {
      return reply.status(503).send({ error: "No pude revisar la memoria ahora." });
    }
  });

  app.patch("/memory/:id", async (request, reply) => {
    const params = idSchema.safeParse(request.params);
    const body = updateSchema.safeParse(request.body);
    if (!params.success || !body.success) return reply.status(400).send({ error: "Datos inválidos." });
    try {
      const updated = await service.updateValue(params.data.id, body.data.value);
      return updated ? { memory: toDto(updated) } : reply.status(404).send({ error: "Recuerdo no encontrado." });
    } catch (error) {
      if ((error as Error).message === "SENSITIVE_VALUE") {
        return reply.status(400).send({ error: "No se pueden guardar contraseñas o credenciales." });
      }
      return reply.status(503).send({ error: "No pude actualizar el recuerdo ahora." });
    }
  });

  app.delete("/memory/:id", async (request, reply) => {
    const params = idSchema.safeParse(request.params);
    if (!params.success) return reply.status(400).send({ error: "Identificador inválido." });
    try {
      return await service.deleteById(params.data.id)
        ? { deleted: true }
        : reply.status(404).send({ error: "Recuerdo no encontrado." });
    } catch {
      return reply.status(503).send({ error: "No pude eliminar el recuerdo ahora." });
    }
  });

  app.delete("/memory", async (request, reply) => {
    const body = deleteAllSchema.safeParse(request.body);
    if (!body.success) return reply.status(400).send({ error: "Se requiere confirmación fuerte." });
    try {
      return { deleted: await service.deleteAll() };
    } catch {
      return reply.status(503).send({ error: "No pude borrar la memoria ahora." });
    }
  });

  app.get("/memory/settings", async (_request, reply) => {
    try {
      return { memorySuggestionsEnabled: await settings.getEnabled() };
    } catch {
      return reply.status(503).send({ error: "No pude revisar la configuración ahora." });
    }
  });

  app.patch("/memory/settings", async (request, reply) => {
    const body = settingSchema.safeParse(request.body);
    if (!body.success) return reply.status(400).send({ error: "Configuración inválida." });
    try {
      return { memorySuggestionsEnabled: await settings.setEnabled(body.data.memorySuggestionsEnabled) };
    } catch {
      return reply.status(503).send({ error: "No pude guardar la configuración ahora." });
    }
  });
}

function toDto(memory: MemoryRecord) {
  return {
    id: memory.id,
    key: memory.key,
    value: memory.value,
    category: memory.category,
    updatedAt: memory.updatedAt,
  };
}
