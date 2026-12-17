import { createUploader, exchange, readStorage, removeStorage, writeStorage } from "@/platform";
import { UploadStore, type SessionPorts } from "@/services/session";

export function createSession() {
  const ports: SessionPorts = {
    read: readStorage,
    write: writeStorage,
    remove: removeStorage,
    exchange,
    uploader: createUploader(),
  };
  return new UploadStore(ports);
}
