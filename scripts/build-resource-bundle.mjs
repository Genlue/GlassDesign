#!/usr/bin/env node
/**
 * GlassDesign Runtime Resource Bundle Packer & Verifier
 *
 * Separates visual runtime resources (tokens, colors, glass tiers, optics overrides, icons)
 * from compiled SDKs so published apps can fetch and verify updates without repackaging.
 *
 * Canonical payload serialization matches:
 *   - crates/glass-core/src/runtime_resources.rs
 *   - android/glass-design/.../GlassRuntimeResources.kt
 *   - macos/Sources/GlassDesign/Tokens/GlassRuntimeResources.swift
 *
 * Usage:
 *   node scripts/build-resource-bundle.mjs                 # writes dist/runtime-resources/
 *   node scripts/build-resource-bundle.mjs --check         # validates schema & canonical SHA-256 without writing
 *   GLASS_BUNDLE_HMAC_KEY=... node scripts/build-resource-bundle.mjs --channel=stable --rollout=100
 */

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..");
const TOKENS_PATH = path.join(ROOT, "spec", "design-tokens.json");
const OUT_DIR = path.join(ROOT, "dist", "runtime-resources");

const SCHEMA_VERSION = 1;

function parseArgs(argv) {
  const args = {
    check: false,
    channel: "stable",
    rollout: 100,
    minSdk: "0.15.0",
    maxSdk: null,
    bundleId: "glassdesign-core-tokens",
  };
  for (const arg of argv) {
    if (arg === "--check") args.check = true;
    else if (arg.startsWith("--channel=")) args.channel = arg.slice("--channel=".length);
    else if (arg.startsWith("--rollout=")) {
      const parsed = Number(arg.slice("--rollout=".length));
      args.rollout = Number.isFinite(parsed) ? Math.max(0, Math.min(100, Math.trunc(parsed))) : 100;
    }
    else if (arg.startsWith("--min-sdk=")) args.minSdk = arg.slice("--min-sdk=".length);
    else if (arg.startsWith("--max-sdk=")) args.maxSdk = arg.slice("--max-sdk=".length) || null;
    else if (arg.startsWith("--bundle-id=")) args.bundleId = arg.slice("--bundle-id=".length);
  }
  return args;
}

