const TOKEN_URL = "https://oauth2.googleapis.com/token";

interface TokenResponse {
  access_token: string;
  refresh_token?: string;
  expires_in: number;
  scope: string;
  token_type: string;
}

/**
 * Intercambia el authorization code (que viene de Android) por tokens reales.
 * Este intercambio SOLO puede hacerlo el backend, porque requiere el
 * Client Secret, que nunca debe estar en la app.
 */
export async function exchangeCodeForTokens(code: string): Promise<TokenResponse> {
  const params = new URLSearchParams({
    code,
    client_id: process.env.GOOGLE_CLIENT_ID!,
    client_secret: process.env.GOOGLE_CLIENT_SECRET!,
    redirect_uri: "", // Android usa el flujo "installed app", sin redirect_uri real
    grant_type: "authorization_code",
  });

  const response = await fetch(TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: params,
    signal: AbortSignal.timeout(10_000),
  });

  if (!response.ok) {
    const errorBody = await response.text();
    throw new Error(`Error intercambiando código con Google: ${response.status} ${errorBody}`);
  }

  return response.json();
}

/** Renueva el access token usando el refresh token guardado. */
export async function refreshAccessToken(refreshToken: string): Promise<TokenResponse> {
  const params = new URLSearchParams({
    refresh_token: refreshToken,
    client_id: process.env.GOOGLE_CLIENT_ID!,
    client_secret: process.env.GOOGLE_CLIENT_SECRET!,
    grant_type: "refresh_token",
  });

  const response = await fetch(TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: params,
    signal: AbortSignal.timeout(10_000),
  });

  if (!response.ok) {
    const errorBody = await response.text();
    throw new Error(`Error renovando token: ${response.status} ${errorBody}`);
  }

  return response.json();
}

/** Devuelve un access token válido, renovándolo si ya expiró. */
export async function getValidAccessToken(): Promise<string> {
  const { getTokens, updateAccessToken } = await import("./repository.js");
  const tokens = await getTokens();

  if (!tokens) {
    throw new Error("No hay tokens de Google guardados. Autoriza la app desde Android primero.");
  }

  const isExpired = tokens.expiresAt.getTime() <= Date.now() + 60_000; // margen de 1 min
  if (!isExpired) return tokens.accessToken;

  if (!tokens.refreshToken) {
    throw new Error("El access token expiró y no hay refresh token disponible.");
  }

  const refreshed = await refreshAccessToken(tokens.refreshToken);
  const newExpiresAt = new Date(Date.now() + refreshed.expires_in * 1000);
  await updateAccessToken(refreshed.access_token, newExpiresAt);
  return refreshed.access_token;
}
