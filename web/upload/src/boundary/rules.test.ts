import { describe, expect, it } from "vitest";
import { evaluate, type SourceFile } from "./rules";

function file(path: string, text: string): SourceFile {
  return { path, text };
}

describe("boundary rules", () => {
  it("accepts the declared edges", () => {
    const files = [
      file("src/catalog/index.ts", "import { formatBytes } from \"../kernel\";"),
      file("src/transfer/index.ts", "import { formatBytes } from \"../kernel\";"),
      file("src/page/store.ts", "import { validListing } from \"../catalog\";\nimport { taskLabel } from \"../transfer\";"),
    ];
    expect(evaluate(files)).toEqual([]);
  });

  it("rejects a context importing another context", () => {
    const violations = evaluate([
      file("src/catalog/index.ts", "import { taskLabel } from \"../transfer\";"),
    ]);
    expect(violations.map((item) => item.rule)).toContain("R3");
  });

  it("rejects a deep import past the directory index", () => {
    const violations = evaluate([
      file("src/page/App.tsx", "import { validListing } from \"../catalog/secret\";"),
    ]);
    expect(violations.map((item) => item.rule)).toContain("R4");
  });

  it("rejects a cycle and names the path", () => {
    const violations = evaluate([
      file("src/catalog/index.ts", "import { taskLabel } from \"../transfer\";"),
      file("src/transfer/index.ts", "import { validListing } from \"../catalog\";"),
    ]);
    const cycle = violations.find((item) => item.rule === "R5");
    expect(cycle?.detail).toContain("catalog");
    expect(cycle?.detail).toContain("transfer");
  });

  it("rejects a relative import that climbs more than one level", () => {
    const violations = evaluate([
      file("src/page/store.ts", "import { theme } from \"../../outside\";"),
    ]);
    expect(violations.map((item) => item.rule)).toContain("R7");
  });

  it("rejects the kernel or platform depending on a context", () => {
    const kernel = evaluate([
      file("src/kernel/index.ts", "import { delay } from \"../platform\";"),
    ]);
    const platform = evaluate([
      file("src/platform/index.ts", "import { validListing } from \"../catalog\";"),
    ]);
    expect(kernel.map((item) => item.rule)).toContain("R8");
    expect(platform.map((item) => item.rule)).toContain("R8");
  });
});
