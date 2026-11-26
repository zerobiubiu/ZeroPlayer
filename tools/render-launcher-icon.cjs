// ZeroPlayer「分光棱镜 · Cinema Prism」启动图标离线生成器。
// 纯解析几何推导，导出浅色/夜间双模式 Android VectorDrawable 与标准 SVG 原稿；不依赖网络或外部图像库。
// 用法：node tools/render-launcher-icon.cjs [输出根目录]；Gradle 构建只打包已提交的 VectorDrawable。
const fs = require('node:fs');
const path = require('node:path');

const root = path.resolve(__dirname, '..');
const targetRoot = path.resolve(process.argv[2] || root);
const resRoot = path.join(targetRoot, 'app/src/main/res');
const assetsDir = path.join(targetRoot, 'docs/assets');

const fmt = (n) => Number(n.toFixed(3));
const rad = (deg) => (deg * Math.PI) / 180;

function polar(cx, cy, r, deg) {
  const a = rad(deg);
  return [cx + r * Math.cos(a), cy + r * Math.sin(a)];
}

function lineIntersect(p1, d1, p2, d2) {
  const det = d1[0] * d2[1] - d1[1] * d2[0];
  const dx = p2[0] - p1[0];
  const dy = p2[1] - p1[1];
  const t = (dx * d2[1] - dy * d2[0]) / det;
  return [p1[0] + t * d1[0], p1[1] + t * d1[1]];
}

/** 生成带切线圆角的闭合多边形路径数据（仅输出 M/L/A/Z，兼容 SVG 与 Android VectorDrawable）。 */
function roundedPolygon(pts, radiusForVertex) {
  const n = pts.length;
  const parts = [];
  for (let i = 0; i < n; i++) {
    const prev = pts[(i - 1 + n) % n];
    const curr = pts[i];
    const next = pts[(i + 1) % n];

    const v1 = [prev[0] - curr[0], prev[1] - curr[1]];
    const v2 = [next[0] - curr[0], next[1] - curr[1]];
    const len1 = Math.hypot(v1[0], v1[1]);
    const len2 = Math.hypot(v2[0], v2[1]);
    const u1 = [v1[0] / len1, v1[1] / len1];
    const u2 = [v2[0] / len2, v2[1] / len2];

    const cosA = Math.max(-1, Math.min(1, u1[0] * u2[0] + u1[1] * u2[1]));
    const halfAngle = Math.acos(cosA) / 2;
    const r = typeof radiusForVertex === 'function' ? radiusForVertex(i) : radiusForVertex;
    const dist = Math.min(r / Math.tan(halfAngle), len1 * 0.45, len2 * 0.45);
    const actualR = dist * Math.tan(halfAngle);

    const pStart = [curr[0] + u1[0] * dist, curr[1] + u1[1] * dist];
    const pEnd = [curr[0] + u2[0] * dist, curr[1] + u2[1] * dist];
    const cross = u1[0] * u2[1] - u1[1] * u2[0];
    const sweep = cross < 0 ? 1 : 0;

    parts.push(i === 0 ? `M ${fmt(pStart[0])} ${fmt(pStart[1])}` : `L ${fmt(pStart[0])} ${fmt(pStart[1])}`);
    parts.push(`A ${fmt(actualR)} ${fmt(actualR)} 0 0 ${sweep} ${fmt(pEnd[0])} ${fmt(pEnd[1])}`);
  }
  parts.push('Z');
  return parts.join(' ');
}

/** 构造三瓣 120° 旋转对称分光棱镜路径（108×108 画布，全部顶点严格落在 r <= 33dp 安全圆内）。 */
function buildPrismStrips() {
  const cx = 51.2;
  const cy = 54.0;
  const R = 31.0;
  const W = 13.2;
  const gap = 2.4;

  const V = [polar(cx, cy, R, 0), polar(cx, cy, R, 120), polar(cx, cy, R, 240)];
  const u = [];
  const nIn = [];
  for (let i = 0; i < 3; i++) {
    const a = V[i];
    const b = V[(i + 1) % 3];
    const dx = b[0] - a[0];
    const dy = b[1] - a[1];
    const len = Math.hypot(dx, dy);
    u.push([dx / len, dy / len]);
    nIn.push([-dy / len, dx / len]);
  }

  // strips[0] 右下琥珀光面，strips[1] 左侧立面，strips[2] 右上冷靛紫光面
  return [0, 1, 2].map((i) => {
    const prev = (i + 2) % 3;
    const next = (i + 1) % 3;
    const lineOutI = [V[i], u[i]];
    const lineInI = [[V[i][0] + nIn[i][0] * W, V[i][1] + nIn[i][1] * W], u[i]];
    const lineOuterPrev = [V[prev], u[prev]];
    const lineCutNext = [
      [V[next][0] + nIn[next][0] * (W + gap), V[next][1] + nIn[next][1] * (W + gap)],
      u[next],
    ];

    const A = V[i];
    const B = lineIntersect(lineOutI[0], lineOutI[1], lineCutNext[0], lineCutNext[1]);
    const C = lineIntersect(lineInI[0], lineInI[1], lineCutNext[0], lineCutNext[1]);
    const D = lineIntersect(lineInI[0], lineInI[1], lineOuterPrev[0], lineOuterPrev[1]);

    return roundedPolygon([A, B, C, D], (idx) => (idx === 0 ? 3.2 : 1.8));
  });
}

