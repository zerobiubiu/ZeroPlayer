import {
  deleteConfirmation,
  describeMoveDestination,
  displayPath,
  filterEntries,
  isSortMode,
  parentPath,
  sortEntries,
  validListing,
  type FileEntry,
  type SortMode,
} from "../catalog";
import { formatBytes } from "../kernel";
import { delay, parseJson, readStorage, removeStorage, serverError, withQuery, writeStorage } from "../platform";
import { TERMINAL_STATES, taskLabel, transferProgress, type QueueState } from "../transfer";
import { NOTICE_OPEN, NOTICE_PIN, RENDER_BATCH_SIZE, SORT_STORAGE_KEY, TASK_STORAGE_KEY, THEME_STORAGE_KEY } from "./preferences";

export interface QueueItem {
  key: number;
  name: string;
  size: number;
  path: string;
  file: File | null;
  taskId: string | null;
  state: QueueState;
  tracking: boolean;
  canRetry: boolean;
  status: string;
  detail: string;
  progressHidden: boolean;
  progressLabelHidden: boolean;
  progressValue: number | null;
  progressLabel: string;
  progressAria: string;
}

interface NameDialog {
  kind: "name";
  mode: "create" | "rename";
  title: string;
  description: string;
  submitLabel: string;
  danger: boolean;
  name: string;
  error: string;
  pending: boolean;
  submitDisabled: boolean;
  parent: string;
  entry: FileEntry | null;
}

interface DeleteDialog {
  kind: "delete";
  title: string;
  description: string;
  submitLabel: string;
  danger: boolean;
  error: string;
  pending: boolean;
  submitDisabled: boolean;
  entry: FileEntry;
}

interface MoveDialog {
  kind: "move";
  title: string;
  description: string;
  submitLabel: string;
  danger: boolean;
  error: string;
  pending: boolean;
  submitDisabled: boolean;
  entry: FileEntry;
  current: string;
  status: string;
  retryHidden: boolean;
  showUp: boolean;
  upPath: string;
  directories: { name: string; path: string }[];
  destination: string | null;
  requestedPath: string;
}

interface ClearDialog {
  kind: "clear";
  title: string;
  description: string;
  submitLabel: string;
  danger: boolean;
  error: string;
  pending: boolean;
  submitDisabled: boolean;
}

export type DialogState = NameDialog | DeleteDialog | MoveDialog | ClearDialog;

export interface Crumb {
  name: string;
  path: string;
  current: boolean;
}

export interface Snapshot {
  theme: "light" | "dark" | null;
  dark: boolean;
  connected: boolean | null;
  connectionText: string;
  notice: string;
  freeText: string | null;
  pathLabel: string;
  search: string;
  sort: SortMode;
  filesError: boolean;
  filesStateHidden: boolean;
  filesStateText: string;
  filesStateAction: "root" | null;
  filesCountHidden: boolean;
  filesCountText: string;
  breadcrumbs: Crumb[];
  entries: FileEntry[];
  remaining: number;
  fileInputDisabled: boolean;
  createDisabled: boolean;
  chooseLabel: string;
  startHidden: boolean;
  startLabel: string;
  cancelHidden: boolean;
  clearPendingHidden: boolean;
  clearFinishedHidden: boolean;
  queueHidden: boolean;
  queueSummary: string;
  queueHint: string;
  queue: QueueItem[];
  busy: boolean;
  toast: string | null;
  announcement: string;
  dropOverlay: boolean;
  dragging: boolean;
  dialog: DialogState | null;
}

type UploadResult =
  | { kind: "accepted"; taskId: string }
  | { kind: "failed" | "unknown" | "canceled"; detail: string };

function errorMessage(error: unknown, fallback: string) {
  return error instanceof Error && error.message ? error.message : fallback;
}

export class UploadStore {
  private listeners = new Set<(sync: boolean) => void>();
  private started = false;
  private nextKey = 1;
  private queue: QueueItem[] = [];
  private tracked = new Set<QueueItem>();
  private batchPollRunning = false;
  private entries: FileEntry[] = [];
  private currentPath = "";
  private requestedPath = "";
  private pathReady = false;
  private configLoaded = false;
  private filesLoading = false;
  private filesSequence = 0;
  private filesError = false;
  private filesStateHidden = false;
  private filesStateText = "正在读取目录…";
  private filesStateAction: "root" | null = null;
  private filesCountHidden = true;
  private filesCountText = "";
  private search = "";
  private sort: SortMode = "name-asc";
  private visibleLimit = RENDER_BATCH_SIZE;
  private pathLabel = "正在读取目录…";
  private theme: "light" | "dark" | null = null;
  private connected: boolean | null = null;
  private notice = NOTICE_OPEN;
  private freeText: string | null = null;
  private busy = false;
  private activeRequest: XMLHttpRequest | null = null;
  private activeCancelable = false;
  private queueHint = "";
  private toast: string | null = null;
  private toastTimer: number | null = null;
  private announcement = "";
  private dropOverlay = false;
  private dragging = false;
  private dialog: DialogState | null = null;
  private dialogTrigger: HTMLElement | null = null;
  private generation = 0;
  private pickerSequence = 0;
  private refreshTimer: number | null = null;
  private authReloading = false;

