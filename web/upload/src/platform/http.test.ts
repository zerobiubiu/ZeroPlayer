import { describe, expect, it } from "vitest";
import { parseJson, readStorage, removeStorage, serverError, withQuery, writeStorage } from "./index";

describe("withQuery", () => {
  it("keeps an empty parameter instead of dropping it", () => {
    expect(withQuery("/api/files", { path: "" })).toBe("/api/files?path=");
    expect(withQuery("/api/files")).toBe("/api/files");
  });
});

describe("serverError", () => {
  it("uses the phone's error text when it is a non-empty string", () => {
    expect(serverError({ error: "已存在" }, 409)).toBe("已存在");
    expect(serverError({ error: 1 }, 500)).toBe("设备返回 HTTP 500");
  });
});

describe("parseJson", () => {
  it("returns null when the body is not JSON", () => {
    expect(parseJson("nope")).toBeNull();
    expect(parseJson("{\"a\":1}")).toEqual({ a: 1 });
  });
});

describe("storage", () => {
  it("round-trips a value and reports a removed key", () => {
    expect(writeStorage("zeroplayer-test", "1")).toBe(true);
    expect(readStorage("zeroplayer-test")).toBe("1");
    expect(removeStorage("zeroplayer-test")).toBe(true);
    expect(readStorage("zeroplayer-test")).toBeNull();
  });
});
