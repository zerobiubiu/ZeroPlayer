import { describe, expect, it } from "vitest";
import { taskLabel, transferProgress } from "./index";

describe("taskLabel", () => {
  it("names only the server states the page already shows", () => {
    expect(taskLabel("RUNNING")).toBe("正在保存");
    expect(taskLabel("COMPLETED")).toBe("已保存");
    expect(taskLabel("ELSE")).toBeNull();
  });
});

describe("transferProgress", () => {
  it("shows a percent only while bytes are still being sent", () => {
    expect(transferProgress(50, 100, "传输进度", 2048)).toEqual({
      value: 50,
      text: "传输进度 50% · 2.00 KiB/s",
    });
  });

  it("omits the percent when the total is unknown", () => {
    expect(transferProgress(null, null, "保存进度")).toEqual({ value: null, text: "保存进度" });
    expect(transferProgress(1536, null, "传输进度")).toEqual({ value: null, text: "传输进度 1.50 KiB" });
  });
});