  constructor() {
    const savedTheme = readStorage(THEME_STORAGE_KEY);
    if (savedTheme === "light" || savedTheme === "dark") this.theme = savedTheme;
    const savedSort = readStorage(SORT_STORAGE_KEY);
    if (savedSort && isSortMode(savedSort)) this.sort = savedSort;
    this.applyTheme();
  }

  subscribe(listener: (sync: boolean) => void) {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  getSnapshot(): Snapshot {
    const visible = this.pathReady ? sortEntries(filterEntries(this.entries, this.search), this.sort) : [];
    const shown = visible.slice(0, this.visibleLimit);
    const pending = this.queue.filter((item) => item.state === "pending").length;
    const saved = this.queue.filter((item) => item.state === "completed").length;
    const ended = this.queue.filter((item) => TERMINAL_STATES.has(item.state)).length;
    const summary = [`${this.queue.length} 个文件`];
    if (pending) summary.push(`${pending} 个待上传`);
    if (saved) summary.push(`${saved} 个已保存`);
    return {
      theme: this.theme,
      dark: this.isDark(),
      connected: this.connected,
      connectionText: this.connected === null ? "正在连接" : this.connected ? "已连接" : "未连接",
      notice: this.notice,
      freeText: this.freeText,
      pathLabel: this.pathLabel,
      search: this.search,
      sort: this.sort,
      filesError: this.filesError,
      filesStateHidden: this.filesStateHidden,
      filesStateText: this.filesStateText,
      filesStateAction: this.filesStateAction,
      filesCountHidden: this.filesCountHidden,
      filesCountText: this.filesCountText,
      breadcrumbs: this.crumbs(),
      entries: shown,
      remaining: Math.max(0, visible.length - shown.length),
      fileInputDisabled: this.fileInputDisabled(),
      createDisabled: !this.pathReady || this.filesLoading,
      chooseLabel: pending || this.busy ? "添加文件" : "选择文件",
      startHidden: this.busy || pending === 0,
      startLabel: `上传 ${pending} 个文件`,
      cancelHidden: !this.activeRequest || !this.activeCancelable,
      clearPendingHidden: pending < 2,
      clearFinishedHidden: ended === 0,
      queueHidden: this.queue.length === 0,
      queueSummary: summary.join(" · "),
      queueHint: this.queueHint,
      queue: this.queue.map((item) => ({ ...item })),
      busy: this.busy,
      toast: this.toast,
      announcement: this.announcement,
      dropOverlay: this.dropOverlay,
      dragging: this.dragging,
      dialog: this.dialog,
    };
  }

  start() {
    if (this.started) return;
    this.started = true;
    const media = window.matchMedia?.("(prefers-color-scheme: dark)");
    media?.addEventListener?.("change", () => {
      if (!this.theme) this.emit(false);
    });
    this.restoreTasks();
    void this.initializeFiles();
  }

  isDialogOpen() {
    return this.dialog !== null;
  }

  isDialogPending() {
    return this.dialog?.pending === true;
  }

  isBusy() {
    return this.busy;
  }

  fileInputDisabled() {
    return !this.pathReady || (this.filesLoading && this.requestedPath !== this.currentPath);
  }

  toggleTheme() {
    const next = this.isDark() ? "light" : "dark";
    this.theme = next;
    writeStorage(THEME_STORAGE_KEY, next);
    this.applyTheme();
    this.announce(next === "dark" ? "已切换为深色主题" : "已切换为浅色主题", true, true);
  }

  setSearch(value: string) {
    this.search = value;
    this.visibleLimit = RENDER_BATCH_SIZE;
    if (this.pathReady) this.syncFilesText();
    this.emit(false);
  }

  clearSearch() {
    this.setSearch("");
  }

  setSort(value: string) {
    if (!isSortMode(value) || value === this.sort) return;
    this.sort = value;
    writeStorage(SORT_STORAGE_KEY, value);
    this.visibleLimit = RENDER_BATCH_SIZE;
    if (this.pathReady) this.syncFilesText();
    this.emit(false);
  }

  showMore() {
    this.visibleLimit += RENDER_BATCH_SIZE;
    this.emit(false);
  }

  refresh() {
    if (this.configLoaded) void this.loadFiles(this.requestedPath);
    else void this.initializeFiles();
  }

  loadFiles(path: string) {
    return this.loadFilesInternal(path);
  }

  reportSkippedDirectories(count: number) {
    if (count > 0) this.announce("文件夹不能直接拖放上传。请先创建文件夹，再选择其中的文件。", true, true);
  }

  addFiles(files: Iterable<File>) {
    if (this.fileInputDisabled()) {
      this.announce("请先等待文件夹读取完成，再选择文件。", true, true);
      return;
    }
    let added = 0;
    for (const file of files) {
      this.queue.push(this.makeItem(file.name, file.size, this.currentPath, file, null));
      added += 1;
    }
    if (added) this.announce(`已添加 ${added} 个待上传文件。`, true, true);
  }

  setDragging(active: boolean) {
    if (this.dragging === active) return;
    this.dragging = active;
    this.emit(false);
  }

  setDropOverlay(active: boolean) {
    const visible = active && !this.fileInputDisabled();
    if (this.dropOverlay === visible) return;
    this.dropOverlay = visible;
    this.emit(false);
  }

  runPending() {
    void this.runQueue(this.queue.filter((item) => item.state === "pending"));
  }

  retryUpload(key: number) {
    const item = this.find(key);
    if (!item) return;
    void this.runQueue([item]);
  }

  removePending(key: number) {
    const item = this.find(key);
    if (!item || item.state !== "pending") return;
    const name = item.name;
    this.removeItem(item);
    this.announce(`已从待上传中移除 ${name}。`, true, true);
  }

  clearPending() {
    for (const item of [...this.queue]) {
      if (item.state === "pending") this.removeItem(item);
    }
    this.announce("已清空待上传文件。", true, true);
  }

  clearFinished() {
    const needsConfirm = this.queue.some((item) => item.taskId && (item.state === "failed" || item.state === "unknown"));
    if (needsConfirm) {
      this.openDialog({
        kind: "clear",
        title: "清除传输记录",
        description: "手机文件不变；清除后无法从本页查询或恢复这些任务。",
        submitLabel: "清除记录",
        danger: false,
        error: "",
        pending: false,
        submitDisabled: false,
      });
      return;
    }
    this.clearTerminal();
    this.announce("已清除结束的传输记录。", true, true);
  }

  cancelUpload() {
    if (this.activeRequest && this.activeCancelable) this.activeRequest.abort();
  }

  retrySave(key: number) {
    const item = this.find(key);
    if (!item) return;
    void this.retryTask(item);
  }

  requery(key: number) {
    const item = this.find(key);
    if (item) this.trackTask(item);
  }

  openCreate() {
    const parent = this.currentPath;
    this.openDialog({
      kind: "name",
      mode: "create",
      title: "新建文件夹",
      description: `位于：${displayPath(parent)}`,
      submitLabel: "创建",
      danger: false,
      name: "",
      error: "",
      pending: false,
      submitDisabled: false,
      parent,
      entry: null,
    });
  }

  openRename(entry: FileEntry) {
    this.openDialog({
      kind: "name",
      mode: "rename",
      title: "重命名",
      description: "",
      submitLabel: "保存",
      danger: false,
      name: entry.name,
      error: "",
      pending: false,
      submitDisabled: false,
      parent: "",
      entry,
    });
  }

  openDelete(entry: FileEntry) {
    const directory = entry.type === "directory";
    this.openDialog({
      kind: "delete",
      title: `删除${directory ? "文件夹" : "文件"}`,
      description: deleteConfirmation(entry),
      submitLabel: "确认删除",
      danger: true,
      error: "",
      pending: false,
      submitDisabled: false,
      entry,
    });
  }

  openMove(entry: FileEntry) {
    const opened = this.openDialog({
      kind: "move",
      title: "移动",
      description: entry.name,
      submitLabel: "移动到此处",
      danger: false,
      error: "",
      pending: false,
      submitDisabled: true,
      entry,
      current: "正在读取文件夹…",
      status: "",
      retryHidden: true,
      showUp: false,
      upPath: "",
      directories: [],
      destination: null,
      requestedPath: this.currentPath,
    });
    if (opened) void this.browseMove(this.currentPath);
  }

  setDialogName(name: string) {
    if (this.dialog?.kind === "name") {
      this.dialog.name = name;
      this.emit(false);
    }
  }

  browseMove(path: string) {
    return this.browseMoveInternal(path);
  }

  async submitDialog() {
    const dialog = this.dialog;
    if (!dialog || dialog.pending || dialog.submitDisabled) return;
    dialog.pending = true;
    dialog.error = "";
    this.emit(true);
    try {
      const message = await this.perform(dialog);
      if (this.dialog !== dialog) return;
      this.dialog = null;
      this.generation += 1;
      this.emit(true);
      this.announce(message, true, true);
      if (this.pathReady) void this.loadFilesInternal(this.currentPath);
    } catch (error) {
      if (this.dialog !== dialog) return;
      dialog.pending = false;
      dialog.error = errorMessage(error, "操作失败，请重试。");
      this.emit(true);
    }
  }

  handleDialogClose() {
    this.generation += 1;
    const trigger = this.dialogTrigger;
    this.dialogTrigger = null;
    if (this.dialog) {
      this.dialog = null;
      this.emit(false);
    }
    if (trigger?.isConnected) trigger.focus();
    else document.getElementById("refresh-files")?.focus();
  }

  private openDialog(dialog: DialogState) {
    if (this.dialog) return false;
    this.generation += 1;
    this.dialogTrigger = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    this.dialog = dialog;
    this.emit(true);
    return true;
  }

  private async perform(dialog: DialogState) {
    if (dialog.kind === "name") {
      if (dialog.mode === "create") {
        await this.api("/api/folders", { path: dialog.parent, name: dialog.name }, "POST");
        return "文件夹已创建。";
      }
      if (!dialog.entry) throw new Error("操作失败，请重试。");
      await this.api("/api/rename", { path: dialog.entry.path, name: dialog.name }, "POST");
      return "名称已更新。";
    }
    if (dialog.kind === "delete") {
      const { path, type, device, inode } = dialog.entry;
      await this.api("/api/delete", { path, type, device, inode }, "POST");
      void this.updateStorageBadge();
      return "已删除。";
    }
    if (dialog.kind === "move") {
      if (dialog.destination === null) throw new Error("请先选择目标文件夹");
      await this.api("/api/move", { path: dialog.entry.path, destination: dialog.destination }, "POST");
      return "已移动。";
    }
    this.clearTerminal();
    return "已清除结束的传输记录。";
  }

  private async browseMoveInternal(path: string) {
    const dialog = this.dialog;
    if (!dialog || dialog.kind !== "move") return;
    const generation = this.generation;
    const sequence = ++this.pickerSequence;
    dialog.requestedPath = path;
    dialog.destination = null;
    dialog.submitDisabled = true;
    dialog.status = "正在读取文件夹…";
    dialog.retryHidden = true;
    dialog.directories = [];
    dialog.showUp = false;
    this.emit(false);
    try {
      const body = await this.api("/api/files", { path, type: "directory" });
      if (!validListing(body)) throw new Error("设备返回了无法识别的文件列表");
      if (generation !== this.generation || sequence !== this.pickerSequence || this.dialog !== dialog) return;
      dialog.destination = body.path;
      dialog.current = `目标文件夹：${displayPath(body.path)}`;
      dialog.showUp = Boolean(body.path);
      dialog.upPath = body.path ? parentPath(body.path) : "";
      dialog.directories = body.entries
        .filter((item) => item.type === "directory")
        .map((item) => ({ name: item.name, path: item.path }));
      const destination = body.path;
      const decision = describeMoveDestination(dialog.entry, destination, dialog.directories.length);
      dialog.status = decision.status;
      dialog.submitDisabled = decision.submitDisabled;
      this.emit(false);
    } catch (error) {
      if (generation !== this.generation || sequence !== this.pickerSequence || this.dialog !== dialog) return;
      dialog.status = `读取失败：${errorMessage(error, "读取失败")}。`;
      dialog.retryHidden = false;
      this.emit(false);
    }
  }

  private async initializeFiles() {
    const sequence = this.filesSequence;
    this.filesStateHidden = false;
    this.filesError = false;
    this.filesStateAction = null;
    this.filesStateText = "正在连接文件服务…";
    this.emit(false);
    try {
      const config = await this.api("/api/config");
      if (typeof config.initialPath !== "string") throw new Error("设备没有返回有效的初始文件夹");
      if ("freeBytes" in config) this.applyFreeBytes(config.freeBytes);
      if (typeof config.pinRequired === "boolean") this.notice = config.pinRequired ? NOTICE_PIN : NOTICE_OPEN;
      this.configLoaded = true;
      if (sequence !== this.filesSequence) return;
      await this.loadFilesInternal(config.initialPath);
    } catch (error) {
      if (sequence !== this.filesSequence) return;
      this.filesError = true;
      this.setConnection(false);
      if (!this.pathReady) this.pathLabel = "未读取目录";
      this.filesStateHidden = false;
      this.filesStateText = `连接失败：${errorMessage(error, "连接失败")}。请刷新重试。`;
      this.emit(false);
    }
  }

  private async loadFilesInternal(path: string) {
    const sequence = ++this.filesSequence;
    this.requestedPath = path;
    this.filesLoading = true;
    if (path !== this.currentPath && this.search) this.search = "";
    this.filesStateHidden = false;
    this.filesError = false;
    this.filesStateAction = null;
    this.filesStateText = "正在读取文件…";
    this.emit(false);
    try {
      const body = await this.api("/api/files", { path });
      if (!validListing(body)) throw new Error("设备返回了无法识别的文件列表");
      if (sequence !== this.filesSequence) return;
      this.currentPath = body.path;
      this.entries = body.entries;
      this.pathReady = true;
      this.pathLabel = displayPath(body.path);
      this.visibleLimit = RENDER_BATCH_SIZE;
      this.syncFilesText();
    } catch (error) {
      if (sequence !== this.filesSequence) return;
      this.filesError = true;
      this.filesStateHidden = false;
      this.filesStateText = `读取失败：${errorMessage(error, "读取失败")}。${this.pathReady ? "仍显示上一次读取的目录。" : "请刷新重试。"}`;
      this.filesStateAction = !this.pathReady && path ? "root" : null;
      if (!this.pathReady) this.pathLabel = "未读取目录";
    } finally {
      if (sequence === this.filesSequence) {
        this.filesLoading = false;
        this.emit(false);
      }
    }
  }

  private syncFilesText() {
    if (!this.pathReady) return;
    this.filesError = false;
    this.filesStateAction = null;
    const trimmed = this.search.trim();
    const visible = sortEntries(filterEntries(this.entries, this.search), this.sort);
    if (this.entries.length === 0) {
      this.filesCountHidden = true;
      this.filesCountText = "";
    } else {
      this.filesCountHidden = false;
      this.filesCountText = trimmed ? `${visible.length} / ${this.entries.length}` : `${this.entries.length} 项`;
    }
    if (visible.length === 0) {
      this.filesStateHidden = false;
      this.filesStateText = trimmed
        ? `未找到包含“${trimmed}”的项目`
        : "当前文件夹为空，可在左侧选择文件上传";
    } else {
      this.filesStateHidden = true;
    }
  }

  private async runQueue(items: QueueItem[]) {
    if (this.busy || items.length === 0) return;
    this.busy = true;
    let paused = false;
    this.emit(true);
    try {
      for (const item of items) {
        if (!item.file || item.taskId || (item.state !== "pending" && item.state !== "failed")) continue;
        this.setState(item, "uploading", "正在传输", "", true);
        this.setProgress(item, 0, item.size, "传输进度", 0, true);
        const result = await this.upload(item);
        if (!this.queue.includes(item) && result.kind !== "accepted") continue;
        if (result.kind === "accepted") {
          item.taskId = result.taskId;
          item.file = null;
          this.saveTasks();
          item.progressHidden = true;
          this.trackTask(item);
        } else {
          item.progressHidden = true;
          if (result.kind !== "failed") item.file = null;
          if (result.kind === "canceled") {
            this.setState(item, "canceled", "已请求取消传输", result.detail, false);
            await delay(250);
          } else if (result.kind === "unknown") {
            this.setState(item, "unknown", "接收状态未知", `${result.detail} 请先查看手机记录或目标目录，再决定是否重新上传。`, false);
            paused = true;
            break;
          } else {
            this.setState(item, "failed", "上传失败", result.detail, false);
          }
        }
      }
    } finally {
      this.busy = false;
      this.activeRequest = null;
      this.activeCancelable = false;
      const pending = this.queue.some((item) => item.state === "pending");
      this.announce(
        paused
          ? "队列已暂停，请确认接收状态并检查连接后继续。"
          : `本次传输已结束。${pending ? "其余文件仍待上传。" : "保存结果见队列。"}`,
        false,
        false,
      );
    }
  }

  private upload(item: QueueItem) {
    return new Promise<UploadResult>((resolve) => {
      const request = new XMLHttpRequest();
      const file = item.file;
      if (!file) {
        resolve({ kind: "failed", detail: "无法发起上传，请检查浏览器后重试。" });
        return;
      }
      let settled = false;
      const startedAt = Date.now();
      this.activeRequest = request;
      this.activeCancelable = true;
      this.emit(true);

      const finish = (result: UploadResult) => {
        if (settled) return;
        settled = true;
        if (this.activeRequest === request) {
          this.activeRequest = null;
          this.activeCancelable = false;
        }
        this.emit(false);
        resolve(result);
      };

      request.upload.addEventListener("progress", (event) => {
        if (settled) return;
        const elapsed = (Date.now() - startedAt) / 1000;
        const speed = elapsed >= 0.25 && event.loaded > 0 ? event.loaded / elapsed : 0;
        this.setProgress(item, event.loaded, event.lengthComputable ? event.total : item.size, "传输进度", speed, false);
      });
      request.upload.addEventListener("load", () => {
        if (settled) return;
        this.setProgress(item, 1, 1, "传输进度", 0, false);
        this.setState(item, "uploading", "传输完成，等待设备确认接收", "", false);
        this.activeCancelable = false;
        this.emit(false);
      });
      request.addEventListener("load", () => {
        if (request.status === 401) {
          this.handleUnauthorized();
          finish({ kind: "failed", detail: "访问口令已失效，请重新验证。" });
          return;
        }
        this.setConnection(true);
        const body = parseJson(request.responseText);
        const taskId = body && typeof body === "object" && "taskId" in body && typeof body.taskId === "string" ? body.taskId : "";
        if (request.status < 200 || request.status >= 300 || (body && typeof body === "object" && "error" in body && body.error)) {
          const rejected = request.status >= 400 && (request.status < 500 || request.status === 507);
          finish({ kind: rejected ? "failed" : "unknown", detail: serverError(body, request.status) });
        } else if (!taskId) {
          finish({ kind: "unknown", detail: "设备没有返回任务编号，文件可能已被接收。" });
        } else {
          finish({ kind: "accepted", taskId });
        }
      });
      request.addEventListener("error", () => {
        this.setConnection(false);
        finish({ kind: "unknown", detail: "连接中断，无法确认手机是否已接收。" });
      });
      request.addEventListener("abort", () => {
        finish({ kind: "canceled", detail: "已请求取消传输。设备可能已接收部分或全部数据，请检查目标文件夹后再重试。" });
      });
      try {
        request.open("POST", withQuery("/api/uploads", { path: item.path, name: item.name }));
        request.setRequestHeader("Content-Type", file.type || "application/octet-stream");
        request.send(file);
      } catch {
        finish({ kind: "failed", detail: "无法发起上传，请检查浏览器后重试。" });
      }
    });
  }

  private async retryTask(item: QueueItem) {
    if (!this.queue.includes(item) || item.state !== "failed" || !item.taskId || !item.canRetry || item.tracking) return;
    this.setState(item, "retrying", "正在请求重试保存", "", false);
    try {
      const result = await this.api(`/api/uploads/${encodeURIComponent(item.taskId)}/retry`, undefined, "POST");
      if (result.taskId !== item.taskId) throw new Error("设备没有返回有效的原任务编号");
      if (this.queue.includes(item)) this.trackTask(item);
    } catch (error) {
      if (this.queue.includes(item)) {
        this.setState(item, "unknown", "重试状态未知", `重试请求未确认：${errorMessage(error, "重试失败")}。请重新查询任务状态。`, false);
      }
    }
  }

  private trackTask(item: QueueItem) {
    if (item.tracking || !item.taskId || !this.queue.includes(item)) return;
    item.tracking = true;
    // 入队后的字节数只说明文件已经收到，不代表手机保存进度。
    this.setProgress(item, null, null, "保存进度", 0, false);
    item.progressLabelHidden = true;
    this.setState(item, "importing", "已接收，正在查询保存状态", "", false);
    this.tracked.add(item);
    void this.runBatchTaskPoller();
  }

  private applyTaskStatus(item: QueueItem, result: unknown) {
    if (!result || typeof result !== "object" || !("state" in result) || typeof result.state !== "string") {
      throw new Error("设备返回了无法识别的任务状态");
    }
    const label = taskLabel(result.state);
    if (!label) throw new Error("设备返回了无法识别的任务状态");
    const detail = "errorMessage" in result && typeof result.errorMessage === "string" ? result.errorMessage : "";
    if (result.state === "COMPLETED") {
      item.progressHidden = true;
      this.setState(item, "completed", label, detail, false);
      this.scheduleDirectoryRefresh(item.path);
      void this.updateStorageBadge();
      return true;
    }
    if (result.state === "FAILED" || result.state === "CANCELED") {
      item.progressHidden = true;
      item.canRetry = result.state === "FAILED" && (!("canRetry" in result) || result.canRetry !== false);
      this.setState(
        item,
        result.state === "FAILED" ? "failed" : "canceled",
        label,
        detail || "请检查文件夹中的文件以及手机上的任务状态。",
        false,
      );
      this.scheduleDirectoryRefresh(item.path);
      return true;
    }
    this.setState(item, "importing", label, detail, false);
    return false;
  }

  private async runBatchTaskPoller() {
    if (this.batchPollRunning) return;
    this.batchPollRunning = true;
    try {
      while (this.tracked.size > 0) {
        const items = [...this.tracked].filter((item) => this.queue.includes(item) && item.taskId);
        for (const stale of [...this.tracked]) {
          if (!items.includes(stale)) {
            stale.tracking = false;
            this.tracked.delete(stale);
          }
        }
        if (items.length === 0) break;
        const ids = items.map((item) => item.taskId as string);
        const polled = new Set(items);
        try {
          let resultsById: Record<string, unknown> | null = null;
          if (ids.length === 1) {
            resultsById = { [ids[0]]: await this.api(`/api/uploads/${encodeURIComponent(ids[0])}`) };
          } else {
            const batch = await this.api("/api/uploads/batch", { ids: ids.join(",") });
            if (batch.tasks && typeof batch.tasks === "object") resultsById = batch.tasks as Record<string, unknown>;
          }
          if (!resultsById) throw new Error("设备返回了无法识别的批量任务状态");
          for (const item of items) {
            if (!this.queue.includes(item) || !item.taskId) {
              this.tracked.delete(item);
              item.tracking = false;
              continue;
            }
            const result = resultsById[item.taskId];
            if (!result) {
              item.progressHidden = true;
              this.setState(item, "unknown", "保存状态未知", "未查到该任务，请在手机上查看保存结果。", false);
              this.tracked.delete(item);
              item.tracking = false;
              continue;
            }
            try {
              if (this.applyTaskStatus(item, result)) {
                this.tracked.delete(item);
                item.tracking = false;
              }
            } catch (error) {
              item.progressHidden = true;
              this.setState(item, "unknown", "保存状态未知", `查询失败：${errorMessage(error, "查询失败")}。可重新查询，不必再次上传。`, false);
              this.tracked.delete(item);
              item.tracking = false;
            }
          }
        } catch (error) {
          const message = errorMessage(error, "查询失败");
          for (const item of items) {
            if (this.queue.includes(item)) {
              item.progressHidden = true;
              this.setState(item, "unknown", "保存状态未知", `查询失败：${message}。可重新查询，不必再次上传。`, false);
            }
            item.tracking = false;
            this.tracked.delete(item);
          }
          break;
        }
        const hasNewTask = [...this.tracked].some((item) => !polled.has(item));
        if (!hasNewTask && this.tracked.size > 0) await delay(2000);
      }
    } finally {
      this.batchPollRunning = false;
    }
  }

  private async updateStorageBadge(freeBytes?: unknown) {
    if (freeBytes === undefined) {
      try {
        const config = await this.api("/api/config");
        if (typeof config.pinRequired === "boolean") this.notice = config.pinRequired ? NOTICE_PIN : NOTICE_OPEN;
        freeBytes = config.freeBytes;
      } catch {
        return;
      }
    }
    this.applyFreeBytes(freeBytes);
    this.emit(false);
  }

  private applyFreeBytes(freeBytes: unknown) {
    const value = Number(freeBytes);
    this.freeText = Number.isFinite(value) && value >= 0 ? `可用 ${formatBytes(value)}` : null;
  }

  private scheduleDirectoryRefresh(path: string) {
    if (!this.pathReady || this.requestedPath !== path) return;
    if (this.refreshTimer !== null) window.clearTimeout(this.refreshTimer);
    this.refreshTimer = window.setTimeout(() => {
      this.refreshTimer = null;
      if (this.pathReady && this.requestedPath === path) void this.loadFilesInternal(path);
    }, 400);
  }

  private async api(path: string, parameters?: Record<string, string>, method = "GET") {
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 15000);
    let response: Response;
    let text: string;
    try {
      response = await fetch(withQuery(path, parameters), { method, cache: "no-store", signal: controller.signal });
      text = await response.text();
    } catch (error) {
      this.setConnection(false);
      if (error instanceof DOMException && error.name === "AbortError") throw new Error("连接超时，请检查手机服务和网络");
      throw new Error("无法连接文件服务，请检查手机服务和网络");
    } finally {
      window.clearTimeout(timer);
    }
    if (response.status === 401) {
      this.handleUnauthorized();
      throw new Error("访问口令已失效，请重新验证。");
    }
    const body = parseJson(text);
    this.setConnection(body !== null && typeof body === "object");
    if (!response.ok || (body && typeof body === "object" && "error" in body && typeof body.error === "string" && body.error)) {
      throw new Error(serverError(body, response.status));
    }
    if (!body || typeof body !== "object" || Array.isArray(body)) throw new Error("设备返回了无法识别的数据");
    return body as Record<string, unknown>;
  }