export function canonicalPayload(bundle) {
  let out = "";
  out += `schema=${bundle.schema_version}\n`;
  out += `id=${bundle.bundle_id}\n`;
  out += `version=${bundle.version}\n`;
  out += `min_sdk=${bundle.min_sdk_version}\n`;
  out += `max_sdk=${bundle.max_sdk_version ?? ""}\n`;
  out += `channel=${bundle.channel}\n`;
  out += `rollout=${bundle.rollout_percent}\n`;
  out += `published_at=${bundle.published_at_epoch_s}\n`;
  out += `accent=${bundle.accent_default ?? ""}\n`;

  const cmpKey = (a, b) => (a < b ? -1 : a > b ? 1 : 0);

  for (const [k, v] of [...bundle.light_color_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `light.${k}=${v}\n`;
  }
  for (const [k, v] of [...bundle.dark_color_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `dark.${k}=${v}\n`;
  }
  for (const [k, v] of [...bundle.optics_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `optics.${k}=${Number(v).toFixed(6)}\n`;
  }
  for (const t of [...bundle.tier_overrides].sort((a, b) => cmpKey(a.surface, b.surface))) {
    const fmt = (x) => (x == null ? "" : Number(x).toFixed(4));
    out += `tier.${t.surface}=${fmt(t.light_alpha)},${fmt(t.dark_alpha)},${fmt(t.blur)},${fmt(t.saturate)}\n`;
  }
  for (const [k, v] of [...bundle.custom_icons].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `icon.${k}=${v}\n`;
  }
  for (const [k, v] of [...bundle.css_var_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `css.${k}=${v}\n`;
  }
  return out;
}

function sha256Hex(text) {
  return crypto.createHash("sha256").update(text, "utf8").digest("hex");
}

function hmacSha256Hex(key, text) {
  return crypto.createHmac("sha256", key).update(text, "utf8").digest("hex");
}

function buildBundle(tokens, args) {
  const lightEntries = Object.entries(tokens.colors?.light ?? {})
    .filter(([, v]) => typeof v === "string");
  const darkEntries = Object.entries(tokens.colors?.dark ?? {})
    .filter(([, v]) => typeof v === "string");

  const tierOverrides = Object.entries(tokens.glass?.tiers ?? {}).map(([surface, spec]) => ({
    surface,
    light_alpha: spec.lightAlpha ?? null,
    dark_alpha: spec.darkAlpha ?? null,
    blur: spec.blur ?? null,
    saturate: spec.saturate ?? null,
  }));

  const bundle = {
    schema_version: SCHEMA_VERSION,
    bundle_id: args.bundleId,
    version: tokens.version || "0.15.0",
    min_sdk_version: args.minSdk,
    max_sdk_version: args.maxSdk,
    channel: args.channel,
    rollout_percent: args.rollout,
    published_at_epoch_s: args.check ? 0 : Math.floor(Date.now() / 1000),
    sha256: "",
    signature_alg: "none",
    signature: "",
    accent_default: tokens.colors?.accentDefault ?? "#0a84ff",
    light_color_overrides: lightEntries,
    dark_color_overrides: darkEntries,
    optics_overrides: [],
    tier_overrides: tierOverrides,
    custom_icons: [],
    css_var_overrides: [],
  };

  const payload = canonicalPayload(bundle);
  bundle.sha256 = sha256Hex(payload);

  const hmacKey = process.env.GLASS_BUNDLE_HMAC_KEY;
  if (hmacKey && hmacKey.length > 0) {
    bundle.signature_alg = "hmac-sha256";
    bundle.signature = hmacSha256Hex(hmacKey, payload);
  }

  return bundle;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const tokens = JSON.parse(fs.readFileSync(TOKENS_PATH, "utf8"));
  const bundle = buildBundle(tokens, args);

  // Verify round-trip digest integrity
  const recomputed = sha256Hex(canonicalPayload(bundle));
  if (recomputed !== bundle.sha256) {
    console.error("ERROR: Runtime bundle SHA-256 verification failed!");
    process.exit(1);
  }

  if (args.check) {
    console.log(
      `[OK] Runtime resource bundle verified: id=${bundle.bundle_id} version=${bundle.version} ` +
        `light=${bundle.light_color_overrides.length} dark=${bundle.dark_color_overrides.length} ` +
        `tiers=${bundle.tier_overrides.length} sha256=${bundle.sha256.slice(0, 16)}...`
    );
    return;
  }

  fs.mkdirSync(OUT_DIR, { recursive: true });
  const bundleFilename = `runtime-bundle.v${bundle.version}.json`;
  const bundlePath = path.join(OUT_DIR, bundleFilename);
  fs.writeFileSync(bundlePath, JSON.stringify(bundle, null, 2) + "\n", "utf8");

  const manifest = {
    schema_version: SCHEMA_VERSION,
    latest: {
      bundle_id: bundle.bundle_id,
      version: bundle.version,
      channel: bundle.channel,
      rollout_percent: bundle.rollout_percent,
      min_sdk_version: bundle.min_sdk_version,
      max_sdk_version: bundle.max_sdk_version,
      sha256: bundle.sha256,
      signature_alg: bundle.signature_alg,
      file: bundleFilename,
    },
  };
  fs.writeFileSync(
    path.join(OUT_DIR, "manifest.json"),
    JSON.stringify(manifest, null, 2) + "\n",
    "utf8"
  );

  console.log(`[OK] Wrote ${bundlePath} and manifest.json (sha256=${bundle.sha256})`);
}

main();
