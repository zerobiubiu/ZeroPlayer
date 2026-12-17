import { flushSync } from "react-dom";
import { useEffect, useRef, useState } from "react";
import { FilesColumn } from "@/features/files";
import { UploadColumn } from "@/features/uploads";
import type { UploadStore } from "@/services/session";
import { ActionDialog } from "./dialog";
import "./bench.css";

function useSnapshot(store: UploadStore, onFlush: () => void) {
  const [snap, setSnap] = useState(() => store.getSnapshot());
  const onFlushRef = useRef(onFlush);
  onFlushRef.current = onFlush;
  useEffect(() => store.subscribe((sync) => {
    const apply = () => setSnap(store.getSnapshot());
    if (sync) flushSync(apply);
    else apply();
    onFlushRef.current();
  }), [store]);
  return snap;
}

export function TransferPage({ store }: { store: UploadStore }) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const snap = useSnapshot(store, () => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    if (store.isDialogOpen()) {
      if (!dialog.open) dialog.showModal();
    } else if (dialog.open) {
      dialog.close();
    }
  });

  useEffect(() => {
    store.start();
  }, [store]);

  useEffect(() => {
    const onBeforeUnload = (event: BeforeUnloadEvent) => {
      if (!store.isBusy()) return;
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", onBeforeUnload);
    return () => window.removeEventListener("beforeunload", onBeforeUnload);
  }, [store]);

  useEffect(() => {
    let depth = 0;
    const hasFiles = (event: DragEvent) => Array.from(event.dataTransfer?.types ?? []).includes("Files");
    const onEnter = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      event.preventDefault();
      depth += 1;
      store.setDropOverlay(true);
    };
    const onOver = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      event.preventDefault();
      if (event.dataTransfer) event.dataTransfer.dropEffect = store.fileInputDisabled() ? "none" : "copy";
      const zone = document.getElementById("drop-zone");
      if (zone && event.target instanceof Node && zone.contains(event.target)) {
        zone.classList.toggle("is-dragging", !store.fileInputDisabled());
      }
    };
    const onLeave = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      depth = Math.max(0, depth - 1);
      if (depth === 0) store.setDropOverlay(false);
      const zone = document.getElementById("drop-zone");
      if (zone && (!(event.relatedTarget instanceof Node) || !zone.contains(event.relatedTarget))) {
        zone.classList.remove("is-dragging");
      }
    };
    const onDrop = (event: DragEvent) => {
      if (!hasFiles(event) || !event.dataTransfer) return;
      event.preventDefault();
      depth = 0;
      store.setDropOverlay(false);
      document.getElementById("drop-zone")?.classList.remove("is-dragging");
      const transfers = Array.from(event.dataTransfer.items ?? []);
      const files: File[] = [];
      let skipped = 0;
      if (transfers.length > 0) {
        for (const transfer of transfers) {
          if (transfer.kind !== "file") continue;
          const entry = transfer.webkitGetAsEntry?.();
          if (entry?.isDirectory) skipped += 1;
          else {
            const file = transfer.getAsFile();
            if (file) files.push(file);
          }
        }
      } else {
        files.push(...Array.from(event.dataTransfer.files));
      }
      store.addFiles(files);
      store.reportSkippedDirectories(skipped);
    };
    window.addEventListener("dragenter", onEnter);
    window.addEventListener("dragover", onOver);
    window.addEventListener("dragleave", onLeave);
    window.addEventListener("drop", onDrop);
    return () => {
      window.removeEventListener("dragenter", onEnter);
      window.removeEventListener("dragover", onOver);
      window.removeEventListener("dragleave", onLeave);
      window.removeEventListener("drop", onDrop);
    };
  }, [store]);

  useEffect(() => {
    const closeMenus = () => {
      document.querySelectorAll("details.entry-management[open]").forEach((node) => {
        (node as HTMLDetailsElement).open = false;
      });
    };
    const onClick = (event: MouseEvent) => {
      if (!(event.target instanceof Element) || !event.target.closest("details.entry-management")) closeMenus();
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      const dialog = document.getElementById("action-dialog");
      if (dialog instanceof HTMLDialogElement && dialog.open) return;
      const openMenus = Array.from(document.querySelectorAll("details.entry-management[open]"));
      if (openMenus.length === 0) return;
      const focused = document.activeElement;
      const owner = focused instanceof Element ? focused.closest("details.entry-management") : null;
      const target = owner && openMenus.includes(owner) ? owner : openMenus[openMenus.length - 1];
      closeMenus();
      const summary = target.querySelector("summary");
      if (summary instanceof HTMLElement) {
        summary.focus();
        event.preventDefault();
      }
    };
    document.addEventListener("click", onClick);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("click", onClick);
      document.removeEventListener("keydown", onKey);
    };
  }, []);

  return (
    <div className="shell">
      <a className="skip-link" href="#main">跳转到主要内容</a>
      <header className="mast">
        <div className="mast-inner">
          <div className="brand">
            <PrismMark />
            <span className="brand-name">ZeroPlayer</span>
          </div>
          <div className="mast-status">
            <span id="storage-badge" className="mast-stat" hidden={snap.freeText === null}>
              <span id="storage-free-text">{snap.freeText}</span>
            </span>
            <span id="connection-status" className="mast-stat mast-connection" role="status" aria-live="polite" data-connected={snap.connected === null ? undefined : String(snap.connected)}>
              <span className="status-dot" aria-hidden="true" />
              {snap.connectionText}
            </span>
            <button id="theme-toggle" className="theme-toggle" type="button" aria-label="切换浅色或深色主题" title="切换主题" aria-pressed={snap.dark} onClick={() => store.toggleTheme()}>
              {snap.dark ? <MoonIcon /> : <SunIcon />}
            </button>
          </div>
        </div>
      </header>
      <div id="toast" className="toast" hidden={snap.toast === null} aria-hidden="true">{snap.toast}</div>
      <main id="main" className="page">
        <h1 className="visually-hidden">Wi-Fi 文件传输</h1>
        <div id="connection-error" className="connection-error" role="alert" hidden={snap.connected !== false}>
          <p>连接已断开。请检查局域网连接与手机上的 Wi-Fi 文件服务状态。</p>
        </div>
        <div className="workspace">
          <UploadColumn snap={snap} store={store} />
          <FilesColumn snap={snap} store={store} />
        </div>
        <p id="announcement" className="visually-hidden" role="status" aria-live="polite" aria-atomic="true">{snap.announcement}</p>
      </main>
      <div id="window-drop-overlay" className="window-drop-overlay" hidden={!snap.dropOverlay} aria-hidden="true">
        <p className="drop-path">{snap.pathLabel}</p>
        <p className="drop-instruction">松开，加入此目录</p>
      </div>
      <ActionDialog snap={snap} store={store} dialogRef={dialogRef} />
    </div>
  );
}

