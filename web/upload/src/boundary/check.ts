import { readdirSync, readFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { evaluate, moduleOf, type SourceFile } from "./rules.ts";

const uploadRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");

function sourceFiles(directory: string, prefix: string): SourceFile[] {
  const found: SourceFile[] = [];
  for (const name of readdirSync(directory, { withFileTypes: true })) {
    if (name.name === "node_modules" || name.name === "dist" || name.name === "boundary") continue;
    const full = path.join(directory, name.name);
    const relative = `${prefix}/${name.name}`;
    if (name.isDirectory()) found.push(...sourceFiles(full, relative));
    else if (name.name.endsWith(".ts") || name.name.endsWith(".tsx")) {
      found.push({ path: relative, text: readFileSync(full, "utf8") });
    }
  }
  return found;
}

const files = sourceFiles(path.join(uploadRoot, "src"), "src").filter((file) => {
  return file.path === "src/main.tsx" || moduleOf(file.path) !== null;
});

const violations = evaluate(files);
if (violations.length > 0) {
  for (const violation of violations) {
    console.error(`${violation.rule} ${violation.file}: ${violation.detail}`);
  }
  process.exit(1);
}

console.log(`边界检查通过，扫描 ${files.length} 个源码文件。`);
