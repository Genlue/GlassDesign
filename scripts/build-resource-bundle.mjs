#!/usr/bin/env node
/**
 * GlassDesign Runtime Resource Bundle Packer & Verifier
 *
 * Separates visual runtime resources (tokens, colors, glass tiers, optics overrides, icons)
 * from compiled SDKs so published apps can fetch and verify updates without repackaging.
 *
 * Canonical payload serialization matches byte-for-byte:
 *   - crates/glass-core/src/runtime_resources.rs
 *   - android/glass-design/.../GlassRuntimeResources.kt
 *   - macos/Sources/GlassDesign/Tokens/GlassRuntimeResources.swift
 *
 * Usage:
 *   node scripts/build-resource-bundle.mjs --help
 *   node scripts/build-resource-bundle.mjs --check
 *   GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM=... node scripts/build-resource-bundle.mjs --version=1.2.3 --key-id=prod-2026 --channel=stable --rollout=100
 *   node scripts/build-resource-bundle.mjs --private-key=secrets/bundle-ed25519.pem --channel=beta --version=1.3.0-beta.1 --expires-in-days=30
 *   node scripts/build-resource-bundle.mjs --allow-unsigned --out-dir=.tmp/out --version=0.0.0-dev   (DEV ONLY, no signing)
 */

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, "..");
const TOKENS_PATH = path.join(ROOT, "spec", "design-tokens.json");
const GOLDEN_BUNDLE_PATH = path.join(ROOT, "spec", "runtime-bundle-golden.json");
const GOLDEN_MANIFEST_PATH = path.join(ROOT, "spec", "runtime-manifest-golden.json");

const SCHEMA_VERSION = 1;
const DEFAULT_EXPIRES_IN_DAYS = 30;
const MAX_CANONICAL_FLOAT_ABS = 1_000_000_000;
const VALID_CHANNELS = new Set(["stable", "beta", "canary"]);

export function isSafeBundleFileName(name) {
  return (
    typeof name === "string" &&
    name.length <= 128 &&
    !name.includes("..") &&
    /^[A-Za-z0-9][A-Za-z0-9._-]*\.json$/.test(name)
  );
}

function isSha256Hex64(v) {
  return typeof v === "string" && /^[0-9a-fA-F]{64}$/.test(v);
}

