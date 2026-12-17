import {
  ActionIcon,
  Alert,
  Badge,
  Group,
  MantineProvider,
  NativeSelect,
  Paper,
  Stack,
  Text,
  TextInput,
  Title,
} from "@mantine/core";
import { flushSync } from "react-dom";
import { useEffect, useRef, useState, type RefObject } from "react";
import { SORT_OPTIONS, classifyEntryKind, displayPath, entryMeta, type EntryKind, type FileEntry } from "../catalog";
import { formatBytes } from "../kernel";
import { withQuery } from "../platform";
import { UploadStore, type QueueItem, type Snapshot } from "./store";
import { theme } from "./theme";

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

export function App({ store }: { store: UploadStore }) {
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
    <MantineProvider
      theme={theme}
      defaultColorScheme="auto"
      {...(snap.theme ? { forceColorScheme: snap.theme } : {})}
    >
      <a className="skip-link" href="#main">跳转到主要内容</a>
      <header className="site-header">
        <Group justify="space-between" className="header-inner">
          <Group gap="sm" wrap="nowrap">
            <PrismMark />
            <div>
              <Text fw={700} lh={1.2}>ZeroPlayer</Text>
              <Text size="sm" c="dimmed">Wi-Fi 文件传输</Text>
            </div>
          </Group>
          <Group gap="xs" className="header-meta">
            <Badge id="storage-badge" className="storage-pill" variant="light" color="gray" hidden={snap.freeText === null} leftSection={<StorageIcon />}>
              <span id="storage-free-text">{snap.freeText}</span>
            </Badge>
            <Badge id="connection-status" variant="light" color={snap.connected === false ? "red" : "violet"} role="status" aria-live="polite" data-connected={snap.connected === null ? undefined : String(snap.connected)}>
              {snap.connectionText}
            </Badge>
            <ActionIcon id="theme-toggle" variant="default" size="lg" aria-label="切换浅色或深色主题" title="切换主题" aria-pressed={snap.dark} onClick={() => store.toggleTheme()}>
              {snap.dark ? <MoonIcon /> : <SunIcon />}
            </ActionIcon>
          </Group>
        </Group>
      </header>

      <main id="main" className="page">
        <h1 className="visually-hidden">Wi-Fi 文件传输</h1>
        <div id="connection-error" className="connection-error" role="alert" hidden={snap.connected !== false}>
          <Alert color="red" variant="light">连接已断开。请检查局域网连接与手机上的 Wi-Fi 文件服务状态。</Alert>
        </div>
        <div className="workspace">
          <UploadColumn snap={snap} store={store} />
          <FilesColumn snap={snap} store={store} />
        </div>
        <p id="announcement" className="visually-hidden" role="status" aria-live="polite" aria-atomic="true">{snap.announcement}</p>
      </main>

      <div id="window-drop-overlay" className="window-drop-overlay" hidden={!snap.dropOverlay} aria-hidden="true">
        <div className="window-drop-card">
          <p>松开即可添加到上传队列</p>
        </div>
      </div>
      <div id="toast" className="toast" hidden={snap.toast === null} aria-hidden="true">{snap.toast}</div>
      <ActionDialog snap={snap} store={store} dialogRef={dialogRef} />
    </MantineProvider>
  );
}

