import { describe, expect, it } from "vitest";
import { formatBytes, formatDate } from "./index";

describe("formatBytes", () => {
  it("uses 1024-based units and keeps small counts exact", () => {
    expect(formatBytes(0)).toBe("0 B");
    expect(formatBytes(1024)).toBe("1.00 KiB");
    expect(formatBytes(10 * 1024)).toBe("10.0 KiB");
    expect(formatBytes(-1)).toBe("大小未知");
  });
});

describe("formatDate", () => {
  it("rejects empty and unreadable values", () => {
    expect(formatDate(null)).toBe("修改时间未知");
    expect(formatDate("")).toBe("修改时间未知");
    expect(formatDate("not-a-date")).toBe("修改时间未知");
  });
});
