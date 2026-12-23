#!/usr/bin/env node
/**
 * GlassDesign Cross-Theme Visual Regression Testing Runner
 *
 * Zero-dependency Node.js PNG pixel-diff engine & regression report generator.
 * Works alongside `scripts/cdp-shot.mjs` and `scripts/preview.mjs` to guard
 * Liquid Glass visual fidelity across Light/Dark themes and viewports.
 *
 * Usage:
 *   node scripts/visual-regression.mjs --verify-self
 *   node scripts/visual-regression.mjs --baseline=tests/visual-baselines --actual=dist/visual-actual --threshold=0.005 --channel-tolerance=4
 *   node scripts/visual-regression.mjs --update-baseline --actual=dist/visual-actual --baseline=tests/visual-baselines
 */

import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";
import { fileURLToPath } from "node:url";

const PNG_SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);

/**
 * Decodes an 8-bit RGB or RGBA PNG buffer into `{ width, height, rgba: Uint8Array }`.
 * Supports all 5 standard PNG scanline filters (None, Sub, Up, Average, Paeth).
 */
export function decodePng(buf) {
  if (buf.length < 24 || !buf.subarray(0, 8).equals(PNG_SIG)) {
    throw new Error("Invalid PNG signature");
  }
  let offset = 8;
  let width = 0;
  let height = 0;
  let bitDepth = 0;
  let colorType = 0;
  let interlace = 0;
  const idatChunks = [];

  while (offset + 8 <= buf.length) {
    const length = buf.readUInt32BE(offset);
    const typeBuf = buf.subarray(offset + 4, offset + 8);
    const type = typeBuf.toString("ascii");
    const dataStart = offset + 8;
    const dataEnd = dataStart + length;
    if (dataEnd + 4 > buf.length) {
      throw new Error(`Truncated PNG chunk "${type}"`);
    }
    const expectedCrc = buf.readUInt32BE(dataEnd);
    const actualCrc = crc32(buf.subarray(offset + 4, dataEnd));
    if (expectedCrc !== actualCrc) {
      throw new Error(`PNG CRC32 mismatch in chunk "${type}"`);
    }

    if (type === "IHDR") {
      if (length < 13) throw new Error("Malformed PNG IHDR chunk");
      width = buf.readUInt32BE(dataStart);
      height = buf.readUInt32BE(dataStart + 4);
      bitDepth = buf[dataStart + 8];
      colorType = buf[dataStart + 9];
      interlace = buf[dataStart + 12];
    } else if (type === "IDAT") {
      idatChunks.push(buf.subarray(dataStart, dataEnd));
    } else if (type === "IEND") {
      break;
    }
    offset = dataEnd + 4;
  }

  if (width <= 0 || height <= 0 || width * height > 64_000_000) {
    throw new Error(`Invalid PNG dimensions (${width}x${height})`);
  }
  if (interlace !== 0) {
    throw new Error(`Unsupported interlaced PNG (interlace=${interlace}); expected non-interlaced (0)`);
  }
  if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6)) {
    throw new Error(`Unsupported PNG format (bitDepth=${bitDepth}, colorType=${colorType})`);
  }

  const bpp = colorType === 6 ? 4 : 3;
  const raw = zlib.inflateSync(Buffer.concat(idatChunks));
  const stride = width * bpp;
  const expectedRawLen = height * (stride + 1);
  if (raw.length !== expectedRawLen) {
    throw new Error(`PNG decompressed length mismatch (got ${raw.length}, expected ${expectedRawLen})`);
  }
  const recon = new Uint8Array(height * stride);

  const paeth = (a, b, c) => {
    const p = a + b - c;
    const pa = Math.abs(p - a);
    const pb = Math.abs(p - b);
    const pc = Math.abs(p - c);
    return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
  };

  for (let y = 0; y < height; y++) {
    const filter = raw[y * (stride + 1)];
    if (filter > 4) {
      throw new Error(`Unknown PNG scanline filter type (${filter}) at row ${y}`);
    }
    const rowIn = y * (stride + 1) + 1;
    const rowOut = y * stride;
    for (let x = 0; x < stride; x++) {
      const byte = raw[rowIn + x];
      const a = x >= bpp ? recon[rowOut + x - bpp] : 0;
      const b = y > 0 ? recon[rowOut - stride + x] : 0;
      const c = x >= bpp && y > 0 ? recon[rowOut - stride + x - bpp] : 0;
      let val = byte;
      if (filter === 1) val = (byte + a) & 0xff;
      else if (filter === 2) val = (byte + b) & 0xff;
      else if (filter === 3) val = (byte + ((a + b) >> 1)) & 0xff;
      else if (filter === 4) val = (byte + paeth(a, b, c)) & 0xff;
      recon[rowOut + x] = val;
    }
  }

  if (bpp === 4) {
    return { width, height, rgba: recon };
  }

  const rgba = new Uint8Array(width * height * 4);
  for (let i = 0, j = 0; i < recon.length; i += 3, j += 4) {
    rgba[j] = recon[i];
    rgba[j + 1] = recon[i + 1];
    rgba[j + 2] = recon[i + 2];
    rgba[j + 3] = 255;
  }
  return { width, height, rgba };
}

