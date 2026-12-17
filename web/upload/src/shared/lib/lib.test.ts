import { describe, expect, it } from "vitest";
import { parseJson, withQuery } from "./index";

describe("withQuery", () => {
  it("keeps an empty parameter instead of dropping it", () => {
    expect(withQuery("/api/files", { path: "" })).toBe("/api/files?path=");
    expect(withQuery("/api/files")).toBe("/api/files");
  });
});

describe("parseJson", () => {
  it("returns null when the body is not JSON", () => {
    expect(parseJson("nope")).toBeNull();
    expect(parseJson("{\"a\":1}")).toEqual({ a: 1 });
  });
});
