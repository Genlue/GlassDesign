//! Zero-dependency Runtime Resources & Auto-Update engine for GlassDesign.
//!
//! Separates SDK code from visual runtime resources (tokens, colors, glass optics,
//! surface tiers, icons, and CSS variable overrides) so published applications can
//! independently receive visual refinements without repackaging—protected by:
//! - Explicit user consent gating (`ResourceConsent`)
//! - Fail-closed cryptographic signature verification (pure-Rust RFC 8032 Ed25519 keyring with key rotation)
//! - Anti-downgrade (SemVer 2.0 monotonic version check) & anti-replay (`expires_at_epoch_s`)
//! - Delimiter-safe canonical serialization & strict RFC 8259 JSON parsing (no duplicate keys, exact u64)
//! - Deterministic staged rollout channels & percentage bucketing
//! - Atomic activation, instant rollback, quarantine of failing versions, circuit-breaker, and state persistence

use crate::ed25519::{decode_hex_exact, ed25519_verify};
use crate::icons::icon_path;
use crate::tokens::{GlassOptics, GlassTierSpec, SurfaceKind};
use core::cmp::Ordering;
use std::collections::HashSet;

/// Current schema version supported by this SDK.
pub const RUNTIME_RESOURCE_SCHEMA_VERSION: u32 = 1;

/// Default consecutive render failure threshold before automatic rollback.
pub const DEFAULT_MAX_FAILURES_BEFORE_ROLLBACK: u32 = 3;

/// Maximum absolute float magnitude accepted for optics/tier overrides before canonical serialization.
/// Keeps fixed-point formatting well inside u64 range on every platform.
pub const MAX_CANONICAL_FLOAT_ABS: f64 = 1_000_000_000.0;

/// Maximum allowed length (in characters, all valid inputs are ASCII) of an SVG fragment or bare path `d`.
pub const MAX_SVG_FRAGMENT_LEN: usize = 16_384;

/// Allowed clock skew in seconds when checking `published_at_epoch_s` against `now`.
pub const PUBLISHED_AT_CLOCK_SKEW_S: u64 = 300;

fn is_canonical_float_safe(v: f64) -> bool {
    v.is_finite() && v.abs() <= MAX_CANONICAL_FLOAT_ABS
}

/* ==========================================================================
   SemVer 2.0 Compatibility & Ordering
   ========================================================================== */

/// Maximum numeric component (`major`/`minor`/`patch`) aligned with Kotlin `Int` / Swift `Int32`
/// cross-platform policy (`i32::MAX` = 2_147_483_647).
pub const MAX_SEMVER_NUMERIC_COMPONENT: u32 = 2_147_483_647;

#[derive(Clone, Debug, PartialEq, Eq, Hash)]
pub struct SemVer {
    pub major: u32,
    pub minor: u32,
    pub patch: u32,
    pub prerelease: Option<String>,
}

/// Validates dot-separated SemVer identifier segments (`[0-9A-Za-z-]+`, no empty segments).
/// When `disallow_numeric_leading_zero` is true (prerelease), purely numeric segments of length > 1
/// may not start with `'0'`. Build metadata passes `false`.
fn is_valid_semver_identifiers(s: &str, disallow_numeric_leading_zero: bool) -> bool {
    !s.is_empty()
        && s.split('.').all(|seg| {
            !seg.is_empty()
                && seg.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
                && !(disallow_numeric_leading_zero
                    && seg.len() > 1
                    && seg.starts_with('0')
                    && seg.bytes().all(|b| b.is_ascii_digit()))
        })
}

impl SemVer {
    pub const fn new(major: u32, minor: u32, patch: u32) -> Self {
        Self {
            major,
            minor,
            patch,
            prerelease: None,
        }
    }

    /// Parses SemVer 2.0 `"major.minor.patch[-prerelease][+build]"` (optional leading `'v'`).
    /// Numeric components are bounded to `0..=2_147_483_647` (`i32::MAX`) for cross-platform parity.
    /// Build metadata must be non-empty dot-separated `[0-9A-Za-z-]` segments (numeric leading zeros
    /// allowed in build, disallowed in prerelease per SemVer 2.0). Build metadata is not retained,
    /// so `PartialEq`/`Ord` compare SemVer precedence only.
    pub fn parse(raw: &str) -> Option<Self> {
        let trimmed = raw.trim();
        let trimmed = trimmed.strip_prefix('v').unwrap_or(trimmed);
        // Strip build metadata (+...)
        let without_build = match trimmed.split_once('+') {
            Some((left, build)) => {
                if !is_valid_semver_identifiers(build, false) {
                    return None;
                }
                left
            }
            None => trimmed,
        };
        let (core, prerelease) = match without_build.split_once('-') {
            Some((c, pre)) => {
                if !is_valid_semver_identifiers(pre, true) {
                    return None;
                }
                (c, Some(pre.to_string()))
            }
            None => (without_build, None),
        };
        let mut parts = core.split('.');
        let major_s = parts.next()?;
        let minor_s = parts.next()?;
        let patch_s = parts.next()?;
        if parts.next().is_some() {
            return None;
        }
        let valid_num = |s: &str| -> Option<u32> {
            if s.is_empty()
                || !s.bytes().all(|b| b.is_ascii_digit())
                || (s.len() > 1 && s.starts_with('0'))
            {
                return None;
            }
            s.parse::<u32>()
                .ok()
                .filter(|&n| n <= MAX_SEMVER_NUMERIC_COMPONENT)
        };
        let major = valid_num(major_s)?;
        let minor = valid_num(minor_s)?;
        let patch = valid_num(patch_s)?;
        Some(Self {
            major,
            minor,
            patch,
            prerelease,
        })
    }

    pub fn format(&self) -> String {
        match &self.prerelease {
            Some(pre) => format!("{}.{}.{}-{pre}", self.major, self.minor, self.patch),
            None => format!("{}.{}.{}", self.major, self.minor, self.patch),
        }
    }
}

impl Ord for SemVer {
    fn cmp(&self, other: &Self) -> Ordering {
        self.major
            .cmp(&other.major)
            .then_with(|| self.minor.cmp(&other.minor))
            .then_with(|| self.patch.cmp(&other.patch))
            .then_with(|| match (&self.prerelease, &other.prerelease) {
                (None, None) => Ordering::Equal,
                // SemVer 2.0 §11.3: a normal version has higher precedence than a pre-release version
                (None, Some(_)) => Ordering::Greater,
                (Some(_), None) => Ordering::Less,
                (Some(a), Some(b)) => cmp_prerelease(a, b),
            })
    }
}

impl PartialOrd for SemVer {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}

fn cmp_prerelease(a: &str, b: &str) -> Ordering {
    let mut ai = a.split('.');
    let mut bi = b.split('.');
    loop {
        match (ai.next(), bi.next()) {
            (None, None) => return Ordering::Equal,
            (None, Some(_)) => return Ordering::Less,
            (Some(_), None) => return Ordering::Greater,
            (Some(sa), Some(sb)) => {
                if sa == sb {
                    continue;
                }
                let na = sa.parse::<u64>().ok();
                let nb = sb.parse::<u64>().ok();
                let ord = match (na, nb) {
                    (Some(x), Some(y)) => x.cmp(&y),
                    (Some(_), None) => Ordering::Less,
                    (None, Some(_)) => Ordering::Greater,
                    (None, None) => sa.cmp(sb),
                };
                if ord != Ordering::Equal {
                    return ord;
                }
            }
        }
    }
}

/// Checks whether `sdk` satisfies `[min_sdk, max_sdk]` (inclusive) using SemVer 2.0 ordering.
pub fn is_sdk_compatible(sdk: &str, min_sdk: &str, max_sdk: Option<&str>) -> bool {
    let Some(cur) = SemVer::parse(sdk) else {
        return false;
    };
    let Some(min_v) = SemVer::parse(min_sdk) else {
        return false;
    };
    if cur < min_v {
        return false;
    }
    if let Some(max_raw) = max_sdk {
        let Some(max_v) = SemVer::parse(max_raw) else {
            return false;
        };
        if cur > max_v {
            return false;
        }
    }
    true
}

/* ==========================================================================
   Pure-Rust FIPS 180-4 SHA-256 & HMAC-SHA256
   ========================================================================== */

const SHA256_K: [u32; 64] = [
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
];

/// Computes raw 32-byte SHA-256 digest without external dependencies.
pub fn sha256_bytes(input: &[u8]) -> [u8; 32] {
    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab,
        0x5be0cd19,
    ];

    let bit_len = (input.len() as u64).wrapping_mul(8);
    let mut padded = Vec::with_capacity(((input.len() + 9 + 63) / 64) * 64);
    padded.extend_from_slice(input);
    padded.push(0x80);
    while (padded.len() % 64) != 56 {
        padded.push(0);
    }
    padded.extend_from_slice(&bit_len.to_be_bytes());

    for chunk in padded.chunks_exact(64) {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16]
                .wrapping_add(s0)
                .wrapping_add(w[i - 7])
                .wrapping_add(s1);
        }

        let [mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh] = h;
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let temp1 = hh
                .wrapping_add(s1)
                .wrapping_add(ch)
                .wrapping_add(SHA256_K[i])
                .wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let temp2 = s0.wrapping_add(maj);

            hh = g;
            g = f;
            f = e;
            e = d.wrapping_add(temp1);
            d = c;
            c = b;
            b = a;
            a = temp1.wrapping_add(temp2);
        }

        h[0] = h[0].wrapping_add(a);
        h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c);
        h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e);
        h[5] = h[5].wrapping_add(f);
        h[6] = h[6].wrapping_add(g);
        h[7] = h[7].wrapping_add(hh);
    }

    let mut out = [0u8; 32];
    for (i, word) in h.iter().enumerate() {
        out[i * 4..(i + 1) * 4].copy_from_slice(&word.to_be_bytes());
    }
    out
}

/// Computes lowercase hex SHA-256 digest.
pub fn sha256_hex(input: &[u8]) -> String {
    bytes_to_hex(&sha256_bytes(input))
}

/// Computes HMAC-SHA256 lowercase hex MAC.
/// Note: Production client distribution MUST use asymmetric `Ed25519KeyRing`; HMAC is only for
/// local development or server-to-server testing.
pub fn hmac_sha256_hex(key: &[u8], message: &[u8]) -> String {
    let mut k_block = [0u8; 64];
    if key.len() > 64 {
        let hashed = sha256_bytes(key);
        k_block[..32].copy_from_slice(&hashed);
    } else {
        k_block[..key.len()].copy_from_slice(key);
    }

    let mut o_key_pad = [0u8; 64];
    let mut i_key_pad = [0u8; 64];
    for i in 0..64 {
        o_key_pad[i] = k_block[i] ^ 0x5c;
        i_key_pad[i] = k_block[i] ^ 0x36;
    }

    let mut inner = Vec::with_capacity(64 + message.len());
    inner.extend_from_slice(&i_key_pad);
    inner.extend_from_slice(message);
    let inner_hash = sha256_bytes(&inner);

    let mut outer = Vec::with_capacity(64 + 32);
    outer.extend_from_slice(&o_key_pad);
    outer.extend_from_slice(&inner_hash);
    bytes_to_hex(&sha256_bytes(&outer))
}

fn bytes_to_hex(bytes: &[u8]) -> String {
    const HEX: &[u8; 16] = b"0123456789abcdef";
    let mut s = String::with_capacity(bytes.len() * 2);
    for &b in bytes {
        s.push(HEX[(b >> 4) as usize] as char);
        s.push(HEX[(b & 0x0f) as usize] as char);
    }
    s
}

/// Constant-time ASCII string equality to prevent timing leaks during signature comparison.
pub fn constant_time_eq_ignore_ascii_case(a: &str, b: &str) -> bool {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    if ab.len() != bb.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in ab.iter().zip(bb.iter()) {
        diff |= x.to_ascii_lowercase() ^ y.to_ascii_lowercase();
    }
    diff == 0
}

/* ==========================================================================
   Rollout, Consent & Bundle Schema
   ========================================================================== */

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum RolloutChannel {
    #[default]
    Stable,
    Beta,
    Canary,
}

impl RolloutChannel {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Stable => "stable",
            Self::Beta => "beta",
            Self::Canary => "canary",
        }
    }

    pub fn from_str(s: &str) -> Option<Self> {
        match s.trim().to_ascii_lowercase().as_str() {
            "stable" => Some(Self::Stable),
            "beta" => Some(Self::Beta),
            "canary" => Some(Self::Canary),
            _ => None,
        }
    }
}

/// User consent mode governing remote runtime resource updates.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum ResourceConsent {
    /// Never apply remote runtime bundles; always use embedded SDK defaults.
    #[default]
    Disabled,
    /// Validate and notify the app that an update is available, but require explicit activation.
    NotifyOnly,
    /// Automatically apply verified, compatible bundles matching the user's channel and rollout bucket.
    AutoApplyCompatible,
}

impl ResourceConsent {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Disabled => "disabled",
            Self::NotifyOnly => "notify_only",
            Self::AutoApplyCompatible => "auto_apply_compatible",
        }
    }

    pub fn from_str(s: &str) -> Option<Self> {
        match s.trim().to_ascii_lowercase().as_str() {
            "disabled" => Some(Self::Disabled),
            "notify_only" | "notifyonly" => Some(Self::NotifyOnly),
            "auto_apply_compatible" | "autoapplycompatible" => Some(Self::AutoApplyCompatible),
            _ => None,
        }
    }
}

#[derive(Clone, Debug, PartialEq)]
pub struct TierOverride {
    pub surface: SurfaceKind,
    pub light_alpha: Option<f64>,
    pub dark_alpha: Option<f64>,
    pub blur: Option<f64>,
    pub saturate: Option<f64>,
}

/// Versioned runtime visual resource bundle decoupled from the compiled SDK.
#[derive(Clone, Debug, PartialEq)]
pub struct RuntimeResourceBundle {
    pub schema_version: u32,
    pub bundle_id: String,
    pub version: String,
    pub min_sdk_version: String,
    pub max_sdk_version: Option<String>,
    pub channel: RolloutChannel,
    /// Percentage of installations eligible for staged rollout (`0..=100`).
    pub rollout_percent: u8,
    pub published_at_epoch_s: u64,
    /// Optional expiration timestamp (epoch seconds) to prevent replay of stale/vulnerable bundles.
    pub expires_at_epoch_s: Option<u64>,
    /// Optional signing key identifier for multi-key rotation.
    pub key_id: Option<String>,
    /// Lowercase SHA-256 hex digest of `canonical_payload()`.
    pub sha256: String,
    /// Signature algorithm: `"ed25519"` (recommended) or `"hmac-sha256"` (testing only). `"none"` is rejected.
    pub signature_alg: String,
    /// Hex-encoded detached signature over `canonical_payload()`.
    pub signature: String,
    pub accent_default: Option<String>,
    pub light_color_overrides: Vec<(String, String)>,
    pub dark_color_overrides: Vec<(String, String)>,
    pub optics_overrides: Vec<(String, f64)>,
    pub tier_overrides: Vec<TierOverride>,
    pub custom_icons: Vec<(String, String)>,
    pub css_var_overrides: Vec<(String, String)>,
}

/// Deterministic cross-platform fixed-point decimal formatter (round half away from zero,
/// `-0.0` normalized to `0.0`). Produces bit-for-bit identical output in Rust, Swift, Kotlin, and Node.js.
pub fn format_canonical_fixed(value: f64, decimals: u32) -> String {
    let scale = 10u64.pow(decimals);
    let width = decimals as usize;
    if !value.is_finite() || value == 0.0 {
        return format!("0.{:0width$}", 0u64, width = width);
    }
    let neg = value < 0.0;
    let scaled = (value.abs() * (scale as f64) + 0.5).floor() as u64;
    if scaled == 0 {
        return format!("0.{:0width$}", 0u64, width = width);
    }
    let int_part = scaled / scale;
    let frac_part = scaled % scale;
    if neg {
        format!("-{int_part}.{frac_part:0width$}", width = width)
    } else {
        format!("{int_part}.{frac_part:0width$}", width = width)
    }
}

/// Escapes canonical field keys and values so `\n`, `\r`, `=`, and `\` cannot cause delimiter injection.
fn escape_canonical(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for ch in input.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '=' => out.push_str("\\="),
            _ => out.push(ch),
        }
    }
    out
}