function UploadColumn({ snap, store }: { snap: Snapshot; store: UploadStore }) {
  return (
    <Paper className="panel" component="section" aria-labelledby="upload-title" withBorder radius="lg" p="lg">
      <Stack gap="md">
        <div>
          <Title id="upload-title" order={2} tabIndex={-1}>上传到手机</Title>
          <Text c="dimmed" size="sm">直接传输视频、字幕或任意文件至私有目录</Text>
        </div>
        <div className="destination">
          <div>
            <Text size="xs" c="dimmed">保存到</Text>
            <bdi id="upload-path">{snap.pathLabel}</bdi>
          </div>
          <a className="destination-link" href="#files-title">浏览目录</a>
        </div>
        <div id="drop-zone" className="drop-zone">
          <input
            id="file-input"
            className="visually-hidden"
            type="file"
            multiple
            disabled={snap.fileInputDisabled}
            aria-describedby="upload-hint"
            onChange={(event) => {
              const input = event.currentTarget;
              if (input.files && input.files.length > 0) store.addFiles(input.files);
              input.value = "";
            }}
          />
          <label id="choose-files" className={snap.chooseLabel === "选择文件" ? "zp-button" : "zp-button zp-button-secondary"} htmlFor="file-input">{snap.chooseLabel}</label>
          <span id="upload-hint">支持多选<span className="drag-hint">，或将文件拖放到此处</span></span>
        </div>
        <section id="queue-panel" aria-labelledby="queue-title" hidden={snap.queueHidden}>
          <Group justify="space-between" align="flex-start">
            <div>
              <Title id="queue-title" order={3}>传输队列</Title>
              <Text id="queue-summary" size="sm" c="dimmed">{snap.queueSummary}</Text>
            </div>
            <button id="clear-finished" className="zp-button zp-button-quiet zp-button-sm" type="button" hidden={snap.clearFinishedHidden} onClick={() => store.clearFinished()}>清除已结束</button>
          </Group>
          <div className="actions">
            <button id="start-uploads" className="zp-button" type="button" hidden={snap.startHidden} onClick={() => store.runPending()}>{snap.startLabel}</button>
            <button id="cancel-upload" className="zp-button zp-button-secondary" type="button" hidden={snap.cancelHidden} onClick={() => store.cancelUpload()}>取消当前传输</button>
            <button id="clear-pending" className="zp-button zp-button-quiet zp-button-sm" type="button" hidden={snap.clearPendingHidden} onClick={() => store.clearPending()}>清空待上传</button>
          </div>
          <ol id="queue-list" className="queue-list" aria-labelledby="queue-title">
            {snap.queue.map((item) => <QueueRow key={item.key} item={item} store={store} busy={snap.busy} />)}
          </ol>
        </section>
        <p id="queue-hint" className="hint" role="status" hidden={snap.queueHint === ""}>{snap.queueHint}</p>
        <Alert className="notice" color="yellow" variant="light">
          <span id="security-notice-text">{snap.notice}</span>
        </Alert>
      </Stack>
    </Paper>
  );
}

function QueueRow({ item, store, busy }: { item: QueueItem; store: UploadStore; busy: boolean }) {
  const uploadRetry = item.state === "failed" && item.file !== null && !item.taskId;
  const requery = item.state === "unknown" && Boolean(item.taskId) && !item.tracking;
  const saveRetry = item.state === "failed" && Boolean(item.taskId) && item.canRetry && !item.tracking;
  const removable = item.state === "pending";
  const hasActions = removable || uploadRetry || requery || saveRetry;
  return (
    <li className="queue-item" data-state={item.state}>
      <div className="item-heading">
        <bdi className="item-name">{item.name}</bdi>
        <span className="item-size">{formatBytes(item.size)}</span>
      </div>
      <div className="item-meta-row">
        <p className="item-status">{item.status}</p>
        <p className="item-destination">目标：{displayPath(item.path)}</p>
      </div>
      <p className="item-detail" hidden={item.detail === ""}>{item.detail}</p>
      <div className="progress-row" hidden={item.progressHidden}>
        <progress
          max={100}
          value={item.progressValue ?? undefined}
          aria-label={item.progressAria}
          ref={(node) => {
            if (node && item.progressValue === null) node.removeAttribute("value");
          }}
        />
        <span className="progress-label" hidden={item.progressLabelHidden}>{item.progressLabel}</span>
      </div>
      <div className="item-actions" hidden={!hasActions}>
        {removable ? <button className="zp-button zp-button-quiet zp-button-sm" type="button" aria-label={`移除：${item.name}`} onClick={() => store.removePending(item.key)}>移除</button> : null}
        {uploadRetry ? <button className="zp-button zp-button-quiet zp-button-sm" type="button" aria-label={`重新上传：${item.name}`} disabled={busy} onClick={() => store.retryUpload(item.key)}>重新上传</button> : null}
        {requery ? <button className="zp-button zp-button-quiet zp-button-sm" type="button" aria-label={`重新查询：${item.name}`} onClick={() => store.requery(item.key)}>重新查询</button> : null}
        {saveRetry ? <button className="zp-button zp-button-quiet zp-button-sm" type="button" aria-label={`重试保存：${item.name}`} onClick={() => store.retrySave(item.key)}>重试保存</button> : null}
        {saveRetry && item.taskId ? <a className="zp-button zp-button-quiet zp-button-sm" href={`/api/uploads/${encodeURIComponent(item.taskId)}/download`} download aria-label={`下载已接收文件：${item.name}`}>下载已接收文件</a> : null}
      </div>
    </li>
  );
}

