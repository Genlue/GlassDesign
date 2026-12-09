#!/usr/bin/env node
// 单一构建入口：按依赖顺序原子重建三端设计令牌、光学变量、静态 SVG 玻璃贴图与打包 CSS，
// 避免只改 glass-schema.js / CSS 却漏跑 build-glass.mjs 造成双轨漂移。
import { execFileSync } from 'node:child_process';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const STEPS = [
  'scripts/build-tokens.mjs',
  'scripts/build-optics.mjs',
  'scripts/build-glass.mjs',
  'scripts/build-css.mjs',
];

for (const step of STEPS) {
  console.log(`\n▶ node ${step}`);
  execFileSync(process.execPath, [resolve(ROOT, step)], {
    cwd: ROOT,
    stdio: 'inherit',
  });
}

console.log('\n✓ GlassDesign 全量设计资产已同步完成');
