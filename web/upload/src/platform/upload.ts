import { parseJson, withQuery } from "@/shared/lib";

interface UploadDelivery {
  onArmed: () => void;
  onProgress: (loaded: number, total: number, computable: boolean, speedBps: number) => void;
  onBodySent: () => void;
  onDisarmed: () => void;
}

type UploadRaw =
  | { kind: "accepted"; taskId: string }
  | { kind: "rejected"; status: number; body: unknown }
  | { kind: "unauthorized" }
  | { kind: "network" }
  | { kind: "aborted" }
  | { kind: "open-failed" }
  | { kind: "no-task" };

export function createUploader() {
  let active: XMLHttpRequest | null = null;
  let cancelable = false;

  const clear = () => {
    active = null;
    cancelable = false;
  };

  return {
    isCancelable() {
      return active !== null && cancelable;
    },
    abort() {
      if (active && cancelable) active.abort();
    },
    disarm() {
      clear();
    },
    send(path: string, name: string, file: File, delivery: UploadDelivery): Promise<UploadRaw> {
      return new Promise((resolve) => {
        const request = new XMLHttpRequest();
        let settled = false;
        const startedAt = Date.now();
        active = request;
        cancelable = true;
        delivery.onArmed();

        const finish = (result: UploadRaw) => {
          if (settled) return;
          settled = true;
          if (active === request) clear();
          resolve(result);
        };

        request.upload.addEventListener("progress", (event) => {
          if (settled) return;
          const elapsed = (Date.now() - startedAt) / 1000;
          const speed = elapsed >= 0.25 && event.loaded > 0 ? event.loaded / elapsed : 0;
          delivery.onProgress(event.loaded, event.lengthComputable ? event.total : 0, event.lengthComputable, speed);
        });
        request.upload.addEventListener("load", () => {
          if (settled) return;
          delivery.onBodySent();
          cancelable = false;
          delivery.onDisarmed();
        });
        request.addEventListener("load", () => {
          if (request.status === 401) {
            finish({ kind: "unauthorized" });
            return;
          }
          const body = parseJson(request.responseText);
          const taskId = body && typeof body === "object" && "taskId" in body && typeof body.taskId === "string" ? body.taskId : "";
          if (request.status < 200 || request.status >= 300 || (body && typeof body === "object" && "error" in body && body.error)) {
            finish({ kind: "rejected", status: request.status, body });
          } else if (!taskId) {
            finish({ kind: "no-task" });
          } else {
            finish({ kind: "accepted", taskId });
          }
        });
        request.addEventListener("error", () => finish({ kind: "network" }));
        request.addEventListener("abort", () => finish({ kind: "aborted" }));
        try {
          request.open("POST", withQuery("/api/uploads", { path, name }));
          request.setRequestHeader("Content-Type", file.type || "application/octet-stream");
          request.send(file);
        } catch {
          finish({ kind: "open-failed" });
        }
      });
    },
  };
}
