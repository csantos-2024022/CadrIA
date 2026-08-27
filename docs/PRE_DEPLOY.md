# CadrIA V1 — preparación de deployment

Este documento no contiene secretos. Los valores reales deben vivir en variables de entorno
del hosting y en el entorno de build privado de Android.

## Backend

En producción son obligatorios HTTPS, `NODE_ENV=production`, `DATABASE_URL` y un
`CADRIA_APP_TOKEN` largo y aleatorio. También deben configurarse únicamente en el backend las
claves de Gemini, Tavily, YouTube y las credenciales OAuth de Google.

`GET /health` es público y solo devuelve un estado mínimo. El resto de endpoints exige:

```text
Authorization: Bearer <CADRIA_APP_TOKEN>
```

El backend falla al iniciar en producción si falta el token, falla la migración o PostgreSQL no
responde. El proxy/hosting debe terminar TLS, limitar tráfico y no registrar headers de autorización.

## Android

Debug usa por defecto el backend LAN actual. Para un build de deployment se deben proporcionar
fuera de Git:

```text
CADRIA_BACKEND_URL=https://dominio-real-del-backend
CADRIA_APP_TOKEN=<el mismo token personal del backend>
```

Pueden pasarse como variables de entorno o propiedades Gradle privadas. Release deshabilita
cleartext; no se ha hardcodeado una URL pública ficticia.

## Threat model del token personal

El Bearer token impide que un tercero cualquiera use los endpoints públicos, siempre que viaje por
HTTPS y tenga suficiente entropía. Como termina incorporado al APK durante el build, una persona que
obtenga y analice ese APK puede extraerlo. La ofuscación no elimina esa limitación. Para distribución
amplia harían falta provisioning por instalación, login, rotación y posiblemente attestation. Para la
instalación personal V1, el compromiso es: APK privado, token rotatorio de alto valor entrópico,
HTTPS, rate limiting en el proveedor y revocación inmediata si el APK se comparte.

## No versionar

No deben entrar a Git `.env`, tokens, credenciales OAuth, keystores, APK/AAB, logs, bases de datos,
audio, datasets, caches, checkpoints ni modelos experimentales.