fn escape_json_str(input: &str) -> String {
    let mut out = String::with_capacity(input.len() + 2);
    out.push('"');
    for ch in input.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\u{0008}' => out.push_str("\\b"),
            '\u{000C}' => out.push_str("\\f"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

impl RuntimeResourceBundle {
    /// Deterministic, delimiter-safe canonical serialization of all resource fields
    /// (excluding `sha256`, `signature_alg`, and `signature`).
    /// Identical across Rust, Swift, Kotlin, and Node.js (`scripts/build-resource-bundle.mjs`).
    pub fn canonical_payload(&self) -> String {
        let mut out = String::new();
        out.push_str(&format!("schema={}\n", self.schema_version));
        out.push_str(&format!("id={}\n", escape_canonical(&self.bundle_id)));
        out.push_str(&format!("version={}\n", escape_canonical(&self.version)));
        out.push_str(&format!(
            "min_sdk={}\n",
            escape_canonical(&self.min_sdk_version)
        ));
        out.push_str(&format!(
            "max_sdk={}\n",
            escape_canonical(self.max_sdk_version.as_deref().unwrap_or(""))
        ));
        out.push_str(&format!("channel={}\n", self.channel.as_str()));
        out.push_str(&format!("rollout={}\n", self.rollout_percent));
        out.push_str(&format!("published_at={}\n", self.published_at_epoch_s));
        out.push_str(&format!(
            "expires_at={}\n",
            self.expires_at_epoch_s
                .map(|v| v.to_string())
                .unwrap_or_default()
        ));
        out.push_str(&format!(
            "key_id={}\n",
            escape_canonical(self.key_id.as_deref().unwrap_or(""))
        ));
        out.push_str(&format!(
            "accent={}\n",
            escape_canonical(self.accent_default.as_deref().unwrap_or(""))
        ));

        let mut light = self.light_color_overrides.clone();
        light.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)));
        for (k, v) in light {
            out.push_str(&format!(
                "light.{}={}\n",
                escape_canonical(&k),
                escape_canonical(&v)
            ));
        }

        let mut dark = self.dark_color_overrides.clone();
        dark.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)));
        for (k, v) in dark {
            out.push_str(&format!(
                "dark.{}={}\n",
                escape_canonical(&k),
                escape_canonical(&v)
            ));
        }

        let mut optics = self.optics_overrides.clone();
        optics.sort_by(|a, b| a.0.cmp(&b.0));
        for (k, v) in optics {
            out.push_str(&format!(
                "optics.{}={}\n",
                escape_canonical(&k),
                format_canonical_fixed(v, 6)
            ));
        }

        let mut tiers = self.tier_overrides.clone();
        tiers.sort_by(|a, b| a.surface.as_str().cmp(b.surface.as_str()));
        for t in tiers {
            out.push_str(&format!(
                "tier.{}={},{},{},{}\n",
                t.surface.as_str(),
                t.light_alpha
                    .map(|v| format_canonical_fixed(v, 4))
                    .unwrap_or_default(),
                t.dark_alpha
                    .map(|v| format_canonical_fixed(v, 4))
                    .unwrap_or_default(),
                t.blur
                    .map(|v| format_canonical_fixed(v, 4))
                    .unwrap_or_default(),
                t.saturate
                    .map(|v| format_canonical_fixed(v, 4))
                    .unwrap_or_default(),
            ));
        }

        let mut icons = self.custom_icons.clone();
        icons.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)));
        for (k, v) in icons {
            out.push_str(&format!(
                "icon.{}={}\n",
                escape_canonical(&k),
                escape_canonical(&v)
            ));
        }

        let mut css_vars = self.css_var_overrides.clone();
        css_vars.sort_by(|a, b| a.0.cmp(&b.0).then_with(|| a.1.cmp(&b.1)));
        for (k, v) in css_vars {
            out.push_str(&format!(
                "css.{}={}\n",
                escape_canonical(&k),
                escape_canonical(&v)
            ));
        }

        out
    }

    /// Computes the canonical SHA-256 hex digest of this bundle's payload.
    pub fn compute_sha256(&self) -> String {
        sha256_hex(self.canonical_payload().as_bytes())
    }

    /// Signs the canonical payload using HMAC-SHA256 (for testing/dev only).
    /// Production distribution MUST sign with Ed25519 private keys via `scripts/build-resource-bundle.mjs`.
    pub fn sign_hmac(&mut self, secret_key: &[u8]) {
        let payload = self.canonical_payload();
        self.sha256 = sha256_hex(payload.as_bytes());
        self.signature_alg = "hmac-sha256".to_string();
        self.signature = hmac_sha256_hex(secret_key, payload.as_bytes());
    }

    /// Serializes this bundle back to valid RFC 8259 JSON for persistence.
    pub fn to_json(&self) -> String {
        let mut s = String::from("{");
        s.push_str(&format!("\"schema_version\":{},", self.schema_version));
        s.push_str(&format!(
            "\"bundle_id\":{},",
            escape_json_str(&self.bundle_id)
        ));
        s.push_str(&format!("\"version\":{},", escape_json_str(&self.version)));
        s.push_str(&format!(
            "\"min_sdk_version\":{},",
            escape_json_str(&self.min_sdk_version)
        ));
        match &self.max_sdk_version {
            Some(v) => s.push_str(&format!("\"max_sdk_version\":{},", escape_json_str(v))),
            None => s.push_str("\"max_sdk_version\":null,"),
        }
        s.push_str(&format!(
            "\"channel\":{},",
            escape_json_str(self.channel.as_str())
        ));
        s.push_str(&format!("\"rollout_percent\":{},", self.rollout_percent));
        s.push_str(&format!(
            "\"published_at_epoch_s\":{},",
            self.published_at_epoch_s
        ));
        match self.expires_at_epoch_s {
            Some(v) => s.push_str(&format!("\"expires_at_epoch_s\":{v},")),
            None => s.push_str("\"expires_at_epoch_s\":null,"),
        }
        match &self.key_id {
            Some(v) => s.push_str(&format!("\"key_id\":{},", escape_json_str(v))),
            None => s.push_str("\"key_id\":null,"),
        }
        s.push_str(&format!("\"sha256\":{},", escape_json_str(&self.sha256)));
        s.push_str(&format!(
            "\"signature_alg\":{},",
            escape_json_str(&self.signature_alg)
        ));
        s.push_str(&format!(
            "\"signature\":{},",
            escape_json_str(&self.signature)
        ));
        match &self.accent_default {
            Some(v) => s.push_str(&format!("\"accent_default\":{},", escape_json_str(v))),
            None => s.push_str("\"accent_default\":null,"),
        }

        let push_pairs = |out: &mut String, name: &str, pairs: &[(String, String)]| {
            out.push_str(&format!("\"{name}\":["));
            for (i, (k, v)) in pairs.iter().enumerate() {
                if i > 0 {
                    out.push(',');
                }
                out.push('[');
                out.push_str(&escape_json_str(k));
                out.push(',');
                out.push_str(&escape_json_str(v));
                out.push(']');
            }
            out.push_str("],");
        };
        push_pairs(&mut s, "light_color_overrides", &self.light_color_overrides);
        push_pairs(&mut s, "dark_color_overrides", &self.dark_color_overrides);

        s.push_str("\"optics_overrides\":[");
        for (i, (k, v)) in self.optics_overrides.iter().enumerate() {
            if i > 0 {
                s.push(',');
            }
            s.push_str(&format!("[{},{}]", escape_json_str(k), v));
        }
        s.push_str("],");

        s.push_str("\"tier_overrides\":[");
        for (i, t) in self.tier_overrides.iter().enumerate() {
            if i > 0 {
                s.push(',');
            }
            s.push_str(&format!(
                "{{\"surface\":{},\"light_alpha\":{},\"dark_alpha\":{},\"blur\":{},\"saturate\":{}}}",
                escape_json_str(t.surface.as_str()),
                t.light_alpha.map(|v| v.to_string()).unwrap_or_else(|| "null".into()),
                t.dark_alpha.map(|v| v.to_string()).unwrap_or_else(|| "null".into()),
                t.blur.map(|v| v.to_string()).unwrap_or_else(|| "null".into()),
                t.saturate.map(|v| v.to_string()).unwrap_or_else(|| "null".into()),
            ));
        }
        s.push_str("],");

        push_pairs(&mut s, "custom_icons", &self.custom_icons);

        s.push_str("\"css_var_overrides\":[");
        for (i, (k, v)) in self.css_var_overrides.iter().enumerate() {
            if i > 0 {
                s.push(',');
            }
            s.push('[');
            s.push_str(&escape_json_str(k));
            s.push(',');
            s.push_str(&escape_json_str(v));
            s.push(']');
        }
        s.push_str("]}");
        s
    }
}

/// Pluggable signature verifier supporting asymmetric Ed25519 (recommended) and key rotation via `key_id`.
pub trait SignatureVerifier {
    fn verify(
        &self,
        algorithm: &str,
        key_id: Option<&str>,
        payload: &[u8],
        signature_hex: &str,
    ) -> bool;
}

/// Multi-key RFC 8032 Ed25519 public-key ring supporting key rotation (`key_id`).
#[derive(Clone, Debug, Default)]
pub struct Ed25519KeyRing {
    keys: Vec<(String, [u8; 32])>,
}

impl Ed25519KeyRing {
    pub fn new() -> Self {
        Self { keys: Vec::new() }
    }

    /// Registers a trusted Ed25519 public key (32-byte raw key encoded as 64 hex chars).
    pub fn add_key_hex(&mut self, key_id: impl Into<String>, public_key_hex: &str) -> bool {
        let Some(bytes) = decode_hex_exact::<32>(public_key_hex) else {
            return false;
        };
        self.add_key(key_id, bytes);
        true
    }

    pub fn add_key(&mut self, key_id: impl Into<String>, public_key: [u8; 32]) {
        let id = key_id.into();
        if let Some(existing) = self.keys.iter_mut().find(|(k, _)| k == &id) {
            existing.1 = public_key;
        } else {
            self.keys.push((id, public_key));
        }
    }

    pub fn remove_key(&mut self, key_id: &str) -> bool {
        let before = self.keys.len();
        self.keys.retain(|(k, _)| k != key_id);
        self.keys.len() != before
    }

    pub fn clear(&mut self) {
        self.keys.clear();
    }

    pub fn is_empty(&self) -> bool {
        self.keys.is_empty()
    }
}

impl SignatureVerifier for Ed25519KeyRing {
    fn verify(
        &self,
        algorithm: &str,
        key_id: Option<&str>,
        payload: &[u8],
        signature_hex: &str,
    ) -> bool {
        if !algorithm.eq_ignore_ascii_case("ed25519") || self.keys.is_empty() {
            return false;
        }
        let Some(sig_bytes) = decode_hex_exact::<64>(signature_hex) else {
            return false;
        };
        match key_id.map(str::trim).filter(|s| !s.is_empty()) {
            Some(kid) => self
                .keys
                .iter()
                .find(|(k, _)| k == kid)
                .map(|(_, pk)| ed25519_verify(pk, payload, &sig_bytes))
                .unwrap_or(false),
            None => self
                .keys
                .iter()
                .any(|(_, pk)| ed25519_verify(pk, payload, &sig_bytes)),
        }
    }
}

/// Built-in HMAC-SHA256 verifier (for local development / unit testing only).
pub struct HmacVerifier<'a>(pub &'a [u8]);

impl<'a> SignatureVerifier for HmacVerifier<'a> {
    fn verify(
        &self,
        algorithm: &str,
        _key_id: Option<&str>,
        payload: &[u8],
        signature_hex: &str,
    ) -> bool {
        if !algorithm.eq_ignore_ascii_case("hmac-sha256") {
            return false;
        }
        let expected = hmac_sha256_hex(self.0, payload);
        constant_time_eq_ignore_ascii_case(&expected, signature_hex)
    }
}

/// Deterministic rollout bucket in `0..100` derived from `(bundle_id, install_id)`.
pub fn rollout_bucket(bundle_id: &str, install_id: &str) -> u8 {
    let seed = format!("{bundle_id}:{install_id}");
    let digest = sha256_bytes(seed.as_bytes());
    let val = u32::from_be_bytes([digest[0], digest[1], digest[2], digest[3]]);
    (val % 100) as u8
}

/// Returns `true` if `install_id` falls inside `rollout_percent` (`0..=100`).
pub fn is_eligible_for_rollout(bundle_id: &str, install_id: &str, rollout_percent: u8) -> bool {
    if rollout_percent > 100 {
        return false;
    }
    if rollout_percent == 100 {
        return true;
    }
    if rollout_percent == 0 {
        return false;
    }
    rollout_bucket(bundle_id, install_id) < rollout_percent
}

