import { SORT_OPTIONS, classifyEntryKind, entryMeta, type EntryKind, type FileEntry } from "@/entities/catalog";
import { withQuery } from "@/shared/lib";
import type { Snapshot, UploadStore } from "@/services/session";

export function FilesColumn({ snap, store }: { snap: Snapshot; store: UploadStore }) {
  return (
    <section className="library" aria-labelledby="files-title">
      <div className="library-inner">
        <div className="library-head column-head">
          <div className="library-title">
            <h2 id="files-title" tabIndex={-1}>手机文件</h2>
            <span id="files-count" hidden={snap.filesCountHidden}>{snap.filesCountText}</span>
          </div>
          <div className="library-tools">
            <button id="create-folder" className="zp-button zp-button-secondary zp-button-sm" type="button" disabled={snap.createDisabled} onClick={() => store.openCreate()}>新建文件夹</button>
            <button id="refresh-files" className="zp-button zp-button-quiet zp-button-sm" type="button" onClick={() => store.refresh()}>刷新</button>
          </div>
        </div>
        <a className="text-link to-send" href="#upload-title">返回上传</a>
        <nav className="breadcrumbs-bar" aria-label="当前目录">
          <ol id="breadcrumbs" className="breadcrumbs">
            {snap.breadcrumbs.map((crumb) => (
              <li key={crumb.path || "root"}>
                <button type="button" aria-current={crumb.current ? "page" : undefined} onClick={() => store.loadFiles(crumb.path)}>{crumb.name}</button>
              </li>
            ))}
          </ol>
        </nav>
        <div className="files-toolbar">
          <div className="field">
            <label className="visually-hidden" htmlFor="files-search">筛选当前目录文件</label>
            <input
              id="files-search"
              type="search"
              placeholder="搜索当前目录…"
              value={snap.search}
              autoComplete="off"
              onChange={(event) => store.setSearch(event.currentTarget.value)}
            />
            <button id="files-search-clear" className="search-clear" type="button" aria-label="清除搜索" hidden={snap.search.length === 0} onClick={() => { store.clearSearch(); document.getElementById("files-search")?.focus(); }}>清除</button>
          </div>
          <details className="sort-menu">
            <summary id="files-sort" aria-label="排序方式">{SORT_OPTIONS.find((option) => option.value === snap.sort)?.label ?? "排序"}</summary>
            <div className="sort-options" role="listbox" aria-label="排序方式">
              {SORT_OPTIONS.map((option) => (
                <button
                  key={option.value}
                  type="button"
                  role="option"
                  aria-selected={option.value === snap.sort}
                  onClick={(event) => {
                    store.setSort(option.value);
                    event.currentTarget.closest("details")?.removeAttribute("open");
                  }}
                >
                  {option.label}
                </button>
              ))}
            </div>
          </details>
        </div>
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
      </div>
    </section>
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
            ? <button className="entry-name entry-name-button" type="button" title={entry.name} onClick={() => store.loadFiles(entry.path)}><bdi>{entry.name}</bdi></button>
            : <span className="entry-name" title={entry.name}><bdi>{entry.name}</bdi></span>}
          <p className="entry-meta" title={entryMeta(entry)}>{entryMeta(entry)}</p>
        </div>
      </div>
      <div className="entry-tools">
        {entry.type === "file" ? <a className="row-action" href={withQuery("/api/download", { path: entry.path })} aria-label={`下载：${entry.name}`}>下载</a> : <span className="row-slot" />}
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
