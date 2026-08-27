# CadrIA

Asistente personal para Android — app nativa Kotlin + backend Node.js/TypeScript,
con arquitectura multi-proveedor de IA, Tool Calling, memoria explícita y wake word.

Ver `docs/CadrIA_Documento_Final.pdf` para la especificación completa (visión, arquitectura,
roadmap V0.0 → V1.0, seguridad, costos).

## Estado actual

CadrIA V1 funcional, en preparación para deployment. Incluye voz foreground/background,
routing local-first, acciones Android, memoria, búsqueda web, Google Calendar y Gmail.
Las instrucciones de seguridad y provisioning están en `docs/PRE_DEPLOY.md`.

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
GEMINI_API_KEY=tu_clave_privada
CADRIA_APP_TOKEN=un_token_aleatorio_largo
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
  -H "Authorization: Bearer $CADRIA_APP_TOKEN" \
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

## Siguiente paso

Deployment final: backend HTTPS, PostgreSQL producción, OAuth de producción,
provisioning Android, build firmado y prueba real únicamente con datos móviles.

## Estructura

```
CADRIA/
├── android/        # App Android nativa Kotlin/Compose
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
