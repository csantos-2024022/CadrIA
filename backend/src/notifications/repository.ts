import { pool } from "../database/index.js";

export interface NotificationEntry {
  id: number;
  packageName: string;
  appLabel: string | null;
  title: string | null;
  body: string | null;
  postedAt: string;
}

const PRIVATE_MESSAGING_PACKAGES = new Set(["com.whatsapp", "com.whatsapp.w4b"]);

export function isPrivateMessagingPackage(packageName: string): boolean {
  return PRIVATE_MESSAGING_PACKAGES.has(packageName);
}

export async function saveNotification(input: {
  packageName: string;
  appLabel?: string;
  title?: string;
  body?: string;
  postedAt: string;
}): Promise<void> {
  if (isPrivateMessagingPackage(input.packageName)) return;

  await pool.query(
    `INSERT INTO notifications (package_name, app_label, title, body, posted_at)
     VALUES ($1, $2, $3, $4, $5)`,
    [input.packageName, input.appLabel ?? null, input.title ?? null, input.body ?? null, input.postedAt]
  );
}

export async function listRecentNotifications(limit = 10): Promise<NotificationEntry[]> {
  const result = await pool.query(
    `SELECT id, package_name, app_label, title, body, posted_at
     FROM notifications
     WHERE package_name NOT IN ('com.whatsapp', 'com.whatsapp.w4b')
     ORDER BY posted_at DESC
     LIMIT $1`,
    [limit]
  );
  return result.rows.map((r) => ({
    id: r.id,
    packageName: r.package_name,
    appLabel: r.app_label,
    title: r.title,
    body: r.body,
    postedAt: r.posted_at,
  }));
}
