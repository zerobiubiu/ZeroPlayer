import { describe, expect, it } from "vitest";
import {
  deleteConfirmation,
  describeMoveDestination,
  displayPath,
  filterEntries,
  sortEntries,
  validListing,
  type FileEntry,
} from "./index";

function entry(partial: Partial<FileEntry> & Pick<FileEntry, "name" | "type">): FileEntry {
  return {
    path: partial.path ?? partial.name,
    device: partial.device ?? "1",
    inode: partial.inode ?? "2",
    size: partial.size ?? 0,
    modifiedAt: partial.modifiedAt ?? 0,
    ...partial,
  };
}

describe("displayPath", () => {
  it("names the private root and separates segments", () => {
    expect(displayPath("")).toBe("根目录");
    expect(displayPath("原 +目录")).toBe("根目录 / 原 +目录");
    expect(displayPath("片/子")).toBe("根目录 / 片 / 子");
  });
});

describe("validListing", () => {
  it("rejects identities that arrived as JSON numbers", () => {
    expect(validListing({
      path: "片",
      entries: [{ name: "a", path: "片/a", type: "directory", device: "1", inode: 9223372036854775807, size: 0, modifiedAt: 0 }],
    })).toBe(false);
    expect(validListing({
      path: "片",
      entries: [{ name: "a", path: "片/a", type: "directory", device: "9007199254740993", inode: "9223372036854775807", size: 0, modifiedAt: 0 }],
    })).toBe(true);
  });
});

describe("sortEntries", () => {
  it("keeps folders above files for every mode", () => {
    const entries = [
      entry({ name: "b.mp4", type: "file", size: 2, modifiedAt: 2 }),
      entry({ name: "目录", type: "directory", size: 0, modifiedAt: 1 }),
      entry({ name: "a.mp4", type: "file", size: 9, modifiedAt: 3 }),
    ];
    expect(sortEntries(entries, "size-desc").map((item) => item.name)).toEqual(["目录", "a.mp4", "b.mp4"]);
    expect(sortEntries(entries, "name-desc").map((item) => item.name)[0]).toBe("目录");
    expect(filterEntries(entries, "MP4").map((item) => item.name)).toEqual(["b.mp4", "a.mp4"]);
  });
});

describe("deleteConfirmation", () => {
  it("keeps the directory sentence the instrumented test reads", () => {
    expect(deleteConfirmation(entry({ name: "电影", type: "directory" }))).toContain("电影");
    expect(deleteConfirmation(entry({ name: "电影", type: "directory" }))).toContain("全部内容将永久删除");
    expect(deleteConfirmation(entry({ name: "a.mp4", type: "file" }))).toBe("“a.mp4”将永久删除，无法撤销。");
  });
});

describe("describeMoveDestination", () => {
  const folder = entry({ name: "电影", type: "directory", path: "电影" });

  it("refuses the folder itself and its current parent", () => {
    expect(describeMoveDestination(folder, "电影", 1)).toEqual({ status: "不能移入自身或子文件夹。", submitDisabled: true });
    expect(describeMoveDestination(folder, "电影/子", 0)).toEqual({ status: "不能移入自身或子文件夹。", submitDisabled: true });
    expect(describeMoveDestination(folder, "", 0)).toEqual({ status: "已在此文件夹中。", submitDisabled: true });
  });

  it("allows another folder and says when that folder has no children", () => {
    expect(describeMoveDestination(folder, "其他", 2)).toEqual({ status: "", submitDisabled: false });
    expect(describeMoveDestination(folder, "其他", 0)).toEqual({ status: "没有子文件夹", submitDisabled: false });
  });
});
