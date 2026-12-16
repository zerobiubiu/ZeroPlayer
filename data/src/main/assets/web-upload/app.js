"use strict";

(() => {
  const byId = (id) => document.getElementById(id);
  const ui = {
    connectionStatus: byId("connection-status"),
    connectionError: byId("connection-error"),
    storageBadge: byId("storage-badge"),
    storageFreeText: byId("storage-free-text"),
    themeToggle: byId("theme-toggle"),
    filesCount: byId("files-count"),
    filesSearch: byId("files-search"),
    filesSearchClear: byId("files-search-clear"),
    filesSort: byId("files-sort"),
    filesState: byId("files-state"),
    filesList: byId("files-list"),
    breadcrumbs: byId("breadcrumbs"),
    createFolder: byId("create-folder"),
    refreshFiles: byId("refresh-files"),
    uploadPath: byId("upload-path"),
    dropZone: byId("drop-zone"),
    windowDropOverlay: byId("window-drop-overlay"),
    fileInput: byId("file-input"),
    chooseFiles: byId("choose-files"),
    startUploads: byId("start-uploads"),
    cancelUpload: byId("cancel-upload"),
    clearPending: byId("clear-pending"),
    clearFinished: byId("clear-finished"),
    queueHint: byId("queue-hint"),
    queueSummary: byId("queue-summary"),
    queuePanel: byId("queue-panel"),
    queueList: byId("queue-list"),
    toast: byId("toast"),
    announcement: byId("announcement"),
    securityNoticeText: byId("security-notice-text"),
    dialog: byId("action-dialog"),
    form: byId("action-form"),
    dialogTitle: byId("dialog-title"),
    dialogDescription: byId("dialog-description"),
    dialogFields: byId("dialog-fields"),
    dialogError: byId("dialog-error"),
    dialogCancel: byId("dialog-cancel"),
    dialogSubmit: byId("dialog-submit"),
  };

  const taskStorageKey = "zeroplayer-upload-tasks-v1";
  const themeStorageKey = "zeroplayer-web-theme-v1";
  const sortStorageKey = "zeroplayer-web-sort-v1";
  const terminalStates = new Set(["completed", "failed", "canceled", "unknown"]);
  const videoExtensions = new Set(["mp4", "mkv", "mov", "webm", "avi", "flv", "ts", "m4v", "wmv", "3gp", "rmvb", "m2ts", "mpg", "mpeg"]);
  const subtitleExtensions = new Set(["srt", "ass", "ssa", "vtt", "sub", "sbv", "lrc", "smi", "sami", "ttml", "sup", "idx"]);
  const audioExtensions = new Set(["mp3", "flac", "aac", "wav", "ogg", "m4a", "opus", "wma"]);
  const imageExtensions = new Set(["jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic"]);
  const queue = [];
  let currentPath = "";
  let requestedPath = "";
  let currentEntries = [];
  let searchQuery = "";
  let sortMode = "name-asc";
  let pathReady = false;
  let configLoaded = false;
  let filesLoading = false;
  let filesSequence = 0;
  let busy = false;
  let activeRequest = null;
  let activeCancelable = false;
  let dialogAction = null;
  let dialogPending = false;
  let dialogGeneration = 0;
  let dialogTrigger = null;
  let toastTimer = null;
  let windowDragDepth = 0;

  function element(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    return node;
  }

  const svgNs = "http://www.w3.org/2000/svg";
  function makeSvgIcon(paths, viewBox = "0 0 20 20") {
    const svg = document.createElementNS(svgNs, "svg");
    svg.setAttribute("viewBox", viewBox);
    svg.setAttribute("fill", "none");
    svg.setAttribute("stroke", "currentColor");
    svg.setAttribute("stroke-width", "1.6");
    svg.setAttribute("stroke-linecap", "round");
    svg.setAttribute("stroke-linejoin", "round");
    svg.setAttribute("aria-hidden", "true");
    for (const d of paths) {
      const path = document.createElementNS(svgNs, "path");
      path.setAttribute("d", d);
      svg.append(path);
    }
    return svg;
  }

  const iconPathsByKind = {
    folder: ["M2.75 5.75A1.75 1.75 0 0 1 4.5 4h3.1c.46 0 .9.2 1.2.54l1.05 1.18c.3.34.74.53 1.2.53h4.45a1.75 1.75 0 0 1 1.75 1.75v6.25A1.75 1.75 0 0 1 15.5 16h-11a1.75 1.75 0 0 1-1.75-1.75V5.75Z"],
    video: ["M3.5 5.5A1.75 1.75 0 0 1 5.25 3.75h9.5A1.75 1.75 0 0 1 16.5 5.5v9a1.75 1.75 0 0 1-1.75 1.75h-9.5A1.75 1.75 0 0 1 3.5 14.5v-9Z", "m8.5 7.4 4 2.6-4 2.6V7.4Z"],
    subtitle: ["M3.5 5.25A1.75 1.75 0 0 1 5.25 3.5h9.5A1.75 1.75 0 0 1 16.5 5.25v9.5a1.75 1.75 0 0 1-1.75 1.75h-9.5A1.75 1.75 0 0 1 3.5 14.75v-9.5Z", "M6.5 11.5h3.5M11.5 11.5h2M6.5 13.75h2.25M10.25 13.75h3.25"],
    audio: ["M8 14.25a1.75 1.75 0 1 1-3.5 0 1.75 1.75 0 0 1 3.5 0Z", "M16 12.75a1.75 1.75 0 1 1-3.5 0 1.75 1.75 0 0 1 3.5 0Z", "M8 14.25V5.75l8-1.5v8.5"],
    image: ["M3.5 5.25A1.75 1.75 0 0 1 5.25 3.5h9.5A1.75 1.75 0 0 1 16.5 5.25v9.5a1.75 1.75 0 0 1-1.75 1.75h-9.5A1.75 1.75 0 0 1 3.5 14.75v-9.5Z", "m5.5 13.5 3-3.25 2.25 2.25 2-2.25 1.75 2", "M7.5 7.5h.01"],
    file: ["M5.5 3.5h6l3.5 3.5v9.5a1.5 1.5 0 0 1-1.5 1.5h-8A1.5 1.5 0 0 1 4 16.5V5A1.5 1.5 0 0 1 5.5 3.5Z", "M11.5 3.5V7H15"],
    up: ["M10 15V5", "m5.5 9.5 4.5-4.5 4.5 4.5"],
  };

  function classifyEntryKind(entry) {
    if (entry.type === "directory") return "folder";
    if (entry.isVideo === true) return "video";
    const dot = entry.name.lastIndexOf(".");
    if (dot < 0) return "file";
    const ext = entry.name.slice(dot + 1).toLowerCase();
    if (videoExtensions.has(ext)) return "video";
    if (subtitleExtensions.has(ext)) return "subtitle";
    if (audioExtensions.has(ext)) return "audio";
    if (imageExtensions.has(ext)) return "image";
    return "file";
  }

  function showToast(message) {
    if (!ui.toast || !message) return;
    ui.toast.textContent = message;
    ui.toast.hidden = false;
    if (toastTimer !== null) window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => {
      ui.toast.hidden = true;
      toastTimer = null;
    }, 2600);
  }

  function announce(message, withToast = false) {
    ui.announcement.textContent = message;
    if (withToast) showToast(message);
  }

  let authReloading = false;

  function handleUnauthorized() {
    if (authReloading) return;
    authReloading = true;
    const message = "访问口令已失效，请重新验证。";
    announce(message, true);
    window.setTimeout(() => window.location.reload(), 800);
  }

  // 主题初始化与手动切换（优先用户记忆，默认跟随系统）
  function isEffectiveDark() {
    const attr = document.documentElement.dataset.theme;
    if (attr === "dark") return true;
    if (attr === "light") return false;
    return typeof window.matchMedia === "function" && window.matchMedia("(prefers-color-scheme: dark)").matches;
  }

  function syncThemeToggle() {
    if (ui.themeToggle) ui.themeToggle.setAttribute("aria-pressed", String(isEffectiveDark()));
  }

  function initTheme() {
    try {
      const saved = localStorage.getItem(themeStorageKey);
      if (saved === "light" || saved === "dark") {
        document.documentElement.dataset.theme = saved;
      }
    } catch {
      // 忽略受限环境下的 localStorage 异常
    }
    syncThemeToggle();
  }

  function toggleTheme() {
    const next = isEffectiveDark() ? "light" : "dark";
    document.documentElement.dataset.theme = next;
    try {
      localStorage.setItem(themeStorageKey, next);
    } catch {
      // 忽略存储异常
    }
    syncThemeToggle();
    announce(next === "dark" ? "已切换为深色主题" : "已切换为浅色主题", true);
  }

  function initSort() {
    try {
      const saved = localStorage.getItem(sortStorageKey);
      if (saved && ui.filesSort && Array.from(ui.filesSort.options).some((opt) => opt.value === saved)) {
        sortMode = saved;
        ui.filesSort.value = saved;
      }
    } catch {
      // 忽略存储异常
    }
  }

  function setConnection(connected) {
    if (ui.connectionStatus.dataset.connected === String(connected)) return;
    ui.connectionStatus.dataset.connected = String(connected);
    ui.connectionStatus.textContent = connected ? "已连接" : "未连接";
    ui.connectionError.hidden = connected;
  }

  const noticeOpenText = "HTTP 明文传输，无需登录。仅在可信网络使用，能连接的设备可读写和删除文件。";
  const noticePinText = "当前服务已启用访问口令，但仍为局域网 HTTP 明文传输，请在可信网络使用。";

  function updateSecurityNotice(pinRequired) {
    if (!ui.securityNoticeText) return;
    ui.securityNoticeText.textContent = pinRequired ? noticePinText : noticeOpenText;
  }

  async function updateStorageBadge(freeBytes) {
    if (freeBytes === undefined) {
      try {
        const config = await api("/api/config");
        if (typeof config.pinRequired === "boolean") updateSecurityNotice(config.pinRequired);
        freeBytes = config.freeBytes;
      } catch {
        return;
      }
    }
    if (!ui.storageBadge || !ui.storageFreeText) return;
    const value = Number(freeBytes);
    if (Number.isFinite(value) && value >= 0) {
      ui.storageFreeText.textContent = `可用 ${formatBytes(value)}`;
      ui.storageBadge.hidden = false;
    }
  }

  function url(path, parameters) {
    if (!parameters) return path;
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(parameters)) query.set(key, String(value));
    return `${path}?${query.toString()}`;
  }

  function parseJson(text) {
    try {
      return JSON.parse(text);
    } catch {
      return null;
    }
  }

  function serverError(body, status) {
    if (body && typeof body.error === "string" && body.error.trim()) return body.error;
    return `设备返回 HTTP ${status}`;
  }

  async function api(path, parameters, method = "GET") {
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 15000);
    let response;
    let text;
    try {
      response = await fetch(url(path, parameters), {
        method,
        cache: "no-store",
        signal: controller.signal,
      });
      text = await response.text();
    } catch (error) {
      setConnection(false);
      if (error.name === "AbortError") throw new Error("连接超时，请检查手机服务和网络");
      throw new Error("无法连接文件服务，请检查手机服务和网络");
    } finally {
      window.clearTimeout(timer);
    }
    if (response.status === 401) {
      handleUnauthorized();
      throw new Error("访问口令已失效，请重新验证。");
    }
    const body = parseJson(text);
    setConnection(body !== null && typeof body === "object");
    if (!response.ok || (body && typeof body.error === "string" && body.error)) {
      throw new Error(serverError(body, response.status));
    }
    if (!body || typeof body !== "object") throw new Error("设备返回了无法识别的数据");
    return body;
  }

  function formatBytes(input) {
    const bytes = Number(input);
    if (!Number.isFinite(bytes) || bytes < 0) return "大小未知";
    if (bytes < 1024) return `${bytes} B`;
    const units = ["KiB", "MiB", "GiB", "TiB", "PiB"];
    let value = bytes / 1024;
    let index = 0;
    while (value >= 1024 && index < units.length - 1) {
      value /= 1024;
      index += 1;
    }
    return `${value.toFixed(value >= 10 ? 1 : 2)} ${units[index]}`;
  }

  const dateFormatter = typeof Intl !== "undefined" && Intl.DateTimeFormat
    ? new Intl.DateTimeFormat("zh-CN", {
      year: "numeric", month: "2-digit", day: "2-digit",
      hour: "2-digit", minute: "2-digit", hour12: false,
    })
    : null;

  function formatDate(value) {
    if (value === null || value === undefined || value === "") return "修改时间未知";
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return "修改时间未知";
    return dateFormatter ? dateFormatter.format(date) : date.toLocaleString("zh-CN");
  }

  function displayPath(path) {
    return path ? `根目录 / ${path.split("/").join(" / ")}` : "根目录";
  }

  function parentPath(path) {
    const slash = path.lastIndexOf("/");
    return slash < 0 ? "" : path.slice(0, slash);
  }

  function updateControls() {
    let pending = 0, saved = 0, ended = 0;
    for (const item of queue) {
      if (item.state === "pending") pending++;
      if (item.state === "completed") saved++;
      if (terminalStates.has(item.state)) ended++;
      if (item.uploadRetryButton) item.uploadRetryButton.disabled = busy;
    }
    const focused = document.activeElement;
    ui.fileInput.disabled = !pathReady || (filesLoading && requestedPath !== currentPath);
    ui.createFolder.disabled = !pathReady || filesLoading;
    ui.chooseFiles.textContent = pending || busy ? "添加文件" : "选择文件";
    ui.chooseFiles.className = `button ${pending || busy ? "button-secondary" : "button-primary"}`;
    ui.startUploads.textContent = `上传 ${pending} 个文件`;
    ui.startUploads.hidden = busy || pending === 0;
    ui.cancelUpload.hidden = !activeRequest || !activeCancelable;
    ui.clearPending.hidden = pending < 2;
    ui.clearFinished.hidden = ended === 0;
    ui.queuePanel.hidden = queue.length === 0;
    const summary = [`${queue.length} 个文件`];
    if (pending) summary.push(`${pending} 个待上传`);
    if (saved) summary.push(`${saved} 个已保存`);
    ui.queueSummary.textContent = summary.join(" · ");
    if (ui.queuePanel.contains(focused) && focused.closest("[hidden]")) {
      (ui.fileInput.disabled ? ui.refreshFiles : ui.fileInput).focus();
    }
  }

  function renderBreadcrumbs(path) {
    const parts = path ? path.split("/") : [];
    const fragment = document.createDocumentFragment();
    let accumulated = "";
    const entries = [{ name: "根目录", path: "" }];
    for (const part of parts) {
      accumulated = accumulated ? `${accumulated}/${part}` : part;
      entries.push({ name: part, path: accumulated });
    }
    entries.forEach((entry, index) => {
      const item = element("li");
      const button = element("button", "", entry.name);
      button.type = "button";
      if (index === entries.length - 1) button.setAttribute("aria-current", "page");
      button.addEventListener("click", () => loadFiles(entry.path));
      item.append(button);
      fragment.append(item);
    });
    ui.breadcrumbs.replaceChildren(fragment);
    ui.uploadPath.textContent = displayPath(path);
  }

  function closeOpenMenus(except = null) {
    const menus = ui.filesList.querySelectorAll("details.entry-management[open]");
    menus.forEach((menu) => {
      if (menu !== except) menu.open = false;
    });
  }

  function entryAction(label, entry, handler, className = "button button-quiet") {
    const button = element("button", className, label);
    button.type = "button";
    button.setAttribute("aria-label", `${label}：${entry.name}`);
    button.addEventListener("click", () => {
      closeOpenMenus();
      handler();
    });
    return button;
  }

  function makeEntry(entry) {
    const item = element("li", "entry-item");
    const main = element("div", "entry-main");
    const kind = classifyEntryKind(entry);
    const iconBox = element("span", "entry-icon");
    iconBox.dataset.kind = kind;
    iconBox.append(makeSvgIcon(iconPathsByKind[kind] || iconPathsByKind.file));

    const info = element("div", "entry-info");
    const name = element(entry.type === "directory" ? "button" : "span", "entry-name");
    if (entry.type === "directory") {
      name.classList.add("entry-name-button");
      name.type = "button";
      name.addEventListener("click", () => loadFiles(entry.path));
    }
    name.append(element("bdi", "", entry.name));

    const meta = element("p", "entry-meta");
    const kindLabel = entry.type === "directory"
      ? "文件夹"
      : `${kind === "video" ? "视频" : kind === "subtitle" ? "字幕" : kind === "audio" ? "音频" : kind === "image" ? "图片" : "文件"} · ${formatBytes(entry.size)}`;
    meta.textContent = `${kindLabel} · ${formatDate(entry.modifiedAt)}`;
    info.append(name, meta);
    main.append(iconBox, info);

    const tools = element("div", "entry-tools");
    if (entry.type === "file") {
      const download = element("a", "button button-quiet", "下载");
      download.href = url("/api/download", { path: entry.path });
      download.setAttribute("aria-label", `下载：${entry.name}`);
      tools.append(download);
    }
    const management = element("details", "entry-management");
    management.addEventListener("toggle", () => {
      if (!management.open) {
        management.classList.remove("flip-up");
        return;
      }
      closeOpenMenus(management);
      const spaceBelow = window.innerHeight - management.getBoundingClientRect().bottom;
      management.classList.toggle("flip-up", spaceBelow < 220);
    });
    const toggle = element("summary", "", "管理");
    toggle.setAttribute("aria-label", `管理：${entry.name}`);
    const actions = element("div", "entry-actions");
    actions.append(
      entryAction("重命名", entry, () => renameEntry(entry)),
      entryAction("移动", entry, () => moveEntry(entry)),
      entryAction("删除", entry, () => deleteEntry(entry), "button button-danger-quiet"),
    );
    management.append(toggle, actions);
    tools.append(management);
    item.append(main, tools);
    return item;
  }

  function validListing(body) {
    return typeof body.path === "string" && Array.isArray(body.entries) && body.entries.every((entry) =>
      entry && typeof entry.name === "string" && typeof entry.path === "string" && entry.path.length > 0 &&
      typeof entry.device === "string" && entry.device.length > 0 &&
      typeof entry.inode === "string" && entry.inode.length > 0 &&
      (entry.type === "file" || entry.type === "directory"));
  }

  const RENDER_BATCH_SIZE = 200;
  let pendingDirectoryRefresh = null;
  function scheduleDirectoryRefresh(path) {
    if (!pathReady || requestedPath !== path) return;
    if (pendingDirectoryRefresh !== null) window.clearTimeout(pendingDirectoryRefresh);
    pendingDirectoryRefresh = window.setTimeout(() => {
      pendingDirectoryRefresh = null;
      if (pathReady && requestedPath === path) loadFiles(path);
    }, 400);
  }

  function sortEntries(entries) {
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

  function renderDirectoryEntries(entries) {
    ui.filesList.replaceChildren();
    let rendered = 0;
    function appendBatch() {
      const slice = entries.slice(rendered, rendered + RENDER_BATCH_SIZE);
      const fragment = document.createDocumentFragment();
      slice.forEach((entry) => fragment.append(makeEntry(entry)));
      rendered += slice.length;
      if (rendered < entries.length) {
        const moreRow = element("li", "entry-item entry-more-row");
        const moreBtn = element("button", "button button-secondary button-sm", `显示更多（剩余 ${entries.length - rendered} 项）`);
        moreBtn.type = "button";
        moreBtn.addEventListener("click", () => {
          moreRow.remove();
          appendBatch();
        });
        moreRow.append(moreBtn);
        fragment.append(moreRow);
      }
      ui.filesList.append(fragment);
    }
    if (entries.length > 0) appendBatch();
  }

  function renderVisibleDirectory() {
    const trimmed = searchQuery.trim().toLowerCase();
    const filtered = trimmed
      ? currentEntries.filter((entry) => entry.name.toLowerCase().includes(trimmed))
      : currentEntries;
    const sorted = sortEntries(filtered);

    if (ui.filesCount) {
      if (currentEntries.length === 0) {
        ui.filesCount.hidden = true;
      } else {
        ui.filesCount.hidden = false;
        ui.filesCount.textContent = trimmed ? `${sorted.length} / ${currentEntries.length}` : `${currentEntries.length} 项`;
      }
    }

    renderDirectoryEntries(sorted);
    ui.filesState.dataset.error = "false";
    if (sorted.length === 0) {
      ui.filesState.hidden = false;
      ui.filesState.textContent = trimmed ? `未找到包含“${searchQuery.trim()}”的项目` : "当前文件夹为空，可在左侧选择文件上传";
    } else {
      ui.filesState.hidden = true;
    }
  }

  async function loadFiles(path) {
    const sequence = ++filesSequence;
    requestedPath = path;
    filesLoading = true;
    if (path !== currentPath && searchQuery) {
      searchQuery = "";
      if (ui.filesSearch) ui.filesSearch.value = "";
      if (ui.filesSearchClear) ui.filesSearchClear.hidden = true;
    }
    ui.filesState.hidden = false;
    ui.filesState.dataset.error = "false";
    ui.filesState.textContent = "正在读取文件…";
    updateControls();
    try {
      const body = await api("/api/files", { path });
      if (!validListing(body)) throw new Error("设备返回了无法识别的文件列表");
      if (sequence !== filesSequence) return;
      currentPath = body.path;
      currentEntries = body.entries;
      pathReady = true;
      const restoreFocus = ui.filesList.contains(document.activeElement) || ui.breadcrumbs.contains(document.activeElement);
      renderBreadcrumbs(currentPath);
      renderVisibleDirectory();
      if (restoreFocus) ui.breadcrumbs.querySelector('[aria-current="page"]').focus();
    } catch (error) {
      if (sequence !== filesSequence) return;
      ui.filesState.hidden = false;
      ui.filesState.dataset.error = "true";
      ui.filesState.textContent = `读取失败：${error.message}。${pathReady ? "仍显示上一次读取的目录。" : "请刷新重试。"}`;
      if (!pathReady) {
        ui.uploadPath.textContent = "未读取目录";
        if (path) {
          const root = element("button", "button button-quiet button-sm", "打开根目录");
          root.type = "button";
          root.addEventListener("click", () => loadFiles(""));
          ui.filesState.append(" ", root);
        }
      }
    } finally {
      if (sequence === filesSequence) {
        filesLoading = false;
        updateControls();
      }
    }
  }

  async function initializeFiles() {
    const sequence = filesSequence;
    ui.filesState.hidden = false;
    ui.filesState.dataset.error = "false";
    ui.filesState.textContent = "正在连接文件服务…";
    try {
      const config = await api("/api/config");
      if (typeof config.initialPath !== "string") throw new Error("设备没有返回有效的初始文件夹");
      if (config.freeBytes !== undefined) updateStorageBadge(config.freeBytes);
      if (typeof config.pinRequired === "boolean") updateSecurityNotice(config.pinRequired);
      configLoaded = true;
      if (sequence !== filesSequence) return;
      await loadFiles(config.initialPath);
    } catch (error) {
      if (sequence !== filesSequence) return;
      ui.filesState.dataset.error = "true";
      setConnection(false);
      if (!pathReady) ui.uploadPath.textContent = "未读取目录";
      ui.filesState.textContent = `连接失败：${error.message}。请刷新重试。`;
    }
  }

  function openDialog(options) {
    if (ui.dialog.open) return null;
    const generation = ++dialogGeneration;
    dialogTrigger = document.activeElement;
    dialogPending = false;
    dialogAction = options.submit;
    ui.dialogTitle.textContent = options.title;
    ui.dialogDescription.textContent = options.description || "";
    ui.dialogDescription.hidden = !options.description;
    ui.dialogFields.replaceChildren();
    ui.dialogError.textContent = "";
    ui.dialogError.hidden = true;
    ui.dialogSubmit.textContent = options.submitLabel;
    ui.dialogSubmit.className = options.danger ? "button button-danger" : "button button-primary";
    ui.dialogSubmit.disabled = Boolean(options.initiallyDisabled);
    ui.dialogCancel.disabled = false;
    ui.dialog.showModal();
    return generation;
  }

  function nameField(value) {
    const label = element("label", "field-label", "名称");
    const input = element("input", "text-field");
    input.id = "dialog-name";
    input.name = "name";
    input.required = true;
    input.autocomplete = "off";
    input.value = value;
    label.htmlFor = input.id;
    ui.dialogFields.append(label, input);
    input.focus();
    input.select();
    return input;
  }

  function createFolder() {
    const parent = currentPath;
    let input;
    const generation = openDialog({
      title: "新建文件夹",
      description: `位于：${displayPath(parent)}`,
      submitLabel: "创建",
      submit: async () => {
        await api("/api/folders", { path: parent, name: input.value }, "POST");
        return "文件夹已创建。";
      },
    });
    if (generation !== null) input = nameField("");
  }

  function renameEntry(entry) {
    let input;
    const generation = openDialog({
      title: "重命名",
      submitLabel: "保存",
      submit: async () => {
        await api("/api/rename", { path: entry.path, name: input.value }, "POST");
        return "名称已更新。";
      },
    });
    if (generation !== null) input = nameField(entry.name);
  }

  function deleteEntry({ name, path, type, device, inode }) {
    openDialog({
      title: `删除${type === "directory" ? "文件夹" : "文件"}`,
      description: type === "directory"
        ? `“${name}”及其中的全部内容将永久删除，无法撤销。`
        : `“${name}”将永久删除，无法撤销。`,
      submitLabel: "确认删除",
      danger: true,
      submit: async () => {
        await api("/api/delete", { path, type, device, inode }, "POST");
        updateStorageBadge();
        return "已删除。";
      },
    });
  }

  function moveEntry(entry) {
    let destination = null;
    let pickerSequence = 0;
    const generation = openDialog({
      title: "移动",
      description: entry.name,
      submitLabel: "移动到此处",
      initiallyDisabled: true,
      submit: async () => {
        if (destination === null) throw new Error("请先选择目标文件夹");
        await api("/api/move", { path: entry.path, destination }, "POST");
        return "已移动。";
      },
    });
    if (generation === null) return;

    const current = element("p", "picker-current", "正在读取文件夹…");
    const state = element("p", "picker-state");
    state.setAttribute("role", "status");
    const list = element("ul", "directory-list");
    list.setAttribute("aria-label", "可选的目标文件夹");
    const retry = element("button", "button button-quiet button-sm", "重试读取文件夹");
    retry.type = "button";
    retry.hidden = true;
    let pickerRequestedPath = currentPath;
    retry.addEventListener("click", () => browse(pickerRequestedPath));
    ui.dialogFields.append(current, state, list, retry);

    function directoryButton(name, path, isUp = false) {
      const item = element("li");
      const button = element("button", "directory-link");
      button.type = "button";
      const icon = makeSvgIcon(isUp ? iconPathsByKind.up : iconPathsByKind.folder);
      icon.classList.add("btn-icon");
      button.append(icon, element("span", "", name));
      button.addEventListener("click", () => browse(path));
      item.append(button);
      return item;
    }

    async function browse(path) {
      const sequence = ++pickerSequence;
      pickerRequestedPath = path;
      destination = null;
      ui.dialogSubmit.disabled = true;
      state.textContent = "正在读取文件夹…";
      retry.hidden = true;
      list.replaceChildren();
      try {
        const body = await api("/api/files", { path, type: "directory" });
        if (!validListing(body)) throw new Error("设备返回了无法识别的文件列表");
        if (generation !== dialogGeneration || sequence !== pickerSequence) return;
        destination = body.path;
        current.textContent = `目标文件夹：${displayPath(destination)}`;
        const fragment = document.createDocumentFragment();
        if (destination) fragment.append(directoryButton("上一级文件夹", parentPath(destination), true));
        const directories = body.entries.filter((item) => item.type === "directory");
        directories.forEach((item) => fragment.append(directoryButton(item.name, item.path, false)));
        list.replaceChildren(fragment);
        const insideItself = entry.type === "directory" &&
          (destination === entry.path || destination.startsWith(`${entry.path}/`));
        if (insideItself) {
          state.textContent = "不能移入自身或子文件夹。";
        } else if (destination === parentPath(entry.path)) {
          state.textContent = "已在此文件夹中。";
        } else {
          state.textContent = directories.length ? "" : "没有子文件夹";
          ui.dialogSubmit.disabled = false;
        }
      } catch (error) {
        if (generation !== dialogGeneration || sequence !== pickerSequence) return;
        state.textContent = `读取失败：${error.message}。`;
        retry.hidden = false;
      }
    }
    browse(currentPath);
  }

  ui.form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (!dialogAction || dialogPending || ui.dialogSubmit.disabled) return;
    dialogPending = true;
    ui.dialogSubmit.disabled = true;
    ui.dialogCancel.disabled = true;
    ui.dialogError.hidden = true;
    try {
      const message = await dialogAction();
      ui.dialog.close();
      announce(message, true);
      if (pathReady) loadFiles(currentPath);
    } catch (error) {
      ui.dialogError.textContent = error.message || "操作失败，请重试。";
      ui.dialogError.hidden = false;
    } finally {
      dialogPending = false;
      ui.dialogSubmit.disabled = false;
      ui.dialogCancel.disabled = false;
    }
  });
  ui.dialogCancel.addEventListener("click", () => ui.dialog.close());
  ui.dialog.addEventListener("cancel", (event) => {
    if (dialogPending) event.preventDefault();
  });
  ui.dialog.addEventListener("close", () => {
    dialogGeneration += 1;
    dialogAction = null;
    if (dialogTrigger && dialogTrigger.isConnected) dialogTrigger.focus();
    else ui.refreshFiles.focus();
    dialogTrigger = null;
  });

  function saveTasks() {
    const records = queue.filter((item) => item.taskId).map((item) => ({
      taskId: item.taskId,
      name: item.name,
      size: item.size,
      path: item.path,
    }));
    try {
      if (records.length) localStorage.setItem(taskStorageKey, JSON.stringify(records));
      else localStorage.removeItem(taskStorageKey);
    } catch {
      const message = "浏览器无法记录已接收的任务。请保持页面开启，直到保存结束。";
      ui.queueHint.hidden = false;
      ui.queueHint.textContent = message;
      announce(message);
    }
  }

  function setState(item, state, label, detail = "") {
    if (item.state === state && item.status.textContent === label && item.detail.textContent === detail) return;
    item.state = state;
    item.element.dataset.state = state;
    item.status.textContent = label;
    item.detail.textContent = detail;
    item.detail.hidden = !detail;
    renderItemActions(item);
    updateControls();
    announce(`${item.name}：${label}${detail ? `。${detail}` : ""}`);
  }

  function setProgress(item, loaded, total, label, speedBps = 0) {
    item.progressRow.hidden = false;
    item.progressLabel.hidden = false;
    item.progress.setAttribute("aria-label", `${label}：${item.name}`);
    if (Number.isFinite(total) && total > 0 && Number.isFinite(loaded)) {
      const percent = Math.min(100, Math.max(0, Math.floor((loaded / total) * 100)));
      item.progress.value = percent;
      const speedText = Number.isFinite(speedBps) && speedBps > 0 ? ` · ${formatBytes(Math.round(speedBps))}/s` : "";
      item.progressLabel.textContent = `${label} ${percent}%${speedText}`;
    } else {
      item.progress.removeAttribute("value");
      item.progressLabel.textContent = Number.isFinite(loaded) ? `${label} ${formatBytes(loaded)}` : label;
    }
  }

  function makeItem(name, size, path, file, taskId = null) {
    const row = element("li", "queue-item");
    const heading = element("div", "item-heading");
    const nameNode = element("bdi", "item-name", name);
    const sizeNode = element("span", "item-size", formatBytes(size));
    heading.append(nameNode, sizeNode);

    const metaRow = element("div", "item-meta-row");
    const status = element("p", "item-status", "等待上传");
    const destination = element("p", "item-destination", `目标：${displayPath(path)}`);
    metaRow.append(status, destination);

    const detail = element("p", "item-detail");
    detail.hidden = true;
    const progressRow = element("div", "progress-row");
    progressRow.hidden = true;
    const progress = element("progress");
    progress.max = 100;
    const progressLabel = element("span", "progress-label");
    progressRow.append(progress, progressLabel);
    const actions = element("div", "item-actions");
    actions.hidden = true;
    row.append(heading, metaRow, detail, progressRow, actions);
    const item = {
      name,
      size,
      path,
      file,
      taskId,
      state: "pending",
      tracking: false,
      element: row,
      status,
      detail,
      progressRow,
      progress,
      progressLabel,
      actions,
    };
    row.dataset.state = item.state;
    renderItemActions(item);
    return item;
  }

  function queueAction(item, label, handler) {
    const button = element("button", "button button-quiet", label);
    button.type = "button";
    button.setAttribute("aria-label", `${label}：${item.name}`);
    button.addEventListener("click", handler);
    return button;
  }

  function removeItem(item) {
    const index = queue.indexOf(item);
    if (index < 0) return;
    queue.splice(index, 1);
    item.file = null;
    const restoreFocus = item.element.contains(document.activeElement);
    item.element.remove();
    saveTasks();
    updateControls();
    if (restoreFocus) (ui.fileInput.disabled ? ui.refreshFiles : ui.fileInput).focus();
  }

  function renderItemActions(item) {
    const buttons = [];
    item.uploadRetryButton = null;
    if (item.state === "pending") {
      buttons.push(queueAction(item, "移除", () => {
        removeItem(item);
        announce(`已从待上传中移除 ${item.name}。`);
      }));
    } else if (item.state === "failed" && item.file && !item.taskId) {
      item.uploadRetryButton = queueAction(item, "重新上传", () => runQueue([item]));
      buttons.push(item.uploadRetryButton);
    } else if (item.state === "unknown" && item.taskId && !item.tracking) {
      buttons.push(queueAction(item, "重新查询", () => trackTask(item)));
    } else if (item.state === "failed" && item.taskId && item.canRetry && !item.tracking) {
      buttons.push(queueAction(item, "重试保存", () => retryTask(item)));
      const download = element("a", "button button-quiet", "下载已接收文件");
      download.href = `/api/uploads/${encodeURIComponent(item.taskId)}/download`;
      download.setAttribute("download", "");
      download.setAttribute("aria-label", `下载已接收文件：${item.name}`);
      buttons.push(download);
    }
    item.actions.replaceChildren(...buttons);
    item.actions.hidden = buttons.length === 0;
  }

  async function retryTask(item) {
    if (!queue.includes(item) || item.state !== "failed" || !item.taskId || !item.canRetry || item.tracking) return;
    setState(item, "retrying", "正在请求重试保存");
    try {
      const result = await api(`/api/uploads/${encodeURIComponent(item.taskId)}/retry`, undefined, "POST");
      if (result.taskId !== item.taskId) throw new Error("设备没有返回有效的原任务编号");
      if (queue.includes(item)) trackTask(item);
    } catch (error) {
      if (queue.includes(item)) {
        setState(item, "unknown", "重试状态未知", `重试请求未确认：${error.message}。请重新查询任务状态。`);
      }
    }
  }

  function addFiles(files) {
    if (ui.fileInput.disabled) {
      announce("请先等待文件夹读取完成，再选择文件。", true);
      return;
    }
    let added = 0;
    for (const file of files) {
      const item = makeItem(file.name, file.size, currentPath, file);
      queue.push(item);
      ui.queueList.append(item.element);
      added += 1;
    }
    updateControls();
    if (added) announce(`已添加 ${added} 个待上传文件。`, true);
  }

  function upload(item) {
    return new Promise((resolve) => {
      const request = new XMLHttpRequest();
      let settled = false;
      const startedAt = Date.now();
      activeRequest = request;
      activeCancelable = true;
      updateControls();

      function finish(result) {
        if (settled) return;
        settled = true;
        if (activeRequest === request) {
          activeRequest = null;
          activeCancelable = false;
        }
        updateControls();
        resolve(result);
      }

      request.upload.addEventListener("progress", (event) => {
        if (settled) return;
        const elapsedSec = (Date.now() - startedAt) / 1000;
        const speedBps = elapsedSec >= 0.25 && event.loaded > 0 ? event.loaded / elapsedSec : 0;
        setProgress(item, event.loaded, event.lengthComputable ? event.total : item.size, "传输进度", speedBps);
      });
      request.upload.addEventListener("load", () => {
        if (settled) return;
        setProgress(item, 1, 1, "传输进度");
        setState(item, "uploading", "传输完成，等待设备确认接收");
        activeCancelable = false;
        updateControls();
      });
      request.addEventListener("load", () => {
        if (request.status === 401) {
          handleUnauthorized();
          finish({ kind: "failed", detail: "访问口令已失效，请重新验证。" });
          return;
        }
        setConnection(true);
        const body = parseJson(request.responseText);
        if (request.status < 200 || request.status >= 300 || (body && body.error)) {
          const rejected = request.status >= 400 && (request.status < 500 || request.status === 507);
          finish({ kind: rejected ? "failed" : "unknown", detail: serverError(body, request.status) });
        } else if (!body || typeof body.taskId !== "string" || !body.taskId) {
          finish({ kind: "unknown", detail: "设备没有返回任务编号，文件可能已被接收。" });
        } else {
          finish({ kind: "accepted", taskId: body.taskId });
        }
      });
      request.addEventListener("error", () => {
        setConnection(false);
        finish({ kind: "unknown", detail: "连接中断，无法确认手机是否已接收。" });
      });
      request.addEventListener("abort", () => {
        finish({ kind: "canceled", detail: "已请求取消传输。设备可能已接收部分或全部数据，请检查目标文件夹后再重试。" });
      });
      try {
        request.open("POST", url("/api/uploads", { path: item.path, name: item.name }));
        request.setRequestHeader("Content-Type", item.file.type || "application/octet-stream");
        request.send(item.file);
      } catch {
        finish({ kind: "failed", detail: "无法发起上传，请检查浏览器后重试。" });
      }
    });
  }

  const taskStateLabels = {
    QUEUED: "已接收，等待保存",
    RUNNING: "正在保存",
    COMMITTING: "正在确认保存结果",
    COMPLETED: "已保存",
    FAILED: "保存失败",
    CANCELED: "已取消保存",
  };
  const trackedTasks = new Set();
  let batchPollRunning = false;

  function applyTaskStatus(item, result) {
    if (!result || !Object.prototype.hasOwnProperty.call(taskStateLabels, result.state)) {
      throw new Error("设备返回了无法识别的任务状态");
    }
    const detail = typeof result.errorMessage === "string" ? result.errorMessage : "";
    if (result.state === "COMPLETED") {
      item.progressRow.hidden = true;
      setState(item, "completed", taskStateLabels[result.state], detail);
      scheduleDirectoryRefresh(item.path);
      updateStorageBadge();
      return true;
    }
    if (result.state === "FAILED" || result.state === "CANCELED") {
      item.progressRow.hidden = true;
      item.canRetry = result.state === "FAILED" && result.canRetry !== false;
      setState(item, result.state === "FAILED" ? "failed" : "canceled", taskStateLabels[result.state],
        detail || "请检查文件夹中的文件以及手机上的任务状态。");
      scheduleDirectoryRefresh(item.path);
      return true;
    }
    setState(item, "importing", taskStateLabels[result.state], detail);
    return false;
  }

  async function runBatchTaskPoller() {
    if (batchPollRunning) return;
    batchPollRunning = true;
    try {
      while (trackedTasks.size > 0) {
        const items = Array.from(trackedTasks).filter((item) => queue.includes(item) && item.taskId);
        for (const stale of Array.from(trackedTasks)) {
          if (!items.includes(stale)) {
            stale.tracking = false;
            trackedTasks.delete(stale);
          }
        }
        if (items.length === 0) break;
        const ids = items.map((item) => item.taskId);
        try {
          let resultsById = null;
          if (ids.length === 1) {
            const single = await api(`/api/uploads/${encodeURIComponent(ids[0])}`);
            resultsById = { [ids[0]]: single };
          } else {
            const batch = await api("/api/uploads/batch", { ids: ids.join(",") });
            if (batch && typeof batch.tasks === "object" && batch.tasks !== null) {
              resultsById = batch.tasks;
            }
          }
          if (!resultsById) throw new Error("设备返回了无法识别的批量任务状态");
          for (const item of items) {
            if (!queue.includes(item)) {
              trackedTasks.delete(item);
              item.tracking = false;
              continue;
            }
            const result = resultsById[item.taskId];
            if (!result) {
              item.progressRow.hidden = true;
              setState(item, "unknown", "保存状态未知", "未查到该任务，请在手机上查看保存结果。");
              trackedTasks.delete(item);
              item.tracking = false;
              renderItemActions(item);
              continue;
            }
            try {
              const done = applyTaskStatus(item, result);
              if (done) {
                trackedTasks.delete(item);
                item.tracking = false;
                renderItemActions(item);
              }
            } catch (error) {
              item.progressRow.hidden = true;
              setState(item, "unknown", "保存状态未知", `查询失败：${error.message}。可重新查询，不必再次上传。`);
              trackedTasks.delete(item);
              item.tracking = false;
              renderItemActions(item);
            }
          }
        } catch (error) {
          for (const item of items) {
            if (queue.includes(item)) {
              item.progressRow.hidden = true;
              setState(item, "unknown", "保存状态未知", `查询失败：${error.message}。可重新查询，不必再次上传。`);
              renderItemActions(item);
            }
            item.tracking = false;
            trackedTasks.delete(item);
          }
          break;
        }
        if (trackedTasks.size > 0) {
          await new Promise((resolve) => window.setTimeout(resolve, 2000));
        }
      }
    } finally {
      batchPollRunning = false;
    }
  }

  function trackTask(item) {
    if (item.tracking || !item.taskId || !queue.includes(item)) return;
    item.tracking = true;
    // 入队时文件已接收完毕，任务字节数不代表手机的保存进度。
    setProgress(item, null, null, "保存进度");
    item.progressLabel.hidden = true;
    setState(item, "importing", "已接收，正在查询保存状态");
    trackedTasks.add(item);
    runBatchTaskPoller();
  }

  async function runQueue(items) {
    if (busy || items.length === 0) return;
    busy = true;
    let paused = false;
    updateControls();
    try {
      for (const item of items) {
        // 等待上一项期间可能被移除；removeItem 会释放对应的 File。
        if (!item.file || item.taskId || (item.state !== "pending" && item.state !== "failed")) continue;
        setState(item, "uploading", "正在传输");
        setProgress(item, 0, item.size, "传输进度");
        const result = await upload(item);
        if (result.kind === "accepted") {
          item.taskId = result.taskId;
          item.file = null;
          saveTasks();
          item.progressRow.hidden = true;
          trackTask(item);
        } else {
          item.progressRow.hidden = true;
          if (result.kind !== "failed") item.file = null;
          const detail = result.detail;
          if (result.kind === "canceled") {
            setState(item, "canceled", "已请求取消传输", detail);
            // 给服务端连接释放上传互斥锁留出短暂缓冲，避免下一项立即撞上 409。
            await new Promise((resolve) => window.setTimeout(resolve, 250));
          } else if (result.kind === "unknown") {
            setState(item, "unknown", "接收状态未知", `${detail} 请先查看手机记录或目标目录，再决定是否重新上传。`);
            paused = true;
            break;
          } else {
            setState(item, "failed", "上传失败", detail);
          }
        }
      }
    } finally {
      busy = false;
      activeRequest = null;
      activeCancelable = false;
      updateControls();
      announce(paused
        ? "队列已暂停，请确认接收状态并检查连接后继续。"
        : `本次传输已结束。${ui.startUploads.hidden ? "保存结果见队列。" : "其余文件仍待上传。"}`);
    }
  }

  function restoreTasks() {
    let records;
    try {
      records = JSON.parse(localStorage.getItem(taskStorageKey) || "[]");
    } catch {
      ui.queueHint.hidden = false;
      ui.queueHint.textContent = "无法读取浏览器中的任务记录。请在手机上查看保存结果。";
      return;
    }
    if (!Array.isArray(records)) return;
    const seen = new Set();
    for (const record of records) {
      if (!record || typeof record.taskId !== "string" || !record.taskId || seen.has(record.taskId) ||
          typeof record.name !== "string" || typeof record.path !== "string" ||
          typeof record.size !== "number" || !Number.isFinite(record.size) || record.size < 0) continue;
      seen.add(record.taskId);
      const item = makeItem(record.name, record.size, record.path, null, record.taskId);
      queue.push(item);
      ui.queueList.append(item.element);
      trackTask(item);
    }
    updateControls();
  }

  // 事件绑定
  if (ui.themeToggle) ui.themeToggle.addEventListener("click", toggleTheme);

  if (ui.filesSearch) {
    ui.filesSearch.addEventListener("input", () => {
      searchQuery = ui.filesSearch.value;
      if (ui.filesSearchClear) ui.filesSearchClear.hidden = searchQuery.length === 0;
      if (pathReady) renderVisibleDirectory();
    });
  }
  if (ui.filesSearchClear) {
    ui.filesSearchClear.addEventListener("click", () => {
      searchQuery = "";
      ui.filesSearch.value = "";
      ui.filesSearchClear.hidden = true;
      if (pathReady) renderVisibleDirectory();
      ui.filesSearch.focus();
    });
  }
  if (ui.filesSort) {
    ui.filesSort.addEventListener("change", () => {
      sortMode = ui.filesSort.value;
      try {
        localStorage.setItem(sortStorageKey, sortMode);
      } catch {
        // 忽略存储异常
      }
      if (pathReady) renderVisibleDirectory();
    });
  }

  // 点击菜单外或按 Escape 时自动关闭展开的管理浮层
  document.addEventListener("click", (event) => {
    if (!event.target.closest("details.entry-management")) closeOpenMenus();
  });
  document.addEventListener("keydown", (event) => {
    if (event.key !== "Escape") return;
    const openMenus = Array.from(ui.filesList.querySelectorAll("details.entry-management[open]"));
    if (openMenus.length === 0) return;
    const focused = document.activeElement;
    const owner = focused && typeof focused.closest === "function"
      ? focused.closest("details.entry-management")
      : null;
    const target = openMenus.includes(owner) ? owner : openMenus[openMenus.length - 1];
    openMenus.forEach((menu) => { menu.open = false; });
    const summary = target.querySelector("summary");
    if (summary) {
      summary.focus();
      event.preventDefault();
    }
  });

  ui.fileInput.addEventListener("change", () => {
    addFiles(ui.fileInput.files);
    ui.fileInput.value = "";
  });
  ui.startUploads.addEventListener("click", () => runQueue(queue.filter((item) => item.state === "pending")));
  ui.cancelUpload.addEventListener("click", () => {
    if (activeRequest && activeCancelable) activeRequest.abort();
  });
  ui.clearPending.addEventListener("click", () => {
    for (const item of [...queue]) if (item.state === "pending") removeItem(item);
    announce("已清空待上传文件。", true);
  });
  ui.clearFinished.addEventListener("click", () => {
    function clearRecords() {
      for (const item of [...queue]) if (terminalStates.has(item.state)) removeItem(item);
    }
    if (queue.some((item) => item.taskId && (item.state === "failed" || item.state === "unknown"))) {
      openDialog({
        title: "清除传输记录",
        description: "手机文件不变；清除后无法从本页查询或恢复这些任务。",
        submitLabel: "清除记录",
        submit: async () => {
          clearRecords();
          return "已清除结束的传输记录。";
        },
      });
    } else {
      clearRecords();
      announce("已清除结束的传输记录。", true);
    }
  });
  ui.createFolder.addEventListener("click", createFolder);
  ui.refreshFiles.addEventListener("click", () => {
    if (configLoaded) loadFiles(requestedPath);
    else initializeFiles();
  });

  function containsFiles(event) {
    return event.dataTransfer && Array.from(event.dataTransfer.types).includes("Files");
  }

  function extractDroppedFiles(dataTransfer) {
    const transfers = Array.from(dataTransfer.items || []);
    const files = [];
    let skippedDirectories = 0;
    if (transfers.length) {
      for (const transfer of transfers) {
        if (transfer.kind !== "file") continue;
        const entry = typeof transfer.webkitGetAsEntry === "function" ? transfer.webkitGetAsEntry() : null;
        if (entry && entry.isDirectory) {
          skippedDirectories += 1;
        } else {
          const file = transfer.getAsFile();
          if (file) files.push(file);
        }
      }
    } else {
      files.push(...dataTransfer.files);
    }
    addFiles(files);
    if (skippedDirectories) announce("文件夹不能直接拖放上传。请先创建文件夹，再选择其中的文件。", true);
  }

  window.addEventListener("dragenter", (event) => {
    if (!containsFiles(event)) return;
    event.preventDefault();
    windowDragDepth += 1;
    if (ui.windowDropOverlay && !ui.fileInput.disabled) ui.windowDropOverlay.hidden = false;
  });
  window.addEventListener("dragover", (event) => {
    if (!containsFiles(event)) return;
    event.preventDefault();
    event.dataTransfer.dropEffect = ui.fileInput.disabled ? "none" : "copy";
  });
  window.addEventListener("dragleave", (event) => {
    if (!containsFiles(event)) return;
    windowDragDepth = Math.max(0, windowDragDepth - 1);
    if (windowDragDepth === 0 && ui.windowDropOverlay) ui.windowDropOverlay.hidden = true;
  });
  window.addEventListener("drop", (event) => {
    if (!containsFiles(event)) return;
    event.preventDefault();
    windowDragDepth = 0;
    if (ui.windowDropOverlay) ui.windowDropOverlay.hidden = true;
    ui.dropZone.classList.remove("is-dragging");
    extractDroppedFiles(event.dataTransfer);
  });

  ui.dropZone.addEventListener("dragover", (event) => {
    if (!containsFiles(event)) return;
    event.preventDefault();
    event.dataTransfer.dropEffect = ui.fileInput.disabled ? "none" : "copy";
    ui.dropZone.classList.toggle("is-dragging", !ui.fileInput.disabled);
  });
  ui.dropZone.addEventListener("dragleave", (event) => {
    if (!event.relatedTarget || !ui.dropZone.contains(event.relatedTarget)) ui.dropZone.classList.remove("is-dragging");
  });

  window.addEventListener("beforeunload", (event) => {
    if (busy) {
      event.preventDefault();
      event.returnValue = "";
    }
  });

  initTheme();
  initSort();
  updateControls();
  restoreTasks();
  initializeFiles();
})();