/* ==========================================================================
   Validation, Activation, Rollback, Quarantine & Circuit Breaker
   ========================================================================== */

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum BundleParseError {
    InvalidJson,
    DuplicateKey,
    MissingField(&'static str),
    InvalidField(&'static str),
}

impl BundleParseError {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::InvalidJson => "invalid_json",
            Self::DuplicateKey => "duplicate_key",
            Self::MissingField(_) => "missing_field",
            Self::InvalidField(_) => "invalid_field",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum BundleValidationError {
    ConsentRequired,
    SignatureRequired,
    UnsupportedSchemaVersion,
    EmptyBundleId,
    InvalidVersion,
    InvalidRolloutPercent,
    BundleExpired,
    DowngradeNotAllowed,
    BundleQuarantined,
    SdkIncompatible,
    ChannelMismatch,
    RolloutNotEligible,
    IntegrityMismatch,
    InvalidSignature,
    CircuitBreakerTripped,
    InvalidBundleJson,
    VersionReplay,
    PublishedInFuture,
    PublishedAtRollback,
}

impl BundleValidationError {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::ConsentRequired => "consent_required",
            Self::SignatureRequired => "signature_required",
            Self::UnsupportedSchemaVersion => "unsupported_schema_version",
            Self::EmptyBundleId => "empty_bundle_id",
            Self::InvalidVersion => "invalid_version",
            Self::InvalidRolloutPercent => "invalid_rollout_percent",
            Self::BundleExpired => "bundle_expired",
            Self::DowngradeNotAllowed => "downgrade_not_allowed",
            Self::BundleQuarantined => "bundle_quarantined",
            Self::SdkIncompatible => "sdk_incompatible",
            Self::ChannelMismatch => "channel_mismatch",
            Self::RolloutNotEligible => "rollout_not_eligible",
            Self::IntegrityMismatch => "integrity_mismatch",
            Self::InvalidSignature => "invalid_signature",
            Self::CircuitBreakerTripped => "circuit_breaker_tripped",
            Self::InvalidBundleJson => "invalid_bundle_json",
            Self::VersionReplay => "version_replay",
            Self::PublishedInFuture => "published_in_future",
            Self::PublishedAtRollback => "published_at_rollback",
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ActivationReceipt {
    pub bundle_id: String,
    pub version: String,
    pub previous_version: Option<String>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct RollbackResult {
    pub rolled_back: bool,
    pub active_version: Option<String>,
    pub using_embedded_fallback: bool,
}

/// Cross-platform runtime resource lifecycle manager.
#[derive(Clone, Debug)]
pub struct ResourceManager {
    pub sdk_version: String,
    pub consent: ResourceConsent,
    pub channel: RolloutChannel,
    pub install_id: String,
    pub active: Option<RuntimeResourceBundle>,
    pub previous: Option<RuntimeResourceBundle>,
    pub consecutive_failures: u32,
    pub max_failures_before_rollback: u32,
    pub circuit_breaker_tripped: bool,
    /// Quarantined `(bundle_id, version)` pairs that previously triggered automatic rollback.
    pub quarantined_versions: Vec<(String, String)>,
    /// Monotonic highest SemVer ever activated, preserved across rollback/reset to prevent downgrade attacks.
    pub high_water_version: Option<String>,
    /// Monotonic highest `published_at_epoch_s` ever activated (prevents stale-timestamp replay).
    pub last_published_at_epoch_s: u64,
    /// Optional wall-clock epoch seconds used to check `expires_at_epoch_s`.
    pub current_epoch_s: Option<u64>,
    /// Strictly `false` by default (Fail-Closed). May only be enabled in isolated unit tests.
    pub allow_unsigned_for_testing: bool,
}

impl ResourceManager {
    pub fn new(
        sdk_version: impl Into<String>,
        consent: ResourceConsent,
        channel: RolloutChannel,
        install_id: impl Into<String>,
    ) -> Self {
        Self {
            sdk_version: sdk_version.into(),
            consent,
            channel,
            install_id: install_id.into(),
            active: None,
            previous: None,
            consecutive_failures: 0,
            max_failures_before_rollback: DEFAULT_MAX_FAILURES_BEFORE_ROLLBACK,
            circuit_breaker_tripped: false,
            quarantined_versions: Vec::new(),
            high_water_version: None,
            last_published_at_epoch_s: 0,
            current_epoch_s: None,
            allow_unsigned_for_testing: false,
        }
    }

    /// True when no remote bundle is active and embedded SDK defaults are serving all resources.
    pub fn is_using_embedded_fallback(&self) -> bool {
        self.active.is_none()
    }

    pub fn active_version(&self) -> Option<&str> {
        self.active.as_ref().map(|b| b.version.as_str())
    }

    /// Validates a candidate bundle using `self.current_epoch_s` for expiration checks.
    pub fn validate_bundle(
        &self,
        bundle: &RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<(), BundleValidationError> {
        self.validate_bundle_at(bundle, verifier, self.current_epoch_s, explicit_user_approval)
    }

    /// Validates a candidate bundle in strict security order:
    /// 1. Circuit breaker & user consent
    /// 2. Integrity (`sha256`) & cryptographic signature (Fail-Closed: verifier required)
    /// 3. Schema, bundle_id, rollout range, expiration (`expires_at`), SemVer anti-downgrade, quarantine
    /// 4. SDK SemVer compatibility, channel match, and deterministic rollout bucketing
    pub fn validate_bundle_at(
        &self,
        bundle: &RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        now_epoch_s: Option<u64>,
        explicit_user_approval: bool,
    ) -> Result<(), BundleValidationError> {
        if self.circuit_breaker_tripped {
            return Err(BundleValidationError::CircuitBreakerTripped);
        }
        match self.consent {
            ResourceConsent::Disabled => return Err(BundleValidationError::ConsentRequired),
            ResourceConsent::NotifyOnly if !explicit_user_approval => {
                return Err(BundleValidationError::ConsentRequired);
            }
            _ => {}
        }

        // Reject non-finite/out-of-domain floats and duplicate override keys before canonical serialization
        // so `format_canonical_fixed` can never overflow platform UInt64 conversions.
        if bundle.optics_overrides.iter().any(|(_, v)| !is_canonical_float_safe(*v))
            || bundle.tier_overrides.iter().any(|t| {
                [t.light_alpha, t.dark_alpha, t.blur, t.saturate]
                    .into_iter()
                    .flatten()
                    .any(|v| !is_canonical_float_safe(v))
            })
            || has_duplicate_keys(&bundle.light_color_overrides)
            || has_duplicate_keys(&bundle.dark_color_overrides)
            || has_duplicate_keys(&bundle.optics_overrides)
            || has_duplicate_keys(&bundle.custom_icons)
            || has_duplicate_keys(&bundle.css_var_overrides)
            || has_duplicate_tier_surfaces(&bundle.tier_overrides)
        {
            return Err(BundleValidationError::InvalidBundleJson);
        }

        // Security-first: verify integrity and cryptographic signature BEFORE trusting metadata fields.
        let payload = bundle.canonical_payload();
        let computed = sha256_hex(payload.as_bytes());
        if !constant_time_eq_ignore_ascii_case(&computed, &bundle.sha256) {
            return Err(BundleValidationError::IntegrityMismatch);
        }

        match verifier {
            Some(v) => {
                if bundle.signature_alg.trim().is_empty()
                    || bundle.signature_alg.eq_ignore_ascii_case("none")
                    || !v.verify(
                        &bundle.signature_alg,
                        bundle.key_id.as_deref(),
                        payload.as_bytes(),
                        &bundle.signature,
                    )
                {
                    return Err(BundleValidationError::InvalidSignature);
                }
            }
            None if !self.allow_unsigned_for_testing => {
                return Err(BundleValidationError::SignatureRequired);
            }
            None => {}
        }

        if bundle.schema_version != RUNTIME_RESOURCE_SCHEMA_VERSION {
            return Err(BundleValidationError::UnsupportedSchemaVersion);
        }
        if bundle.bundle_id.trim().is_empty() {
            return Err(BundleValidationError::EmptyBundleId);
        }
        if bundle.rollout_percent > 100 {
            return Err(BundleValidationError::InvalidRolloutPercent);
        }

        if let (Some(now), Some(exp)) = (now_epoch_s, bundle.expires_at_epoch_s) {
            if now > exp {
                return Err(BundleValidationError::BundleExpired);
            }
        }

        if let Some(now) = now_epoch_s {
            if bundle.published_at_epoch_s > now.saturating_add(PUBLISHED_AT_CLOCK_SKEW_S) {
                return Err(BundleValidationError::PublishedInFuture);
            }
        }
        if bundle.published_at_epoch_s < self.last_published_at_epoch_s {
            return Err(BundleValidationError::PublishedAtRollback);
        }

        let Some(candidate_ver) = SemVer::parse(&bundle.version) else {
            return Err(BundleValidationError::InvalidVersion);
        };

        // Anti-downgrade: never allow activating an older SemVer than the active bundle OR persistent high-water mark.
        if let Some(active) = &self.active {
            if let Some(active_ver) = SemVer::parse(&active.version) {
                if candidate_ver < active_ver {
                    return Err(BundleValidationError::DowngradeNotAllowed);
                }
            }
        }
        let mut matches_high_water = false;
        if let Some(hw) = &self.high_water_version {
            if let Some(hw_ver) = SemVer::parse(hw) {
                if candidate_ver < hw_ver {
                    return Err(BundleValidationError::DowngradeNotAllowed);
                }
                if candidate_ver == hw_ver || bundle.version == *hw {
                    matches_high_water = true;
                }
            }
        }

        if self
            .quarantined_versions
            .iter()
            .any(|(id, ver)| id == &bundle.bundle_id && ver == &bundle.version)
        {
            return Err(BundleValidationError::BundleQuarantined);
        }

        // Same-version replay protection: re-activating the high-water version (or the active version)
        // is only idempotent when an active bundle exists with identical bundle_id and content sha256
        // (sha256 hex comparison is ASCII case-insensitive). Quarantine is checked above before replay.
        let matches_active_version = self
            .active
            .as_ref()
            .and_then(|a| SemVer::parse(&a.version).map(|av| av == candidate_ver || a.version == bundle.version))
            .unwrap_or(false);
        if matches_high_water || matches_active_version {
            let idempotent = self
                .active
                .as_ref()
                .map(|a| a.bundle_id == bundle.bundle_id && a.sha256.eq_ignore_ascii_case(&bundle.sha256))
                .unwrap_or(false);
            if !idempotent {
                return Err(BundleValidationError::VersionReplay);
            }
        }

        if !is_sdk_compatible(
            &self.sdk_version,
            &bundle.min_sdk_version,
            bundle.max_sdk_version.as_deref(),
        ) {
            return Err(BundleValidationError::SdkIncompatible);
        }
        if bundle.channel != self.channel {
            return Err(BundleValidationError::ChannelMismatch);
        }
        if !is_eligible_for_rollout(&bundle.bundle_id, &self.install_id, bundle.rollout_percent) {
            return Err(BundleValidationError::RolloutNotEligible);
        }

        Ok(())
    }

    /// Validates and atomically activates a bundle, preserving the previous active bundle for instant rollback.
    pub fn activate_bundle(
        &mut self,
        bundle: RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        self.activate_bundle_at(bundle, verifier, self.current_epoch_s, explicit_user_approval)
    }

    pub fn activate_bundle_at(
        &mut self,
        bundle: RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        now_epoch_s: Option<u64>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        self.validate_bundle_at(&bundle, verifier, now_epoch_s, explicit_user_approval)?;
        // Idempotent re-activation of the exact same active bundle (same bundle_id, SemVer precedence,
        // and case-insensitive sha256) must not shift `active` into `previous` or clobber `previous`.
        if let Some(active) = &self.active {
            let is_same_active = active.bundle_id == bundle.bundle_id
                && active.sha256.eq_ignore_ascii_case(&bundle.sha256)
                && SemVer::parse(&active.version)
                    .zip(SemVer::parse(&bundle.version))
                    .map(|(av, cv)| av.cmp(&cv) == Ordering::Equal)
                    .unwrap_or(false);
            if is_same_active {
                return Ok(ActivationReceipt {
                    bundle_id: bundle.bundle_id.clone(),
                    version: bundle.version.clone(),
                    previous_version: Some(active.version.clone()),
                });
            }
        }
        if let Some(cand_ver) = SemVer::parse(&bundle.version) {
            let should_advance = self
                .high_water_version
                .as_deref()
                .and_then(SemVer::parse)
                .map(|hw| cand_ver > hw)
                .unwrap_or(true);
            if should_advance {
                self.high_water_version = Some(bundle.version.clone());
            }
        }
        self.last_published_at_epoch_s = self
            .last_published_at_epoch_s
            .max(bundle.published_at_epoch_s);
        let prev_ver = self.active.as_ref().map(|b| b.version.clone());
        let receipt = ActivationReceipt {
            bundle_id: bundle.bundle_id.clone(),
            version: bundle.version.clone(),
            previous_version: prev_ver,
        };
        self.previous = self.active.take();
        self.active = Some(bundle);
        self.consecutive_failures = 0;
        self.circuit_breaker_tripped = false;
        Ok(receipt)
    }

    /// Parses a JSON runtime resource bundle (matching `scripts/build-resource-bundle.mjs`)
    /// and atomically validates + activates it.
    pub fn activate_json_bundle(
        &mut self,
        raw_json: &str,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        self.activate_json_bundle_at(raw_json, verifier, self.current_epoch_s, explicit_user_approval)
    }

    pub fn activate_json_bundle_at(
        &mut self,
        raw_json: &str,
        verifier: Option<&dyn SignatureVerifier>,
        now_epoch_s: Option<u64>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        let bundle = RuntimeResourceBundle::from_json(raw_json)
            .map_err(|_| BundleValidationError::InvalidBundleJson)?;
        self.activate_bundle_at(bundle, verifier, now_epoch_s, explicit_user_approval)
    }

    /// Rolls back to the previous verified bundle ONLY when `previous` exists (`rolled_back = true`).
    /// When `previous` is `None`, keeps the current `active` bundle untouched and returns `rolled_back = false`.
    /// Use `reset_to_embedded()` to explicitly clear to embedded SDK defaults.
    pub fn rollback(&mut self) -> RollbackResult {
        if self.previous.is_none() {
            return RollbackResult {
                rolled_back: false,
                active_version: self.active.as_ref().map(|b| b.version.clone()),
                using_embedded_fallback: self.active.is_none(),
            };
        }
        self.active = self.previous.take();
        self.consecutive_failures = 0;
        if self.active.is_some() {
            self.circuit_breaker_tripped = false;
        }
        RollbackResult {
            rolled_back: true,
            active_version: self.active.as_ref().map(|b| b.version.clone()),
            using_embedded_fallback: self.active.is_none(),
        }
    }

    /// Disables remote updates and immediately clears any active/previous runtime overrides.
    /// Preserves `high_water_version`, quarantine list, and `last_published_at_epoch_s` to prevent replay.
    pub fn disable_and_clear(&mut self) {
        self.consent = ResourceConsent::Disabled;
        self.active = None;
        self.previous = None;
        self.consecutive_failures = 0;
        self.circuit_breaker_tripped = false;
    }

    /// Resets directly to embedded offline defaults and clears the circuit breaker.
    pub fn reset_to_embedded(&mut self) {
        self.active = None;
        self.previous = None;
        self.consecutive_failures = 0;
        self.circuit_breaker_tripped = false;
    }

    /// Explicitly resets the circuit breaker after an incident has been resolved.
    pub fn reset_circuit_breaker(&mut self) {
        self.consecutive_failures = 0;
        self.circuit_breaker_tripped = false;
    }

    /// Explicitly clears all quarantined bundle versions.
    pub fn clear_quarantine(&mut self) {
        self.quarantined_versions.clear();
    }

    /// Explicitly removes a single `(bundle_id, version)` from quarantine.
    pub fn unquarantine_version(&mut self, bundle_id: &str, version: &str) {
        self.quarantined_versions
            .retain(|(id, ver)| !(id == bundle_id && ver == version));
    }

    /// Reports a render/application failure while a runtime bundle is active.
    /// Automatically rolls back and quarantines the failing version once the threshold is reached.
    /// Only trips `circuit_breaker_tripped` when no healthy previous bundle remains (embedded fallback).
    pub fn report_render_failure(&mut self) -> bool {
        if self.active.is_none() {
            return false;
        }
        self.consecutive_failures = self.consecutive_failures.saturating_add(1);
        if self.consecutive_failures >= self.max_failures_before_rollback.max(1) {
            if let Some(bad) = &self.active {
                let entry = (bad.bundle_id.clone(), bad.version.clone());
                if !self.quarantined_versions.contains(&entry) {
                    self.quarantined_versions.push(entry);
                }
            }
            if self.previous.is_some() {
                let res = self.rollback();
                if res.using_embedded_fallback {
                    self.circuit_breaker_tripped = true;
                }
            } else {
                // No healthy previous bundle: drop to embedded defaults and trip circuit breaker.
                self.active = None;
                self.consecutive_failures = 0;
                self.circuit_breaker_tripped = true;
            }
            return true;
        }
        false
    }

    /// Serializes persistent state (consent, channel, active/previous bundles, quarantine, circuit breaker)
    /// to RFC 8259 JSON so host platforms can store it in `localStorage` / `SharedPreferences` / `UserDefaults`.
    pub fn export_state_json(&self) -> String {
        let mut s = String::from("{");
        s.push_str(&format!("\"state_version\":1,"));
        s.push_str(&format!(
            "\"consent\":{},",
            escape_json_str(self.consent.as_str())
        ));
        s.push_str(&format!(
            "\"channel\":{},",
            escape_json_str(self.channel.as_str())
        ));
        s.push_str(&format!(
            "\"circuit_breaker_tripped\":{},",
            self.circuit_breaker_tripped
        ));
        match &self.high_water_version {
            Some(v) => s.push_str(&format!("\"high_water_version\":{},", escape_json_str(v))),
            None => s.push_str("\"high_water_version\":null,"),
        }
        s.push_str(&format!(
            "\"last_published_at_epoch_s\":{},",
            self.last_published_at_epoch_s
        ));
        match &self.active {
            Some(b) => s.push_str(&format!("\"active\":{},", b.to_json())),
            None => s.push_str("\"active\":null,"),
        }
        match &self.previous {
            Some(b) => s.push_str(&format!("\"previous\":{},", b.to_json())),
            None => s.push_str("\"previous\":null,"),
        }
        s.push_str("\"quarantined_versions\":[");
        for (i, (id, ver)) in self.quarantined_versions.iter().enumerate() {
            if i > 0 {
                s.push(',');
            }
            s.push('[');
            s.push_str(&escape_json_str(id));
            s.push(',');
            s.push_str(&escape_json_str(ver));
            s.push(']');
        }
        s.push_str("]}");
        s
    }

    /// Restores persistent state from `export_state_json()` with monotonic watermark & quarantine merging.
    /// Fail-closed: never activates persisted `active`/`previous` bundles without cryptographic verification.
    /// Use `import_state_json_verified` when a verifier is available.
    /// Consent/channel merge semantics are identical to `import_state_json_verified`.
    pub fn import_state_json(&mut self, raw: &str) -> Result<(), BundleParseError> {
        self.import_state_json_verified(raw, None, self.current_epoch_s)
    }

    /// Restores persistent state and cryptographically re-verifies any persisted `active`/`previous` bundles
    /// (sha256, signature, schema, expiration, SDK compatibility, and quarantine) before restoring them.
    /// Any tampered, unsigned (when fail-closed), expired, or incompatible bundle is safely dropped (`previous`
    /// is verified by the exact same predicate as `active`, so a bad `previous` never affects a valid `active`).
    ///
    /// Merge semantics:
    /// - `high_water_version` is the SemVer maximum of the current value and a valid snapshot value
    ///   (missing/null/unparseable snapshot values preserve the current in-memory high-water mark).
    /// - `last_published_at_epoch_s` is monotonic non-decreasing: `max(current, snapshot, active.published_at)`.
    /// - `quarantined_versions` is the union of current and snapshot entries (current entries are never cleared).
    /// - `consent` / `channel`: when the manager already holds an in-memory bundle (`active` or `previous` is
    ///   `Some`, i.e. running state rather than cold-start restore), current `consent` and `channel` are kept
    ///   unchanged. On a cold-start restore (`active` and `previous` both `None`), snapshot preferences may be
    ///   restored — EXCEPT that a `Disabled` current `consent` is NEVER promoted to `NotifyOnly` or
    ///   `AutoApplyCompatible` by importing a snapshot (explicit `set_consent` / user action is required).
    pub fn import_state_json_verified(
        &mut self,
        raw: &str,
        verifier: Option<&dyn SignatureVerifier>,
        now_epoch_s: Option<u64>,
    ) -> Result<(), BundleParseError> {
        let root = JsonParser::new(raw).parse_root()?;
        let obj = root.as_object().ok_or(BundleParseError::InvalidJson)?;

        let cold_start_restore = self.active.is_none() && self.previous.is_none();
        let snapshot_consent = match obj_get(obj, "consent") {
            Some(v) => {
                let s = v.as_str().ok_or(BundleParseError::InvalidField("consent"))?;
                ResourceConsent::from_str(s).ok_or(BundleParseError::InvalidField("consent"))?
            }
            None => self.consent,
        };
        let next_consent = if self.consent == ResourceConsent::Disabled {
            ResourceConsent::Disabled
        } else if cold_start_restore {
            snapshot_consent
        } else {
            self.consent
        };
        let snapshot_channel = match obj_get(obj, "channel") {
            Some(v) => {
                let s = v.as_str().ok_or(BundleParseError::InvalidField("channel"))?;
                RolloutChannel::from_str(s).ok_or(BundleParseError::InvalidField("channel"))?
            }
            None => self.channel,
        };
        let next_channel = if cold_start_restore {
            snapshot_channel
        } else {
            self.channel
        };
        let next_cb = match obj_get(obj, "circuit_breaker_tripped") {
            Some(JsonValue::Bool(b)) => *b,
            Some(_) => return Err(BundleParseError::InvalidField("circuit_breaker_tripped")),
            None => self.circuit_breaker_tripped,
        };
        let snapshot_hw = match obj_get(obj, "high_water_version") {
            Some(JsonValue::Str(s)) if SemVer::parse(s).is_some() => Some(s.clone()),
            _ => None,
        };
        let next_hw = match (
            self.high_water_version.as_ref().and_then(|s| SemVer::parse(s)),
            snapshot_hw.as_ref().and_then(|s| SemVer::parse(s)),
        ) {
            (Some(cur), Some(snap)) => {
                if cur >= snap {
                    self.high_water_version.clone()
                } else {
                    snapshot_hw.clone()
                }
            }
            (Some(_), None) => self.high_water_version.clone(),
            (None, Some(_)) => snapshot_hw.clone(),
            (None, None) => None,
        };
        let next_last_published = match obj_get(obj, "last_published_at_epoch_s") {
            None => 0,
            Some(v) => v
                .as_u64()
                .ok_or(BundleParseError::InvalidField("last_published_at_epoch_s"))?,
        }
        .max(self.last_published_at_epoch_s);
        let mut merged_quarantine = self.quarantined_versions.clone();
        for entry in parse_string_pairs(obj_get(obj, "quarantined_versions"), "quarantined_versions")? {
            if !merged_quarantine.contains(&entry) {
                merged_quarantine.push(entry);
            }
        }
        let parsed_active = match obj_get(obj, "active") {
            None | Some(JsonValue::Null) => None,
            Some(v) => Some(RuntimeResourceBundle::from_json_value(v)?),
        };
        let parsed_previous = match obj_get(obj, "previous") {
            None | Some(JsonValue::Null) => None,
            Some(v) => Some(RuntimeResourceBundle::from_json_value(v)?),
        };

        let verify_persisted = |b: &RuntimeResourceBundle| -> bool {
            if next_consent == ResourceConsent::Disabled {
                return false;
            }
            if b.schema_version != RUNTIME_RESOURCE_SCHEMA_VERSION
                || b.bundle_id.trim().is_empty()
                || b.rollout_percent > 100
                || SemVer::parse(&b.version).is_none()
                || !b.optics_overrides.iter().all(|(_, v)| is_canonical_float_safe(*v))
                || b.tier_overrides.iter().any(|t| {
                    [t.light_alpha, t.dark_alpha, t.blur, t.saturate]
                        .into_iter()
                        .flatten()
                        .any(|v| !is_canonical_float_safe(v))
                })
                || has_duplicate_tier_surfaces(&b.tier_overrides)
            {
                return false;
            }
            if let (Some(now), Some(exp)) = (now_epoch_s, b.expires_at_epoch_s) {
                if now > exp {
                    return false;
                }
            }
            if !is_sdk_compatible(&self.sdk_version, &b.min_sdk_version, b.max_sdk_version.as_deref()) {
                return false;
            }
            if merged_quarantine
                .iter()
                .any(|(id, ver)| id == &b.bundle_id && ver == &b.version)
            {
                return false;
            }
            let payload = b.canonical_payload();
            let computed = sha256_hex(payload.as_bytes());
            if !constant_time_eq_ignore_ascii_case(&computed, &b.sha256) {
                return false;
            }
            match verifier {
                Some(v) => {
                    !b.signature_alg.trim().is_empty()
                        && !b.signature_alg.eq_ignore_ascii_case("none")
                        && v.verify(
                            &b.signature_alg,
                            b.key_id.as_deref(),
                            payload.as_bytes(),
                            &b.signature,
                        )
                }
                None => self.allow_unsigned_for_testing,
            }
        };

        let verified_active = parsed_active.filter(|b| !next_cb && verify_persisted(b));
        let verified_previous = parsed_previous.filter(|b| verify_persisted(b));

        self.consent = next_consent;
        self.channel = next_channel;
        self.circuit_breaker_tripped = next_cb;
        self.quarantined_versions = merged_quarantine;
        self.high_water_version = next_hw;
        self.last_published_at_epoch_s = next_last_published.max(
            verified_active
                .as_ref()
                .map(|b| b.published_at_epoch_s)
                .unwrap_or(0),
        );
        self.active = verified_active;
        self.previous = verified_previous;
        self.consecutive_failures = 0;
        Ok(())
    }

    /// Resolves an icon SVG fragment or `d` path strictly from the active runtime bundle.
    /// Returns `None` if no runtime override exists or if the fragment fails safety checks.
    pub fn resolve_custom_icon(&self, key: &str) -> Option<String> {
        let bundle = self.active.as_ref()?;
        let (_, raw) = bundle.custom_icons.iter().find(|(k, _)| k == key)?;
        if is_safe_svg_fragment(raw) {
            Some(raw.clone())
        } else {
            None
        }
    }

    /// Resolves an icon SVG `d` path, checking active runtime bundle custom icons before built-in icons.
    pub fn resolve_icon(&self, key: &str) -> Option<String> {
        if let Some(custom) = self.resolve_custom_icon(key) {
            return Some(custom);
        }
        icon_path(key).map(|s| s.to_string())
    }

    /// Applies any active runtime optics overrides on top of `base`, clamped to safe optical bounds.
    pub fn resolve_optics(&self, mut base: GlassOptics) -> GlassOptics {
        if let Some(bundle) = &self.active {
            for (k, v) in &bundle.optics_overrides {
                if !v.is_finite() {
                    continue;
                }
                match k.as_str() {
                    "band" => base.band = *v,
                    "amount" => base.amount = *v,
                    "depth" => base.depth = *v,
                    "dispersion" => base.dispersion = *v,
                    "vibrancy" => base.vibrancy = *v,
                    "coating" => base.coating = *v,
                    "stroke_half" | "strokeHalf" => base.stroke_half = *v,
                    "stroke_feather" | "strokeFeather" => base.stroke_feather = *v,
                    "stroke_alpha" | "strokeAlpha" => base.stroke_alpha = *v,
                    "bloom" => base.bloom = *v,
                    "falloff" => base.falloff = *v,
                    "light" => base.light = *v,
                    "blur_k" | "blurK" => base.blur_k = *v,
                    "sheen" => base.sheen = *v,
                    "sheen_depth" | "sheenDepth" => base.sheen_depth = *v,
                    "corner_gap" | "cornerGap" => base.corner_gap = *v,
                    "dark_width" | "darkWidth" => base.dark_width = *v,
                    "dark_alpha" | "darkAlpha" => base.dark_alpha = *v,
                    "hl_bottom" | "hlBottom" => base.hl_bottom = *v,
                    "corner_k" | "cornerK" => base.corner_k = *v,
                    _ => {}
                }
            }
        }
        base.normalized()
    }

    /// Applies any active runtime tier override for `surface`, clamped to safe ranges.
    pub fn resolve_tier(&self, surface: SurfaceKind) -> GlassTierSpec {
        let mut spec = surface.tier();
        if let Some(bundle) = &self.active {
            if let Some(ov) = bundle.tier_overrides.iter().find(|t| t.surface == surface) {
                if let Some(v) = ov.light_alpha {
                    if v.is_finite() {
                        spec.light_alpha = v.clamp(0.0, 1.0);
                    }
                }
                if let Some(v) = ov.dark_alpha {
                    if v.is_finite() {
                        spec.dark_alpha = v.clamp(0.0, 1.0);
                    }
                }
                if let Some(v) = ov.blur {
                    if v.is_finite() {
                        spec.blur = v.clamp(0.0, 64.0);
                    }
                }
                if let Some(v) = ov.saturate {
                    if v.is_finite() {
                        spec.saturate = v.clamp(0.5, 3.0);
                    }
                }
            }
        }
        spec
    }

    /// Generates a safe, deterministic CSS custom-property override sheet for Windows/Web hosts.
    ///
    /// Only emits CSS custom properties that are actually consumed via `var()` in `控件/css/src`:
    /// - `accent_default` -> `--accent` (and `--accent-rgb: R G B` when given as `#rrggbb`)
    /// - semantic color tokens (`textPrimary` -> `--text-primary`, etc.)
    /// - optics consumed by CSS: `blur_k` -> `--glass-blur-k` (unitless multiplier), `vibrancy` ->
    ///   `--lg-vibrancy` (unitless factor, CSS multiplies by `100%`), `coating` -> `--lg-coating`
    ///   (unitless ratio), `stroke_alpha` -> `--lg-stroke-alpha`, `bloom` -> `--lg-bloom`,
    ///   `hl_bottom` -> `--hl-bottom`, `dark_alpha` -> `--lg-dark-alpha`.
    /// - tier blur for dedicated CSS material surfaces (`--m-chrome-blur`, `--m-panel-blur`,
    ///   `--m-dock-blur`, `--m-popover-blur` for menu, `--m-sheet-blur`, all in `px`) and chrome
    ///   `saturate` -> `--m-chrome-sat` (percentage for `saturate(var(--m-chrome-sat))`).
    ///
    /// Optical parameters consumed by the pre-baked SVG displacement map or native material pipeline
    /// (`band`, `amount`, `depth`, `dispersion`, `sheen`, `corner_k`, etc.) and per-tier alpha values
    /// (whose `--m-*-a` declarations are not referenced via `var()`) are applied natively through
    /// `resolve_optics()` / `resolve_tier()` and are intentionally NOT emitted as fake CSS variables.
    pub fn to_css_override_stylesheet(&self) -> String {
        let Some(bundle) = &self.active else {
            return String::new();
        };

        let mut root_decls = Vec::new();
        let mut dark_decls = Vec::new();

        if let Some(accent) = &bundle.accent_default {
            if is_safe_css_value(accent) {
                root_decls.push(format!("  --accent: {accent};"));
            }
            if let Some((r, g, b)) = hex_rgb_channels(accent) {
                root_decls.push(format!("  --accent-rgb: {r} {g} {b};"));
            }
        }

        for (k, v) in &bundle.light_color_overrides {
            if let Some(var) = semantic_color_to_css_var(k) {
                if is_safe_css_value(v) {
                    root_decls.push(format!("  {var}: {v};"));
                }
            }
        }

        for (k, v) in &bundle.dark_color_overrides {
            if let Some(var) = semantic_color_to_css_var(k) {
                if is_safe_css_value(v) {
                    dark_decls.push(format!("  {var}: {v};"));
                }
            }
        }

        for (k, v) in &bundle.optics_overrides {
            if !is_canonical_float_safe(*v) {
                continue;
            }
            let var = match k.as_str() {
                "blur_k" | "blurK" => Some("--glass-blur-k"),
                "vibrancy" => Some("--lg-vibrancy"),
                "coating" => Some("--lg-coating"),
                "stroke_alpha" | "strokeAlpha" => Some("--lg-stroke-alpha"),
                "bloom" => Some("--lg-bloom"),
                "hl_bottom" | "hlBottom" => Some("--hl-bottom"),
                "dark_alpha" | "darkAlpha" => Some("--lg-dark-alpha"),
                _ => None,
            };
            if let Some(var) = var {
                root_decls.push(format!("  {var}: {v:.4};"));
            }
        }

        for t in &bundle.tier_overrides {
            if let Some(blur) = t.blur.filter(|v| is_canonical_float_safe(*v)) {
                let blur_var = match t.surface {
                    SurfaceKind::Chrome => Some("--m-chrome-blur"),
                    SurfaceKind::Panel => Some("--m-panel-blur"),
                    SurfaceKind::Dock => Some("--m-dock-blur"),
                    SurfaceKind::Menu => Some("--m-popover-blur"),
                    SurfaceKind::Sheet => Some("--m-sheet-blur"),
                    SurfaceKind::Capsule | SurfaceKind::Toast | SurfaceKind::Thumb => None,
                };
                if let Some(var) = blur_var {
                    root_decls.push(format!("  {var}: {:.2}px;", blur.clamp(0.0, 64.0)));
                }
            }
            if t.surface == SurfaceKind::Chrome {
                if let Some(sat) = t.saturate.filter(|v| is_canonical_float_safe(*v)) {
                    root_decls.push(format!(
                        "  --m-chrome-sat: {:.2}%;",
                        sat.clamp(0.5, 3.0) * 100.0
                    ));
                }
            }
        }

        for (k, v) in &bundle.css_var_overrides {
            if is_safe_css_var_name(k) && is_safe_css_value(v) {
                root_decls.push(format!("  {k}: {v};"));
            }
        }

        // Deduplicate per-selector CSS custom properties (last value wins, stable position) so
        // `accent_default` and explicit color overrides never emit conflicting duplicate lines.
        fn dedup_decls(decls: Vec<String>) -> Vec<String> {
            let mut out: Vec<String> = Vec::with_capacity(decls.len());
            for d in decls {
                let key = d.split(':').next().unwrap_or(&d).trim().to_string();
                if let Some(slot) = out
                    .iter_mut()
                    .find(|line| line.split(':').next().unwrap_or(line).trim() == key)
                {
                    *slot = d;
                } else {
                    out.push(d);
                }
            }
            out
        }
        let root_decls = dedup_decls(root_decls);
        let dark_decls = dedup_decls(dark_decls);

        let mut css = String::new();
        if !root_decls.is_empty() {
            css.push_str(":root {\n");
            for d in root_decls {
                css.push_str(&d);
                css.push('\n');
            }
            css.push_str("}\n");
        }
        if !dark_decls.is_empty() {
            css.push_str(":root[data-theme=\"dark\"] {\n");
            for d in dark_decls {
                css.push_str(&d);
                css.push('\n');
            }
            css.push_str("}\n");
        }
        css
    }
}

pub fn is_safe_css_var_name(name: &str) -> bool {
    name.starts_with("--")
        && name.len() > 2
        && name
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
}

/// Hardened CSS value sanitizer: blocks backslash escapes (`\75rl(`), `url(`, `image-set(`,
/// `@import`, `expression(`, `javascript:`, `vbscript:`, `behavior:`, `-moz-binding`, comments, and tag/block delimiters.
pub fn is_safe_css_value(val: &str) -> bool {
    let trimmed = val.trim();
    if trimmed.is_empty() {
        return false;
    }
    if trimmed.bytes().any(|b| {
        matches!(
            b,
            b';' | b'{' | b'}' | b'<' | b'>' | b'\\' | b'\r' | b'\n' | b'\0'
        )
    }) {
        return false;
    }
    let lower = trimmed.to_ascii_lowercase();
    // Strip ASCII whitespace for function/scheme token checks so `url (...)` or `javascript :`
    // obfuscation cannot bypass substring checks, while leaving normal spaced values untouched.
    let compact: String = lower.chars().filter(|c| !c.is_ascii_whitespace()).collect();
    !lower.contains("/*")
        && !lower.contains("*/")
        && !compact.contains("url(")
        && !compact.contains("image-set(")
        && !compact.contains("@import")
        && !compact.contains("expression(")
        && !compact.contains("javascript:")
        && !compact.contains("vbscript:")
        && !compact.contains("behavior:")
        && !lower.contains("-moz-binding")
}

/// Strict cross-platform SVG icon fragment sanitizer (`spec/svg-safety-vectors.json`).
///
/// Subset grammar shared by Rust, Kotlin, Swift, and Node:
/// - Trimmed input must be non-empty and `<= 16_384` chars (all valid inputs are pure ASCII).
/// - Bare SVG path `d` strings (not starting with `<`) allow only SVG path commands, digits, and separators.
/// - Markup consists ONLY of exact-lowercase, self-closing `<tag .../>` elements from the parser intersection
///   `path, circle, rect, line, polyline, polygon` (NO `ellipse`, `g`, `svg`, `use`, closing tags, comments,
///   CDATA, declarations, entities `&`, or stray text outside tags — only ASCII whitespace between tags).
/// - Attributes are exact lowercase, non-duplicate, per-tag + common presentation allowlist, formatted
///   strictly as `name="value"` (no whitespace around `=`, double quotes only, non-empty values).
/// - Attribute values contain only printable ASCII excluding `< > ' & \ ; ( ) { }` and forbid case-insensitive
///   substrings `url`, `expression`, `javascript`, `vbscript`, `data:`, `behavior`, `@`.
pub fn is_safe_svg_fragment(raw: &str) -> bool {
    const SVG_TAGS: &[&str] = &["path", "circle", "rect", "line", "polyline", "polygon"];
    const COMMON_ATTRS: &[&str] = &[
        "fill",
        "stroke",
        "stroke-width",
        "stroke-linecap",
        "stroke-linejoin",
        "opacity",
        "fill-opacity",
        "stroke-opacity",
    ];
    fn geometry_attrs(tag: &str) -> Option<&'static [&'static str]> {
        match tag {
            "path" => Some(&["d"]),
            "circle" => Some(&["cx", "cy", "r"]),
            "rect" => Some(&["x", "y", "width", "height", "rx", "ry"]),
            "line" => Some(&["x1", "y1", "x2", "y2"]),
            "polyline" | "polygon" => Some(&["points"]),
            _ => None,
        }
    }

    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > MAX_SVG_FRAGMENT_LEN {
        return false;
    }
    if !trimmed.starts_with('<') {
        return trimmed.bytes().all(|b| {
            matches!(
                b,
                b'M' | b'm'
                    | b'L' | b'l'
                    | b'H' | b'h'
                    | b'V' | b'v'
                    | b'C' | b'c'
                    | b'S' | b's'
                    | b'Q' | b'q'
                    | b'T' | b't'
                    | b'A' | b'a'
                    | b'Z' | b'z'
                    | b'0'..=b'9'
                    | b' ' | b'\t' | b'\n' | b'\r'
                    | b'.' | b',' | b'+' | b'-'
                    | b'e' | b'E'
            )
        });
    }

    let bytes = trimmed.as_bytes();
    if bytes.iter().any(|b| *b == b'&') {
        return false;
    }

    let mut i = 0;
    let mut seen_tag = false;
    while i < bytes.len() {
        if bytes[i] != b'<' {
            if matches!(bytes[i], b' ' | b'\t' | b'\n' | b'\r') {
                i += 1;
                continue;
            }
            return false;
        }
        seen_tag = true;
        let mut j = i + 1;
        if j >= bytes.len() || matches!(bytes[j], b'/' | b'!' | b'?') {
            return false;
        }
        let name_start = j;
        while j < bytes.len() && (bytes[j].is_ascii_alphanumeric() || bytes[j] == b'-') {
            j += 1;
        }
        let tag_name = &trimmed[name_start..j];
        if !SVG_TAGS.contains(&tag_name) {
            return false;
        }
        let geom = geometry_attrs(tag_name).unwrap_or(&[]);
        let mut seen_attrs: Vec<&str> = Vec::new();
        loop {
            while j < bytes.len() && matches!(bytes[j], b' ' | b'\t' | b'\n' | b'\r') {
                j += 1;
            }
            if j >= bytes.len() {
                return false;
            }
            if bytes[j] == b'/' {
                if j + 1 >= bytes.len() || bytes[j + 1] != b'>' {
                    return false;
                }
                j += 2;
                break;
            }
            // Non-self-closing '>' is rejected here as attr_start == j -> empty attr_name.
            let attr_start = j;
            while j < bytes.len() && (bytes[j].is_ascii_alphanumeric() || bytes[j] == b'-') {
                j += 1;
            }
            let attr_name = &trimmed[attr_start..j];
            if attr_name.is_empty()
                || !(COMMON_ATTRS.contains(&attr_name) || geom.contains(&attr_name))
                || seen_attrs.contains(&attr_name)
            {
                return false;
            }
            seen_attrs.push(attr_name);
            if j >= bytes.len() || bytes[j] != b'=' {
                return false;
            }
            j += 1;
            if j >= bytes.len() || bytes[j] != b'"' {
                return false;
            }
            j += 1;
            let val_start = j;
            while j < bytes.len() && bytes[j] != b'"' {
                let b = bytes[j];
                if !(0x20..=0x7e).contains(&b)
                    || matches!(
                        b,
                        b'<' | b'>' | b'\'' | b'&' | b'\\' | b';' | b'(' | b')' | b'{' | b'}'
                    )
                {
                    return false;
                }
                j += 1;
            }
            if j >= bytes.len() || j == val_start {
                return false;
            }
            let val_lower = trimmed[val_start..j].to_ascii_lowercase();
            for bad in [
                "url",
                "expression",
                "javascript",
                "vbscript",
                "data:",
                "behavior",
                "@",
            ] {
                if val_lower.contains(bad) {
                    return false;
                }
            }
            j += 1; // closing double quote
        }
        i = j;
    }
    seen_tag
}

fn has_duplicate_keys<T>(pairs: &[(String, T)]) -> bool {
    let mut seen = HashSet::with_capacity(pairs.len());
    pairs.iter().any(|(k, _)| !seen.insert(k.as_str()))
}

fn has_duplicate_tier_surfaces(tiers: &[TierOverride]) -> bool {
    let mut seen = HashSet::with_capacity(tiers.len());
    tiers.iter().any(|t| !seen.insert(t.surface.as_str()))
}

fn hex_rgb_channels(color: &str) -> Option<(u8, u8, u8)> {
    let s = color.trim();
    let hex = s.strip_prefix('#')?;
    if hex.len() != 6 || !hex.bytes().all(|b| b.is_ascii_hexdigit()) {
        return None;
    }
    let r = u8::from_str_radix(&hex[0..2], 16).ok()?;
    let g = u8::from_str_radix(&hex[2..4], 16).ok()?;
    let b = u8::from_str_radix(&hex[4..6], 16).ok()?;
    Some((r, g, b))
}

fn semantic_color_to_css_var(key: &str) -> Option<&'static str> {
    match key {
        "scrim" => Some("--scrim"),
        "surfaceWindow" | "surface_window" => Some("--surface-window"),
        "surfaceContent" | "surface_content" => Some("--surface-content"),
        "surfaceElevated" | "surface_elevated" => Some("--surface-elevated"),
        "surfaceSunken" | "surface_sunken" => Some("--surface-sunken"),
        "surfaceCard" | "surface_card" => Some("--surface-card"),
        "surfaceCardHover" | "surface_card_hover" => Some("--surface-card-hover"),
        "surfaceWell" | "surface_well" => Some("--surface-well"),
        "surfaceControl" | "surface_control" => Some("--surface-control"),
        "surfaceControlHover" | "surface_control_hover" => Some("--surface-control-hover"),
        "surfaceControlActive" | "surface_control_active" => Some("--surface-control-active"),
        "surfaceControlSolid" | "surface_control_solid" => Some("--surface-control-solid"),
        "surfaceSelection" | "surface_selection" => Some("--surface-selection"),
        "surfaceSelectionStrong" | "surface_selection_strong" => Some("--surface-selection-strong"),
        "surfaceHover" | "surface_hover" => Some("--surface-hover"),
        "surfaceNavSelected" | "surface_nav_selected" => Some("--surface-nav-selected"),
        "surfaceNavCard" | "surface_nav_card" => Some("--surface-nav-card"),
        "surfaceNavCardHover" | "surface_nav_card_hover" => Some("--surface-nav-card-hover"),
        "navRing" | "nav_ring" => Some("--nav-ring"),
        "textPrimary" | "text_primary" => Some("--text-primary"),
        "textSecondary" | "text_secondary" => Some("--text-secondary"),
        "textTertiary" | "text_tertiary" => Some("--text-tertiary"),
        "textQuaternary" | "text_quaternary" => Some("--text-quaternary"),
        "textOnAccent" | "text_on_accent" => Some("--text-on-accent"),
        "textGlass1" | "text_glass_1" => Some("--text-glass-1"),
        "textGlass2" | "text_glass_2" => Some("--text-glass-2"),
        "textGlass3" | "text_glass_3" => Some("--text-glass-3"),
        "textGlass4" | "text_glass_4" => Some("--text-glass-4"),
        "line" => Some("--line"),
        "lineSoft" | "line_soft" => Some("--line-soft"),
        "lineStrong" | "line_strong" => Some("--line-strong"),
        "lineHighlight" | "line_highlight" => Some("--line-highlight"),
        "accent" => Some("--accent"),
        "accentHover" | "accent_hover" => Some("--accent-hover"),
        "accentSoft" | "accent_soft" => Some("--accent-soft"),
        "accentRing" | "accent_ring" => Some("--accent-ring"),
        "danger" => Some("--danger"),
        "dangerSoft" | "danger_soft" => Some("--danger-soft"),
        "warning" => Some("--warning"),
        "success" => Some("--success"),
        _ => None,
    }
}

/* ==========================================================================
   Zero-Dependency Strict RFC 8259 JSON Deserializer (Exact u64/i64, No Duplicate Keys)
   ========================================================================== */

const MAX_JSON_DEPTH: usize = 32;
const MAX_JSON_BYTES: usize = 2 * 1024 * 1024;

#[allow(dead_code)]
#[derive(Debug, Clone)]
enum JsonValue {
    Null,
    Bool(bool),
    Uint(u64),
    Int(i64),
    Float(f64),
    Str(String),
    Array(Vec<JsonValue>),
    Object(Vec<(String, JsonValue)>),
}

impl JsonValue {
    fn as_object(&self) -> Option<&[(String, JsonValue)]> {
        match self {
            Self::Object(entries) => Some(entries),
            _ => None,
        }
    }

    fn as_str(&self) -> Option<&str> {
        match self {
            Self::Str(s) => Some(s),
            _ => None,
        }
    }

    fn as_f64(&self) -> Option<f64> {
        match self {
            Self::Uint(n) => Some(*n as f64),
            Self::Int(n) => Some(*n as f64),
            Self::Float(n) if n.is_finite() => Some(*n),
            _ => None,
        }
    }

    fn as_u64(&self) -> Option<u64> {
        match self {
            Self::Uint(n) => Some(*n),
            Self::Int(n) if *n >= 0 => Some(*n as u64),
            _ => None,
        }
    }

    fn is_null(&self) -> bool {
        matches!(self, Self::Null)
    }
}

struct JsonParser<'a> {
    bytes: &'a [u8],
    pos: usize,
}

impl<'a> JsonParser<'a> {
    fn new(src: &'a str) -> Self {
        Self {
            bytes: src.as_bytes(),
            pos: 0,
        }
    }

    fn skip_ws(&mut self) {
        while self.pos < self.bytes.len() {
            match self.bytes[self.pos] {
                b' ' | b'\t' | b'\r' | b'\n' => self.pos += 1,
                _ => break,
            }
        }
    }

    fn peek(&self) -> Option<u8> {
        self.bytes.get(self.pos).copied()
    }

    fn parse_root(&mut self) -> Result<JsonValue, BundleParseError> {
        if self.bytes.len() > MAX_JSON_BYTES {
            return Err(BundleParseError::InvalidJson);
        }
        self.skip_ws();
        let val = self.parse_value(0)?;
        self.skip_ws();
        if self.pos != self.bytes.len() {
            return Err(BundleParseError::InvalidJson);
        }
        Ok(val)
    }

    fn parse_value(&mut self, depth: usize) -> Result<JsonValue, BundleParseError> {
        if depth > MAX_JSON_DEPTH {
            return Err(BundleParseError::InvalidJson);
        }
        self.skip_ws();
        match self.peek() {
            Some(b'{') => self.parse_object(depth + 1),
            Some(b'[') => self.parse_array(depth + 1),
            Some(b'"') => self.parse_string().map(JsonValue::Str),
            Some(b't') => self.expect_literal(b"true", JsonValue::Bool(true)),
            Some(b'f') => self.expect_literal(b"false", JsonValue::Bool(false)),
            Some(b'n') => self.expect_literal(b"null", JsonValue::Null),
            Some(b'-' | b'0'..=b'9') => self.parse_number(),
            _ => Err(BundleParseError::InvalidJson),
        }
    }

    fn expect_literal(&mut self, lit: &[u8], out: JsonValue) -> Result<JsonValue, BundleParseError> {
        if self.bytes[self.pos..].starts_with(lit) {
            self.pos += lit.len();
            Ok(out)
        } else {
            Err(BundleParseError::InvalidJson)
        }
    }

    fn parse_object(&mut self, depth: usize) -> Result<JsonValue, BundleParseError> {
        self.pos += 1; // '{'
        self.skip_ws();
        let mut entries: Vec<(String, JsonValue)> = Vec::new();
        let mut seen_keys: HashSet<String> = HashSet::new();
        if self.peek() == Some(b'}') {
            self.pos += 1;
            return Ok(JsonValue::Object(entries));
        }
        loop {
            self.skip_ws();
            if self.peek() != Some(b'"') {
                return Err(BundleParseError::InvalidJson);
            }
            let key = self.parse_string()?;
            if !seen_keys.insert(key.clone()) {
                return Err(BundleParseError::DuplicateKey);
            }
            self.skip_ws();
            if self.peek() != Some(b':') {
                return Err(BundleParseError::InvalidJson);
            }
            self.pos += 1;
            let val = self.parse_value(depth)?;
            entries.push((key, val));
            self.skip_ws();
            match self.peek() {
                Some(b',') => self.pos += 1,
                Some(b'}') => {
                    self.pos += 1;
                    return Ok(JsonValue::Object(entries));
                }
                _ => return Err(BundleParseError::InvalidJson),
            }
        }
    }

    fn parse_array(&mut self, depth: usize) -> Result<JsonValue, BundleParseError> {
        self.pos += 1; // '['
        self.skip_ws();
        let mut items = Vec::new();
        if self.peek() == Some(b']') {
            self.pos += 1;
            return Ok(JsonValue::Array(items));
        }
        loop {
            let val = self.parse_value(depth)?;
            items.push(val);
            self.skip_ws();
            match self.peek() {
                Some(b',') => self.pos += 1,
                Some(b']') => {
                    self.pos += 1;
                    return Ok(JsonValue::Array(items));
                }
                _ => return Err(BundleParseError::InvalidJson),
            }
        }
    }

    fn parse_string(&mut self) -> Result<String, BundleParseError> {
        self.pos += 1; // opening '"'
        let mut out = String::new();
        while self.pos < self.bytes.len() {
            let b = self.bytes[self.pos];
            match b {
                b'"' => {
                    self.pos += 1;
                    return Ok(out);
                }
                b'\\' => {
                    self.pos += 1;
                    let esc = *self.bytes.get(self.pos).ok_or(BundleParseError::InvalidJson)?;
                    self.pos += 1;
                    match esc {
                        b'"' => out.push('"'),
                        b'\\' => out.push('\\'),
                        b'/' => out.push('/'),
                        b'b' => out.push('\u{0008}'),
                        b'f' => out.push('\u{000C}'),
                        b'n' => out.push('\n'),
                        b'r' => out.push('\r'),
                        b't' => out.push('\t'),
                        b'u' => {
                            let code = self.parse_hex4()?;
                            if (0xD800..=0xDBFF).contains(&code) {
                                if !self.bytes[self.pos..].starts_with(b"\\u") {
                                    return Err(BundleParseError::InvalidJson);
                                }
                                self.pos += 2;
                                let low = self.parse_hex4()?;
                                if !(0xDC00..=0xDFFF).contains(&low) {
                                    return Err(BundleParseError::InvalidJson);
                                }
                                let combined = 0x10000
                                    + (((code as u32 - 0xD800) << 10) | (low as u32 - 0xDC00));
                                let ch = char::from_u32(combined)
                                    .ok_or(BundleParseError::InvalidJson)?;
                                out.push(ch);
                            } else {
                                let ch = char::from_u32(code as u32)
                                    .ok_or(BundleParseError::InvalidJson)?;
                                out.push(ch);
                            }
                        }
                        _ => return Err(BundleParseError::InvalidJson),
                    }
                }
                0x00..=0x1F => return Err(BundleParseError::InvalidJson),
                _ => {
                    let rest = std::str::from_utf8(&self.bytes[self.pos..])
                        .map_err(|_| BundleParseError::InvalidJson)?;
                    let ch = rest.chars().next().ok_or(BundleParseError::InvalidJson)?;
                    out.push(ch);
                    self.pos += ch.len_utf8();
                }
            }
        }
        Err(BundleParseError::InvalidJson)
    }

    fn parse_hex4(&mut self) -> Result<u16, BundleParseError> {
        if self.pos + 4 > self.bytes.len() {
            return Err(BundleParseError::InvalidJson);
        }
        let hex = std::str::from_utf8(&self.bytes[self.pos..self.pos + 4])
            .map_err(|_| BundleParseError::InvalidJson)?;
        self.pos += 4;
        u16::from_str_radix(hex, 16).map_err(|_| BundleParseError::InvalidJson)
    }

    fn parse_number(&mut self) -> Result<JsonValue, BundleParseError> {
        let start = self.pos;
        let is_neg = if self.peek() == Some(b'-') {
            self.pos += 1;
            true
        } else {
            false
        };
        let digits_start = self.pos;
        match self.peek() {
            Some(b'0') => {
                self.pos += 1;
                if matches!(self.peek(), Some(b'0'..=b'9')) {
                    return Err(BundleParseError::InvalidJson);
                }
            }
            Some(b'1'..=b'9') => {
                self.pos += 1;
                while matches!(self.peek(), Some(b'0'..=b'9')) {
                    self.pos += 1;
                }
            }
            _ => return Err(BundleParseError::InvalidJson),
        }
        if self.pos == digits_start {
            return Err(BundleParseError::InvalidJson);
        }
        let mut is_float = false;
        if self.peek() == Some(b'.') {
            is_float = true;
            self.pos += 1;
            let frac_start = self.pos;
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
            if self.pos == frac_start {
                return Err(BundleParseError::InvalidJson);
            }
        }
        if matches!(self.peek(), Some(b'e' | b'E')) {
            is_float = true;
            self.pos += 1;
            if matches!(self.peek(), Some(b'+' | b'-')) {
                self.pos += 1;
            }
            let exp_start = self.pos;
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
            if self.pos == exp_start {
                return Err(BundleParseError::InvalidJson);
            }
        }
        let raw = std::str::from_utf8(&self.bytes[start..self.pos])
            .map_err(|_| BundleParseError::InvalidJson)?;
        if !is_float {
            if !is_neg {
                if let Ok(u) = raw.parse::<u64>() {
                    return Ok(JsonValue::Uint(u));
                }
            } else if let Ok(i) = raw.parse::<i64>() {
                return Ok(JsonValue::Int(i));
            }
        }
        let num = raw
            .parse::<f64>()
            .map_err(|_| BundleParseError::InvalidJson)?;
        if !num.is_finite() {
            return Err(BundleParseError::InvalidJson);
        }
        Ok(JsonValue::Float(num))
    }
}

fn obj_get<'a>(entries: &'a [(String, JsonValue)], key: &str) -> Option<&'a JsonValue> {
    entries.iter().find(|(k, _)| k == key).map(|(_, v)| v)
}

fn parse_string_pairs(
    val: Option<&JsonValue>,
    field: &'static str,
) -> Result<Vec<(String, String)>, BundleParseError> {
    let Some(v) = val else {
        return Ok(Vec::new());
    };
    match v {
        JsonValue::Null => Ok(Vec::new()),
        JsonValue::Array(items) => {
            let mut out = Vec::with_capacity(items.len());
            let mut seen = HashSet::with_capacity(items.len());
            for item in items {
                let JsonValue::Array(pair) = item else {
                    return Err(BundleParseError::InvalidField(field));
                };
                if pair.len() != 2 {
                    return Err(BundleParseError::InvalidField(field));
                }
                let k = pair[0]
                    .as_str()
                    .ok_or(BundleParseError::InvalidField(field))?;
                if !seen.insert(k) {
                    return Err(BundleParseError::DuplicateKey);
                }
                let val = pair[1]
                    .as_str()
                    .ok_or(BundleParseError::InvalidField(field))?;
                out.push((k.to_string(), val.to_string()));
            }
            Ok(out)
        }
        JsonValue::Object(entries) => {
            let mut out = Vec::with_capacity(entries.len());
            for (k, v) in entries {
                let val = v.as_str().ok_or(BundleParseError::InvalidField(field))?;
                out.push((k.clone(), val.to_string()));
            }
            Ok(out)
        }
        _ => Err(BundleParseError::InvalidField(field)),
    }
}

fn parse_float_pairs(
    val: Option<&JsonValue>,
    field: &'static str,
) -> Result<Vec<(String, f64)>, BundleParseError> {
    let Some(v) = val else {
        return Ok(Vec::new());
    };
    match v {
        JsonValue::Null => Ok(Vec::new()),
        JsonValue::Array(items) => {
            let mut out = Vec::with_capacity(items.len());
            let mut seen = HashSet::with_capacity(items.len());
            for item in items {
                let JsonValue::Array(pair) = item else {
                    return Err(BundleParseError::InvalidField(field));
                };
                if pair.len() != 2 {
                    return Err(BundleParseError::InvalidField(field));
                }
                let k = pair[0]
                    .as_str()
                    .ok_or(BundleParseError::InvalidField(field))?;
                if !seen.insert(k) {
                    return Err(BundleParseError::DuplicateKey);
                }
                let num = pair[1]
                    .as_f64()
                    .filter(|n| is_canonical_float_safe(*n))
                    .ok_or(BundleParseError::InvalidField(field))?;
                out.push((k.to_string(), num));
            }
            Ok(out)
        }
        JsonValue::Object(entries) => {
            let mut out = Vec::with_capacity(entries.len());
            for (k, v) in entries {
                let num = v
                    .as_f64()
                    .filter(|n| is_canonical_float_safe(*n))
                    .ok_or(BundleParseError::InvalidField(field))?;
                out.push((k.clone(), num));
            }
            Ok(out)
        }
        _ => Err(BundleParseError::InvalidField(field)),
    }
}

fn parse_opt_f64(
    entries: &[(String, JsonValue)],
    key: &str,
    field: &'static str,
) -> Result<Option<f64>, BundleParseError> {
    match obj_get(entries, key) {
        None => Ok(None),
        Some(v) if v.is_null() => Ok(None),
        Some(v) => v
            .as_f64()
            .map(Some)
            .ok_or(BundleParseError::InvalidField(field)),
    }
}

impl RuntimeResourceBundle {
    /// Deserializes a `RuntimeResourceBundle` from JSON produced by `scripts/build-resource-bundle.mjs`.
    /// Rejects duplicate keys, unknown channels, and out-of-range `rollout_percent`.
    pub fn from_json(raw: &str) -> Result<Self, BundleParseError> {
        let root = JsonParser::new(raw).parse_root()?;
        Self::from_json_value(&root)
    }

    fn from_json_value(root: &JsonValue) -> Result<Self, BundleParseError> {
        let obj = root.as_object().ok_or(BundleParseError::InvalidJson)?;

        let schema_version = obj_get(obj, "schema_version")
            .and_then(|v| v.as_u64())
            .and_then(|n| u32::try_from(n).ok())
            .ok_or(BundleParseError::MissingField("schema_version"))?;
        let bundle_id = obj_get(obj, "bundle_id")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("bundle_id"))?
            .to_string();
        let version = obj_get(obj, "version")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("version"))?
            .to_string();
        let min_sdk_version = obj_get(obj, "min_sdk_version")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("min_sdk_version"))?
            .to_string();
        let max_sdk_version = match obj_get(obj, "max_sdk_version") {
            None => None,
            Some(v) if v.is_null() => None,
            Some(v) => Some(
                v.as_str()
                    .ok_or(BundleParseError::InvalidField("max_sdk_version"))?
                    .to_string(),
            ),
        };
        let channel = match obj_get(obj, "channel") {
            None => RolloutChannel::Stable,
            Some(v) => v
                .as_str()
                .and_then(RolloutChannel::from_str)
                .ok_or(BundleParseError::InvalidField("channel"))?,
        };
        let rollout_percent = match obj_get(obj, "rollout_percent") {
            None => 100,
            Some(v) => {
                let n = v
                    .as_u64()
                    .and_then(|n| u8::try_from(n).ok())
                    .ok_or(BundleParseError::InvalidField("rollout_percent"))?;
                if n > 100 {
                    return Err(BundleParseError::InvalidField("rollout_percent"));
                }
                n
            }
        };
        let published_at_epoch_s = match obj_get(obj, "published_at_epoch_s") {
            None => 0,
            Some(v) => v
                .as_u64()
                .ok_or(BundleParseError::InvalidField("published_at_epoch_s"))?,
        };
        let expires_at_epoch_s = match obj_get(obj, "expires_at_epoch_s") {
            None => None,
            Some(v) if v.is_null() => None,
            Some(v) => Some(
                v.as_u64()
                    .ok_or(BundleParseError::InvalidField("expires_at_epoch_s"))?,
            ),
        };
        let key_id = match obj_get(obj, "key_id") {
            None => None,
            Some(v) if v.is_null() => None,
            Some(v) => Some(
                v.as_str()
                    .ok_or(BundleParseError::InvalidField("key_id"))?
                    .to_string(),
            ),
        };
        let sha256 = obj_get(obj, "sha256")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("sha256"))?
            .to_string();
        let signature_alg = obj_get(obj, "signature_alg")
            .and_then(|v| v.as_str())
            .unwrap_or("none")
            .to_string();
        let signature = obj_get(obj, "signature")
            .and_then(|v| v.as_str())
            .unwrap_or("")
            .to_string();
        let accent_default = match obj_get(obj, "accent_default") {
            None => None,
            Some(v) if v.is_null() => None,
            Some(v) => Some(
                v.as_str()
                    .ok_or(BundleParseError::InvalidField("accent_default"))?
                    .to_string(),
            ),
        };

        let light_color_overrides =
            parse_string_pairs(obj_get(obj, "light_color_overrides"), "light_color_overrides")?;
        let dark_color_overrides =
            parse_string_pairs(obj_get(obj, "dark_color_overrides"), "dark_color_overrides")?;
        let optics_overrides =
            parse_float_pairs(obj_get(obj, "optics_overrides"), "optics_overrides")?;
        let custom_icons = parse_string_pairs(obj_get(obj, "custom_icons"), "custom_icons")?;
        let css_var_overrides =
            parse_string_pairs(obj_get(obj, "css_var_overrides"), "css_var_overrides")?;

        let mut tier_overrides = Vec::new();
        if let Some(tiers_val) = obj_get(obj, "tier_overrides") {
            if !tiers_val.is_null() {
                let JsonValue::Array(items) = tiers_val else {
                    return Err(BundleParseError::InvalidField("tier_overrides"));
                };
                let mut seen_surfaces = HashSet::with_capacity(items.len());
                for item in items {
                    let t_obj = item
                        .as_object()
                        .ok_or(BundleParseError::InvalidField("tier_overrides"))?;
                    let surface_raw = obj_get(t_obj, "surface")
                        .and_then(|v| v.as_str())
                        .ok_or(BundleParseError::InvalidField("tier_overrides"))?;
                    let surface = SurfaceKind::from_str(&surface_raw.to_ascii_lowercase())
                        .ok_or(BundleParseError::InvalidField("tier_overrides"))?;
                    if !seen_surfaces.insert(surface.as_str()) {
                        return Err(BundleParseError::DuplicateKey);
                    }
                    let parse_tier_float = |k: &str| -> Result<Option<f64>, BundleParseError> {
                        parse_opt_f64(t_obj, k, "tier_overrides").and_then(|opt| match opt {
                            Some(n) if !is_canonical_float_safe(n) => {
                                Err(BundleParseError::InvalidField("tier_overrides"))
                            }
                            other => Ok(other),
                        })
                    };
                    tier_overrides.push(TierOverride {
                        surface,
                        light_alpha: parse_tier_float("light_alpha")?,
                        dark_alpha: parse_tier_float("dark_alpha")?,
                        blur: parse_tier_float("blur")?,
                        saturate: parse_tier_float("saturate")?,
                    });
                }
            }
        }

        Ok(Self {
            schema_version,
            bundle_id,
            version,
            min_sdk_version,
            max_sdk_version,
            channel,
            rollout_percent,
            published_at_epoch_s,
            expires_at_epoch_s,
            key_id,
            sha256,
            signature_alg,
            signature,
            accent_default,
            light_color_overrides,
            dark_color_overrides,
            optics_overrides,
            tier_overrides,
            custom_icons,
            css_var_overrides,
        })
    }
}

