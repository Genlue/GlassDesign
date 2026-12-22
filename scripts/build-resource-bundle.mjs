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
 *   node scripts/build-resource-bundle.mjs --check
 *   GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM=... node scripts/build-resource-bundle.mjs --key-id=prod-2026 --channel=stable --rollout=100 --expires-in-days=30
 *   node scripts/build-resource-bundle.mjs --overrides=spec/runtime-overrides.json --channel=beta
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
const VALID_CHANNELS = new Set(["stable", "beta", "canary"]);

function parseArgs(argv) {
  const args = {
    check: false,
    channel: "stable",
    rollout: 100,
    minSdk: "0.15.0",
    maxSdk: null,
    bundleId: "glassdesign-core-tokens",
    keyId: process.env.GLASS_BUNDLE_KEY_ID || null,
    privateKeyPath: null,
    expiresAt: null,
    expiresInDays: null,
    overridesPath: null,
  };
  for (const arg of argv) {
    if (arg === "--check") args.check = true;
    else if (arg.startsWith("--channel=")) {
      const ch = arg.slice("--channel=".length).toLowerCase();
      if (!VALID_CHANNELS.has(ch)) {
        console.error(`ERROR: Invalid --channel=${ch} (allowed: stable, beta, canary)`);
        process.exit(1);
      }
      args.channel = ch;
    } else if (arg.startsWith("--rollout=")) {
      const raw = arg.slice("--rollout=".length);
      const parsed = Number(raw);
      if (!Number.isInteger(parsed) || parsed < 0 || parsed > 100) {
        console.error(`ERROR: Invalid --rollout=${raw} (must be integer 0..100)`);
        process.exit(1);
      }
      args.rollout = parsed;
    } else if (arg.startsWith("--min-sdk=")) args.minSdk = arg.slice("--min-sdk=".length);
    else if (arg.startsWith("--max-sdk=")) args.maxSdk = arg.slice("--max-sdk=".length) || null;
    else if (arg.startsWith("--bundle-id=")) args.bundleId = arg.slice("--bundle-id=".length);
    else if (arg.startsWith("--key-id=")) args.keyId = arg.slice("--key-id=".length) || null;
    else if (arg.startsWith("--private-key=")) args.privateKeyPath = arg.slice("--private-key=".length) || null;
    else if (arg.startsWith("--overrides=")) args.overridesPath = arg.slice("--overrides=".length) || null;
    else if (arg.startsWith("--expires-at=")) {
      const parsed = Number(arg.slice("--expires-at=".length));
      if (!Number.isInteger(parsed) || parsed < 0) {
        console.error(`ERROR: Invalid --expires-at value`);
        process.exit(1);
      }
      args.expiresAt = parsed;
    } else if (arg.startsWith("--expires-in-days=")) {
      const parsed = Number(arg.slice("--expires-in-days=".length));
      if (!Number.isFinite(parsed) || parsed <= 0) {
        console.error(`ERROR: Invalid --expires-in-days value`);
        process.exit(1);
      }
      args.expiresInDays = parsed;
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

  const cmpKey = (a, b) => (a < b ? -1 : a > b ? 1 : 0);

  for (const [k, v] of [...bundle.light_color_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `light.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  for (const [k, v] of [...bundle.dark_color_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `dark.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  for (const [k, v] of [...bundle.optics_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `optics.${escapeCanonical(k)}=${formatCanonicalFixed(v, 6)}\n`;
  }
  for (const t of [...bundle.tier_overrides].sort((a, b) => cmpKey(a.surface, b.surface))) {
    const fmt = (x) => (x == null ? "" : formatCanonicalFixed(x, 4));
    out += `tier.${t.surface}=${fmt(t.light_alpha)},${fmt(t.dark_alpha)},${fmt(t.blur)},${fmt(t.saturate)}\n`;
  }
  for (const [k, v] of [...bundle.custom_icons].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `icon.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  for (const [k, v] of [...bundle.css_var_overrides].sort((a, b) => cmpKey(a[0], b[0]))) {
    out += `css.${escapeCanonical(k)}=${escapeCanonical(v)}\n`;
  }
  return out;
}

function sha256Hex(text) {
  return crypto.createHash("sha256").update(text, "utf8").digest("hex");
}

function hmacSha256Hex(key, text) {
  return crypto.createHmac("sha256", key).update(text, "utf8").digest("hex");
}

function ed25519SignHex(privateKeyPem, text) {
  const keyObj = crypto.createPrivateKey(privateKeyPem);
  return crypto.sign(null, Buffer.from(text, "utf8"), keyObj).toString("hex");
}

function toStringPairs(val) {
  if (!val) return [];
  if (Array.isArray(val)) return val.map(([k, v]) => [String(k), String(v)]);
  return Object.entries(val).map(([k, v]) => [String(k), String(v)]);
}

function toNumberPairs(val) {
  if (!val) return [];
  const entries = Array.isArray(val) ? val : Object.entries(val);
  return entries.map(([k, v]) => {
    const num = Number(v);
    if (!Number.isFinite(num)) {
      throw new Error(`Non-finite numeric override for key "${k}"`);
    }
    return [String(k), num];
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
  if (!fs.existsSync(abs)) {
    console.error(`ERROR: Overrides file not found: ${abs}`);
    process.exit(1);
  }
  return JSON.parse(fs.readFileSync(abs, "utf8"));
}

function buildBundle(tokens, args, overrides = {}) {
  const baseLight = Object.entries(tokens.colors?.light ?? {}).filter(([, v]) => typeof v === "string");
  const baseDark = Object.entries(tokens.colors?.dark ?? {}).filter(([, v]) => typeof v === "string");
  const lightEntries = mergePairs(baseLight, toStringPairs(overrides.light_color_overrides));
  const darkEntries = mergePairs(baseDark, toStringPairs(overrides.dark_color_overrides));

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

  const nowEpoch = args.check ? 0 : Math.floor(Date.now() / 1000);
  const expiresAt =
    args.expiresAt ??
    (args.expiresInDays != null ? nowEpoch + Math.round(args.expiresInDays * 86400) : overrides.expires_at_epoch_s ?? null);

  const bundle = {
    schema_version: SCHEMA_VERSION,
    bundle_id: args.bundleId,
    version: overrides.version || tokens.version || "0.15.0",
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
    accent_default: overrides.accent_default ?? tokens.colors?.accentDefault ?? "#0a84ff",
    light_color_overrides: lightEntries,
    dark_color_overrides: darkEntries,
    optics_overrides: toNumberPairs(overrides.optics_overrides),
    tier_overrides: [...tierMap.values()],
    custom_icons: toStringPairs(overrides.custom_icons),
    css_var_overrides: toStringPairs(overrides.css_var_overrides),
  };

  const payload = canonicalPayload(bundle);
  bundle.sha256 = sha256Hex(payload);

  const ed25519Pem =
    (args.privateKeyPath ? fs.readFileSync(path.resolve(ROOT, args.privateKeyPath), "utf8") : null) ||
    process.env.GLASS_BUNDLE_ED25519_PRIVATE_KEY_PEM;
  const hmacKey = process.env.GLASS_BUNDLE_HMAC_KEY;

  if (ed25519Pem && ed25519Pem.trim().length > 0) {
    bundle.signature_alg = "ed25519";
    bundle.signature = ed25519SignHex(ed25519Pem, payload);
  } else if (hmacKey && hmacKey.length > 0) {
    bundle.signature_alg = "hmac-sha256";
    bundle.signature = hmacSha256Hex(hmacKey, payload);
  }

  return bundle;
}

function verifyEd25519SelfTest(bundle) {
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ed25519");
  const payload = canonicalPayload(bundle);
  const sig = crypto.sign(null, Buffer.from(payload, "utf8"), privateKey);
  const ok = crypto.verify(null, Buffer.from(payload, "utf8"), publicKey, sig);
  const tampered = crypto.verify(null, Buffer.from(payload + "x", "utf8"), publicKey, sig);
  if (!ok || tampered) {
    throw new Error("Ed25519 sign/verify self-test failed");
  }
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const tokens = JSON.parse(fs.readFileSync(TOKENS_PATH, "utf8"));
  const overrides = loadOverrides(args.overridesPath);
  const bundle = buildBundle(tokens, args, overrides);

  const recomputed = sha256Hex(canonicalPayload(bundle));
  if (recomputed !== bundle.sha256) {
    console.error("ERROR: Runtime bundle SHA-256 verification failed!");
    process.exit(1);
  }

  if (args.check) {
    verifyEd25519SelfTest(bundle);
    console.log(
      `[OK] Runtime resource bundle & Ed25519 self-test verified: id=${bundle.bundle_id} version=${bundle.version} ` +
        `channel=${bundle.channel} light=${bundle.light_color_overrides.length} dark=${bundle.dark_color_overrides.length} ` +
        `optics=${bundle.optics_overrides.length} tiers=${bundle.tier_overrides.length} ` +
        `icons=${bundle.custom_icons.length} sha256=${bundle.sha256.slice(0, 16)}...`
    );
    return;
  }

  fs.mkdirSync(OUT_DIR, { recursive: true });
  const bundleFilename = `runtime-bundle.${bundle.channel}.v${bundle.version}.json`;
  const bundlePath = path.join(OUT_DIR, bundleFilename);
  fs.writeFileSync(bundlePath, JSON.stringify(bundle, null, 2) + "\n", "utf8");

  const manifestPath = path.join(OUT_DIR, "manifest.json");
  let existingChannels = {};
  if (fs.existsSync(manifestPath)) {
    try {
      const prev = JSON.parse(fs.readFileSync(manifestPath, "utf8"));
      if (prev && typeof prev.channels === "object" && prev.channels !== null) {
        existingChannels = prev.channels;
      }
    } catch {
      existingChannels = {};
    }
  }

  const entry = {
    bundle_id: bundle.bundle_id,
    version: bundle.version,
    channel: bundle.channel,
    rollout_percent: bundle.rollout_percent,
    min_sdk_version: bundle.min_sdk_version,
    max_sdk_version: bundle.max_sdk_version,
    published_at_epoch_s: bundle.published_at_epoch_s,
    expires_at_epoch_s: bundle.expires_at_epoch_s,
    key_id: bundle.key_id,
    sha256: bundle.sha256,
    signature_alg: bundle.signature_alg,
    file: bundleFilename,
  };

  const manifest = {
    schema_version: SCHEMA_VERSION,
    latest: entry,
    channels: {
      ...existingChannels,
      [bundle.channel]: entry,
    },
  };
  fs.writeFileSync(manifestPath, JSON.stringify(manifest, null, 2) + "\n", "utf8");

  console.log(`[OK] Wrote ${bundlePath} and multi-channel manifest.json (alg=${bundle.signature_alg} sha256=${bundle.sha256})`);
}

main();