function PrismMark() {
  return (
    <svg className="brand-mark" viewBox="28 24 56 60" aria-hidden="true">
      <path className="prism-base" d="M 40.5 78.076 A 3.2 3.2 0 0 1 35.7 75.304 L 35.7 48.284 A 1.8 1.8 0 0 1 38.4 46.725 L 48 52.268 A 1.8 1.8 0 0 1 48.9 53.827 L 48.9 72.187 A 1.8 1.8 0 0 1 48 73.745 Z" />
      <path className="prism-violet" d="M 35.7 32.696 A 3.2 3.2 0 0 1 40.5 29.924 L 63.9 43.434 A 1.8 1.8 0 0 1 63.9 46.552 L 54.3 52.095 A 1.8 1.8 0 0 1 52.5 52.095 L 36.6 42.915 A 1.8 1.8 0 0 1 35.7 41.356 Z" />
      <path className="prism-amber" d="M 77.4 51.229 A 3.2 3.2 0 0 1 77.4 56.771 L 54 70.281 A 1.8 1.8 0 0 1 51.3 68.722 L 51.3 57.637 A 1.8 1.8 0 0 1 52.2 56.078 L 68.1 46.899 A 1.8 1.8 0 0 1 69.9 46.899 Z" />
    </svg>
  );
}

function SunIcon() {
  return (
    <svg viewBox="0 0 20 20" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden="true">
      <circle cx="10" cy="10" r="3.5" />
      <path d="M10 2.5v1.6M10 15.9v1.6M2.5 10h1.6M15.9 10h1.6" />
    </svg>
  );
}

function MoonIcon() {
  return (
    <svg viewBox="0 0 20 20" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden="true">
      <path d="M15.8 12.6A6.5 6.5 0 0 1 7.4 4.2a6.5 6.5 0 1 0 8.4 8.4Z" />
    </svg>
  );
}