// Strict SemVer 2.0 matching Rust/Kotlin/Swift core policy: components <= 2147483647 (i32::MAX),
// no numeric leading zeros, valid dot-separated prerelease/build identifiers.
export function isValidBundleSemVer(v) {
  if (typeof v !== "string") return false;
  const m = /^(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?(?:\+([0-9A-Za-z.-]+))?$/.exec(v);
  if (!m) return false;
  for (const part of [m[1], m[2], m[3]]) {
    if (part.length > 1 && part.startsWith("0")) return false;
    if (Number(part) > 2147483647) return false;
  }
  const checkIds = (list, disallowZeroLead) =>
    list.every((seg) => {
      if (!seg.length || !/^[0-9A-Za-z-]+$/.test(seg)) return false;
      if (disallowZeroLead && seg.length > 1 && seg.startsWith("0") && /^\d+$/.test(seg)) return false;
      return true;
    });
  if (m[4] !== undefined && !checkIds(m[4].split("."), true)) return false;
  if (m[5] !== undefined && !checkIds(m[5].split("."), false)) return false;
  return true;
}

const HELP_TEXT = `GlassDesign Runtime Resource Bundle Packer

Usage:
  node scripts/build-resource-bundle.mjs [options]

Options:
  --help, -h                  Show this help and exit 0 (writes nothing)
  --check                     Run offline golden-vector & Ed25519 self-checks (writes nothing, needs no key)
  --channel=stable|beta|canary Target rollout channel (default: stable)
  --version=x.y.z             Bundle version (default: tokens version, with notice; pass explicitly for release)
  --rollout=0..100            Rollout percentage (default: 100)
  --min-sdk=x.y.z             Minimum SDK version (default: 0.15.0)
  --max-sdk=x.y.z             Maximum SDK version (default: none)
  --bundle-id=ID              Bundle identifier (default: glassdesign-core-tokens)
  --key-id=ID                 Signing key identifier (default: GLASS_BUNDLE_KEY_ID or empty)
  --private-key=<pem路径>     Ed25519 private key PEM file (or GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM env)
  --overrides=<json路径>      Optional JSON file with runtime overrides
  --published-at=<epoch_s>    Published timestamp (default: current time)
  --expires-at=<epoch_s>      Explicit expiration timestamp
  --expires-in-days=N         Bundle validity in days (default: 30 unless --no-expiry)
  --no-expiry                 Disable default 30-day expiration
  --allow-unsigned            DEV ONLY: write alg="none" unsigned bundle & manifest (loud WARNING)
  --out-dir=<目录>            Output directory (default: dist/runtime-resources, or GLASS_BUNDLE_OUT_DIR)

Output (on signed build, atomic rename):
  runtime-bundle.<channel>.v<version>.json
  manifest.<channel>.json     Signed RuntimeResourceManifest (13-line canonical payload)
  manifest.json               Written as compatibility copy when --channel=stable
`;

function parseArgs(argv) {
  const args = {
    help: false,
    check: false,
    allowUnsigned: false,
    noExpiry: false,
    channel: "stable",
    rollout: 100,
    minSdk: "0.15.0",
    maxSdk: null,
    version: null,
    bundleId: "glassdesign-core-tokens",
    keyId: process.env.GLASS_BUNDLE_KEY_ID || null,
    privateKeyPath: null,
    publishedAt: null,
    expiresAt: null,
    expiresInDays: null,
    overridesPath: null,
    outDir: process.env.GLASS_BUNDLE_OUT_DIR || path.join(ROOT, "dist", "runtime-resources"),
  };

  for (const arg of argv) {
    if (arg === "--help" || arg === "-h") args.help = true;
    else if (arg === "--check") args.check = true;
    else if (arg === "--allow-unsigned") args.allowUnsigned = true;
    else if (arg === "--no-expiry") args.noExpiry = true;
    else if (arg.startsWith("--channel=")) {
      const ch = arg.slice("--channel=".length).toLowerCase();
      if (!VALID_CHANNELS.has(ch)) throw new Error(`Invalid --channel=${ch} (allowed: stable, beta, canary)`);
      args.channel = ch;
    } else if (arg.startsWith("--rollout=")) {
      const raw = arg.slice("--rollout=".length);
      const parsed = Number(raw);
      if (!Number.isInteger(parsed) || parsed < 0 || parsed > 100) {
        throw new Error(`Invalid --rollout=${raw} (must be integer 0..100)`);
      }
      args.rollout = parsed;
    } else if (arg.startsWith("--min-sdk=")) args.minSdk = arg.slice("--min-sdk=".length);
    else if (arg.startsWith("--max-sdk=")) args.maxSdk = arg.slice("--max-sdk=".length) || null;
    else if (arg.startsWith("--version=")) {
      const v = arg.slice("--version=".length).trim();
      if (!isValidBundleSemVer(v)) {
        throw new Error(`Invalid --version=${v} (expected SemVer 2.0 with components <= 2147483647, like 1.2.3)`);
      }
      args.version = v;
    } else if (arg.startsWith("--bundle-id=")) args.bundleId = arg.slice("--bundle-id=".length);
    else if (arg.startsWith("--key-id=")) args.keyId = arg.slice("--key-id=".length) || null;
    else if (arg.startsWith("--private-key=")) args.privateKeyPath = arg.slice("--private-key=".length) || null;
    else if (arg.startsWith("--overrides=")) args.overridesPath = arg.slice("--overrides=".length) || null;
    else if (arg.startsWith("--published-at=")) {
      const raw = arg.slice("--published-at=".length);
      const n = Number(raw);
      if (!/^\d+$/.test(raw) || !Number.isSafeInteger(n) || n < 0) {
        throw new Error(`Invalid --published-at=${raw}`);
      }
      args.publishedAt = n;
    } else if (arg.startsWith("--expires-at=")) {
      const raw = arg.slice("--expires-at=".length);
      const n = Number(raw);
      if (!/^\d+$/.test(raw) || !Number.isSafeInteger(n) || n < 0) {
        throw new Error(`Invalid --expires-at=${raw}`);
      }
      args.expiresAt = n;
    } else if (arg.startsWith("--expires-in-days=")) {
      const raw = arg.slice("--expires-in-days=".length);
      const parsed = Number(raw);
      if (!Number.isFinite(parsed) || parsed <= 0) {
        throw new Error(`Invalid --expires-in-days=${raw}`);
      }
      args.expiresInDays = parsed;
    } else if (arg.startsWith("--out-dir=")) {
      const dir = arg.slice("--out-dir=".length).trim();
      if (!dir) throw new Error("--out-dir must not be empty");
      args.outDir = path.resolve(ROOT, dir);
    } else {
      throw new Error(`Unknown argument: ${arg} (run --help for usage)`);
    }
  }
  return args;
}

export function formatCanonicalFixed(value, decimals) {
  const num = Number(value);
  const scale = 10 ** decimals;
  if (!Number.isFinite(num) || num === 0) {
    return `0.${"0".repeat(decimals)}`;
  }
  const neg = num < 0;
  const scaled = Math.floor(Math.abs(num) * scale + 0.5);
  if (scaled === 0) {
    return `0.${"0".repeat(decimals)}`;
  }
  const intPart = Math.floor(scaled / scale);
  const fracPart = String(scaled % scale).padStart(decimals, "0");
  return neg ? `-${intPart}.${fracPart}` : `${intPart}.${fracPart}`;
}

export function escapeCanonical(raw) {
  return String(raw)
    .replace(/\\/g, "\\\\")
    .replace(/\n/g, "\\n")
    .replace(/\r/g, "\\r")
    .replace(/=/g, "\\=");
}

// UTF-8 unsigned byte-order comparator (matches Rust `str` Ord for non-ASCII keys).
function cmpUtf8(a, b) {
  return Buffer.compare(Buffer.from(String(a), "utf8"), Buffer.from(String(b), "utf8"));
}

export function canonicalPayload(bundle) {
  let out = "";
  out += `schema=${bundle.schema_version}\n`;
  out += `id=${escapeCanonical(bundle.bundle_id)}\n`;
  out += `version=${escapeCanonical(bundle.version)}\n`;
  out += `min_sdk=${escapeCanonical(bundle.min_sdk_version)}\n`;
  out += `max_sdk=${escapeCanonical(bundle.max_sdk_version ?? "")}\n`;
  out += `channel=${bundle.channel}\n`;
  out += `rollout=${bundle.rollout_percent}\n`;
  out += `published_at=${bundle.published_at_epoch_s}\n`;
  out += `expires_at=${bundle.expires_at_epoch_s ?? ""}\n`;
  out += `key_id=${escapeCanonical(bundle.key_id ?? "")}\n`;
  out += `accent=${escapeCanonical(bundle.accent_default ?? "")}\n`;

  for (const [k, v] of [...bundle.light_color_overrides].sort((a, b) => cmpUtf8(a[0], b[0]) || cmpUtf8(a[1], b[1]))) {
    out += `light.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  for (const [k, v] of [...bundle.dark_color_overrides].sort((a, b) => cmpUtf8(a[0], b[0]) || cmpUtf8(a[1], b[1]))) {
    out += `dark.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  for (const [k, v] of [...bundle.optics_overrides].sort((a, b) => cmpUtf8(a[0], b[0]))) {
    out += `optics.${escapeCanonical(k)}=${formatCanonicalFixed(v, 6)}\n`;
  }
  for (const t of [...bundle.tier_overrides].sort((a, b) => cmpUtf8(a.surface, b.surface))) {
    const fmt = (x) => (x == null ? "" : formatCanonicalFixed(x, 4));
    out += `tier.${t.surface}=${fmt(t.light_alpha)},${fmt(t.dark_alpha)},${fmt(t.blur)},${fmt(t.saturate)}\n`;
  }
  for (const [k, v] of [...bundle.custom_icons].sort((a, b) => cmpUtf8(a[0], b[0]) || cmpUtf8(a[1], b[1]))) {
    out += `icon.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  for (const [k, v] of [...bundle.css_var_overrides].sort((a, b) => cmpUtf8(a[0], b[0]) || cmpUtf8(a[1], b[1]))) {
    out += `css.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  return out;
}

const MANIFEST_CANONICAL_FIELDS = [
  ["schema_version", "schema"],
  ["generated_at_epoch_s", "generated_at"],
  ["channel", "channel"],
  ["key_id", "key_id"],
  ["bundle_file", "file"],
  ["bundle_file_sha256", "file_sha256"],
  ["bundle_sha256", "bundle_sha256"],
  ["version", "version"],
  ["min_sdk_version", "min_sdk"],
  ["max_sdk_version", "max_sdk"],
  ["rollout_percent", "rollout"],
  ["published_at_epoch_s", "published_at"],
  ["expires_at_epoch_s", "expires_at"],
];

/// Exact 13-line canonical manifest payload (matches Rust RuntimeResourceManifest::canonical_payload).
export function canonicalManifestPayload(manifest) {
  let out = "";
  for (const [field, lineKey] of MANIFEST_CANONICAL_FIELDS) {
    const raw = manifest[field];
    const val = raw === null || raw === undefined ? "" : raw;
    out += `${lineKey}=${escapeCanonical(val)}\n`;
  }
  return out;
}

export function sha256Hex(textOrBytes) {
  return crypto.createHash("sha256").update(textOrBytes).digest("hex");
}

export function ed25519SignHex(privateKeyPem, text) {
  const keyObj = crypto.createPrivateKey(privateKeyPem);
  if (keyObj.asymmetricKeyType !== "ed25519") {
    throw new Error("Signing private key must be an Ed25519 key");
  }
  return crypto.sign(null, Buffer.from(text, "utf8"), keyObj).toString("hex");
}

function loadEd25519PrivateKeyPem(args) {
  if (args.privateKeyPath) {
    const abs = path.resolve(ROOT, args.privateKeyPath);
    if (!fs.existsSync(abs)) throw new Error(`Private key file not found: ${abs}`);
    return fs.readFileSync(abs, "utf8");
  }
  const envPem = process.env.GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM;
  if (envPem && envPem.trim().length > 0) return envPem;
  return null;
}

function toStringPairs(val) {
  if (!val) return [];
  const entries = Array.isArray(val) ? val : Object.entries(val);
  const seen = new Set();
  return entries.map(([k, v]) => {
    const key = String(k);
    if (seen.has(key)) throw new Error(`Duplicate pair key "${key}"`);
    seen.add(key);
    return [key, String(v)];
  });
}

function assertSafeFloat(num, context) {
  if (!Number.isFinite(num) || Math.abs(num) > MAX_CANONICAL_FLOAT_ABS) {
    throw new Error(`Numeric override out of safe range (finite & abs<=1e9 required) for ${context}: ${num}`);
  }
}

function toNumberPairs(val) {
  if (!val) return [];
  const entries = Array.isArray(val) ? val : Object.entries(val);
  const seen = new Set();
  return entries.map(([k, v]) => {
    const key = String(k);
    if (seen.has(key)) throw new Error(`Duplicate optics pair key "${key}"`);
    seen.add(key);
    const num = Number(v);
    assertSafeFloat(num, `optics.${key}`);
    return [key, num];
  });
}

function mergePairs(basePairs, overridePairs) {
  const map = new Map(basePairs);
  for (const [k, v] of overridePairs) map.set(k, v);
  return [...map.entries()];
}

function loadOverrides(overridesPath) {
  if (!overridesPath) return {};
  const abs = path.resolve(ROOT, overridesPath);
  if (!fs.existsSync(abs)) throw new Error(`Overrides file not found: ${abs}`);
  return JSON.parse(fs.readFileSync(abs, "utf8"));
}

export function buildBundle(tokens, args, overrides = {}, privateKeyPem = null, nowEpochOverride = null) {
  const effectiveVersion = args.version || overrides.version || tokens.version || "0.15.0";
  if (!isValidBundleSemVer(effectiveVersion)) {
    throw new Error(`Invalid bundle version: ${effectiveVersion} (must satisfy strict SemVer 2.0 with components <= 2147483647)`);
  }
  const baseLight = Object.entries(tokens.colors?.light ?? {}).filter(([, v]) => typeof v === "string");
  const baseDark = Object.entries(tokens.colors?.dark ?? {}).filter(([, v]) => typeof v === "string");
  const explicitLight = toStringPairs(overrides.light_color_overrides);
  const explicitDark = toStringPairs(overrides.dark_color_overrides);
  const lightMap = new Map(mergePairs(baseLight, explicitLight));
  const darkMap = new Map(mergePairs(baseDark, explicitDark));

  // Coherent accent_default handling: a bundle's accent_default is a seed accent color. When supplied
  // explicitly, it must also populate each mode's `accent` entry unless the user explicitly overrode
  // that mode's `accent`. Base snapshot hover/soft/ring derivative keys that were NOT explicitly
  // requested are omitted so they don't emit hardcoded base-blue CSS overriding Theme's derived palette.
  if (overrides.accent_default !== undefined && overrides.accent_default !== null) {
    const accentDefault = String(overrides.accent_default).trim();
    if (!/^#[0-9a-fA-F]{6}$/.test(accentDefault)) {
      throw new Error(`Invalid accent_default "${accentDefault}" (expected #RRGGBB hex)`);
    }
    const hasExplicit = (pairs, key) => pairs.some(([k]) => k === key);
    for (const derivedKey of ["accentHover", "accentSoft", "accentRing"]) {
      if (!hasExplicit(explicitLight, derivedKey)) lightMap.delete(derivedKey);
      if (!hasExplicit(explicitDark, derivedKey)) darkMap.delete(derivedKey);
    }
    if (!hasExplicit(explicitLight, "accent")) lightMap.set("accent", accentDefault);
    if (!hasExplicit(explicitDark, "accent")) darkMap.set("accent", accentDefault);
  }
  const lightEntries = [...lightMap.entries()];
  const darkEntries = [...darkMap.entries()];

  const tierMap = new Map(
    Object.entries(tokens.glass?.tiers ?? {}).map(([surface, spec]) => [
      surface,
      {
        surface,
        light_alpha: spec.lightAlpha ?? null,
        dark_alpha: spec.darkAlpha ?? null,
        blur: spec.blur ?? null,
        saturate: spec.saturate ?? null,
      },
    ])
  );
  if (Array.isArray(overrides.tier_overrides)) {
    for (const t of overrides.tier_overrides) {
      if (t && typeof t.surface === "string") {
        const prev = tierMap.get(t.surface) ?? {
          surface: t.surface,
          light_alpha: null,
          dark_alpha: null,
          blur: null,
          saturate: null,
        };
        tierMap.set(t.surface, {
          surface: t.surface,
          light_alpha: t.light_alpha ?? prev.light_alpha,
          dark_alpha: t.dark_alpha ?? prev.dark_alpha,
          blur: t.blur ?? prev.blur,
          saturate: t.saturate ?? prev.saturate,
        });
      }
    }
  }

  const nowEpoch =
    nowEpochOverride ?? (args.publishedAt != null ? args.publishedAt : Math.floor(Date.now() / 1000));
  const expiresAt =
    args.expiresAt != null
      ? args.expiresAt
      : args.noExpiry
        ? null
        : nowEpoch + Math.round((args.expiresInDays ?? DEFAULT_EXPIRES_IN_DAYS) * 86400);

  const bundle = {
    schema_version: SCHEMA_VERSION,
    bundle_id: args.bundleId,
    version: effectiveVersion,
    min_sdk_version: args.minSdk,
    max_sdk_version: args.maxSdk,
    channel: args.channel,
    rollout_percent: args.rollout,
    published_at_epoch_s: nowEpoch,
    expires_at_epoch_s: expiresAt,
    key_id: args.keyId,
    sha256: "",
    signature_alg: "none",
    signature: "",
    accent_default: (overrides.accent_default !== undefined && overrides.accent_default !== null)
      ? String(overrides.accent_default).trim()
      : (tokens.colors?.accentDefault ?? "#0a84ff"),
    light_color_overrides: lightEntries,
    dark_color_overrides: darkEntries,
    optics_overrides: toNumberPairs(overrides.optics_overrides),
    tier_overrides: [...tierMap.values()].map((t) => {
      for (const f of ["light_alpha", "dark_alpha", "blur", "saturate"]) {
        if (t[f] != null) assertSafeFloat(Number(t[f]), `tier.${t.surface}.${f}`);
      }
      return t;
    }),
    custom_icons: toStringPairs(overrides.custom_icons),
    css_var_overrides: toStringPairs(overrides.css_var_overrides),
  };

  const payload = canonicalPayload(bundle);
  bundle.sha256 = sha256Hex(Buffer.from(payload, "utf8"));

  if (privateKeyPem) {
    bundle.signature_alg = "ed25519";
    bundle.signature = ed25519SignHex(privateKeyPem, payload);
  }
  return bundle;
}

export function buildManifest(bundle, bundleFileText, opts = {}) {
  const privateKeyPem = opts.privateKeyPem ?? null;
  const pickNonBlank = (...vals) => {
    for (const v of vals) {
      if (v !== null && v !== undefined && String(v).trim().length > 0) return String(v);
    }
    return "";
  };
  const manifest = {
    schema_version: SCHEMA_VERSION,
    generated_at_epoch_s: opts.generatedAtEpochS ?? Math.floor(Date.now() / 1000),
    channel: bundle.channel,
    key_id: pickNonBlank(bundle.key_id, opts.keyId),
    bundle_file: opts.bundleFileName ?? `runtime-bundle.${bundle.channel}.v${bundle.version}.json`,
    bundle_file_sha256: sha256Hex(Buffer.from(bundleFileText, "utf8")),
    bundle_sha256: bundle.sha256,
    version: bundle.version,
    min_sdk_version: bundle.min_sdk_version,
    max_sdk_version: bundle.max_sdk_version,
    rollout_percent: bundle.rollout_percent,
    published_at_epoch_s: bundle.published_at_epoch_s,
    expires_at_epoch_s: bundle.expires_at_epoch_s,
    signature_alg: "none",
    signature: "",
  };
  // Pre-emit assertions so packer never writes manifest fields clients reject.
  if (!VALID_CHANNELS.has(manifest.channel)) {
    throw new Error(`Manifest channel must be exact lowercase stable|beta|canary, got: ${manifest.channel}`);
  }
  if (!isSafeBundleFileName(manifest.bundle_file)) {
    throw new Error(`Manifest bundle_file is unsafe or exceeds 128 chars: ${manifest.bundle_file}`);
  }
  if (!manifest.key_id || manifest.key_id.trim().length === 0) {
    throw new Error("Manifest key_id must be non-empty after trim; pass --key-id or GLASS_BUNDLE_KEY_ID.");
  }
  if (!isSha256Hex64(manifest.bundle_file_sha256) || !isSha256Hex64(manifest.bundle_sha256)) {
    throw new Error("Manifest bundle_file_sha256 and bundle_sha256 must be 64-char hex strings.");
  }
  if (privateKeyPem) {
    manifest.signature_alg = "ed25519";
    manifest.signature = ed25519SignHex(privateKeyPem, canonicalManifestPayload(manifest));
  }
  return manifest;
}

function atomicWriteFileSync(filePath, text) {
  const tmp = `${filePath}.tmp-${process.pid}-${Math.random().toString(16).slice(2)}`;
  try {
    fs.writeFileSync(tmp, text, "utf8");
    fs.renameSync(tmp, filePath);
  } catch (err) {
    try {
      if (fs.existsSync(tmp)) fs.rmSync(tmp, { force: true });
    } catch {}
    throw err;
  }
}

function verifyGoldenVectors() {
  const goldenBundle = JSON.parse(fs.readFileSync(GOLDEN_BUNDLE_PATH, "utf8"));
  for (const [field, decimals] of [["float_cases_4", 4], ["float_cases_6", 6]]) {
    for (const c of goldenBundle[field] ?? []) {
      const actual = formatCanonicalFixed(c.input, decimals);
      if (actual !== c.expected) {
        throw new Error(`Golden float mismatch in ${field}: input=${c.input} got=${actual} expected=${c.expected}`);
      }
    }
  }

  const payload = canonicalPayload(goldenBundle.bundle);
  if (payload !== goldenBundle.expected_canonical_payload) {
    throw new Error("canonicalPayload(golden.bundle) != expected_canonical_payload");
  }
  if (sha256Hex(Buffer.from(payload, "utf8")) !== goldenBundle.expected_sha256 || goldenBundle.bundle.sha256 !== goldenBundle.expected_sha256) {
    throw new Error("Golden bundle sha256 mismatch");
  }

  for (const uc of goldenBundle.unicode_sort_cases ?? []) {
    const sorted = [...uc.keys].sort(cmpUtf8);
    if (JSON.stringify(sorted) !== JSON.stringify(uc.expected_order)) {
      throw new Error("UTF-8 byte-order sort mismatch for unicode_sort_cases");
    }
  }

  // Cross-check golden bundle Ed25519 signature (Node-signed, verified by Rust).
  const cross = goldenBundle.ed25519_cross_test;
  if (cross) {
    const pk = crypto.createPublicKey({
      key: Buffer.concat([Buffer.from("302a300506032b6570032100", "hex"), Buffer.from(cross.public_key_hex, "hex")]),
      format: "der",
      type: "spki",
    });
    const ok = crypto.verify(null, Buffer.from(cross.message, "utf8"), pk, Buffer.from(cross.signature_hex, "hex"));
    const bad = crypto.verify(null, Buffer.from(cross.message + "x", "utf8"), pk, Buffer.from(cross.signature_hex, "hex"));
    if (!ok || bad) throw new Error("Golden bundle ed25519_cross_test verification failed");
  }

  // Golden manifest: canonical payload byte equality + crypto.verify + tamper rejection.
  const gm = JSON.parse(fs.readFileSync(GOLDEN_MANIFEST_PATH, "utf8"));
  const manifestPayload = canonicalManifestPayload(gm.manifest);
  if (manifestPayload !== gm.expected_canonical_payload) {
    throw new Error("canonicalManifestPayload(golden.manifest) != expected_canonical_payload");
  }
  if (gm.manifest.signature !== gm.expected_signature) {
    throw new Error("golden.manifest.signature != expected_signature");
  }
  if (sha256Hex(Buffer.from(gm.bundle_file_text, "utf8")) !== gm.manifest.bundle_file_sha256) {
    throw new Error("golden manifest bundle_file_sha256 mismatch");
  }

  const pubKeyObj = crypto.createPublicKey(crypto.createPrivateKey(gm.private_key_pkcs8_pem));
  const spki = pubKeyObj.export({ type: "spki", format: "der" });
  const rawPubHex = spki.subarray(spki.length - 32).toString("hex");
  if (rawPubHex !== gm.public_key_hex) {
    throw new Error("golden public_key_hex mismatch with private_key_pkcs8_pem");
  }
  const verifyOk = crypto.verify(
    null,
    Buffer.from(manifestPayload, "utf8"),
    pubKeyObj,
    Buffer.from(gm.expected_signature, "hex")
  );
  const tamperedVersion = { ...gm.manifest, version: gm.manifest.version === "9.9.9" ? "9.9.8" : `${gm.manifest.version}-tamper` };
  const tamperedPayload = canonicalManifestPayload(tamperedVersion);
  const verifyTampered = crypto.verify(
    null,
    Buffer.from(tamperedPayload, "utf8"),
    pubKeyObj,
    Buffer.from(gm.expected_signature, "hex")
  );
  if (!verifyOk || verifyTampered) {
    throw new Error("Golden manifest crypto.verify check failed (valid should pass, tampered must fail)");
  }

  // Deterministic re-sign with golden test key reproduces expected_signature and manifest byte-for-byte.
  const rebuiltManifest = buildManifest(goldenBundle.bundle, gm.bundle_file_text, {
    privateKeyPem: gm.private_key_pkcs8_pem,
    bundleFileName: gm.manifest.bundle_file,
    generatedAtEpochS: gm.manifest.generated_at_epoch_s,
  });
  rebuiltManifest.key_id = gm.manifest.key_id;
  rebuiltManifest.signature = ed25519SignHex(gm.private_key_pkcs8_pem, canonicalManifestPayload(rebuiltManifest));
  if (rebuiltManifest.signature !== gm.expected_signature) {
    throw new Error("Rebuilt manifest signature does not match golden expected_signature");
  }
}

export function runMain(argv = process.argv.slice(2)) {
  const args = parseArgs(argv);
  if (args.help) {
    console.log(HELP_TEXT);
    return 0;
  }

  if (args.check) {
    verifyGoldenVectors();
    // Ephemeral Ed25519 round-trip self-test without any persistent key or disk writes.
    const { publicKey, privateKey } = crypto.generateKeyPairSync("ed25519");
    const testPem = privateKey.export({ type: "pkcs8", format: "pem" });
    const pubKeyObj = publicKey;
    const tokens = JSON.parse(fs.readFileSync(TOKENS_PATH, "utf8"));
    const testBundle = buildBundle(tokens, { ...args, publishedAt: 1_767_225_600 }, {}, testPem);
    const payload = canonicalPayload(testBundle);
    const ok = crypto.verify(null, Buffer.from(payload, "utf8"), pubKeyObj, Buffer.from(testBundle.signature, "hex"));
    const bad = crypto.verify(null, Buffer.from(payload + "x", "utf8"), pubKeyObj, Buffer.from(testBundle.signature, "hex"));
    if (!ok || bad || testBundle.signature_alg !== "ed25519") {
      throw new Error("Ephemeral Ed25519 bundle sign/verify self-test failed");
    }
    const testBundleText = JSON.stringify(testBundle, null, 2) + "\n";
    const testManifest = buildManifest(testBundle, testBundleText, {
      privateKeyPem: testPem,
      keyId: args.keyId || "selftest-key",
      generatedAtEpochS: testBundle.published_at_epoch_s,
    });
    const manifestOk = crypto.verify(
      null,
      Buffer.from(canonicalManifestPayload(testManifest), "utf8"),
      pubKeyObj,
      Buffer.from(testManifest.signature, "hex")
    );
    if (!manifestOk) throw new Error("Ephemeral Ed25519 manifest sign/verify self-test failed");

    console.log(
      `[OK] Runtime resource bundle, manifest & Ed25519 golden vectors verified: ` +
        `bundle_sha256=${testBundle.sha256.slice(0, 16)}... (no files written)`
    );
    return 0;
  }

  // Non-check builds: validate signing key BEFORE touching the filesystem.
  const privateKeyPem = loadEd25519PrivateKeyPem(args);
  if (!privateKeyPem && !args.allowUnsigned) {
    throw new Error(
      "Ed25519 private key required: set GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM or pass --private-key=<pem>. " +
        "For development-only unsigned output pass --allow-unsigned explicitly. Nothing was written."
    );
  }
  if (privateKeyPem) {
    // Validate key format early (before any mkdir/write).
    const keyObj = crypto.createPrivateKey(privateKeyPem);
    if (keyObj.asymmetricKeyType !== "ed25519") {
      throw new Error("Provided private key is not an Ed25519 key. Nothing was written.");
    }
  } else {
    console.warn("WARNING: --allow-unsigned in effect — generating DEVELOPMENT-ONLY unsigned bundle & manifest (signature_alg=\"none\"). Do NOT publish!");
  }

  const tokens = JSON.parse(fs.readFileSync(TOKENS_PATH, "utf8"));
  const overrides = loadOverrides(args.overridesPath);
  if (!args.version) {
    const effective = overrides.version || tokens.version || "0.15.0";
    console.log(`INFO: Using default bundle version ${effective}; pass --version=x.y.z explicitly for release builds.`);
  }

  const bundle = buildBundle(tokens, args, overrides, privateKeyPem);
  const recomputed = sha256Hex(Buffer.from(canonicalPayload(bundle), "utf8"));
  if (recomputed !== bundle.sha256) {
    throw new Error("Runtime bundle SHA-256 verification failed before write");
  }

  const bundleText = JSON.stringify(bundle, null, 2) + "\n";
  const bundleFilename = `runtime-bundle.${bundle.channel}.v${bundle.version}.json`;
  const manifest = buildManifest(bundle, bundleText, {
    privateKeyPem,
    bundleFileName: bundleFilename,
    keyId: args.keyId || (privateKeyPem ? "" : "dev-unsigned"),
    generatedAtEpochS: Math.floor(Date.now() / 1000),
  });
  const manifestText = JSON.stringify(manifest, null, 2) + "\n";

  fs.mkdirSync(args.outDir, { recursive: true });
  const bundlePath = path.join(args.outDir, bundleFilename);
  const channelManifestPath = path.join(args.outDir, `manifest.${bundle.channel}.json`);
  atomicWriteFileSync(bundlePath, bundleText);
  atomicWriteFileSync(channelManifestPath, manifestText);

  if (bundle.channel === "stable") {
    atomicWriteFileSync(path.join(args.outDir, "manifest.json"), manifestText);
  }

  console.log(
    `[OK] Wrote ${bundlePath}, ${channelManifestPath}` +
      `${bundle.channel === "stable" ? " and manifest.json" : ""} ` +
      `(alg=${bundle.signature_alg} manifest_alg=${manifest.signature_alg} version=${bundle.version} sha256=${bundle.sha256.slice(0, 16)}...)`
  );
  return 0;
}

export function main() {
  try {
    process.exitCode = runMain(process.argv.slice(2));
  } catch (err) {
    console.error(`ERROR: ${err && err.message ? err.message : String(err)}`);
    process.exitCode = 1;
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main();
}
