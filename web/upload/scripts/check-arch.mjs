/**
 * Wi-Fi 传输页七层门禁。严格端口注入：features / pages 不得导入 platform。
 * 直接执行时违规退出码为 1。测试可调用 checkArchitecture(fixtureRoot)。
 */
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SOURCE_EXTENSIONS = [".ts", ".tsx", ".js", ".jsx", ".mjs"];
const TEST_FILE_RE = /\.(test|spec)\.(ts|tsx|js|jsx|mjs)$/;
const MAX_DEPTH = 5;
const LAYERS = {
  shared: { rank: 0, sublayers: ["styles", "types", "lib", "hooks", "ui"] },
  entities: { rank: 1, allowedEdges: ["catalog->format", "transfer->format"] },
  platform: { rank: 2, singleSlice: true },
  services: { rank: 3, allowedEdges: [] },
  features: { rank: 4 },
  pages: { rank: 5 },
  app: { rank: 6, singleSlice: true, publicEntryExempt: true },
};

const STATIC_FROM_RE = /\b(?:import|export)\s+(?:type\s+)?[^;'"]*?\bfrom\s*["']([^"']+)["']/g;
const SIDE_EFFECT_RE = /\bimport\s*["']([^"']+)["']/g;

function walk(dir, out = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === "node_modules" || entry.name === "dist") continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full, out);
    else if (SOURCE_EXTENSIONS.includes(path.extname(entry.name)) && !TEST_FILE_RE.test(entry.name)) out.push(full);
  }
  return out;
}

function toPosix(root, file) {
  return path.relative(root, file).replaceAll("\\", "/");
}

function parseSlice(rel) {
  const parts = rel.split("/");
  if (parts.length === 1) return { layer: "app", slice: "app" };
  const layer = parts[0];
  const conf = LAYERS[layer];
  if (!conf) return { layer: null, slice: "" };
  if (conf.singleSlice) return { layer, slice: layer };
  return { layer, slice: parts[1] ?? "" };
}

function sharedRank(slice) {
  const list = LAYERS.shared.sublayers;
  const index = list.indexOf(slice);
  return index === -1 ? 0 : index;
}

function parentCount(spec) {
  return spec.split(/[\\/]/).filter((part) => part === "..").length;
}

function extractImports(text) {
  const specs = new Set();
  for (const expression of [STATIC_FROM_RE, SIDE_EFFECT_RE]) {
    expression.lastIndex = 0;
    for (const match of text.matchAll(expression)) specs.add(match[1]);
  }
  return [...specs];
}

function resolveImport(root, fromFile, spec) {
  let base = null;
  if (spec.startsWith("@/")) base = path.join(root, spec.slice(2));
  else if (spec.startsWith(".")) base = path.resolve(path.dirname(fromFile), spec);
  else return null;
  const extension = path.extname(spec);
  if (extension && !SOURCE_EXTENSIONS.includes(extension)) return null;
  const candidates = [
    base,
    ...SOURCE_EXTENSIONS.map((ext) => `${base}${ext}`),
    ...SOURCE_EXTENSIONS.map((ext) => path.join(base, `index${ext}`)),
  ];
  for (const candidate of candidates) {
    if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) return candidate;
  }
  return null;
}

function publicEntry(info) {
  if (info.layer === "platform") return "platform/index.ts";
  return `${info.layer}/${info.slice}/index.ts`;
}

function detectCycles(node, graph, state, trail, cycles) {
  state.set(node, 1);
  for (const next of graph.get(node) ?? []) {
    const mark = state.get(next) ?? 0;
    if (mark === 1) {
      const start = trail.indexOf(next);
      cycles.push([...trail.slice(start === -1 ? 0 : start), next]);
    } else if (mark === 0) detectCycles(next, graph, state, [...trail, next], cycles);
  }
  state.set(node, 2);
}