/// Signed runtime channel manifest describing a downloadable bundle file (`spec/runtime-manifest-golden.json`).
/// Rollout bucketing uses `bundle_file` as the rollout key (`is_eligible_for_rollout(&bundle_file, ...)`).
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct RuntimeResourceManifest {
    pub schema_version: u32,
    pub generated_at_epoch_s: u64,
    pub channel: RolloutChannel,
    pub key_id: String,
    pub bundle_file: String,
    pub bundle_file_sha256: String,
    pub bundle_sha256: String,
    pub version: String,
    pub min_sdk_version: String,
    pub max_sdk_version: Option<String>,
    pub rollout_percent: u8,
    pub published_at_epoch_s: u64,
    pub expires_at_epoch_s: Option<u64>,
    pub signature_alg: String,
    pub signature: String,
}

impl RuntimeResourceManifest {
    /// Exact 13-line canonical payload signed with Ed25519 (excludes `signature_alg` and `signature`).
    pub fn canonical_payload(&self) -> String {
        let mut out = String::new();
        out.push_str(&format!("schema={}\n", self.schema_version));
        out.push_str(&format!("generated_at={}\n", self.generated_at_epoch_s));
        out.push_str(&format!("channel={}\n", self.channel.as_str()));
        out.push_str(&format!("key_id={}\n", escape_canonical(&self.key_id)));
        out.push_str(&format!("file={}\n", escape_canonical(&self.bundle_file)));
        out.push_str(&format!(
            "file_sha256={}\n",
            escape_canonical(&self.bundle_file_sha256)
        ));
        out.push_str(&format!(
            "bundle_sha256={}\n",
            escape_canonical(&self.bundle_sha256)
        ));
        out.push_str(&format!("version={}\n", escape_canonical(&self.version)));
        out.push_str(&format!("min_sdk={}\n", escape_canonical(&self.min_sdk_version)));
        out.push_str(&format!(
            "max_sdk={}\n",
            escape_canonical(self.max_sdk_version.as_deref().unwrap_or(""))
        ));
        out.push_str(&format!("rollout={}\n", self.rollout_percent));
        out.push_str(&format!("published_at={}\n", self.published_at_epoch_s));
        out.push_str(&format!(
            "expires_at={}\n",
            self.expires_at_epoch_s
                .map(|v| v.to_string())
                .unwrap_or_default()
        ));
        out
    }

