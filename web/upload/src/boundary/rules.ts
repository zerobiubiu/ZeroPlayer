/** L1 依赖门禁：目录之间只能引用对方的 index，依赖无环，相对路径最多向上一层。 */

export const MODULES = {
  kernel: { allow: [] as readonly string[] },
  platform: { allow: [] as readonly string[] },
  catalog: { allow: ["kernel"] as readonly string[] },
  transfer: { allow: ["kernel"] as readonly string[] },
  page: { allow: ["kernel", "platform", "catalog", "transfer"] as readonly string[] },
} as const;

export type ModuleId = keyof typeof MODULES;
export type RuleId = "R3" | "R4" | "R5" | "R7" | "R8";

export interface Violation {
  file: string;
  rule: RuleId;
  detail: string;
}

export interface SourceFile {
  path: string;
  text: string;
}

const IMPORT_RE = /(?:import|export)\s+(?:type\s+)?(?:[\s\S]*?\sfrom\s+)?["']([^"']+)["']/g;
const DYNAMIC_RE = /import\(\s*["']([^"']+)["']\s*\)/g;
const CONTEXTS = new Set<ModuleId>(["catalog", "transfer", "page"]);

export function moduleOf(file: string): ModuleId | null {
  const parts = file.replaceAll("\\", "/").split("/");
  if (parts[0] !== "src" || parts.length < 3) return null;
  const id = parts[1] as ModuleId;
  return id in MODULES ? id : null;
}

export function specifiers(text: string): string[] {
  const found: string[] = [];
  for (const expression of [IMPORT_RE, DYNAMIC_RE]) {
    expression.lastIndex = 0;
    let match: RegExpExecArray | null;
    while ((match = expression.exec(text))) found.push(match[1]);
  }
  return found;
}

function ruleForForbidden(owner: ModuleId, target: ModuleId): RuleId {
  if (owner === "kernel") return "R8";
  if (owner === "platform" && CONTEXTS.has(target)) return "R8";
  return "R3";
}

function resolve(fromFile: string, specifier: string): { module: ModuleId; deep: boolean } | null {
  if (!specifier.startsWith(".")) return null;
  const parts = fromFile.replaceAll("\\", "/").split("/").slice(0, -1);
  for (const part of specifier.split("/")) {
    if (part === "" || part === ".") continue;
    if (part === "..") parts.pop();
    else parts.push(part);
  }
  if (parts[0] !== "src") return null;
  const module = parts[1] as ModuleId;
  if (!(module in MODULES)) return null;
  const rest = parts.slice(2).join("/");
  const entry = rest === "" || /^index(\.tsx?)?$/.test(rest);
  return { module, deep: !entry };
}

function parentCount(specifier: string): number {
  return specifier.split("/").filter((part) => part === "..").length;
}

export function evaluate(files: readonly SourceFile[]): Violation[] {
  const violations: Violation[] = [];
  const edges = new Map<ModuleId, Set<ModuleId>>();

  for (const file of files) {
    const path = file.path.replaceAll("\\", "/");
    if (path === "src/main.tsx") {
      for (const specifier of specifiers(file.text)) {
        if (!specifier.startsWith(".")) continue;
        if (parentCount(specifier) > 1) violations.push({ file: path, rule: "R7", detail: specifier });
        const target = resolve(path, specifier);
        if (target?.module === "page") continue;
        violations.push({ file: path, rule: "R3", detail: "组合根只接入 src/page" });
      }
      continue;
    }

    const owner = moduleOf(path);
    if (!owner) continue;
    for (const specifier of specifiers(file.text)) {
      if (!specifier.startsWith(".")) continue;
      if (parentCount(specifier) > 1) violations.push({ file: path, rule: "R7", detail: specifier });
      const target = resolve(path, specifier);
      if (!target || target.module === owner) continue;
      edges.set(owner, (edges.get(owner) ?? new Set()).add(target.module));
      if (target.deep && MODULES[owner].allow.includes(target.module)) {
        violations.push({ file: path, rule: "R4", detail: specifier });
        continue;
      }
      if (!MODULES[owner].allow.includes(target.module)) {
        violations.push({
          file: path,
          rule: ruleForForbidden(owner, target.module),
          detail: `${owner} 不能依赖 ${target.module}`,
        });
      }
    }
  }

  const visiting = new Set<ModuleId>();
  const visited = new Set<ModuleId>();
  const trail: ModuleId[] = [];
  const walk = (module: ModuleId) => {
    if (visited.has(module)) return;
    if (visiting.has(module)) {
      violations.push({ file: module, rule: "R5", detail: [...trail.slice(trail.indexOf(module)), module].join(" → ") });
      return;
    }
    visiting.add(module);
    trail.push(module);
    for (const next of edges.get(module) ?? []) walk(next);
    trail.pop();
    visiting.delete(module);
    visited.add(module);
  };
  for (const module of Object.keys(MODULES) as ModuleId[]) walk(module);
  return violations;
}
