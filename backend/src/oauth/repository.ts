import { pool } from "../database/index.js";

export interface OAuthTokens {
  accessToken: string;
  refreshToken: string | null;
  expiresAt: Date;
  scope: string;
}

export async function saveTokens(tokens: OAuthTokens): Promise<void> {
  // Borra el token viejo de Google y guarda el nuevo — con un solo usuario,
  // no tiene sentido acumular históricos.
  await pool.query("DELETE FROM oauth_tokens WHERE provider = 'google'");
  await pool.query(
    `INSERT INTO oauth_tokens (provider, access_token, refresh_token, expires_at, scope)
     VALUES ('google', $1, $2, $3, $4)`,
    [tokens.accessToken, tokens.refreshToken, tokens.expiresAt, tokens.scope]
  );
}

export async function getTokens(): Promise<OAuthTokens | null> {
  const result = await pool.query(
    `SELECT access_token, refresh_token, expires_at, scope
     FROM oauth_tokens WHERE provider = 'google' LIMIT 1`
  );
  if (result.rows.length === 0) return null;
  const row = result.rows[0];
  return {
    accessToken: row.access_token,
    refreshToken: row.refresh_token,
    expiresAt: row.expires_at,
    scope: row.scope,
  };
}

export async function updateAccessToken(accessToken: string, expiresAt: Date): Promise<void> {
  await pool.query(
    `UPDATE oauth_tokens SET access_token = $1, expires_at = $2, updated_at = now()
     WHERE provider = 'google'`,
    [accessToken, expiresAt]
  );
}