/**
 * Compares two decoded RGBA images and returns mismatch statistics.
 * `channelTolerance` absorbs sub-pixel anti-aliasing noise across GPU drivers.
 */
export function diffImages(a, b, channelTolerance = 4) {
  if (a.width !== b.width || a.height !== b.height) {
    return {
      totalPixels: Math.max(a.width * a.height, b.width * b.height),
      mismatchedPixels: Math.max(a.width * a.height, b.width * b.height),
      mismatchRatio: 1.0,
      dimensionMismatch: true,
    };
  }
  const totalPixels = a.width * a.height;
  let mismatchedPixels = 0;
  for (let i = 0; i < a.rgba.length; i += 4) {
    const dr = Math.abs(a.rgba[i] - b.rgba[i]);
    const dg = Math.abs(a.rgba[i + 1] - b.rgba[i + 1]);
    const db = Math.abs(a.rgba[i + 2] - b.rgba[i + 2]);
    const da = Math.abs(a.rgba[i + 3] - b.rgba[i + 3]);
    if (dr > channelTolerance || dg > channelTolerance || db > channelTolerance || da > channelTolerance) {
      mismatchedPixels++;
    }
  }
  return {
    totalPixels,
    mismatchedPixels,
    mismatchRatio: totalPixels > 0 ? mismatchedPixels / totalPixels : 0,
    dimensionMismatch: false,
  };
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c ^= buf[i];
    for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1));
  }
  return (c ^ 0xffffffff) >>> 0;
}

function makeChunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, "ascii");
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([len, typeBuf, data, crcBuf]);
}

function encodeSyntheticRgbaPng(width, height, rgba) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  const raw = Buffer.alloc(height * (width * 4 + 1));
  for (let y = 0; y < height; y++) {
    raw[y * (width * 4 + 1)] = 0;
    Buffer.from(rgba.subarray(y * width * 4, (y + 1) * width * 4)).copy(raw, y * (width * 4 + 1) + 1);
  }
  return Buffer.concat([
    PNG_SIG,
    makeChunk("IHDR", ihdr),
    makeChunk("IDAT", zlib.deflateSync(raw)),
    makeChunk("IEND", Buffer.alloc(0)),
  ]);
}