function FilesColumn({ snap, store }: { snap: Snapshot; store: UploadStore }) {
  return (
    <Paper className="panel" component="section" aria-labelledby="files-title" withBorder radius="lg" p="lg">
      <Stack gap="sm">
        <Group justify="space-between" align="flex-start">
          <Group gap="xs">
            <Title id="files-title" order={2} tabIndex={-1}>手机文件</Title>
            <Badge id="files-count" variant="light" hidden={snap.filesCountHidden}>{snap.filesCountText}</Badge>
          </Group>
          <Group gap="xs">
            <button id="create-folder" className="zp-button zp-button-secondary zp-button-sm" type="button" disabled={snap.createDisabled} onClick={() => store.openCreate()}>新建文件夹</button>
            <button id="refresh-files" className="zp-button zp-button-quiet zp-button-sm" type="button" onClick={() => store.refresh()}>刷新</button>
          </Group>
        </Group>
        <nav className="breadcrumbs-bar" aria-label="当前目录">
          <ol id="breadcrumbs" className="breadcrumbs">
            {snap.breadcrumbs.map((crumb) => (
              <li key={crumb.path || "root"}>
                <button type="button" aria-current={crumb.current ? "page" : undefined} onClick={() => store.loadFiles(crumb.path)}>{crumb.name}</button>
              </li>
            ))}
          </ol>
        </nav>
        <Group align="flex-end" grow className="files-toolbar">
          <TextInput
            id="files-search"
            label="筛选当前目录文件"
            placeholder="搜索当前目录…"
            value={snap.search}
            autoComplete="off"
            classNames={{ label: "visually-hidden" }}
            onChange={(event) => store.setSearch(event.currentTarget.value)}
            rightSection={
              <button id="files-search-clear" className="search-clear" type="button" aria-label="清除搜索" hidden={snap.search.length === 0} onClick={() => { store.clearSearch(); document.getElementById("files-search")?.focus(); }}>×</button>
            }
          />
          <NativeSelect
            id="files-sort"
            label="排序方式"
            aria-label="排序方式"
            classNames={{ label: "visually-hidden" }}
            value={snap.sort}
            data={[...SORT_OPTIONS]}
            onChange={(event) => store.setSort(event.currentTarget.value)}
          />
        </Group>
        <a className="return-upload" href="#upload-title">返回上传</a>
        <p id="files-state" className="list-state" role="status" data-error={snap.filesError ? "true" : "false"} hidden={snap.filesStateHidden}>
          {snap.filesStateText}
          {snap.filesStateAction === "root" ? <> <button className="zp-button zp-button-quiet zp-button-sm" type="button" onClick={() => store.loadFiles("")}>打开根目录</button></> : null}
        </p>
        <ul id="files-list" className="entry-list" aria-label="当前目录内容">
          {snap.entries.map((entry) => <FileRow key={`${entry.device}:${entry.inode}`} entry={entry} store={store} />)}
          {snap.remaining > 0 ? (
            <li className="entry-item entry-more-row">
              <button className="zp-button zp-button-secondary zp-button-sm" type="button" onClick={() => store.showMore()}>显示更多（剩余 {snap.remaining} 项）</button>
            </li>
          ) : null}
        </ul>
      </Stack>
    </Paper>
  );
}

