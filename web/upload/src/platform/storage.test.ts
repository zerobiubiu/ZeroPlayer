import { describe, expect, it } from "vitest";
import { readStorage, removeStorage, writeStorage } from "./index";

describe("storage", () => {
  it("round-trips a value and reports a removed key", () => {
    expect(writeStorage("zeroplayer-test", "1")).toBe(true);
    expect(readStorage("zeroplayer-test")).toBe("1");
    expect(removeStorage("zeroplayer-test")).toBe(true);
    expect(readStorage("zeroplayer-test")).toBeNull();
  });
});
