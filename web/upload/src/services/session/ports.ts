/** 会话需要的出站端口。具体浏览器实现由 app 注入，本文件不引用 platform。 */

export interface UploadDelivery {
  onArmed: () => void;
  onProgress: (loaded: number, total: number, computable: boolean, speedBps: number) => void;
  onBodySent: () => void;
  onDisarmed: () => void;
}

export type UploadRaw =
  | { kind: "accepted"; taskId: string }
  | { kind: "rejected"; status: number; body: unknown }
  | { kind: "unauthorized" }
  | { kind: "network" }
  | { kind: "aborted" }
  | { kind: "open-failed" }
  | { kind: "no-task" };

export interface Uploader {
  isCancelable: () => boolean;
  abort: () => void;
  disarm: () => void;
  send: (path: string, name: string, file: File, delivery: UploadDelivery) => Promise<UploadRaw>;
}

export interface SessionPorts {
  read: (key: string) => string | null;
  write: (key: string, value: string) => boolean;
  remove: (key: string) => boolean;
  exchange: (path: string, parameters: Record<string, string> | undefined, method: string) => Promise<{ status: number; text: string }>;
  uploader: Uploader;
}