const [stripAmber, stripSpine, stripIndigo] = buildPrismStrips();

const THEME_SPECS = {
  light: {
    title: 'ZeroPlayer — 分光棱镜（浅色冷月薰衣草瓷底）',
    desc: '冷月薰衣草瓷底上的三瓣旋转分光播放棱镜，中央留出零点暗腔。纯矢量路径。',
    bgLinear: {
      coords: [12, 10, 96, 98],
      stops: [
        [0, '#F7F5FD'],
        [0.52, '#EBE5F8'],
        [1, '#DCD3F0'],
      ],
    },
    bgRadial: null,
    faces: [
      {
        id: 'prism-spine',
        d: stripSpine,
        coords: [35, 80, 46, 28],
        stops: [
          [0, '#15102B'],
          [0.55, '#251C4D'],
          [1, '#35296B'],
        ],
      },
      {
        id: 'prism-indigo',
        d: stripIndigo,
        coords: [36, 28, 78, 54],
        stops: [
          [0, '#7667F2'],
          [0.55, '#5B4BCE'],
          [1, '#4333AB'],
        ],
      },
      {
        id: 'prism-amber',
        d: stripAmber,
        coords: [80, 54, 40, 78],
        stops: [
          [0, '#F9CD5E'],
          [0.55, '#EEA92B'],
          [1, '#D17F10'],
        ],
      },
    ],
  },
  dark: {
    title: 'ZeroPlayer — 分光棱镜（夜间黑曜暗底）',
    desc: '黑曜暗房底上的三瓣旋转分光播放棱镜，雪白、电光靛紫与影院琥珀金三面分光。纯矢量路径。',
    bgLinear: {
      coords: [12, 10, 96, 98],
      stops: [
        [0, '#1A1828'],
        [0.55, '#11101A'],
        [1, '#0A0910'],
      ],
    },
    bgRadial: {
      cx: 52,
      cy: 54,
      r: 40,
      stops: [
        [0, '#3D5B4BCE', '#5B4BCE', 0.24],
        [1, '#000A0910', '#0A0910', 0],
      ],
    },
    faces: [
      {
        id: 'prism-spine',
        d: stripSpine,
        coords: [35, 80, 46, 28],
        stops: [
          [0, '#D9D3F5'],
          [0.55, '#F7F5FF'],
          [1, '#FFFFFF'],
        ],
      },
      {
        id: 'prism-indigo',
        d: stripIndigo,
        coords: [36, 28, 78, 54],
        stops: [
          [0, '#9A8CFF'],
          [0.55, '#6B5CE7'],
          [1, '#4D3DC2'],
        ],
      },
      {
        id: 'prism-amber',
        d: stripAmber,
        coords: [80, 54, 40, 78],
        stops: [
          [0, '#FFE394'],
          [0.55, '#F2BF48'],
          [1, '#D68816'],
        ],
      },
    ],
  },
};

function androidLinearPath(d, [x1, y1, x2, y2], stops) {
  return `    <path android:pathData="${d}">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="${x1}" android:startY="${y1}"
                android:endX="${x2}" android:endY="${y2}">
${stops.map(([offset, color]) => `                <item android:offset="${offset}" android:color="${color}" />`).join('\n')}
            </gradient>
        </aapt:attr>
    </path>`;
}

function buildBackgroundVector(spec) {
  const fullRect = 'M 0 0 H 108 V 108 H 0 Z';
  const basePath = androidLinearPath(fullRect, spec.bgLinear.coords, spec.bgLinear.stops);
  const glowPath = spec.bgRadial
    ? `\n    <path android:pathData="${fullRect}">
        <aapt:attr name="android:fillColor">
            <gradient android:type="radial" android:centerX="${spec.bgRadial.cx}" android:centerY="${spec.bgRadial.cy}"
                android:gradientRadius="${spec.bgRadial.r}">
${spec.bgRadial.stops.map(([offset, androidColor]) => `                <item android:offset="${offset}" android:color="${androidColor}" />`).join('\n')}
            </gradient>
        </aapt:attr>
    </path>`
    : '';
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- 由 tools/render-launcher-icon.cjs 导出：${spec.title}。 -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
${basePath}${glowPath}
</vector>
`;
}

function buildForegroundVector(spec) {
  const paths = spec.faces.map((face) => androidLinearPath(face.d, face.coords, face.stops)).join('\n');
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- 由 tools/render-launcher-icon.cjs 导出：${spec.title}前景层（安全圆 r <= 33dp）。 -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
${paths}
</vector>
`;
}