function FileRow({ entry, store }: { entry: FileEntry; store: UploadStore }) {
  const kind = classifyEntryKind(entry);
  return (
    <li className="entry-item">
      <div className="entry-main">
        <KindMark kind={kind} />
        <div className="entry-info">
          {entry.type === "directory"
            ? <button className="entry-name entry-name-button" type="button" onClick={() => store.loadFiles(entry.path)}><bdi>{entry.name}</bdi></button>
            : <span className="entry-name"><bdi>{entry.name}</bdi></span>}
          <p className="entry-meta">{entryMeta(entry)}</p>
        </div>
      </div>
      <div className="entry-tools">
        {entry.type === "file" ? <a className="zp-button zp-button-quiet zp-button-sm" href={withQuery("/api/download", { path: entry.path })} aria-label={`下载：${entry.name}`}>下载</a> : null}
        <details className="entry-management" onToggle={(event) => flipMenu(event.currentTarget)}>
          <summary aria-label={`管理：${entry.name}`}>管理</summary>
          <div className="entry-actions">
            <button className="zp-button zp-button-quiet" type="button" aria-label={`重命名：${entry.name}`} onClick={() => { closeOpenMenus(); store.openRename(entry); }}>重命名</button>
            <button className="zp-button zp-button-quiet" type="button" aria-label={`移动：${entry.name}`} onClick={() => { closeOpenMenus(); store.openMove(entry); }}>移动</button>
            <button className="zp-button zp-button-danger-quiet" type="button" aria-label={`删除：${entry.name}`} onClick={() => { closeOpenMenus(); store.openDelete(entry); }}>删除</button>
          </div>
        </details>
      </div>
    </li>
  );
}

function ActionDialog({ snap, store, dialogRef }: { snap: Snapshot; store: UploadStore; dialogRef: RefObject<HTMLDialogElement | null> }) {
  const dialog = snap.dialog;
  return (
    <dialog
      id="action-dialog"
      ref={dialogRef}
      aria-labelledby="dialog-title"
      aria-describedby="dialog-description"
      onCancel={(event) => {
        if (store.isDialogPending()) event.preventDefault();
      }}
      onClose={() => store.handleDialogClose()}
    >
      <form id="action-form" onSubmit={(event) => { event.preventDefault(); void store.submitDialog(); }}>
        <div className="dialog-header">
          <h2 id="dialog-title">{dialog?.title ?? ""}</h2>
          <p id="dialog-description" className="dialog-description" hidden={!dialog?.description}>{dialog?.description ?? ""}</p>
        </div>
        <div id="dialog-fields" className="dialog-fields">
          {dialog?.kind === "name" ? (
            <>
              <label className="field-label" htmlFor="dialog-name">名称</label>
              <input id="dialog-name" name="name" className="text-field" required autoComplete="off" autoFocus value={dialog.name} onChange={(event) => store.setDialogName(event.currentTarget.value)} />
            </>
          ) : null}
          {dialog?.kind === "move" ? (
            <>
              <p className="picker-current">{dialog.current}</p>
              <p className="picker-state" role="status">{dialog.status}</p>
              <ul className="directory-list" aria-label="可选的目标文件夹">
                {dialog.showUp ? (
                  <li>
                    <button className="directory-link" type="button" onClick={() => store.browseMove(dialog.upPath)}>上一级文件夹</button>
                  </li>
                ) : null}
                {dialog.directories.map((directory) => (
                  <li key={directory.path}>
                    <button className="directory-link" type="button" onClick={() => store.browseMove(directory.path)}>{directory.name}</button>
                  </li>
                ))}
              </ul>
              <button className="zp-button zp-button-quiet zp-button-sm" type="button" hidden={dialog.retryHidden} onClick={() => store.browseMove(dialog.requestedPath)}>重试读取文件夹</button>
            </>
          ) : null}
        </div>
        <p id="dialog-error" className="dialog-error" role="alert" hidden={!dialog?.error}>{dialog?.error ?? ""}</p>
        <div className="dialog-actions">
          <button id="dialog-cancel" className="zp-button zp-button-secondary" type="button" disabled={dialog?.pending === true} onClick={() => dialogRef.current?.close()}>取消</button>
          <button id="dialog-submit" className={dialog?.danger ? "zp-button zp-button-danger" : "zp-button"} type="submit" disabled={dialog?.pending === true || dialog?.submitDisabled === true}>{dialog?.submitLabel ?? "确定"}</button>
        </div>
      </form>
    </dialog>
  );
}