  private handleUnauthorized() {
    if (this.authReloading) return;
    this.authReloading = true;
    this.announce("访问口令已失效，请重新验证。", true, false);
    window.setTimeout(() => window.location.reload(), 800);
  }

  private setConnection(connected: boolean) {
    if (this.connected === connected) return;
    this.connected = connected;
    this.emit(false);
  }

  private setState(item: QueueItem, state: QueueState, label: string, detail = "", sync = false) {
    if (item.state === state && item.status === label && item.detail === detail) return;
    item.state = state;
    item.status = label;
    item.detail = detail;
    this.announce(`${item.name}：${label}${detail ? `。${detail}` : ""}`, false, sync);
  }

  private setProgress(
    item: QueueItem,
    loaded: number | null,
    total: number | null,
    label: string,
    speedBps = 0,
    sync = false,
  ) {
    const view = transferProgress(loaded, total, label, speedBps);
    item.progressHidden = false;
    item.progressLabelHidden = false;
    item.progressAria = `${label}：${item.name}`;
    item.progressValue = view.value;
    item.progressLabel = view.text;
    this.emit(sync);
  }

  private makeItem(name: string, size: number, path: string, file: File | null, taskId: string | null): QueueItem {
    return {
      key: this.nextKey++,
      name,
      size,
      path,
      file,
      taskId,
      state: "pending",
      tracking: false,
      canRetry: false,
      status: "等待上传",
      detail: "",
      progressHidden: true,
      progressLabelHidden: true,
      progressValue: null,
      progressLabel: "",
      progressAria: "",
    };
  }