function runSelfTest() {
  const w = 8;
  const h = 8;
  const imgA = new Uint8Array(w * h * 4).fill(200);
  const imgB = new Uint8Array(w * h * 4).fill(200);
  imgB[0] = 20; // 1 pixel changed out of 64 -> 1/64 = 0.015625
  const decA = decodePng(encodeSyntheticRgbaPng(w, h, imgA));
  const decB = decodePng(encodeSyntheticRgbaPng(w, h, imgB));
  const same = diffImages(decA, decA);
  const diff = diffImages(decA, decB);
  if (same.mismatchedPixels !== 0 || diff.mismatchedPixels !== 1) {
    console.error("Visual regression self-test FAILED", { same, diff });
    process.exit(1);
  }
  // Verify interlaced PNGs are explicitly rejected
  const interlaced = Buffer.from(encodeSyntheticRgbaPng(w, h, imgA));
  interlaced[8 + 8 + 12] = 1;
  let rejectedInterlaced = false;
  try {
    decodePng(interlaced);
  } catch {
    rejectedInterlaced = true;
  }
  if (!rejectedInterlaced) {
    console.error("Visual regression self-test FAILED: interlaced PNG was not rejected");
    process.exit(1);
  }
  // Verify channelTolerance parameterization is shared by diffImages and heatmap
  const imgC = new Uint8Array(w * h * 4).fill(200);
  imgC[0] = 210; // red channel delta = 10 on 1 pixel
  const decC = decodePng(encodeSyntheticRgbaPng(w, h, imgC));
  const tolLoose = diffImages(decA, decC, 20);
  const tolStrict = diffImages(decA, decC, 4);
  const heatLoose = decodePng(buildDiffHeatmapPng(decA, decC, 20));
  const heatStrict = decodePng(buildDiffHeatmapPng(decA, decC, 4));
  if (
    tolLoose.mismatchedPixels !== 0 ||
    tolStrict.mismatchedPixels !== 1 ||
    heatLoose.rgba[0] === 255 ||
    heatStrict.rgba[0] !== 255 ||
    heatStrict.rgba[1] !== 45
  ) {
    console.error("Visual regression self-test FAILED: channelTolerance parameterization broken", {
      tolLoose,
      tolStrict,
    });
    process.exit(1);
  }
  console.log("[OK] Visual regression PNG decoder & pixel-diff self-test passed (1/64 pixel delta detected, interlace guard verified, channelTolerance verified).");
}

function parseArgs(argv) {
  const args = {
    verifySelf: false,
    updateBaseline: false,
    baseline: "tests/visual-baselines",
    actual: "dist/visual-actual",
    report: "dist/visual-regression-report.json",
    threshold: 0.005,
    channelTolerance: 4,
  };
  for (const arg of argv) {
    if (arg === "--verify-self") args.verifySelf = true;
    else if (arg === "--update-baseline") args.updateBaseline = true;
    else if (arg.startsWith("--baseline=")) args.baseline = arg.slice("--baseline=".length);
    else if (arg.startsWith("--actual=")) args.actual = arg.slice("--actual=".length);
    else if (arg.startsWith("--report=")) args.report = arg.slice("--report=".length);
    else if (arg.startsWith("--channel-tolerance=")) {
      const raw = arg.slice("--channel-tolerance=".length);
      const parsed = Number(raw);
      if (raw.trim() === "" || !Number.isFinite(parsed) || !Number.isInteger(parsed) || parsed < 0 || parsed > 255) {
        console.error(`ERROR: Invalid --channel-tolerance=${raw} (must be an integer in [0, 255])`);
        process.exit(1);
      }
      args.channelTolerance = parsed;
    }
    else if (arg.startsWith("--threshold=")) {
      const raw = arg.slice("--threshold=".length);
      const parsed = Number(raw);
      if (raw.trim() === "" || !Number.isFinite(parsed) || parsed < 0 || parsed > 1) {
        console.error(`ERROR: Invalid --threshold=${raw} (must be a finite number in [0, 1])`);
        process.exit(1);
      }
      args.threshold = parsed;
    }
  }
  return args;
}

function listPngFilesRecursive(dir, baseDir = dir) {
  const out = [];
  if (!fs.existsSync(dir)) return out;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      out.push(...listPngFilesRecursive(full, baseDir));
    } else if (entry.isFile() && entry.name.endsWith(".png")) {
      out.push(path.relative(baseDir, full).replace(/\\/g, "/"));
    }
  }
  return out.sort();
}

