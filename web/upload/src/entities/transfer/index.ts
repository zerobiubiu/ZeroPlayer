/** 上传队列的权威规则：客户端状态、手机任务文案、传输百分比。保存中的百分比由页面在调用前就不传入总量。 */

import { formatBytes } from "@/entities/format";

export type QueueState = "pending" | "uploading" | "importing" | "completed" | "failed" | "canceled" | "unknown" | "retrying";

export const TERMINAL_STATES = new Set<QueueState>(["completed", "failed", "canceled", "unknown"]);

const TASK_LABELS: Record<string, string> = {
  QUEUED: "已接收，等待保存",
  RUNNING: "正在保存",
  COMMITTING: "正在确认保存结果",
  COMPLETED: "已保存",
  FAILED: "保存失败",
  CANCELED: "已取消保存",
};

export function taskLabel(state: string): string | null {
  return Object.prototype.hasOwnProperty.call(TASK_LABELS, state) ? TASK_LABELS[state] : null;
}

export function transferProgress(
  loaded: number | null,
  total: number | null,
  label: string,
  speedBps = 0,
): { value: number | null; text: string } {
  if (total !== null && Number.isFinite(total) && total > 0 && loaded !== null && Number.isFinite(loaded)) {
    const percent = Math.min(100, Math.max(0, Math.floor((loaded / total) * 100)));
    const speedText = Number.isFinite(speedBps) && speedBps > 0 ? ` · ${formatBytes(Math.round(speedBps))}/s` : "";
    return { value: percent, text: `${label} ${percent}%${speedText}` };
  }
  return {
    value: null,
    text: loaded !== null && Number.isFinite(loaded) ? `${label} ${formatBytes(loaded)}` : label,
  };
}
