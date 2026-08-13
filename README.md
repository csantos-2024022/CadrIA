# CadrIA

Asistente personal para Android — app nativa Kotlin + backend Node.js/TypeScript,
con arquitectura multi-proveedor de IA, Tool Calling, memoria explícita y wake word.

Ver `docs/CadrIA_Documento_Final.pdf` para la especificación completa (visión, arquitectura,
roadmap V0.0 → V1.0, seguridad, costos).

## Estado actual

V0.1 — backend mínimo funcional: servidor Fastify, endpoint `/health`,
endpoint `/chat` con un agente de un solo paso, proveedores de IA intercambiables
(Gemini por defecto, Anthropic disponible), primera Tool (`getTime`).

## Cómo levantar el backend

```bash
cd backend
npm install
cp .env.example .env
```

Consigue tu API key gratuita de Gemini en https://aistudio.google.com/apikey
(sin tarjeta, solo tu cuenta de Google) y pégala en `.env`:

```
AI_PROVIDER=gemini
GEMINI_API_KEY=AIza-tu-clave-aqui
```

Luego:

```bash
npm run dev
```

Si más adelante quieres probar Anthropic en vez de Gemini, solo cambia
`AI_PROVIDER=anthropic` y llena `ANTHROPIC_API_KEY` — no hay que tocar código,
esa es la razón de tener la interfaz `AIProvider`.

Prueba rápida:

```bash
curl http://localhost:3000/health

curl -X POST http://localhost:3000/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "¿Qué hora es?"}'
```

Si todo funciona, el segundo comando debe responder usando la Tool `getTime`,
sin que tú le des la hora — es la prueba de que el ciclo modelo → Tool → respuesta
funciona de punta a punta.

## Correr los tests

```bash
npm test
```

## Siguiente paso (V0.2)

- Formalizar el manejo de `tool_result` nativo del SDK de Anthropic (hoy es un
  stub simplificado en `agent.ts`, ver comentario en el archivo).
- Agregar validación de entrada con un schema (ej. zod) en `/chat`.
- Conectar PostgreSQL (`database/`) para persistencia de memoria explícita.
- Empezar la app Android (`android/`) apuntando a este backend en local.

## Estructura

```
CADRIA/
├── android/        # App Kotlin (aún no iniciada)
├── backend/         # Backend Node.js + TypeScript + Fastify
├── database/         # Migraciones / esquema PostgreSQL
├── docs/              # Documento de especificación
```

## Reglas de diseño (resumen)

- Un agente al inicio; separar agentes solo cuando aporte valor real.
- Si una tarea se resuelve sin IA (hora, batería, notificaciones simples), no se llama al modelo.
- Las claves de IA viven solo en el backend, nunca en la APK.
- Acciones sensibles requieren confirmación explícita.
- Cada versión debe tener pruebas y poder probarse en un dispositivo real antes de avanzar.
