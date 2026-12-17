import { describe, expect, it } from "vitest";
import { serverError } from "./protocol";

describe("serverError", () => {
  it("uses the phone's error text when it is a non-empty string", () => {
    expect(serverError({ error: "已存在" }, 409)).toBe("已存在");
    expect(serverError({ error: 1 }, 500)).toBe("设备返回 HTTP 500");
  });
});