    pub fn from_json(raw: &str) -> Result<Self, BundleParseError> {
        let root = JsonParser::new(raw).parse_root()?;
        let obj = root.as_object().ok_or(BundleParseError::InvalidJson)?;

        let schema_version = obj_get(obj, "schema_version")
            .and_then(|v| v.as_u64())
            .and_then(|n| u32::try_from(n).ok())
            .ok_or(BundleParseError::MissingField("schema_version"))?;
        let generated_at_epoch_s = obj_get(obj, "generated_at_epoch_s")
            .and_then(|v| v.as_u64())
            .ok_or(BundleParseError::MissingField("generated_at_epoch_s"))?;
        // Manifest channel MUST be exact lowercase literal (no trim/lowercase normalization here;
        // bundle JSON channel parsing intentionally retains its lenient `RolloutChannel::from_str`).
        let channel = match obj_get(obj, "channel").and_then(|v| v.as_str()) {
            Some("stable") => RolloutChannel::Stable,
            Some("beta") => RolloutChannel::Beta,
            Some("canary") => RolloutChannel::Canary,
            _ => return Err(BundleParseError::InvalidField("channel")),
        };
        let key_id = obj_get(obj, "key_id")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("key_id"))?
            .to_string();
        if key_id.trim().is_empty() {
            return Err(BundleParseError::InvalidField("key_id"));
        }
        let bundle_file = obj_get(obj, "bundle_file")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("bundle_file"))?
            .to_string();
        if !is_safe_bundle_filename(&bundle_file) {
            return Err(BundleParseError::InvalidField("bundle_file"));
        }
        let bundle_file_sha256 = obj_get(obj, "bundle_file_sha256")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("bundle_file_sha256"))?
            .to_string();
        if !is_sha256_hex_64(&bundle_file_sha256) {
            return Err(BundleParseError::InvalidField("bundle_file_sha256"));
        }
        let bundle_sha256 = obj_get(obj, "bundle_sha256")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("bundle_sha256"))?
            .to_string();
        if !is_sha256_hex_64(&bundle_sha256) {
            return Err(BundleParseError::InvalidField("bundle_sha256"));
        }
        let version = obj_get(obj, "version")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("version"))?
            .to_string();
        let min_sdk_version = obj_get(obj, "min_sdk_version")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("min_sdk_version"))?
            .to_string();
        let max_sdk_version = match obj_get(obj, "max_sdk_version") {
            None | Some(JsonValue::Null) => None,
            Some(v) => Some(
                v.as_str()
                    .ok_or(BundleParseError::InvalidField("max_sdk_version"))?
                    .to_string(),
            ),
        };
        let rollout_percent = match obj_get(obj, "rollout_percent") {
            None => 100,
            Some(v) => {
                let n = v
                    .as_u64()
                    .and_then(|n| u8::try_from(n).ok())
                    .filter(|n| *n <= 100)
                    .ok_or(BundleParseError::InvalidField("rollout_percent"))?;
                n
            }
        };
        let published_at_epoch_s = obj_get(obj, "published_at_epoch_s")
            .and_then(|v| v.as_u64())
            .ok_or(BundleParseError::MissingField("published_at_epoch_s"))?;
        let expires_at_epoch_s = match obj_get(obj, "expires_at_epoch_s") {
            None | Some(JsonValue::Null) => None,
            Some(v) => Some(
                v.as_u64()
                    .ok_or(BundleParseError::InvalidField("expires_at_epoch_s"))?,
            ),
        };
        let signature_alg = obj_get(obj, "signature_alg")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("signature_alg"))?
            .to_string();
        if signature_alg != "ed25519" {
            return Err(BundleParseError::InvalidField("signature_alg"));
        }
        let signature = obj_get(obj, "signature")
            .and_then(|v| v.as_str())
            .ok_or(BundleParseError::MissingField("signature"))?
            .to_string();
        if signature.len() != 128
            || !signature
                .bytes()
                .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
        {
            return Err(BundleParseError::InvalidField("signature"));
        }

        Ok(Self {
            schema_version,
            generated_at_epoch_s,
            channel,
            key_id,
            bundle_file,
            bundle_file_sha256,
            bundle_sha256,
            version,
            min_sdk_version,
            max_sdk_version,
            rollout_percent,
            published_at_epoch_s,
            expires_at_epoch_s,
            signature_alg,
            signature,
        })
    }

    pub fn to_json(&self) -> String {
        let opt_str = |v: &Option<String>| {
            v.as_ref()
                .map(|s| escape_json_str(s))
                .unwrap_or_else(|| "null".to_string())
        };
        let opt_u64 = |v: Option<u64>| v.map(|n| n.to_string()).unwrap_or_else(|| "null".into());
        format!(
            "{{\"schema_version\":{},\"generated_at_epoch_s\":{},\"channel\":{},\"key_id\":{},\"bundle_file\":{},\"bundle_file_sha256\":{},\"bundle_sha256\":{},\"version\":{},\"min_sdk_version\":{},\"max_sdk_version\":{},\"rollout_percent\":{},\"published_at_epoch_s\":{},\"expires_at_epoch_s\":{},\"signature_alg\":{},\"signature\":{}}}",
            self.schema_version,
            self.generated_at_epoch_s,
            escape_json_str(self.channel.as_str()),
            escape_json_str(&self.key_id),
            escape_json_str(&self.bundle_file),
            escape_json_str(&self.bundle_file_sha256),
            escape_json_str(&self.bundle_sha256),
            escape_json_str(&self.version),
            escape_json_str(&self.min_sdk_version),
            opt_str(&self.max_sdk_version),
            self.rollout_percent,
            self.published_at_epoch_s,
            opt_u64(self.expires_at_epoch_s),
            escape_json_str(&self.signature_alg),
            escape_json_str(&self.signature),
        )
    }

    /// Verifies `signature` (Ed25519) over `canonical_payload()` using a 64-char hex raw public key.
    pub fn verify_ed25519(&self, public_key_hex: &str) -> bool {
        if self.signature_alg != "ed25519" {
            return false;
        }
        let Some(pk) = decode_hex_exact::<32>(public_key_hex) else {
            return false;
        };
        let Some(sig) = decode_hex_exact::<64>(&self.signature) else {
            return false;
        };
        ed25519_verify(&pk, self.canonical_payload().as_bytes(), &sig)
    }

    /// Verifies the downloaded bundle file bytes against `bundle_file_sha256`.
    pub fn verify_bundle_file_bytes(&self, bytes: &[u8]) -> bool {
        constant_time_eq_ignore_ascii_case(&sha256_hex(bytes), &self.bundle_file_sha256)
    }

    /// Checks rollout eligibility using `bundle_file` as the deterministic rollout key.
    pub fn is_bundle_rollout_eligible(&self, install_id: &str) -> bool {
        is_eligible_for_rollout(&self.bundle_file, install_id, self.rollout_percent)
    }
}

