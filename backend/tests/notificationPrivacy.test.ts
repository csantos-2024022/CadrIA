import { describe, expect, it } from "@jest/globals";
import { isPrivateMessagingPackage } from "../src/notifications/repository.js";

describe("privacidad de notificaciones de mensajería", () => {
  it.each(["com.whatsapp", "com.whatsapp.w4b"])("mantiene %s fuera del backend", (packageName) => {
    expect(isPrivateMessagingPackage(packageName)).toBe(true);
  });

  it("conserva la sincronización de notificaciones no privadas", () => {
    expect(isPrivateMessagingPackage("com.google.android.gm")).toBe(false);
  });
});
