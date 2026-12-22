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
 *   node scripts/visual-regression.mjs --baseline=tests/visual-baselines --actual=dist/visual-actual --threshold=0.005
 *   node scripts/visual-regression.mjs --update-baseline --actual=dist/visual-actual --baseline=tests/visual-baselines
 */

import fs from "node:fs";
import path from "node:path";
import zlib from "node:zlib";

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
  const idatChunks = [];

  while (offset + 8 <= buf.length) {
    const length = buf.readUInt32BE(offset);
    const type = buf.subarray(offset + 4, offset + 8).toString("ascii");
    const dataStart = offset + 8;
    const dataEnd = dataStart + length;
    if (dataEnd + 4 > buf.length) break;

    if (type === "IHDR") {
      width = buf.readUInt32BE(dataStart);
      height = buf.readUInt32BE(dataStart + 4);
      bitDepth = buf[dataStart + 8];
      colorType = buf[dataStart + 9];
    } else if (type === "IDAT") {
      idatChunks.push(buf.subarray(dataStart, dataEnd));
    } else if (type === "IEND") {
      break;
    }
    offset = dataEnd + 4;
  }

  if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6)) {
    throw new Error(`Unsupported PNG format (bitDepth=${bitDepth}, colorType=${colorType})`);
  }

  const bpp = colorType === 6 ? 4 : 3;
  const raw = zlib.inflateSync(Buffer.concat(idatChunks));
  const stride = width * bpp;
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
  console.log("[OK] Visual regression PNG decoder & pixel-diff self-test passed (1/64 pixel delta detected).");
}

function parseArgs(argv) {
  const args = {
    verifySelf: false,
    updateBaseline: false,
    baseline: "tests/visual-baselines",
    actual: "dist/visual-actual",
    report: "dist/visual-regression-report.json",
    threshold: 0.005,
  };
  for (const arg of argv) {
    if (arg === "--verify-self") args.verifySelf = true;
    else if (arg === "--update-baseline") args.updateBaseline = true;
    else if (arg.startsWith("--baseline=")) args.baseline = arg.slice("--baseline=".length);
    else if (arg.startsWith("--actual=")) args.actual = arg.slice("--actual=".length);
    else if (arg.startsWith("--report=")) args.report = arg.slice("--report=".length);
    else if (arg.startsWith("--threshold=")) args.threshold = Number(arg.slice("--threshold=".length));
  }
  return args;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  if (args.verifySelf) {
    runSelfTest();
    return;
  }

  if (!fs.existsSync(args.actual)) {
    console.error(`Actual screenshot directory not found: ${args.actual}`);
    process.exit(1);
  }

  const files = fs.readdirSync(args.actual).filter((f) => f.endsWith(".png")).sort();
  if (args.updateBaseline) {
    fs.mkdirSync(args.baseline, { recursive: true });
    for (const f of files) {
      fs.copyFileSync(path.join(args.actual, f), path.join(args.baseline, f));
    }
    console.log(`[OK] Updated ${files.length} visual baseline(s) in ${args.baseline}`);
    return;
  }

  const results = [];
  let failed = 0;
  for (const f of files) {
    const actualPath = path.join(args.actual, f);
    const basePath = path.join(args.baseline, f);
    if (!fs.existsSync(basePath)) {
      results.push({ file: f, status: "missing_baseline", mismatchRatio: 1.0 });
      failed++;
      continue;
    }
    const stat = diffImages(
      decodePng(fs.readFileSync(basePath)),
      decodePng(fs.readFileSync(actualPath))
    );
    const pass = !stat.dimensionMismatch && stat.mismatchRatio <= args.threshold;
    if (!pass) failed++;
    results.push({ file: f, status: pass ? "pass" : "fail", ...stat });
  }

  fs.mkdirSync(path.dirname(args.report), { recursive: true });
  fs.writeFileSync(
    args.report,
    JSON.stringify({ threshold: args.threshold, total: results.length, failed, results }, null, 2) + "\n",
    "utf8"
  );
  console.log(`[${failed === 0 ? "OK" : "FAIL"}] Visual regression checked ${results.length} image(s), ${failed} failed. Report: ${args.report}`);
  if (failed > 0) process.exit(1);
}

main();