  private find(key: number) {
    return this.queue.find((item) => item.key === key) ?? null;
  }

  private removeItem(item: QueueItem) {
    const index = this.queue.indexOf(item);
    if (index < 0) return;
    this.queue.splice(index, 1);
    item.file = null;
    item.tracking = false;
    this.tracked.delete(item);
    this.saveTasks();
  }

  private clearTerminal() {
    for (const item of [...this.queue]) {
      if (TERMINAL_STATES.has(item.state)) this.removeItem(item);
    }
  }

  private saveTasks() {
    const records = this.queue
      .filter((item) => item.taskId)
      .map((item) => ({ taskId: item.taskId, name: item.name, size: item.size, path: item.path }));
    const saved = records.length
      ? writeStorage(TASK_STORAGE_KEY, JSON.stringify(records))
      : removeStorage(TASK_STORAGE_KEY);
    if (!saved) {
      this.queueHint = "浏览器无法记录已接收的任务。请保持页面开启，直到保存结束。";
      this.announcement = this.queueHint;
    }
  }

  private restoreTasks() {
    let records: unknown;
    try {
      records = JSON.parse(readStorage(TASK_STORAGE_KEY) || "[]") as unknown;
    } catch {
      this.queueHint = "无法读取浏览器中的任务记录。请在手机上查看保存结果。";
      return;
    }
    if (!Array.isArray(records)) return;
    const seen = new Set<string>();
    for (const record of records) {
      if (!record || typeof record !== "object") continue;
      const item = record as { taskId?: unknown; name?: unknown; path?: unknown; size?: unknown };
      if (typeof item.taskId !== "string" || !item.taskId || seen.has(item.taskId)) continue;
      if (typeof item.name !== "string" || typeof item.path !== "string") continue;
      if (typeof item.size !== "number" || !Number.isFinite(item.size) || item.size < 0) continue;
      seen.add(item.taskId);
      const queueItem = this.makeItem(item.name, item.size, item.path, null, item.taskId);
      this.queue.push(queueItem);
      this.trackTask(queueItem);
    }
  }

