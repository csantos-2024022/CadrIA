import { getTime } from "../src/tools/system/getTime.js";

describe("getTime tool", () => {
  it("devuelve una fecha ISO válida", () => {
    const result = getTime();
    expect(() => new Date(result.iso)).not.toThrow();
    expect(new Date(result.iso).toString()).not.toBe("Invalid Date");
  });

  it("incluye una versión legible", () => {
    const result = getTime();
    expect(typeof result.readable).toBe("string");
    expect(result.readable.length).toBeGreaterThan(0);
  });
});