function buildMonochromeVector() {
  // 三瓣棱镜彼此间隔 2.4dp 互不重叠，使用完全相同的几何路径直接填白，保证单色与彩色前景边缘抗锯齿逐像素一致。
  const paths = [stripSpine, stripIndigo, stripAmber]
    .map((d) => `    <path android:fillColor="#FFFFFFFF" android:pathData="${d}" />`)
    .join('\n');
  return `<?xml version="1.0" encoding="utf-8"?>
<!-- 由 tools/render-launcher-icon.cjs 导出：Android 13+ 主题单色层。 -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
${paths}
</vector>
`;
}

function buildSvg(spec, prefix) {
  const [bx1, by1, bx2, by2] = spec.bgLinear.coords;
  const bgRadialDef = spec.bgRadial
    ? `
    <radialGradient id="${prefix}-bg-glow" gradientUnits="userSpaceOnUse" cx="${spec.bgRadial.cx}" cy="${spec.bgRadial.cy}" r="${spec.bgRadial.r}">
${spec.bgRadial.stops
  .map(([offset, , hex, op]) => `      <stop offset="${offset}" stop-color="${hex}" stop-opacity="${op}"/>`)
  .join('\n')}
    </radialGradient>`
    : '';
  const bgRadialEl = spec.bgRadial
    ? `\n    <circle cx="${spec.bgRadial.cx}" cy="${spec.bgRadial.cy}" r="${spec.bgRadial.r}" fill="url(#${prefix}-bg-glow)"/>`
    : '';

  const faceDefs = spec.faces
    .map(
      (face) => `    <linearGradient id="${prefix}-${face.id}" gradientUnits="userSpaceOnUse" x1="${face.coords[0]}" y1="${face.coords[1]}" x2="${face.coords[2]}" y2="${face.coords[3]}">
${face.stops.map(([offset, color]) => `      <stop offset="${offset}" stop-color="${color}"/>`).join('\n')}
    </linearGradient>`
    )
    .join('\n');
  const faceEls = spec.faces
    .map((face) => `    <path id="${face.id}" d="${face.d}" fill="url(#${prefix}-${face.id})"/>`)
    .join('\n');

  return `<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="18 18 72 72" role="img" aria-labelledby="${prefix}-title ${prefix}-desc">
  <title id="${prefix}-title">${spec.title}</title>
  <desc id="${prefix}-desc">${spec.desc}</desc>
  <defs>
    <linearGradient id="${prefix}-bg" gradientUnits="userSpaceOnUse" x1="${bx1}" y1="${by1}" x2="${bx2}" y2="${by2}">
${spec.bgLinear.stops.map(([offset, color]) => `      <stop offset="${offset}" stop-color="${color}"/>`).join('\n')}
    </linearGradient>${bgRadialDef}
${faceDefs}
  </defs>
  <g id="background">
    <rect x="0" y="0" width="108" height="108" fill="url(#${prefix}-bg)"/>${bgRadialEl}
  </g>
  <g id="cinema-prism">
${faceEls}
  </g>
</svg>
`;
}

function writeOut(filePath, content) {
  fs.mkdirSync(path.dirname(filePath), { recursive: true });
  fs.writeFileSync(filePath, content, 'utf8');
}

// 1. Android 原生 VectorDrawable（浅色 + 夜间 + 单色主题）
writeOut(path.join(resRoot, 'drawable/ic_launcher_background.xml'), buildBackgroundVector(THEME_SPECS.light));
writeOut(path.join(resRoot, 'drawable/ic_launcher_foreground.xml'), buildForegroundVector(THEME_SPECS.light));
writeOut(path.join(resRoot, 'drawable-night/ic_launcher_background.xml'), buildBackgroundVector(THEME_SPECS.dark));
writeOut(path.join(resRoot, 'drawable-night/ic_launcher_foreground.xml'), buildForegroundVector(THEME_SPECS.dark));
writeOut(path.join(resRoot, 'drawable/ic_launcher_monochrome.xml'), buildMonochromeVector());

// 2. 仓库矢量原稿（浅色主稿 + 暗色稿）
writeOut(path.join(assetsDir, 'zeroplayer-icon.svg'), buildSvg(THEME_SPECS.light, 'zp-light'));
writeOut(path.join(assetsDir, 'zeroplayer-icon-dark.svg'), buildSvg(THEME_SPECS.dark, 'zp-dark'));