  private crumbs(): Crumb[] {
    if (!this.pathReady) return [];
    const entries = [{ name: "根目录", path: "" }];
    let accumulated = "";
    for (const part of this.currentPath ? this.currentPath.split("/") : []) {
      accumulated = accumulated ? `${accumulated}/${part}` : part;
      entries.push({ name: part, path: accumulated });
    }
    return entries.map((entry, index) => ({ ...entry, current: index === entries.length - 1 }));
  }

  private isDark() {
    if (this.theme === "dark") return true;
    if (this.theme === "light") return false;
    return window.matchMedia?.("(prefers-color-scheme: dark)").matches ?? false;
  }

  private applyTheme() {
    const root = document.documentElement;
    if (this.theme) root.dataset.theme = this.theme;
    else delete root.dataset.theme;
  }

  private announce(message: string, withToast: boolean, sync: boolean) {
    this.announcement = message;
    if (withToast) {
      this.toast = message;
      if (this.toastTimer !== null) window.clearTimeout(this.toastTimer);
      this.toastTimer = window.setTimeout(() => {
        this.toast = null;
        this.toastTimer = null;
        this.emit(false);
      }, 2600);
    }
    this.emit(sync);
  }

  private emit(sync: boolean) {
    for (const listener of [...this.listeners]) listener(sync);
  }
}
