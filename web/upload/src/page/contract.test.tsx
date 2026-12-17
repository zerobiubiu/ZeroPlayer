import { cleanup, render, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { App } from "./App";
import { UploadStore } from "./store";

class MockXHR extends EventTarget {
  upload = new EventTarget();
  status = 200;
  responseText = "";
  url = "";

  open(_method: string, url: string) {
    this.url = url;
  }

  setRequestHeader() {}

  send() {
    queueMicrotask(() => {
      const result = uploadHandler(this.url);
      this.status = result.status;
      this.responseText = result.body;
      this.dispatchEvent(new Event("load"));
    });
  }

  abort() {
    this.dispatchEvent(new Event("abort"));
  }
}

let posts: { path: string; name: string | null; directory: string | null }[] = [];
let uploadHandler: (url: string) => { status: number; body: string } = () => ({ status: 500, body: "{}" });
let fetchHandler: (url: URL, method: string) => { status: number; body: string } = () => ({ status: 404, body: "{\"error\":\"missing\"}" });

function json(body: unknown, status = 200) {
  return { status, body: JSON.stringify(body) };
}

function installNetwork() {
  posts = [];
  vi.stubGlobal("XMLHttpRequest", MockXHR);
  vi.stubGlobal("fetch", async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), "http://localhost/");
    const method = init?.method ?? "GET";
    if (method === "POST") posts.push({ path: url.pathname, name: url.searchParams.get("name"), directory: url.searchParams.get("path") });
    const result = fetchHandler(url, method);
    return new Response(result.body, { status: result.status });
  });
}

function selectFiles(...names: string[]) {
  return selectFilesWith("", ...names);
}

function selectFilesWith(contents: string, ...names: string[]) {
  const input = document.getElementById("file-input") as HTMLInputElement;
  const files = names.map((name) => new File([contents], name));
  const list = {
    length: files.length,
    item: (index: number) => files[index] ?? null,
    *[Symbol.iterator]() {
      yield* files;
    },
  };
  Object.defineProperty(input, "files", { configurable: true, value: list });
  input.dispatchEvent(new Event("change", { bubbles: true }));
}

async function ready() {
  await waitFor(() => expect(document.querySelector("#file-input:enabled")).not.toBeNull());
}