const kindPaths: Record<EntryKind, string[]> = {
  folder: ["M2.75 5.75A1.75 1.75 0 0 1 4.5 4h3.1c.46 0 .9.2 1.2.54l1.05 1.18c.3.34.74.53 1.2.53h4.45a1.75 1.75 0 0 1 1.75 1.75v6.25A1.75 1.75 0 0 1 15.5 16h-11a1.75 1.75 0 0 1-1.75-1.75V5.75Z"],
  video: ["M3.5 5.5A1.75 1.75 0 0 1 5.25 3.75h9.5A1.75 1.75 0 0 1 16.5 5.5v9a1.75 1.75 0 0 1-1.75 1.75h-9.5A1.75 1.75 0 0 1 3.5 14.5v-9Z", "m8.5 7.4 4 2.6-4 2.6V7.4Z"],
  subtitle: ["M3.5 5.25A1.75 1.75 0 0 1 5.25 3.5h9.5A1.75 1.75 0 0 1 16.5 5.25v9.5a1.75 1.75 0 0 1-1.75 1.75h-9.5A1.75 1.75 0 0 1 3.5 14.75v-9.5Z", "M6.5 11.5h3.5M11.5 11.5h2M6.5 13.75h2.25M10.25 13.75h3.25"],
  audio: ["M8 14.25a1.75 1.75 0 0 1-3.5 0 1.75 1.75 0 0 1 3.5 0Z", "M16 12.75a1.75 1.75 0 0 1-3.5 0 1.75 1.75 0 0 1 3.5 0Z", "M8 14.25V5.75l8-1.5v8.5"],
  image: ["M3.5 5.25A1.75 1.75 0 0 1 5.25 3.5h9.5A1.75 1.75 0 0 1 16.5 5.25v9.5a1.75 1.75 0 0 1-1.75 1.75h-9.5A1.75 1.75 0 0 1 3.5 14.75v-9.5Z", "m5.5 13.5 3-3.25 2.25 2.25 2-2.25 1.75 2", "M7.5 7.5h.01"],
  file: ["M5.5 3.5h6l3.5 3.5v9.5a1.5 1.5 0 0 1-1.5 1.5h-8A1.5 1.5 0 0 1 4 16.5V5A1.5 1.5 0 0 1 5.5 3.5Z", "M11.5 3.5V7H15"],
};

function KindMark({ kind }: { kind: EntryKind }) {
  return (
    <span className="entry-icon" data-kind={kind} aria-hidden="true">
      <svg viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
        {kindPaths[kind].map((d) => <path key={d} d={d} />)}
      </svg>
    </span>
  );
}

function closeOpenMenus() {
  document.querySelectorAll("details.entry-management[open]").forEach((node) => {
    (node as HTMLDetailsElement).open = false;
  });
}

function flipMenu(menu: HTMLDetailsElement) {
  if (!menu.open) {
    menu.classList.remove("flip-up");
    return;
  }
  document.querySelectorAll("details.entry-management[open]").forEach((node) => {
    if (node !== menu) (node as HTMLDetailsElement).open = false;
  });
  menu.classList.toggle("flip-up", window.innerHeight - menu.getBoundingClientRect().bottom < 220);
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

function StorageIcon() {
  return (
    <svg viewBox="0 0 20 20" width="14" height="14" fill="none" stroke="currentColor" strokeWidth="1.6" aria-hidden="true">
      <rect x="3" y="4" width="14" height="12" rx="2.5" />
      <path d="M3 11.5h14M13.5 13.75h.01" />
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
