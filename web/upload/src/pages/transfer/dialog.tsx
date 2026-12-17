import { type RefObject } from "react";
import type { Snapshot, UploadStore } from "@/services/session";

export function ActionDialog({ snap, store, dialogRef }: { snap: Snapshot; store: UploadStore; dialogRef: RefObject<HTMLDialogElement | null> }) {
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