export function buildDiffHeatmapPng(a, b, channelTolerance = 4) {
  const w = Math.min(a.width, b.width);
  const h = Math.min(a.height, b.height);
  const out = new Uint8Array(w * h * 4);
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const ia = (y * a.width + x) * 4;
      const ib = (y * b.width + x) * 4;
      const io = (y * w + x) * 4;
      const dr = Math.abs(a.rgba[ia] - b.rgba[ib]);
      const dg = Math.abs(a.rgba[ia + 1] - b.rgba[ib + 1]);
      const db = Math.abs(a.rgba[ia + 2] - b.rgba[ib + 2]);
      const da = Math.abs(a.rgba[ia + 3] - b.rgba[ib + 3]);
      if (dr > channelTolerance || dg > channelTolerance || db > channelTolerance || da > channelTolerance) {
        out[io] = 255;
        out[io + 1] = 45;
        out[io + 2] = 85;
        out[io + 3] = 255;
      } else {
        const luma = Math.round(0.299 * a.rgba[ia] + 0.587 * a.rgba[ia + 1] + 0.114 * a.rgba[ia + 2]);
        const dimmed = Math.round(luma * 0.35);
        out[io] = dimmed;
        out[io + 1] = dimmed;
        out[io + 2] = dimmed;
        out[io + 3] = 255;
      }
    }
  }
  return encodeSyntheticRgbaPng(w, h, out);
}

export function main(argv = process.argv.slice(2)) {
  const args = parseArgs(argv);
  if (args.verifySelf) {
    runSelfTest();
    return;
  }

  if (!fs.existsSync(args.actual)) {
    console.error(`Actual screenshot directory not found: ${args.actual}`);
    process.exit(1);
  }

  const files = listPngFilesRecursive(args.actual);
  if (args.updateBaseline) {
    if (files.length === 0) {
      console.error(`ERROR: No PNG images found in ${args.actual}; refusing to update baseline with 0 images.`);
      process.exit(1);
    }
    for (const f of files) {
      const dst = path.join(args.baseline, f);
      fs.mkdirSync(path.dirname(dst), { recursive: true });
      fs.copyFileSync(path.join(args.actual, f), dst);
    }
    console.log(`[OK] Updated ${files.length} visual baseline(s) in ${args.baseline}`);
    return;
  }

  const baselineFiles = listPngFilesRecursive(args.baseline);
  const allFiles = [...new Set([...files, ...baselineFiles])].sort();
  if (allFiles.length === 0) {
    console.error(`ERROR: No baseline or actual PNG images found (baseline=${args.baseline}, actual=${args.actual}). Refusing to pass an empty visual gate.`);
    process.exit(1);
  }
  const diffDir = path.join(path.dirname(args.report), "visual-diffs");
  const results = [];
  let failed = 0;
  for (const f of allFiles) {
    const actualPath = path.join(args.actual, f);
    const basePath = path.join(args.baseline, f);
    if (!fs.existsSync(actualPath)) {
      results.push({ file: f, status: "missing_actual", mismatchRatio: 1.0 });
      failed++;
      continue;
    }
    if (!fs.existsSync(basePath)) {
      results.push({ file: f, status: "missing_baseline", mismatchRatio: 1.0 });
      failed++;
      continue;
    }
    const baseImg = decodePng(fs.readFileSync(basePath));
    const actualImg = decodePng(fs.readFileSync(actualPath));
    const stat = diffImages(baseImg, actualImg, args.channelTolerance);
    const pass = !stat.dimensionMismatch && stat.mismatchRatio <= args.threshold;
    let diffImage = null;
    if (!pass) {
      failed++;
      if (!stat.dimensionMismatch) {
        const diffPath = path.join(diffDir, f);
        fs.mkdirSync(path.dirname(diffPath), { recursive: true });
        fs.writeFileSync(diffPath, buildDiffHeatmapPng(baseImg, actualImg, args.channelTolerance));
        diffImage = diffPath.replace(/\\/g, "/");
      }
    }
    results.push({ file: f, status: pass ? "pass" : "fail", diffImage, ...stat });
  }

  const total = results.length;
  fs.mkdirSync(path.dirname(args.report), { recursive: true });
  fs.writeFileSync(
    args.report,
    JSON.stringify({ threshold: args.threshold, channelTolerance: args.channelTolerance, total, failed, results }, null, 2) + "\n",
    "utf8"
  );
  console.log(`[${failed === 0 && total > 0 ? "OK" : "FAIL"}] Visual regression checked ${total} image(s), ${failed} failed (channelTolerance=${args.channelTolerance}). Report: ${args.report}`);
  if (failed > 0 || total === 0) process.exit(1);
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main();
}
