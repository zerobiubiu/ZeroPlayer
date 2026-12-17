import { displayPath } from "@/entities/catalog";
import { formatBytes } from "@/entities/format";
import type { QueueItem, Snapshot, UploadStore } from "@/services/session";

export function UploadColumn({ snap, store }: { snap: Snapshot; store: UploadStore }) {
  return (
    <section className="send" aria-labelledby="upload-title">
      <div className="send-inner">
        <div className="column-head">
          <h2 id="upload-title" tabIndex={-1}>上传到手机</h2>
        </div>
        <p className="destination">
          <span className="destination-label">保存到</span>
          <bdi id="upload-path" className="destination-path">{snap.pathLabel}</bdi>
        </p>
        <a className="text-link to-library" href="#files-title">浏览手机目录</a>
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
          <div className="queue-head">
            <div>
              <h3 id="queue-title">传输队列</h3>
              <p id="queue-summary">{snap.queueSummary}</p>
            </div>
            <button id="clear-finished" className="zp-button zp-button-quiet zp-button-sm" type="button" hidden={snap.clearFinishedHidden} onClick={() => store.clearFinished()}>清除已结束</button>
          </div>
          <div className="actions">
            <button id="start-uploads" className="zp-button" type="button" hidden={snap.startHidden} onClick={() => store.runPending()}>{snap.startLabel}</button>
            <button id="cancel-upload" className="zp-button zp-button-secondary" type="button" hidden={snap.cancelHidden} onClick={() => store.cancelUpload()}>取消当前传输</button>
            <button id="clear-pending" className="zp-button zp-button-quiet zp-button-sm" type="button" hidden={snap.clearPendingHidden} onClick={() => store.clearPending()}>清空待上传</button>
          </div>
          <ol id="queue-list" className="queue-list" aria-labelledby="queue-title">
            {snap.queue.map((item) => <QueueRow key={item.key} item={item} store={store} busy={snap.busy} pathLabel={snap.pathLabel} />)}
          </ol>
        </section>
        <p id="queue-hint" className="hint" role="status" hidden={snap.queueHint === ""}>{snap.queueHint}</p>
      </div>
    </section>
  );
}

function QueueRow({ item, store, busy, pathLabel }: { item: QueueItem; store: UploadStore; busy: boolean; pathLabel: string }) {
  const uploadRetry = item.state === "failed" && item.file !== null && !item.taskId;
  const requery = item.state === "unknown" && Boolean(item.taskId) && !item.tracking;
  const saveRetry = item.state === "failed" && Boolean(item.taskId) && item.canRetry && !item.tracking;
  const removable = item.state === "pending";
  const hasActions = removable || uploadRetry || requery || saveRetry;
  return (
    <li className="queue-item" data-state={item.state}>
      <div className="item-heading">
        <bdi className="item-name" title={item.name}>{item.name}</bdi>
        <span className="item-size">{formatBytes(item.size)}</span>
      </div>
      <div className="item-meta-row">
        <p className="item-status">{item.status}</p>
        {displayPath(item.path) === pathLabel ? null : <p className="item-destination">目标：{displayPath(item.path)}</p>}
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