beforeEach(() => {
  localStorage.clear();
  installNetwork();
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("packaged page contract", () => {
  it("retries only the rejected file and keeps later selections pending", async () => {
    const directory = "原 +目录";
    const a = "重传 A+.txt";
    let uploads = 0;
    uploadHandler = (url) => {
      uploads += 1;
      const parsed = new URL(url, "http://localhost/");
      posts.push({ path: parsed.pathname, name: parsed.searchParams.get("name"), directory: parsed.searchParams.get("path") });
      if (uploads === 1) return json({ error: "目录不存在或不是目录" }, 400);
      return json({ taskId: `task-${uploads}` }, 202);
    };
    fetchHandler = (url) => {
      if (url.pathname === "/api/config") return json({ initialPath: directory });
      if (url.pathname === "/api/files") return json({ path: url.searchParams.get("path") ?? "", entries: [] });
      if (url.pathname.startsWith("/api/uploads/")) return json({ state: "COMPLETED" });
      return json({ error: "missing" }, 404);
    };

    render(<App store={new UploadStore()} />);
    await ready();
    selectFilesWith("原文件", a);
    const start = document.getElementById("start-uploads") as HTMLButtonElement;
    start.click();
    const retry = () => document.querySelector(`button[aria-label="重新上传：${a}"]`) as HTMLButtonElement | null;
    await waitFor(() => expect(retry()).not.toBeNull());
    expect(retry()?.disabled).toBe(false);
    expect(document.querySelector("#queue-list [data-state=failed]")?.textContent).toContain("目录不存在或不是目录");
    expect(posts.map((post) => [post.name, post.directory])).toEqual([[a, directory]]);

    (document.querySelector("#breadcrumbs button") as HTMLButtonElement).click();
    await waitFor(() => expect(document.getElementById("upload-path")?.textContent).toBe("根目录"));
    selectFiles("待传 B 空.srt");
    expect(start.hidden).toBe(false);
    expect(start.textContent).toBe("上传 1 个文件");

    retry()?.click();
    selectFiles("稍后 C.txt", "移除.txt");
    await waitFor(() => {
      const row = document.querySelector("#queue-list > li") as HTMLElement;
      expect(row.dataset.state).toBe("completed");
      expect(document.querySelector("#queue-list [data-state=uploading]")).toBeNull();
    });
    expect(posts.map((post) => [post.name, post.directory])).toEqual([[a, directory], [a, directory]]);
    expect(pendingNames()).toEqual(["待传 B 空.srt", "稍后 C.txt", "移除.txt"]);
    expect(start.hidden).toBe(false);
    expect(start.textContent).toBe("上传 3 个文件");

    const remove = document.querySelector('button[aria-label="移除：移除.txt"]') as HTMLButtonElement;
    start.click();
    remove.click();
    selectFiles("下一批 D.txt");
    await waitFor(() => {
      expect(document.querySelectorAll("#queue-list [data-state=completed]").length).toBeGreaterThanOrEqual(3);
      expect(document.querySelector("#queue-list [data-state=uploading]")).toBeNull();
    });
    expect(posts.map((post) => [post.name, post.directory])).toEqual([
      [a, directory],
      [a, directory],
      ["待传 B 空.srt", ""],
      ["稍后 C.txt", ""],
    ]);
    expect(pendingNames()).toEqual(["下一批 D.txt"]);
    expect(start.hidden).toBe(false);
    expect(start.textContent).toBe("上传 1 个文件");
  });

  it("keeps save progress indeterminate until the phone finishes", async () => {
    let state = "RUNNING";
    uploadHandler = () => json({ taskId: "staged" }, 202);
    fetchHandler = (url) => {
      if (url.pathname === "/api/config") return json({ initialPath: "" });
      if (url.pathname === "/api/files") return json({ path: "", entries: [] });
      if (url.pathname === "/api/uploads/staged") return json({ state, bytesCopied: 1, sizeBytes: 1 });
      return json({ error: "missing" }, 404);
    };
    render(<App store={new UploadStore()} />);
    await ready();
    selectFilesWith("x", "staged.txt");
    (document.getElementById("start-uploads") as HTMLButtonElement).click();
    const row = () => document.querySelector("#queue-list > li") as HTMLElement;
    const progress = () => row().querySelector("progress") as HTMLProgressElement;
    expect(progress().getAttribute("value")).toBe("0");
    expect(row().textContent).toContain("传输进度 0%");

    await waitFor(() => expect(row().querySelector(".item-status")?.textContent).toBe("正在保存"));
    expect(row().dataset.state).toBe("importing");
    expect(progress().getAttribute("value")).toBeNull();
    expect(progress().getAttribute("aria-label")).toBe("保存进度：staged.txt");
    expect(row().querySelector(".progress-row")?.hasAttribute("hidden")).toBe(false);
    expect(row().textContent ?? "").not.toContain("%");
    expect(row().textContent ?? "").not.toContain("已保存");

    state = "COMPLETED";
    await waitFor(() => expect(row().querySelector(".item-status")?.textContent).toBe("已保存"), { timeout: 4000 });
    expect(row().dataset.state).toBe("completed");
    expect(row().querySelector(".progress-row")?.hasAttribute("hidden")).toBe(true);
  });

  it("hides save retry when staging is gone and retries a new task separately", async () => {
    const name = "网页原件.txt";
    let saved = false;
    fetchHandler = (url) => {
      if (url.pathname === "/api/config") return json({ initialPath: "" });
      if (url.pathname === "/api/files") return json({ path: "", entries: [] });
      if (url.pathname === "/api/uploads") return json({ taskId: posts.filter((post) => post.path === "/api/uploads").length <= 1 ? "gone" : "recoverable" }, 202);
      if (url.pathname === "/api/uploads/gone") return json({ state: "FAILED", canRetry: false, errorMessage: "上传暂存文件已丢失，请从网页重新上传。" });
      if (url.pathname === "/api/uploads/recoverable/retry") {
        saved = true;
        return json({ taskId: "recoverable" }, 202);
      }
      if (url.pathname === "/api/uploads/recoverable") {
        return saved
          ? json({ state: "COMPLETED" })
          : json({ state: "FAILED", canRetry: true, errorMessage: "目标文件夹不可用，请按原路径恢复后重试。" });
      }
      return json({ error: "missing" }, 404);
    };
    let xhrPosts = 0;
    uploadHandler = () => {
      xhrPosts += 1;
      posts.push({ path: "/api/uploads", name: null, directory: null });
      return json({ taskId: xhrPosts === 1 ? "gone" : "recoverable" }, 202);
    };

    render(<App store={new UploadStore()} />);
    await ready();
    selectFilesWith("x", name);
    const start = document.getElementById("start-uploads") as HTMLButtonElement;
    start.click();
    const rows = () => document.getElementById("queue-list")?.children ?? new HTMLCollection();
    await waitFor(() => expect((rows()[0] as HTMLElement).dataset.state).toBe("failed"));
    expect(rows()[0]?.textContent).toContain("请从网页重新上传");
    expect(rows()[0]?.querySelector("button, a")).toBeNull();

    selectFilesWith("x", name);
    expect(posts.map((post) => post.path)).toEqual(["/api/uploads"]);
    start.click();
    await waitFor(() => expect(rows()[1]?.querySelector("button")?.textContent).toBe("重试保存"));
    expect(rows()[1]?.querySelector("a")?.textContent).toBe("下载已接收文件");
    (rows()[1]?.querySelector("button") as HTMLButtonElement).click();
    await waitFor(() => expect((rows()[1] as HTMLElement).dataset.state).toBe("completed"));
    expect(posts.map((post) => post.path)).toEqual(["/api/uploads", "/api/uploads", "/api/uploads/recoverable/retry"]);
  });

  it("submits the original identity strings and surfaces a delete conflict", async () => {
    const path = "片/a+b &c";
    const device = "9007199254740993";
    const inode = "9223372036854775807";
    const conflict = "文件夹已被替换，请刷新文件列表";
    let reads = 0;
    const deletes: URL[] = [];
    fetchHandler = (url, method) => {
      if (url.pathname === "/api/config") return json({ initialPath: "片" });
      if (url.pathname === "/api/files") {
        reads += 1;
        const wireInode = reads === 1 ? inode : 9223372036854775807;
        return json({
          path: "片",
          entries: [{ name: "a+b &c", path, type: "directory", device, inode: wireInode, size: 0, modifiedAt: 0 }],
        });
      }
      if (url.pathname === "/api/delete" && method === "POST") {
        deletes.push(url);
        return json({ error: conflict }, 409);
      }
      return json({ error: "missing" }, 404);
    };

    render(<App store={new UploadStore()} />);
    const button = () => document.querySelector('#files-list button[aria-label^="删除："]') as HTMLButtonElement;
    await waitFor(() => expect(button()).toBeInstanceOf(HTMLButtonElement));
    const management = button().closest("details") as HTMLDetailsElement;
    expect(management.open).toBe(false);
    management.querySelector("summary")?.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    if (!management.open) (management.querySelector("summary") as HTMLElement).click();
    expect(management.open).toBe(true);
    const input = document.getElementById("file-input") as HTMLInputElement;
    expect(input.multiple).toBe(true);
    expect(input.disabled).toBe(false);
    expect((document.getElementById("queue-panel") as HTMLElement).hidden).toBe(true);
    expect((document.getElementById("start-uploads") as HTMLButtonElement).hidden).toBe(true);
    expect(document.querySelector(".notice")?.textContent).toContain("无需登录");
    expect(document.querySelector(".notice")?.textContent).toContain("删除文件");
    button().click();
    const dialog = document.getElementById("action-dialog") as HTMLDialogElement;
    expect(dialog.open).toBe(true);
    const description = document.getElementById("dialog-description")?.textContent ?? "";
    expect(description).toContain("a+b &c");
    expect(description).toContain("全部内容将永久删除");
    expect(deletes).toHaveLength(0);
    (document.getElementById("dialog-submit") as HTMLButtonElement).click();
    await waitFor(() => expect((document.getElementById("dialog-error") as HTMLElement).hidden).toBe(false));
    expect(document.getElementById("dialog-error")?.textContent).toBe(conflict);
    expect(deletes).toHaveLength(1);
    expect(deletes[0]?.searchParams.get("path")).toBe(path);
    expect(deletes[0]?.searchParams.get("type")).toBe("directory");
    expect(deletes[0]?.searchParams.get("device")).toBe(device);
    expect(deletes[0]?.searchParams.get("inode")).toBe(inode);
    expect(reads).toBe(1);

    (document.getElementById("dialog-cancel") as HTMLButtonElement).click();
    (document.getElementById("refresh-files") as HTMLButtonElement).click();
    await waitFor(() => expect(document.getElementById("files-state")?.dataset.error).toBe("true"));
    expect(reads).toBe(2);
    expect(deletes).toHaveLength(1);
  });
});

function pendingNames() {
  return Array.from(document.querySelectorAll("#queue-list > li"))
    .filter((row) => row.querySelector(".item-status")?.textContent === "等待上传")
    .map((row) => row.querySelector(".item-name")?.textContent);
}
