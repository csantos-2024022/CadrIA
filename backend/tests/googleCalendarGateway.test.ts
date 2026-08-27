import { jest } from "@jest/globals";
import { GoogleCalendarGateway } from "../src/calendar/GoogleCalendarGateway.js";

describe("GoogleCalendarGateway", () => {
  test("uses bounded official Calendar query with Guatemala timezone", async () => {
    const http = jest.fn<typeof fetch>(async () => new Response(JSON.stringify({ items: [] }), { status: 200 }));
    await new GoogleCalendarGateway(http, async () => "token-for-test").list("2026-08-25T06:00:00Z", "2026-08-26T06:00:00Z", 5);
    const [url, options] = http.mock.calls[0];
    expect(String(url)).toContain("www.googleapis.com/calendar/v3/calendars/primary/events");
    expect(String(url)).toContain("timeZone=America%2FGuatemala");
    expect((options?.headers as Record<string, string>).Authorization).toBe("Bearer token-for-test");
  });

  test("CRUD sends JSON only where a body exists and delete has no content type", async () => {
    const responseEvent = { id: "1", summary: "Estudiar", start: { dateTime: "2026-08-26T15:00:00-06:00" }, end: { dateTime: "2026-08-26T16:00:00-06:00" } };
    const http = jest.fn<typeof fetch>(async (_url, options) => options?.method === "DELETE" ? new Response(null, { status: 204 }) : new Response(JSON.stringify(responseEvent), { status: 200 }));
    const gateway = new GoogleCalendarGateway(http, async () => "test");
    await gateway.create({ title: "Estudiar", start: responseEvent.start.dateTime, end: responseEvent.end.dateTime });
    await gateway.update("1", { title: "Examen" });
    await gateway.delete("1");
    expect((http.mock.calls[0][1]?.headers as Record<string, string>)["Content-Type"]).toBe("application/json");
    expect((http.mock.calls[2][1]?.headers as Record<string, string>)["Content-Type"]).toBeUndefined();
    expect(http.mock.calls[2][1]?.body).toBeUndefined();
  });
});