fn is_sha256_hex_64(s: &str) -> bool {
    s.len() == 64 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

/// Validates a runtime manifest `bundle_file` against the cross-platform rule equivalent to
/// `^[A-Za-z0-9][A-Za-z0-9._-]*\.json$` with length `<= 128` characters (all accepted chars are ASCII).
pub fn is_safe_bundle_filename(name: &str) -> bool {
    let bytes = name.as_bytes();
    if bytes.is_empty() || bytes.len() > 128 || !name.ends_with(".json") || name.contains("..") {
        return false;
    }
    bytes[0].is_ascii_alphanumeric()
        && bytes[1..]
            .iter()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-'))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_bundle(secret: &[u8]) -> RuntimeResourceBundle {
        let mut b = RuntimeResourceBundle {
            schema_version: RUNTIME_RESOURCE_SCHEMA_VERSION,
            bundle_id: "gd-liquid-27".to_string(),
            version: "1.2.0".to_string(),
            min_sdk_version: "0.15.0".to_string(),
            max_sdk_version: Some("0.99.0".to_string()),
            channel: RolloutChannel::Stable,
            rollout_percent: 100,
            published_at_epoch_s: 1_766_000_000,
            expires_at_epoch_s: Some(1_900_000_000),
            key_id: Some("test-k1".to_string()),
            sha256: String::new(),
            signature_alg: String::new(),
            signature: String::new(),
            accent_default: Some("#0a84ff".to_string()),
            light_color_overrides: vec![("surfaceCard".to_string(), "#f7f8fa".to_string())],
            dark_color_overrides: vec![("surfaceCard".to_string(), "#24252a".to_string())],
            optics_overrides: vec![("dispersion".to_string(), 0.25)],
            tier_overrides: vec![TierOverride {
                surface: SurfaceKind::Capsule,
                light_alpha: Some(0.36),
                dark_alpha: Some(0.38),
                blur: Some(9.5),
                saturate: Some(1.9),
            }],
            custom_icons: vec![(
                "brand_spark".to_string(),
                "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z".to_string(),
            )],
            css_var_overrides: vec![("--r-md".to_string(), "18px".to_string())],
        };
        b.sign_hmac(secret);
        b
    }

    #[test]
    fn sha256_matches_fips_test_vector() {
        assert_eq!(
            sha256_hex(b"abc"),
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        );
        assert_eq!(
            sha256_hex(b""),
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        );
    }

    #[test]
    fn semver_2_0_ordering_and_compatibility() {
        assert!(is_sdk_compatible("0.15.16", "0.15.0", Some("0.16.0")));
        assert!(!is_sdk_compatible("0.14.9", "0.15.0", None));
        assert!(!is_sdk_compatible("0.17.0", "0.15.0", Some("0.16.9")));
        assert!(is_sdk_compatible("v0.15.16-rc.1", "0.15.0", None));
        // SemVer 2.0 prerelease precedence: 1.0.0-alpha < 1.0.0-alpha.1 < 1.0.0-beta < 1.0.0
        assert!(SemVer::parse("1.0.0-alpha").unwrap() < SemVer::parse("1.0.0-alpha.1").unwrap());
        assert!(SemVer::parse("1.0.0-alpha.1").unwrap() < SemVer::parse("1.0.0-beta").unwrap());
        assert!(SemVer::parse("1.0.0-beta").unwrap() < SemVer::parse("1.0.0").unwrap());
        assert!(!is_sdk_compatible("0.15.0-alpha.1", "0.15.0", None));
    }

    #[test]
    fn fail_closed_without_verifier_and_anti_downgrade_and_expiry() {
        let secret = b"fail-closed-test-key";
        let verifier = HmacVerifier(secret);
        let bundle = sample_bundle(secret);

        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Stable,
            "install-fc",
        );

        // Fail-closed: None verifier MUST be rejected!
        assert_eq!(
            mgr.validate_bundle(&bundle, None, true),
            Err(BundleValidationError::SignatureRequired)
        );

        // Expired bundle MUST be rejected
        assert_eq!(
            mgr.validate_bundle_at(&bundle, Some(&verifier), Some(1_900_000_001), false),
            Err(BundleValidationError::BundleExpired)
        );

        // Valid activation
        mgr.activate_bundle_at(bundle.clone(), Some(&verifier), Some(1_800_000_000), false)
            .expect("valid signed non-expired bundle should activate");

        // Anti-downgrade: older version MUST be rejected
        let mut older = bundle.clone();
        older.version = "1.1.9".to_string();
        older.sign_hmac(secret);
        assert_eq!(
            mgr.activate_bundle_at(older, Some(&verifier), Some(1_800_000_000), true),
            Err(BundleValidationError::DowngradeNotAllowed)
        );
    }

    #[test]
    fn circuit_breaker_does_not_lock_healthy_previous_bundle() {
        let secret = b"cb-test-key";
        let verifier = HmacVerifier(secret);
        let v1 = sample_bundle(secret);
        let mut v2 = sample_bundle(secret);
        v2.version = "1.3.0".to_string();
        v2.sign_hmac(secret);

        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Stable,
            "install-cb",
        );
        mgr.activate_bundle(v1, Some(&verifier), false).unwrap();
        mgr.activate_bundle(v2.clone(), Some(&verifier), false)
            .unwrap();

        // 3 failures on v2 roll back cleanly to healthy v1 WITHOUT tripping global circuit breaker
        assert!(!mgr.report_render_failure());
        assert!(!mgr.report_render_failure());
        assert!(mgr.report_render_failure());
        assert_eq!(mgr.active_version(), Some("1.2.0"));
        assert!(!mgr.circuit_breaker_tripped);
        // v2 is quarantined so automatic re-activation is blocked
        assert_eq!(
            mgr.validate_bundle(&v2, Some(&verifier), false),
            Err(BundleValidationError::BundleQuarantined)
        );

        // If v1 ALSO fails 3 times, fall back to embedded AND trip circuit breaker
        assert!(!mgr.report_render_failure());
        assert!(!mgr.report_render_failure());
        assert!(mgr.report_render_failure());
        assert!(mgr.is_using_embedded_fallback());
        assert!(mgr.circuit_breaker_tripped);

        // reset_to_embedded clears circuit breaker
        mgr.reset_to_embedded();
        assert!(!mgr.circuit_breaker_tripped);
    }

    #[test]
    fn json_parser_rejects_duplicate_keys_unknown_channel_and_oob_rollout() {
        assert_eq!(
            RuntimeResourceBundle::from_json(r#"{"a":1,"a":2}"#),
            Err(BundleParseError::DuplicateKey)
        );

        let secret = b"json-strict-key";
        let expected = sample_bundle(secret);
        let json = expected.to_json();
        let parsed = RuntimeResourceBundle::from_json(&json).expect("to_json should round-trip");
        assert_eq!(parsed, expected);

        let bad_channel = json.replace("\"channel\":\"stable\"", "\"channel\":\"nightly\"");
        assert_eq!(
            RuntimeResourceBundle::from_json(&bad_channel),
            Err(BundleParseError::InvalidField("channel"))
        );

        let bad_rollout = json.replace("\"rollout_percent\":100", "\"rollout_percent\":150");
        assert_eq!(
            RuntimeResourceBundle::from_json(&bad_rollout),
            Err(BundleParseError::InvalidField("rollout_percent"))
        );
    }

    #[test]
    fn state_persistence_round_trip() {
        let secret = b"persist-key";
        let verifier = HmacVerifier(secret);
        let bundle = sample_bundle(secret);
        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Beta,
            "install-p",
        );
        let mut beta_bundle = bundle;
        beta_bundle.channel = RolloutChannel::Beta;
        beta_bundle.sign_hmac(secret);
        mgr.activate_bundle(beta_bundle, Some(&verifier), false)
            .unwrap();

        let snapshot = mgr.export_state_json();
        let mut restored = ResourceManager::new(
            "0.15.16",
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "install-p",
        );
        // Fail-closed: restoring without a verifier preserves preferences but drops active bundle.
        restored
            .import_state_json(&snapshot)
            .expect("state snapshot should restore");
        assert_eq!(restored.consent, ResourceConsent::AutoApplyCompatible);
        assert_eq!(restored.channel, RolloutChannel::Beta);
        assert_eq!(restored.active_version(), None);

        // Verified restore re-checks signature and restores the active bundle.
        let mut verified_restored = ResourceManager::new(
            "0.15.16",
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "install-p",
        );
        verified_restored
            .import_state_json_verified(&snapshot, Some(&verifier), None)
            .expect("verified state snapshot should restore");
        assert_eq!(verified_restored.consent, ResourceConsent::AutoApplyCompatible);
        assert_eq!(verified_restored.channel, RolloutChannel::Beta);
        assert_eq!(verified_restored.active_version(), Some("1.2.0"));

        // Safety red line: a `Disabled` consent is never promoted to non-Disabled by state import.
        let mut disabled_restored = ResourceManager::new(
            "0.15.16",
            ResourceConsent::Disabled,
            RolloutChannel::Stable,
            "install-p",
        );
        disabled_restored
            .import_state_json_verified(&snapshot, Some(&verifier), None)
            .expect("disabled manager import succeeds without promoting consent");
        assert_eq!(disabled_restored.consent, ResourceConsent::Disabled);
        assert_eq!(disabled_restored.active_version(), None);
    }

    #[test]
    fn hardened_svg_and_css_sanitizers_block_escapes_and_forbidden_tags() {
        assert!(!is_safe_css_value("\\75rl(https://evil.example)"));
        assert!(!is_safe_css_value("image-set(url(x.png) 1x)"));
        assert!(!is_safe_css_value("red; } body { display:none"));
        assert!(is_safe_css_value("rgba(10, 132, 255, 0.25)"));

        assert!(!is_safe_svg_fragment("<style>body{display:none}</style>"));
        assert!(!is_safe_svg_fragment("</svg><script>alert(1)</script>"));
        assert!(!is_safe_svg_fragment("<a href=\"javascript:alert(1)\"><path d=\"M0 0\"/></a>"));
        assert!(!is_safe_svg_fragment("<feImage href=\"https://evil.example\"/>"));
        assert!(!is_safe_svg_fragment("<path d=\"M0 0\" onclick&#61;\"alert(1)\"/>"));
        assert!(is_safe_svg_fragment("<path d=\"M12 2L15 9Z\"/><circle cx=\"12\" cy=\"12\" r=\"4\"/>"));
        assert!(is_safe_svg_fragment("M12 2L15 9L22 12Z"));
    }

    fn json_value_to_string(v: &JsonValue) -> String {
        match v {
            JsonValue::Null => "null".into(),
            JsonValue::Bool(b) => b.to_string(),
            JsonValue::Uint(n) => n.to_string(),
            JsonValue::Int(n) => n.to_string(),
            JsonValue::Float(f) => f.to_string(),
            JsonValue::Str(s) => escape_json_str(s),
            JsonValue::Array(items) => {
                let parts: Vec<String> = items.iter().map(json_value_to_string).collect();
                format!("[{}]", parts.join(","))
            }
            JsonValue::Object(entries) => {
                let parts: Vec<String> = entries
                    .iter()
                    .map(|(k, val)| format!("{}:{}", escape_json_str(k), json_value_to_string(val)))
                    .collect();
                format!("{{{}}}", parts.join(","))
            }
        }
    }

    fn json_string_array(val: &JsonValue) -> Vec<String> {
        match val {
            JsonValue::Array(items) => items
                .iter()
                .map(|v| v.as_str().expect("string item").to_string())
                .collect(),
            _ => panic!("expected string array"),
        }
    }

    fn mgr_auto() -> ResourceManager {
        ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Stable,
            "install-test",
        )
    }

    #[test]
    fn golden_bundle_matches_canonical_sha256_and_float_cases() {
        let raw = include_str!("../../../spec/runtime-bundle-golden.json");
        let root = JsonParser::new(raw).parse_root().unwrap();
        let obj = root.as_object().unwrap();

        for (field, decimals) in [("float_cases_4", 4), ("float_cases_6", 6)] {
            let JsonValue::Array(cases) = obj_get(obj, field).unwrap() else {
                panic!("{field} must be array");
            };
            assert!(!cases.is_empty());
            for case in cases {
                let co = case.as_object().unwrap();
                let input = obj_get(co, "input").unwrap().as_f64().unwrap();
                let expected = obj_get(co, "expected").unwrap().as_str().unwrap();
                assert_eq!(
                    format_canonical_fixed(input, decimals),
                    expected,
                    "mismatch for {field} input={input}"
                );
            }
        }

        let bundle_val = obj_get(obj, "bundle").unwrap();
        let bundle = RuntimeResourceBundle::from_json_value(bundle_val).unwrap();
        let expected_payload = obj_get(obj, "expected_canonical_payload")
            .unwrap()
            .as_str()
            .unwrap();
        assert_eq!(bundle.canonical_payload(), expected_payload);
        assert_eq!(bundle.compute_sha256(), bundle.sha256);
        assert_eq!(
            obj_get(obj, "expected_sha256").unwrap().as_str().unwrap(),
            bundle.sha256
        );
        let reparsed = RuntimeResourceBundle::from_json(&bundle.to_json()).unwrap();
        assert_eq!(reparsed, bundle);

        // Unicode key ordering must be UTF-8 unsigned byte order, independent of input order.
        let JsonValue::Array(ucases) = obj_get(obj, "unicode_sort_cases").unwrap() else {
            panic!("unicode_sort_cases array");
        };
        assert!(ucases.len() >= 1);
        for case in ucases {
            let co = case.as_object().unwrap();
            let keys = json_string_array(obj_get(co, "keys").unwrap());
            let expected_order = json_string_array(obj_get(co, "expected_order").unwrap());
            let mut rust_sorted = keys.clone();
            rust_sorted.sort();
            assert_eq!(rust_sorted, expected_order);

            let mut b = bundle.clone();
            b.light_color_overrides = keys
                .iter()
                .map(|k| (k.clone(), "#123456".to_string()))
                .collect();
            b.css_var_overrides = keys.iter().map(|k| (k.clone(), "1".to_string())).collect();
            let payload = b.canonical_payload();
            let light_keys: Vec<&str> = payload
                .lines()
                .filter_map(|l| l.strip_prefix("light.").and_then(|r| r.split('=').next()))
                .collect();
            assert_eq!(light_keys, expected_order);
        }
    }

    #[test]
    fn ed25519_node_signature_cross_verifies_and_tamper_fails() {
        // Signed by Node `crypto.sign` over the corrected golden `canonical_payload()`.
        const NODE_PUBLIC_KEY_HEX: &str =
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
        const NODE_SIGNATURE_HEX: &str =
            "3256d5d435532a63ad8cb30e52a7851fa583c72f81b31dd5dc29c44203332d012939ed9841ecf4828141fc75fbdc2abf887127864a8eaf00f28abef440f6db04";

        let pk = decode_hex_exact::<32>(NODE_PUBLIC_KEY_HEX).unwrap();
        let sig = decode_hex_exact::<64>(NODE_SIGNATURE_HEX).unwrap();
        let golden = JsonParser::new(include_str!("../../../spec/runtime-bundle-golden.json"))
            .parse_root()
            .unwrap();
        let payload = obj_get(golden.as_object().unwrap(), "expected_canonical_payload")
            .unwrap()
            .as_str()
            .unwrap();
        assert!(ed25519_verify(&pk, payload.as_bytes(), &sig));
        let mut tampered = payload.to_string();
        tampered.push('x');
        assert!(!ed25519_verify(&pk, tampered.as_bytes(), &sig));

        // Also verify keyring path with key_id.
        let mut ring = Ed25519KeyRing::new();
        assert!(ring.add_key_hex("prod-2026", NODE_PUBLIC_KEY_HEX));
        assert!(ring.verify("ed25519", Some("prod-2026"), payload.as_bytes(), NODE_SIGNATURE_HEX));
    }

    #[test]
    fn svg_safety_shared_vectors_pass_and_fail_exactly() {
        let root = JsonParser::new(include_str!("../../../spec/svg-safety-vectors.json"))
            .parse_root()
            .unwrap();
        let obj = root.as_object().unwrap();
        assert_eq!(obj_get(obj, "max_length").unwrap().as_u64(), Some(16_384));
        let valid = json_string_array(obj_get(obj, "valid").unwrap());
        let invalid = json_string_array(obj_get(obj, "invalid").unwrap());
        assert!(valid.len() >= 20, "expected >=20 valid vectors");
        assert!(invalid.len() >= 50, "expected >=50 invalid vectors");
        for (idx, v) in valid.iter().enumerate() {
            assert!(is_safe_svg_fragment(v), "valid[{idx}] (len={}) rejected", v.len());
        }
        for (idx, v) in invalid.iter().enumerate() {
            assert!(!is_safe_svg_fragment(v), "invalid[{idx}] (len={}) accepted", v.len());
        }
        assert!(!is_safe_svg_fragment(&" ".repeat(MAX_SVG_FRAGMENT_LEN + 1)));
        assert!(is_safe_svg_fragment(&format!("<path d=\"{}\"/>", "M0 0".to_string())));
    }

    #[test]
    fn runtime_manifest_golden_canonical_signature_and_validation() {
        let root = JsonParser::new(include_str!("../../../spec/runtime-manifest-golden.json"))
            .parse_root()
            .unwrap();
        let obj = root.as_object().unwrap();
        let manifest_val = obj_get(obj, "manifest").unwrap();
        let manifest_json = json_value_to_string(manifest_val);
        let m = RuntimeResourceManifest::from_json(&manifest_json).expect("golden manifest parses");

        let expected_payload = obj_get(obj, "expected_canonical_payload")
            .unwrap()
            .as_str()
            .unwrap();
        let expected_sig = obj_get(obj, "expected_signature")
            .unwrap()
            .as_str()
            .unwrap();
        let pk_hex = obj_get(obj, "public_key_hex").unwrap().as_str().unwrap();
        assert_eq!(m.canonical_payload(), expected_payload);
        assert_eq!(expected_payload.lines().count(), 13);
        assert!(expected_payload.ends_with('\n'));
        assert_eq!(m.signature, expected_sig);

        // 1) canonical payload equality (checked above) and 2) ed25519_verify over golden payload.
        let pk = decode_hex_exact::<32>(pk_hex).unwrap();
        let sig = decode_hex_exact::<64>(expected_sig).unwrap();
        assert!(ed25519_verify(&pk, expected_payload.as_bytes(), &sig));
        assert!(m.verify_ed25519(pk_hex));
        assert!(m.verify_bundle_file_bytes(
            obj_get(obj, "bundle_file_text").unwrap().as_str().unwrap().as_bytes()
        ));
        assert!(!m.verify_bundle_file_bytes(b"tampered bundle file"));

        // 3) Tampering version must invalidate signature verification.
        let mut tampered = m.clone();
        tampered.version = "1.2.4".to_string();
        assert_ne!(tampered.canonical_payload(), expected_payload);
        assert!(!tampered.verify_ed25519(pk_hex));
        assert!(!ed25519_verify(&pk, tampered.canonical_payload().as_bytes(), &sig));

        // 4) Reject non-ed25519 signature_alg and unsafe bundle_file paths.
        let bad_alg = manifest_json.replace("\"signature_alg\":\"ed25519\"", "\"signature_alg\":\"none\"");
        assert_eq!(
            RuntimeResourceManifest::from_json(&bad_alg),
            Err(BundleParseError::InvalidField("signature_alg"))
        );
        let traversal = manifest_json.replace("runtime-bundle.stable.v1.2.3.json", "../evil.json");
        assert_eq!(
            RuntimeResourceManifest::from_json(&traversal),
            Err(BundleParseError::InvalidField("bundle_file"))
        );

        // Round-trip and null fields serialization.
        assert_eq!(RuntimeResourceManifest::from_json(&m.to_json()).unwrap(), m);
        let mut m_null = m.clone();
        m_null.max_sdk_version = None;
        m_null.expires_at_epoch_s = None;
        let p = m_null.canonical_payload();
        assert!(p.contains("\nmax_sdk=\n"));
        assert!(p.ends_with("expires_at=\n"));
    }

    #[test]
    fn same_version_replay_vs_idempotent_and_downgrade() {
        let secret = b"replay-secret";
        let verifier = HmacVerifier(secret);
        let v1 = sample_bundle(secret);
        let mut mgr = mgr_auto();
        mgr.activate_bundle_at(v1.clone(), Some(&verifier), Some(1_800_000_000), false)
            .unwrap();

        // Identical content on same version is idempotent.
        assert!(mgr
            .activate_bundle_at(v1.clone(), Some(&verifier), Some(1_800_000_000), false)
            .is_ok());

        // Same version, different content MUST be rejected with version_replay.
        let mut altered = v1.clone();
        altered.accent_default = Some("#ff0000".to_string());
        altered.sign_hmac(secret);
        assert_eq!(
            mgr.activate_bundle_at(altered, Some(&verifier), Some(1_800_000_000), true),
            Err(BundleValidationError::VersionReplay)
        );
        assert_eq!(BundleValidationError::VersionReplay.as_str(), "version_replay");

        // Version lower than high_water / active rejected.
        let mut older = v1.clone();
        older.version = "1.1.9".to_string();
        older.sign_hmac(secret);
        assert_eq!(
            mgr.validate_bundle_at(&older, Some(&verifier), Some(1_800_000_000), true),
            Err(BundleValidationError::DowngradeNotAllowed)
        );

        // Roll back so active != high_water; re-sending high_water version with different content
        // (but same bundle_id) is also rejected as version_replay.
        let mut v2 = sample_bundle(secret);
        v2.version = "1.3.0".to_string();
        v2.sign_hmac(secret);
        mgr.activate_bundle_at(v2.clone(), Some(&verifier), Some(1_800_000_000), false)
            .unwrap();
        // Reset quarantine/failure state and manually set active to a different-sha bundle of v1 for test.
        let mut mgr2 = mgr_auto();
        mgr2.activate_bundle_at(v1.clone(), Some(&verifier), Some(1_800_000_000), false).unwrap();
        mgr2.activate_bundle_at(v2, Some(&verifier), Some(1_800_000_000), false).unwrap();
        assert!(mgr2.rollback().rolled_back); // active back to v1, high_water stays 1.3.0
        let mut v3_same_ver = v1.clone();
        v3_same_ver.version = "1.3.0".to_string();
        v3_same_ver.accent_default = Some("#00ff00".to_string());
        v3_same_ver.sign_hmac(secret);
        assert_eq!(
            mgr2.validate_bundle_at(&v3_same_ver, Some(&verifier), Some(1_800_000_000), true),
            Err(BundleValidationError::VersionReplay)
        );
    }

    #[test]
    fn published_at_future_and_monotonic_rollback_and_persistence() {
        let secret = b"time-secret";
        let verifier = HmacVerifier(secret);
        let now = 1_800_000_000u64;
        let mut base = sample_bundle(secret);
        base.published_at_epoch_s = now + 301;
        base.sign_hmac(secret);
        let mut mgr = mgr_auto();
        assert_eq!(
            mgr.validate_bundle_at(&base, Some(&verifier), Some(now), false),
            Err(BundleValidationError::PublishedInFuture)
        );
        assert_eq!(BundleValidationError::PublishedInFuture.as_str(), "published_in_future");

        // Exactly now + 300 clock skew boundary allowed.
        base.published_at_epoch_s = now + 300;
        base.sign_hmac(secret);
        mgr.activate_bundle_at(base.clone(), Some(&verifier), Some(now), false)
            .expect("clock skew boundary allowed");
        assert_eq!(mgr.last_published_at_epoch_s, now + 300);

        // Older published_at for a newer SemVer rejected.
        let mut stale = base.clone();
        stale.version = "1.2.1".to_string();
        stale.published_at_epoch_s = now + 299;
        stale.sign_hmac(secret);
        assert_eq!(
            mgr.validate_bundle_at(&stale, Some(&verifier), Some(now + 300), false),
            Err(BundleValidationError::PublishedAtRollback)
        );
        assert_eq!(BundleValidationError::PublishedAtRollback.as_str(), "published_at_rollback");

        // Persist and restore last_published_at_epoch_s; missing field defaults to 0.
        let snap = mgr.export_state_json();
        assert!(snap.contains("\"last_published_at_epoch_s\""));
        let mut restored = mgr_auto();
        restored
            .import_state_json_verified(&snap, Some(&verifier), Some(now + 300))
            .unwrap();
        assert_eq!(restored.last_published_at_epoch_s, now + 300);
        let legacy = snap.replace(
            &format!("\"last_published_at_epoch_s\":{},", now + 300),
            "",
        );
        let mut legacy_mgr = mgr_auto();
        legacy_mgr
            .import_state_json(&legacy)
            .expect("legacy state without field imports");
        assert_eq!(legacy_mgr.last_published_at_epoch_s, 0);
    }

    #[test]
    fn extreme_and_duplicate_float_overrides_rejected() {
        for bad in ["1e30", "1e20", "-1e20", "1e10", "-1000000001"] {
            let json = format!(
                r#"{{"schema_version":1,"bundle_id":"b","version":"1.0.0","min_sdk_version":"0.1.0","sha256":"00","optics_overrides":[["amount",{}]]}}"#,
                bad
            );
            assert!(
                RuntimeResourceBundle::from_json(&json).is_err(),
                "expected rejection for optics {bad}"
            );
            let tjson = format!(
                r#"{{"schema_version":1,"bundle_id":"b","version":"1.0.0","min_sdk_version":"0.1.0","sha256":"00","tier_overrides":[{{"surface":"panel","blur":{}}}]}}"#,
                bad
            );
            assert!(RuntimeResourceBundle::from_json(&tjson).is_err());
        }
        // INFINITY literal is invalid JSON, and NaN rejected by JSON parser.
        for bad in ["Infinity", "-Infinity", "NaN"] {
            let json = format!(
                r#"{{"schema_version":1,"bundle_id":"b","version":"1.0.0","min_sdk_version":"0.1.0","sha256":"00","optics_overrides":[["amount",{}]]}}"#,
                bad
            );
            assert!(RuntimeResourceBundle::from_json(&json).is_err());
        }
        // Exact 1e9 boundary accepted at parse time.
        let ok_json = r##"{"schema_version":1,"bundle_id":"b","version":"1.0.0","min_sdk_version":"0.1.0","sha256":"00","optics_overrides":[["amount",1000000000]]}"##;
        assert!(RuntimeResourceBundle::from_json(ok_json).is_ok());

        // Programmatically constructed bundle with out-of-domain float rejected by validate_bundle_at.
        let secret = b"float-secret";
        let mut b = sample_bundle(secret);
        b.optics_overrides.push(("amount".to_string(), 1e30));
        b.sign_hmac(secret);
        assert_eq!(
            mgr_auto().validate_bundle_at(&b, Some(&HmacVerifier(secret)), None, true),
            Err(BundleValidationError::InvalidBundleJson)
        );

        // Duplicate pair keys rejected in from_json and validate_bundle_at.
        let dup_json = r##"{"schema_version":1,"bundle_id":"b","version":"1.0.0","min_sdk_version":"0.1.0","sha256":"00","light_color_overrides":[["a","#111111"],["a","#222222"]]}"##;
        assert_eq!(
            RuntimeResourceBundle::from_json(dup_json),
            Err(BundleParseError::DuplicateKey)
        );
        let mut dup_b = sample_bundle(secret);
        dup_b.optics_overrides = vec![("amount".into(), 0.1), ("amount".into(), 0.2)];
        dup_b.sign_hmac(secret);
        assert_eq!(
            mgr_auto().validate_bundle_at(&dup_b, Some(&HmacVerifier(secret)), None, true),
            Err(BundleValidationError::InvalidBundleJson)
        );

        let dup_tier = r#"{"schema_version":1,"bundle_id":"b","version":"1.0.0","min_sdk_version":"0.1.0","sha256":"00","tier_overrides":[{"surface":"panel"},{"surface":"panel"}]}"#;
        assert_eq!(
            RuntimeResourceBundle::from_json(dup_tier),
            Err(BundleParseError::DuplicateKey)
        );
    }

    #[test]
    fn rollback_without_previous_keeps_active_and_disable_and_clear_contract() {
        let secret = b"rb-secret";
        let verifier = HmacVerifier(secret);
        let mut mgr = mgr_auto();
        mgr.activate_bundle_at(sample_bundle(secret), Some(&verifier), Some(1_800_000_000), false)
            .unwrap();

        // No previous bundle -> rollback must NOT clear active.
        let r0 = mgr.rollback();
        assert!(!r0.rolled_back);
        assert_eq!(mgr.active_version(), Some("1.2.0"));

        // Disable and clear contract.
        mgr.high_water_version = Some("1.2.0".to_string());
        mgr.quarantined_versions.push(("old".into(), "1.0.0".into()));
        mgr.previous = Some(sample_bundle(secret));
        mgr.consecutive_failures = 2;
        mgr.circuit_breaker_tripped = true;
        mgr.last_published_at_epoch_s = 1_766_000_000;

        mgr.disable_and_clear();
        assert_eq!(mgr.consent, ResourceConsent::Disabled);
        assert!(mgr.active.is_none() && mgr.previous.is_none());
        assert_eq!(mgr.consecutive_failures, 0);
        assert!(!mgr.circuit_breaker_tripped);
        assert_eq!(mgr.high_water_version.as_deref(), Some("1.2.0"));
        assert_eq!(mgr.quarantined_versions.len(), 1);
        assert_eq!(mgr.last_published_at_epoch_s, 1_766_000_000);
        assert!(mgr.to_css_override_stylesheet().is_empty());
        assert!(mgr.resolve_custom_icon("brand_spark").is_none());

        // With previous present, rollback swaps previous -> active and clears previous.
        let mut mgr2 = mgr_auto();
        mgr2.activate_bundle_at(sample_bundle(secret), Some(&verifier), Some(1_800_000_000), false).unwrap();
        let mut v2 = sample_bundle(secret);
        v2.version = "1.3.0".to_string();
        v2.sign_hmac(secret);
        mgr2.activate_bundle_at(v2, Some(&verifier), Some(1_800_000_000), false).unwrap();
        let r1 = mgr2.rollback();
        assert!(r1.rolled_back);
        assert_eq!(mgr2.active_version(), Some("1.2.0"));
        assert!(mgr2.previous.is_none());
        let r2 = mgr2.rollback();
        assert!(!r2.rolled_back);
        assert_eq!(mgr2.active_version(), Some("1.2.0"));
    }

    #[test]
    fn css_override_stylesheet_maps_only_real_consumed_vars() {
        let secret = b"css-secret";
        let verifier = HmacVerifier(secret);
        let mut b = sample_bundle(secret);
        b.accent_default = Some("#0a84ff".to_string());
        b.light_color_overrides = vec![
            ("textPrimary".into(), "#111111".into()),
            ("textSecondary".into(), "#222222".into()),
            ("textTertiary".into(), "#333333".into()),
            ("textQuaternary".into(), "#444444".into()),
        ];
        b.optics_overrides = vec![
            ("blur_k".into(), 0.5),
            ("vibrancy".into(), 1.8),
            ("coating".into(), 0.2),
            ("stroke_alpha".into(), 0.4),
            ("bloom".into(), 0.3),
            ("hl_bottom".into(), 0.9),
            ("dark_alpha".into(), 0.25),
            ("amount".into(), 12.0), // displacement-map only -> NOT emitted as CSS
        ];
        b.tier_overrides = vec![
            TierOverride {
                surface: SurfaceKind::Chrome,
                light_alpha: Some(0.3),
                dark_alpha: Some(0.4),
                blur: Some(10.0),
                saturate: Some(1.8),
            },
            TierOverride {
                surface: SurfaceKind::Panel,
                light_alpha: None,
                dark_alpha: None,
                blur: Some(14.0),
                saturate: None,
            },
        ];
        b.sign_hmac(secret);
        let mut mgr = mgr_auto();
        mgr.activate_bundle_at(b, Some(&verifier), Some(1_800_000_000), false)
            .unwrap();
        let css = mgr.to_css_override_stylesheet();
        assert!(!css.is_empty());

        assert!(css.contains("--text-primary: #111111;"));
        assert!(css.contains("--text-secondary: #222222;"));
        assert!(css.contains("--text-tertiary: #333333;"));
        assert!(css.contains("--text-quaternary: #444444;"));
        assert!(css.contains("--accent: #0a84ff;"));
        let root_block = css.split(":root[data-theme=\"dark\"]").next().unwrap_or(&css);
        assert_eq!(root_block.matches("--accent:").count(), 1, "no duplicate --accent in :root: {css}");
        assert!(css.contains("--accent-rgb: 10 132 255;"));
        assert!(css.contains("--glass-blur-k: 0.5000;"));
        assert!(css.contains("--lg-vibrancy: 1.8000;")); // unitless factor (no %)
        assert!(css.contains("--lg-coating: 0.2000;"));
        assert!(css.contains("--m-chrome-blur: 10.00px;"));
        assert!(css.contains("--m-chrome-sat: 180.00%;"));
        assert!(css.contains("--m-panel-blur: 14.00px;"));
        assert!(!css.contains("--text-1"));
        assert!(!css.contains("--glass-optics-"));
        assert!(!css.contains("--glass-tier-"));
        assert!(!css.contains("--lg-amount:"));

        // Every emitted CSS custom property must be both defined/consumed and referenced via var() in CSS sources.
        let css_sources = concat!(
            include_str!("../../../控件/css/src/tokens.css"),
            include_str!("../../../控件/css/src/base.css"),
            include_str!("../../../控件/css/src/components/01-buttons.css"),
            include_str!("../../../控件/css/src/components/14-toast.css"),
            include_str!("../../../控件/css/src/components/17-materials.css"),
            include_str!("../../../控件/css/src/components/10-toolbar-base.css"),
            include_str!("../../../控件/css/src/layout.css"),
            include_str!("../../../控件/css/src/components/15-states.css")
        );
        let tokens_only = include_str!("../../../控件/css/src/tokens.css");
        for line in css.lines() {
            let line = line.trim();
            if line.starts_with("--") {
                let var_name = line.split(':').next().unwrap().trim();
                assert!(
                    css_sources.contains(&format!("var({var_name}"))
                        || tokens_only.contains(&format!("{var_name}:")),
                    "emitted CSS variable {var_name} is neither consumed via var() nor defined in tokens.css"
                );
            }
        }

        // Additional is_safe_css_value bypass tests (A8).
        assert!(!is_safe_css_value("URL(https://evil)"));
        assert!(!is_safe_css_value("uRl (#x)"));
        assert!(!is_safe_css_value("red /* hide */ blue"));
        assert!(!is_safe_css_value("expres\\sion(alert(1))"));
        assert!(!is_safe_css_value("-moz-binding: url(x)"));
        assert!(!is_safe_css_value("vbscript:msgbox(1)"));
        assert!(is_safe_css_value("#0a84ff"));
        assert!(is_safe_css_value("rgb(10 132 255 / 0.5)"));
        assert!(is_safe_css_value("18px"));
    }

    #[test]
    fn semver_numeric_bounds_and_build_prerelease_charset() {
        assert!(SemVer::parse("2147483647.0.0").is_some());
        assert!(SemVer::parse("0.2147483647.2147483647").is_some());
        for bad in [
            "2147483648.0.0",
            "0.2147483648.0",
            "0.0.2147483648",
            "4294967295.0.0",
            "01.0.0",
            "1.02.3",
        ] {
            assert!(SemVer::parse(bad).is_none(), "expected SemVer rejection: {bad}");
        }

        assert!(SemVer::parse("1.2.3+build.1").is_some());
        assert!(SemVer::parse("1.2.3+001-2.0rc").is_some()); // build numeric leading zeros allowed
        assert!(SemVer::parse("1.2.3-alpha.1+build.5").is_some());
        for bad in [
            r"1.2.3+a\b",
            "1.2.3+a=b",
            "1.2.3+a..b",
            "1.2.3+",
            "1.2.3+.a",
            "1.2.3+a.",
            "1.2.3+a b",
            "1.2.3+é",
            "1.2.3+a+b",
            "1.2.3-a\\b",
            "1.2.3-a=b",
            "1.2.3-a..b",
            "1.2.3-01",
            "1.2.3-",
        ] {
            assert!(SemVer::parse(bad).is_none(), "expected SemVer rejection: {bad}");
        }

        let b1 = SemVer::parse("1.2.3+meta.a").unwrap();
        let b2 = SemVer::parse("1.2.3").unwrap();
        assert_eq!(b1, b2);
        assert_eq!(b1.cmp(&b2), Ordering::Equal);
    }

    #[test]
    fn manifest_strict_channel_key_id_hashes_and_filename() {
        let root = JsonParser::new(include_str!("../../../spec/runtime-manifest-golden.json"))
            .parse_root()
            .unwrap();
        let obj = root.as_object().unwrap();
        let manifest_json = json_value_to_string(obj_get(obj, "manifest").unwrap());
        let m = RuntimeResourceManifest::from_json(&manifest_json).unwrap();
        assert_eq!(m.bundle_file, "runtime-bundle.stable.v1.2.3.json");
        assert!(is_safe_bundle_filename(&m.bundle_file));

        // Exact lowercase channel literals only.
        for bad in ["Stable", " stable ", "BETA", "canary ", "nightly", ""] {
            let raw = manifest_json.replace("\"channel\":\"stable\"", &format!("\"channel\":{}", escape_json_str(bad)));
            assert_eq!(
                RuntimeResourceManifest::from_json(&raw),
                Err(BundleParseError::InvalidField("channel")),
                "channel {bad:?} must be rejected"
            );
        }
        let beta_raw = manifest_json.replace("\"channel\":\"stable\"", "\"channel\":\"beta\"");
        assert_eq!(RuntimeResourceManifest::from_json(&beta_raw).unwrap().channel, RolloutChannel::Beta);
        // Bundle JSON channel compatibility must remain lenient (trim + lowercase).
        let bundle_json = sample_bundle(b"k").to_json().replace("\"channel\":\"stable\"", "\"channel\":\" Stable \"");
        assert_eq!(RuntimeResourceBundle::from_json(&bundle_json).unwrap().channel, RolloutChannel::Stable);

        // Non-empty trimmed key_id required; missing or whitespace-only rejected.
        for bad in ["", "   ", "\t\r\n"] {
            let raw = manifest_json.replace("\"key_id\":\"test-key-2026\"", &format!("\"key_id\":{}", escape_json_str(bad)));
            assert_eq!(
                RuntimeResourceManifest::from_json(&raw),
                Err(BundleParseError::InvalidField("key_id"))
            );
        }
        let missing_kid = manifest_json.replace("\"key_id\":\"test-key-2026\",", "");
        assert_eq!(
            RuntimeResourceManifest::from_json(&missing_kid),
            Err(BundleParseError::MissingField("key_id"))
        );

        // 64-hex validation (case-insensitive hex accepted) and escape_canonical pass-through.
        for field in ["bundle_file_sha256", "bundle_sha256"] {
            let needle = format!("\"{field}\":\"");
            let start = manifest_json.find(&needle).unwrap() + needle.len();
            let end = start + 64;
            let orig_hex = &manifest_json[start..end];
            for bad_hex in ["abcd", &"g".repeat(64), &orig_hex[..63], ""] {
                let raw = manifest_json.replace(
                    &format!("\"{field}\":\"{orig_hex}\""),
                    &format!("\"{field}\":{}", escape_json_str(bad_hex)),
                );
                assert!(RuntimeResourceManifest::from_json(&raw).is_err(), "{field} bad hex accepted");
            }
            let upper = orig_hex.to_ascii_uppercase();
            let raw_upper = manifest_json.replace(
                &format!("\"{field}\":\"{orig_hex}\""),
                &format!("\"{field}\":\"{upper}\""),
            );
            let parsed_upper = RuntimeResourceManifest::from_json(&raw_upper).unwrap();
            assert!(parsed_upper.canonical_payload().contains(&upper));
        }
        let mut upper_file_sha = m.clone();
        upper_file_sha.bundle_file_sha256 = upper_file_sha.bundle_file_sha256.to_ascii_uppercase();
        let file_text = obj_get(obj, "bundle_file_text").unwrap().as_str().unwrap();
        assert!(upper_file_sha.verify_bundle_file_bytes(file_text.as_bytes()));

        // bundle_file regex-equivalent `^[A-Za-z0-9][A-Za-z0-9._-]*\.json$` and length <= 128.
        assert!(is_safe_bundle_filename("a.json"));
        assert!(!is_safe_bundle_filename("a..b.json"));
        assert!(is_safe_bundle_filename(&format!("{}.json", "a".repeat(123)))); // 128 chars
        for bad in [
            "",
            ".json",
            ".hidden.json",
            "a/b.json",
            "a\\b.json",
            "a..b.json?x",
            "a b.json",
            "a?b.json",
            "a#b.json",
            "子.json",
            "file.txt",
            "a.JSON",
            &format!("{}.json", "a".repeat(124)), // 129 chars
        ] {
            assert!(!is_safe_bundle_filename(bad), "filename must be rejected: {bad}");
            let raw = manifest_json.replace(
                "\"bundle_file\":\"runtime-bundle.stable.v1.2.3.json\"",
                &format!("\"bundle_file\":{}", escape_json_str(bad)),
            );
            assert_eq!(
                RuntimeResourceManifest::from_json(&raw),
                Err(BundleParseError::InvalidField("bundle_file"))
            );
        }
    }

    #[test]
    fn quarantine_precedes_idempotent_replay_and_programmatic_tier_checks() {
        let secret = b"quar-tier-secret";
        let verifier = HmacVerifier(secret);
        let v1 = sample_bundle(secret);
        let mut mgr = mgr_auto();
        mgr.activate_bundle_at(v1.clone(), Some(&verifier), Some(1_800_000_000), false)
            .unwrap();

        // Quarantined idempotent candidate must hit BundleQuarantined (never Ok, never VersionReplay).
        mgr.quarantined_versions.push((v1.bundle_id.clone(), v1.version.clone()));
        assert_eq!(
            mgr.validate_bundle_at(&v1, Some(&verifier), Some(1_800_000_000), false),
            Err(BundleValidationError::BundleQuarantined)
        );
        assert_eq!(
            mgr.activate_bundle_at(v1.clone(), Some(&verifier), Some(1_800_000_000), false),
            Err(BundleValidationError::BundleQuarantined)
        );
        assert_eq!(mgr.active_version(), Some("1.2.0"));

        // Programmatically constructed duplicate tier surfaces rejected by validate before canonicalization.
        let mut dup_tier = sample_bundle(secret);
        dup_tier.tier_overrides.push(TierOverride {
            surface: SurfaceKind::Capsule,
            light_alpha: Some(0.5),
            dark_alpha: None,
            blur: None,
            saturate: None,
        });
        dup_tier.sign_hmac(secret);
        assert_eq!(
            mgr_auto().validate_bundle_at(&dup_tier, Some(&verifier), None, true),
            Err(BundleValidationError::InvalidBundleJson)
        );

        // Programmatically constructed non-finite / out-of-range tier floats rejected as InvalidBundleJson
        // (not IntegrityMismatch), proving float validation runs before canonical_payload/sha256.
        for bad_val in [f64::NAN, f64::INFINITY, f64::NEG_INFINITY, 1_000_000_001.0, -1_000_000_001.0] {
            let mut b = sample_bundle(secret);
            b.tier_overrides[0].light_alpha = Some(bad_val);
            b.sign_hmac(secret);
            assert_eq!(
                mgr_auto().validate_bundle_at(&b, Some(&verifier), None, true),
                Err(BundleValidationError::InvalidBundleJson)
            );
            let mut b2 = sample_bundle(secret);
            b2.tier_overrides[0].saturate = Some(bad_val);
            b2.sign_hmac(secret);
            assert_eq!(
                mgr_auto().validate_bundle_at(&b2, Some(&verifier), None, true),
                Err(BundleValidationError::InvalidBundleJson)
            );
        }
    }

    #[test]
    fn idempotent_replay_preserves_previous_rollback_slot() {
        let secret = b"idempotent-slot-secret";
        let verifier = HmacVerifier(secret);
        let v1 = sample_bundle(secret);
        let mut v2 = sample_bundle(secret);
        v2.version = "1.3.0".to_string();
        v2.sign_hmac(secret);

        let mut mgr = mgr_auto();
        mgr.activate_bundle_at(v1.clone(), Some(&verifier), Some(1_800_000_000), false)
            .unwrap();
        mgr.activate_bundle_at(v2.clone(), Some(&verifier), Some(1_800_000_000), false)
            .unwrap();
        assert_eq!(mgr.active_version(), Some("1.3.0"));
        assert_eq!(mgr.previous.as_ref().map(|b| b.version.as_str()), Some("1.2.0"));

        // Exact replay of v2 (with uppercase sha256 hex on second replay) must succeed without touching previous.
        mgr.activate_bundle_at(v2.clone(), Some(&verifier), Some(1_800_000_000), false)
            .expect("exact v2 idempotent replay succeeds");
        assert_eq!(mgr.previous.as_ref().map(|b| b.version.as_str()), Some("1.2.0"));

        let mut v2_upper_sha = v2.clone();
        v2_upper_sha.sha256 = v2_upper_sha.sha256.to_ascii_uppercase();
        mgr.activate_bundle_at(v2_upper_sha, Some(&verifier), Some(1_800_000_000), false)
            .expect("uppercase sha256 idempotent replay succeeds");
        assert_eq!(mgr.active_version(), Some("1.3.0"));
        assert_eq!(mgr.previous.as_ref().map(|b| b.version.as_str()), Some("1.2.0"));

        let rb = mgr.rollback();
        assert!(rb.rolled_back);
        assert_eq!(rb.active_version, Some("1.2.0".to_string()));
        assert_eq!(mgr.active_version(), Some("1.2.0"));
    }

    #[test]
    fn state_import_monotonic_watermarks_quarantine_union_and_consent_guard() {
        let secret = b"state-merge-secret";
        let verifier = HmacVerifier(secret);
        let now = 1_800_000_000u64;
        let v1 = sample_bundle(secret);
        let mut v2 = sample_bundle(secret);
        v2.version = "2.0.0".to_string();
        v2.published_at_epoch_s = now;
        v2.sign_hmac(secret);

        let mut mgr = mgr_auto();
        mgr.activate_bundle_at(v1.clone(), Some(&verifier), Some(now), false)
            .unwrap();
        mgr.activate_bundle_at(v2.clone(), Some(&verifier), Some(now), false)
            .unwrap();
        mgr.quarantined_versions.push(("q-current".into(), "1.0.0".into()));
        assert_eq!(mgr.high_water_version.as_deref(), Some("2.0.0"));

        let stale_snap = r#"{"state_version":1,"consent":"notify_only","channel":"beta","high_water_version":"1.0.0","last_published_at_epoch_s":1000,"quarantined_versions":[["q-snap","0.5.0"],["q-current","1.0.0"]],"active":null,"previous":null}"#;
        mgr.import_state_json_verified(stale_snap, Some(&verifier), Some(now))
            .unwrap();
        assert_eq!(mgr.high_water_version.as_deref(), Some("2.0.0"));
        assert_eq!(mgr.last_published_at_epoch_s, now);
        assert_eq!(mgr.quarantined_versions.len(), 2);
        assert!(mgr.quarantined_versions.contains(&("q-current".to_string(), "1.0.0".to_string())));
        assert!(mgr.quarantined_versions.contains(&("q-snap".to_string(), "0.5.0".to_string())));
        // Running manager keeps current consent and channel.
        assert_eq!(mgr.consent, ResourceConsent::AutoApplyCompatible);
        assert_eq!(mgr.channel, RolloutChannel::Stable);
        assert_eq!(mgr.active_version(), None); // snapshot active:null restored (watermarks still preserved)

        // Missing hw and last_published fields never clear current watermarks.
        let missing_fields = r#"{"state_version":1,"quarantined_versions":[],"active":null,"previous":null}"#;
        mgr.import_state_json(missing_fields).unwrap();
        assert_eq!(mgr.high_water_version.as_deref(), Some("2.0.0"));
        assert_eq!(mgr.last_published_at_epoch_s, now);
        assert_eq!(mgr.quarantined_versions.len(), 2);

        // Unparseable snapshot hw is ignored in favor of current value.
        let bad_hw = r#"{"high_water_version":"not-semver","active":null,"previous":null}"#;
        mgr.import_state_json(bad_hw).unwrap();
        assert_eq!(mgr.high_water_version.as_deref(), Some("2.0.0"));

        // Fresh manager (current hw None) adopts snapshot hw.
        let mut fresh = mgr_auto();
        fresh.import_state_json(stale_snap).unwrap();
        assert_eq!(fresh.high_water_version.as_deref(), Some("1.0.0"));

        // Disabled consent never promoted by import (even cold-start), and persisted active is dropped.
        let full_snap = mgr.export_state_json();
        let mut disabled_mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::Disabled,
            RolloutChannel::Stable,
            "install-test",
        );
        disabled_mgr
            .import_state_json_verified(&full_snap, Some(&verifier), Some(now))
            .unwrap();
        assert_eq!(disabled_mgr.consent, ResourceConsent::Disabled);
        assert!(disabled_mgr.active.is_none());
        assert_eq!(disabled_mgr.high_water_version.as_deref(), Some("2.0.0"));

        // Tampered `previous` is dropped while verified `active` is restored; cold-start consent/channel restore works.
        let mut bad_prev = v1.clone();
        bad_prev.sha256 = "0".repeat(64);
        let mixed_snap = format!(
            r#"{{"state_version":1,"consent":"auto_apply_compatible","channel":"beta","active":{},"previous":{},"quarantined_versions":[]}}"#,
            v2.to_json(),
            bad_prev.to_json()
        );
        let mut cold_mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "install-test",
        );
        cold_mgr
            .import_state_json_verified(&mixed_snap, Some(&verifier), Some(now))
            .unwrap();
        assert_eq!(cold_mgr.consent, ResourceConsent::AutoApplyCompatible);
        assert_eq!(cold_mgr.channel, RolloutChannel::Beta);
        assert_eq!(cold_mgr.active_version(), Some("2.0.0"));
        assert!(cold_mgr.previous.is_none());
    }
}
