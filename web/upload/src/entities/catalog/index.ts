/** 私有目录的权威规则：条目身份、排序筛选、移动是否合法、删除确认文案。 */

import { formatBytes, formatDate } from "@/entities/format";

export const SORT_OPTIONS = [
  { value: "name-asc", label: "名称 A-Z" },
  { value: "name-desc", label: "名称 Z-A" },
  { value: "modified-desc", label: "最新修改" },
  { value: "size-desc", label: "文件最大" },
  { value: "size-asc", label: "文件最小" },
] as const;

export type SortMode = (typeof SORT_OPTIONS)[number]["value"];
export type EntryKind = "folder" | "video" | "subtitle" | "audio" | "image" | "file";

export interface FileEntry {
  name: string;
  path: string;
  type: "file" | "directory";
  device: string;
  inode: string;
  size: number;
  modifiedAt: number | string | null;
  isVideo?: boolean;
}

export interface Listing {
  path: string;
  entries: FileEntry[];
}

const VIDEO_EXTENSIONS = new Set(["mp4", "mkv", "mov", "webm", "avi", "flv", "ts", "m4v", "wmv", "3gp", "rmvb", "m2ts", "mpg", "mpeg"]);
const SUBTITLE_EXTENSIONS = new Set(["srt", "ass", "ssa", "vtt", "sub", "sbv", "lrc", "smi", "sami", "ttml", "sup", "idx"]);
const AUDIO_EXTENSIONS = new Set(["mp3", "flac", "aac", "wav", "ogg", "m4a", "opus", "wma"]);
const IMAGE_EXTENSIONS = new Set(["jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic"]);

export function isSortMode(value: string): value is SortMode {
  return SORT_OPTIONS.some((option) => option.value === value);
}

export function displayPath(path: string): string {
  return path ? `根目录 / ${path.split("/").join(" / ")}` : "根目录";
}

export function parentPath(path: string): string {
  const slash = path.lastIndexOf("/");
  return slash < 0 ? "" : path.slice(0, slash);
}

export function classifyEntryKind(entry: Pick<FileEntry, "type" | "name" | "isVideo">): EntryKind {
  if (entry.type === "directory") return "folder";
  if (entry.isVideo === true) return "video";
  const dot = entry.name.lastIndexOf(".");
  if (dot < 0) return "file";
  const ext = entry.name.slice(dot + 1).toLowerCase();
  if (VIDEO_EXTENSIONS.has(ext)) return "video";
  if (SUBTITLE_EXTENSIONS.has(ext)) return "subtitle";
  if (AUDIO_EXTENSIONS.has(ext)) return "audio";
  if (IMAGE_EXTENSIONS.has(ext)) return "image";
  return "file";
}

export function entryMeta(entry: FileEntry): string {
  const kind = classifyEntryKind(entry);
  const label = entry.type === "directory"
    ? "文件夹"
    : `${kind === "video" ? "视频" : kind === "subtitle" ? "字幕" : kind === "audio" ? "音频" : kind === "image" ? "图片" : "文件"} · ${formatBytes(entry.size)}`;
  return `${label} · ${formatDate(entry.modifiedAt)}`;
}

function isFileEntry(entry: unknown): entry is FileEntry {
  if (!entry || typeof entry !== "object") return false;
  const item = entry as Record<string, unknown>;
  return typeof item.name === "string"
    && typeof item.path === "string"
    && item.path.length > 0
    && typeof item.device === "string"
    && item.device.length > 0
    && typeof item.inode === "string"
    && item.inode.length > 0
    && (item.type === "file" || item.type === "directory");
}

export function validListing(body: unknown): body is Listing {
  if (!body || typeof body !== "object") return false;
  const record = body as { path?: unknown; entries?: unknown };
  return typeof record.path === "string" && Array.isArray(record.entries) && record.entries.every(isFileEntry);
}

export function sortEntries(entries: readonly FileEntry[], sortMode: SortMode): FileEntry[] {
  const list = entries.slice();
  list.sort((left, right) => {
    const leftIsDir = left.type === "directory";
    const rightIsDir = right.type === "directory";
    if (leftIsDir !== rightIsDir) return leftIsDir ? -1 : 1;
    const nameAsc = left.name.localeCompare(right.name, "zh-CN", { numeric: true, sensitivity: "base" });
    switch (sortMode) {
      case "name-desc":
        return -nameAsc;
      case "modified-desc":
        return (Number(right.modifiedAt) || 0) - (Number(left.modifiedAt) || 0) || nameAsc;
      case "size-desc":
        return leftIsDir ? nameAsc : (Number(right.size) || 0) - (Number(left.size) || 0) || nameAsc;
      case "size-asc":
        return leftIsDir ? nameAsc : (Number(left.size) || 0) - (Number(right.size) || 0) || nameAsc;
      case "name-asc":
      default:
        return nameAsc;
    }
  });
  return list;
}

export function filterEntries(entries: readonly FileEntry[], search: string): FileEntry[] {
  const trimmed = search.trim().toLowerCase();
  if (!trimmed) return entries.slice();
  return entries.filter((entry) => entry.name.toLowerCase().includes(trimmed));
}

export function deleteConfirmation(entry: Pick<FileEntry, "name" | "type">): string {
  return entry.type === "directory"
    ? `“${entry.name}”及其中的全部内容将永久删除，无法撤销。`
    : `“${entry.name}”将永久删除，无法撤销。`;
}

export function describeMoveDestination(
  entry: Pick<FileEntry, "type" | "path">,
  destination: string,
  directoryCount: number,
): { status: string; submitDisabled: boolean } {
  const inside = entry.type === "directory"
    && (destination === entry.path || destination.startsWith(`${entry.path}/`));
  if (inside) return { status: "不能移入自身或子文件夹。", submitDisabled: true };
  if (destination === parentPath(entry.path)) return { status: "已在此文件夹中。", submitDisabled: true };
  return { status: directoryCount ? "" : "没有子文件夹", submitDisabled: false };
}