export function checkArchitecture(rootDir, { forbidInboundToPlatform = true } = {}) {
  const root = path.resolve(rootDir ?? "src");
  if (!fs.existsSync(root) || !fs.statSync(root).isDirectory()) {
    return { errors: [`[R1 源码目录缺失] ${root} 不存在或不是目录`], stats: { files: 0, maxDepth: 0, violations: 1 } };
  }
  const files = walk(root).sort();
  const fileSet = new Set(files);
  const graph = new Map();
  const errors = [];
  let maxDepth = 0;

  for (const file of files) {
    const rel = toPosix(root, file);
    const depth = rel.split("/").length;
    if (depth > maxDepth) maxDepth = depth;
    if (depth > MAX_DEPTH) errors.push(`[R6 深度超限] ${rel} 深度为 ${depth}（上限 ${MAX_DEPTH}）`);

    const from = parseSlice(rel);
    if (!from.layer) {
      errors.push(`[R1 顶层目录非法] ${rel} 不属于已声明层`);
      continue;
    }
    const text = fs.readFileSync(file, "utf8");
    if (/(^|\/)index\.tsx?$/.test(rel) && /export\s+(?:type\s+)?\*\s+from/.test(text)) {
      errors.push(`[R4 通配导出] ${rel} 禁止 export *，请改为显式导出`);
    }

    const deps = [];
    for (const spec of extractImports(text)) {
      if (parentCount(spec) > 1) errors.push(`[R7 深层相对回溯] ${rel} 使用了 "${spec}"，请改用 @/ 公开出口`);
      const target = resolveImport(root, file, spec);
      if (!target || !fileSet.has(target)) continue;
      deps.push(target);
      const targetRel = toPosix(root, target);
      const to = parseSlice(targetRel);
      if (!to.layer) continue;
      const fromConf = LAYERS[from.layer];
      const toConf = LAYERS[to.layer];

      if (forbidInboundToPlatform && (from.layer === "features" || from.layer === "pages") && to.layer === "platform") {
        errors.push(`[R2 越界依赖] ${rel} 不得直连 platform，请经端口由 app 注入`);
        continue;
      }
      if (toConf.rank > fromConf.rank) {
        errors.push(`[R2 逆向跨层] ${rel} (${from.layer}) 禁止依赖 ${targetRel} (${to.layer})`);
        continue;
      }

      const sameSlice = from.layer === to.layer && from.slice === to.slice;
      if (!sameSlice && from.layer === to.layer) {
        if (from.layer === "shared") {
          if (sharedRank(to.slice) > sharedRank(from.slice)) {
            errors.push(`[R3 shared 子层逆向] ${rel} 禁止依赖 ${targetRel}`);
          }
        } else if (Array.isArray(toConf.allowedEdges)) {
          const edge = `${from.slice}->${to.slice}`;
          if (!toConf.allowedEdges.includes(edge)) {
            errors.push(`[R8 未声明同层依赖] ${rel} -> ${targetRel}（请在 ${to.layer}.allowedEdges 声明 ${edge}）`);
          }
        } else {
          errors.push(`[R3 同层跨切片] ${rel} 禁止依赖 ${targetRel}`);
        }
      }

      if (!sameSlice && !toConf.publicEntryExempt && targetRel !== publicEntry(to)) {
        errors.push(`[R4 内部文件渗透] ${rel} 必须经 "${publicEntry(to)}" 导入，禁止直连 ${targetRel}`);
      }
    }
    graph.set(file, deps);
  }

  const state = new Map();
  const cycles = [];
  for (const file of files) {
    if ((state.get(file) ?? 0) === 0) detectCycles(file, graph, state, [file], cycles);
  }
  for (const cycle of cycles) {
    errors.push(`[R5 循环依赖] ${cycle.map((entry) => toPosix(root, entry)).join(" -> ")}`);
  }
  return { errors, stats: { files: files.length, maxDepth, violations: errors.length } };
}

export function runArchitectureCheck(rootDir, options = {}) {
  const { errors, stats } = checkArchitecture(rootDir, options);
  if (errors.length > 0) {
    if (!options.silent) {
      console.error(`架构门禁失败（${errors.length} 项违规，文件 ${stats.files}，最大深度 ${stats.maxDepth}）：\n${errors.map((item) => `  - ${item}`).join("\n")}`);
    }
    return 1;
  }
  if (!options.silent) {
    console.log(`架构门禁通过：文件 ${stats.files} 个，最大深度 ${stats.maxDepth}，违规 0。`);
  }
  return 0;
}

function isDirectRun() {
  const entry = process.argv[1];
  if (!entry) return false;
  return path.resolve(entry) === fileURLToPath(import.meta.url);
}

if (isDirectRun()) process.exit(runArchitectureCheck());
