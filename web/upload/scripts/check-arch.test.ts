import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { afterAll, describe, expect, it } from "vitest";
import { checkArchitecture, runArchitectureCheck } from "./check-arch.mjs";

const roots: string[] = [];

function fixture(files: Record<string, string>) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "check-arch-"));
  roots.push(root);
  for (const [rel, content] of Object.entries(files)) {
    const file = path.join(root, rel);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, content);
  }
  return root;
}

function expectRule(files: Record<string, string>, rule: string, options?: { forbidInboundToPlatform: boolean }) {
  const root = fixture(files);
  const { errors } = checkArchitecture(root, options);
  expect(errors.some((error) => error.includes(rule)), `未命中 ${rule}：${errors.join("\n")}`).toBe(true);
  expect(runArchitectureCheck(root, { ...options, silent: true })).toBe(1);
}

afterAll(() => {
  for (const root of roots) fs.rmSync(root, { recursive: true, force: true });
});

describe("check-arch 负例", () => {
  it("R1：顶层目录非法", () => {
    expectRule({ "utils/a.ts": "export const a = 1;\n" }, "[R1 顶层目录非法]");
  });

  it("R2：逆向跨层", () => {
    expectRule(
      {
        "services/x/index.ts": 'import { y } from "@/features/y";\nexport const x = y;\n',
        "features/y/index.ts": "export const y = 1;\n",
      },
      "[R2 逆向跨层]",
    );
  });

  it("R2：严格档 features 与 pages 不得直连 platform", () => {
    expectRule(
      {
        "features/x/index.ts": 'import { api } from "@/platform";\nexport const x = api;\n',
        "platform/index.ts": "export const api = 1;\n",
      },
      "[R2 越界依赖]",
    );
    expectRule(
      {
        "pages/home/index.ts": 'import { api } from "@/platform";\nexport const home = api;\n',
        "platform/index.ts": "export const api = 1;\n",
      },
      "[R2 越界依赖]",
    );
  });

  it("R3：同层 feature 互引", () => {
    expectRule(
      {
        "features/a/index.ts": 'import { b } from "@/features/b";\nexport const a = b;\n',
        "features/b/index.ts": "export const b = 1;\n",
      },
      "[R3 同层跨切片]",
    );
  });

  it("R3：shared 子层逆向", () => {
    expectRule(
      {
        "shared/types/index.ts": 'import { ui } from "@/shared/ui";\nexport const t = ui;\n',
        "shared/ui/index.ts": "export const ui = 1;\n",
      },
      "[R3 shared 子层逆向]",
    );
  });

  it("R4：内部文件渗透", () => {
    expectRule(
      {
        "features/x/index.ts": 'import { value } from "@/entities/format/format";\nexport const x = value;\n',
        "entities/format/index.ts": 'export { value } from "./format";\n',
        "entities/format/format.ts": "export const value = 1;\n",
      },
      "[R4 内部文件渗透]",
    );
  });

  it("R4：禁止通配导出", () => {
    expectRule(
      {
        "entities/format/index.ts": 'export * from "./format";\n',
        "entities/format/format.ts": "export const value = 1;\n",
      },
      "[R4 通配导出]",
    );
  });

  it("R5：循环依赖", () => {
    expectRule(
      {
        "shared/lib/a.ts": 'import { b } from "./b";\nexport const a = b;\n',
        "shared/lib/b.ts": 'import { a } from "./a";\nexport const b = a;\n',
      },
      "[R5 循环依赖]",
    );
  });

  it("R6：深度超限", () => {
    expectRule({ "features/a/b/c/d/e.ts": "export const e = 1;\n" }, "[R6 深度超限]");
  });

  it("R7：深层相对回溯", () => {
    expectRule({ "features/x/index.ts": 'import { y } from "../../outside";\nexport const x = y;\n' }, "[R7 深层相对回溯]");
  });

  it("R8：未声明的 entity 同层边", () => {
    expectRule(
      {
        "entities/a/index.ts": 'import { b } from "@/entities/b";\nexport const a = b;\n',
        "entities/b/index.ts": "export const b = 1;\n",
      },
      "[R8 未声明同层依赖]",
    );
  });
});

describe("check-arch 正向", () => {
  it("已声明的 entity 边可以通过", () => {
    const root = fixture({
      "entities/catalog/index.ts": 'import { formatBytes } from "@/entities/format";\nexport const x = formatBytes;\n',
      "entities/format/index.ts": "export const formatBytes = 1;\n",
    });
    expect(checkArchitecture(root).errors).toEqual([]);
  });

  it("宽松档允许 features 经 platform/index.ts 依赖，仍拒绝内部文件", () => {
    const allowed = fixture({
      "features/x/index.ts": 'import { api } from "@/platform";\nexport const x = api;\n',
      "platform/index.ts": "export const api = 1;\n",
    });
    expect(checkArchitecture(allowed, { forbidInboundToPlatform: false }).errors).toEqual([]);

    const leaked = fixture({
      "features/x/index.ts": 'import { api } from "@/platform/upload";\nexport const x = api;\n',
      "platform/index.ts": 'export { api } from "./upload";\n',
      "platform/upload.ts": "export const api = 1;\n",
    });
    const { errors } = checkArchitecture(leaked, { forbidInboundToPlatform: false });
    expect(errors.some((error) => error.includes("[R4 内部文件渗透]"))).toBe(true);
  });

  it("测试文件不进入生产依赖图", () => {
    const root = fixture({
      "features/a/index.ts": "export const a = 1;\n",
      "features/a/bad.test.ts": 'import { b } from "@/features/b";\n',
      "features/b/index.ts": "export const b = 1;\n",
    });
    expect(checkArchitecture(root).errors).toEqual([]);
  });

  it("当前源码零违规且退出码为 0", () => {
    const root = path.resolve("src");
    const { errors, stats } = checkArchitecture(root);
    expect(errors, errors.join("\n")).toEqual([]);
    expect(stats.files).toBeGreaterThan(0);
    expect(stats.violations).toBe(0);
    expect(runArchitectureCheck(root, { silent: true })).toBe(0);
  });
});
