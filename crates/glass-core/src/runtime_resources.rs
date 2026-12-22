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

/* ==========================================================================
   SemVer 2.0 Compatibility & Ordering
   ========================================================================== */

#[derive(Clone, Debug, PartialEq, Eq, Hash)]
pub struct SemVer {
    pub major: u32,
    pub minor: u32,
    pub patch: u32,
    pub prerelease: Option<String>,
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
    pub fn parse(raw: &str) -> Option<Self> {
        let trimmed = raw.trim();
        let trimmed = trimmed.strip_prefix('v').unwrap_or(trimmed);
        // Strip build metadata (+...)
        let without_build = match trimmed.split_once('+') {
            Some((left, build)) => {
                if build.is_empty() {
                    return None;
                }
                left
            }
            None => trimmed,
        };
        let (core, prerelease) = match without_build.split_once('-') {
            Some((c, pre)) => {
                if pre.is_empty()
                    || pre.split('.').any(|seg| {
                        seg.is_empty()
                            || !seg
                                .bytes()
                                .all(|b| b.is_ascii_alphanumeric() || b == b'-')
                            || (seg.len() > 1
                                && seg.starts_with('0')
                                && seg.bytes().all(|b| b.is_ascii_digit()))
                    })
                {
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
            s.parse::<u32>().ok()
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
        if let Some(hw) = &self.high_water_version {
            if let Some(hw_ver) = SemVer::parse(hw) {
                if candidate_ver < hw_ver {
                    return Err(BundleValidationError::DowngradeNotAllowed);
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

    /// Atomically rolls back to the previous verified bundle, or to embedded SDK defaults if none exists.
    /// Does not permanently lock the circuit breaker when a healthy previous bundle is restored.
    pub fn rollback(&mut self) -> RollbackResult {
        if self.active.is_none() && self.previous.is_none() {
            return RollbackResult {
                rolled_back: false,
                active_version: None,
                using_embedded_fallback: true,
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
            let res = self.rollback();
            if res.using_embedded_fallback {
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

    /// Restores safe preferences, quarantine, and high-water mark from `export_state_json()`.
    /// Fail-closed: never activates persisted `active`/`previous` bundles without cryptographic verification.
    /// Use `import_state_json_verified` when a verifier is available.
    pub fn import_state_json(&mut self, raw: &str) -> Result<(), BundleParseError> {
        self.import_state_json_verified(raw, None, self.current_epoch_s)
    }

    /// Restores persistent state and cryptographically re-verifies any persisted `active`/`previous` bundles
    /// (sha256, signature, schema, expiration, SDK compatibility, and quarantine) before restoring them.
    /// Any tampered, unsigned (when fail-closed), expired, or incompatible bundle is safely dropped.
    pub fn import_state_json_verified(
        &mut self,
        raw: &str,
        verifier: Option<&dyn SignatureVerifier>,
        now_epoch_s: Option<u64>,
    ) -> Result<(), BundleParseError> {
        let root = JsonParser::new(raw).parse_root()?;
        let obj = root.as_object().ok_or(BundleParseError::InvalidJson)?;

        let next_consent = match obj_get(obj, "consent") {
            Some(v) => {
                let s = v.as_str().ok_or(BundleParseError::InvalidField("consent"))?;
                ResourceConsent::from_str(s).ok_or(BundleParseError::InvalidField("consent"))?
            }
            None => self.consent,
        };
        let next_channel = match obj_get(obj, "channel") {
            Some(v) => {
                let s = v.as_str().ok_or(BundleParseError::InvalidField("channel"))?;
                RolloutChannel::from_str(s).ok_or(BundleParseError::InvalidField("channel"))?
            }
            None => self.channel,
        };
        let next_cb = match obj_get(obj, "circuit_breaker_tripped") {
            Some(JsonValue::Bool(b)) => *b,
            Some(_) => return Err(BundleParseError::InvalidField("circuit_breaker_tripped")),
            None => self.circuit_breaker_tripped,
        };
        let next_hw = match obj_get(obj, "high_water_version") {
            None | Some(JsonValue::Null) => None,
            Some(v) => {
                let s = v
                    .as_str()
                    .ok_or(BundleParseError::InvalidField("high_water_version"))?;
                if SemVer::parse(s).is_none() {
                    return Err(BundleParseError::InvalidField("high_water_version"));
                }
                Some(s.to_string())
            }
        };
        let next_quarantine =
            parse_string_pairs(obj_get(obj, "quarantined_versions"), "quarantined_versions")?;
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
            if next_quarantine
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
        self.quarantined_versions = next_quarantine;
        self.high_water_version = next_hw;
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
    /// Includes accent, semantic light/dark color tokens, optics/tier CSS custom properties, and
    /// validated custom CSS variable overrides. Returns an empty string when using embedded defaults.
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

        // Expose validated optics overrides as CSS custom properties (`--glass-optics-<k>`)
        for (k, v) in &bundle.optics_overrides {
            if v.is_finite() {
                let norm = k.replace('_', "-").to_ascii_lowercase();
                let var = format!("--glass-optics-{norm}");
                if is_safe_css_var_name(&var) {
                    root_decls.push(format!("  {var}: {v:.4};"));
                }
            }
        }

        // Expose validated tier overrides as CSS custom properties (`--glass-tier-<surface>-*`)
        for t in &bundle.tier_overrides {
            let s = t.surface.as_str();
            if let Some(la) = t.light_alpha.filter(|v| v.is_finite()) {
                root_decls.push(format!(
                    "  --glass-tier-{s}-alpha: {:.4};",
                    la.clamp(0.0, 1.0)
                ));
            }
            if let Some(da) = t.dark_alpha.filter(|v| v.is_finite()) {
                dark_decls.push(format!(
                    "  --glass-tier-{s}-alpha: {:.4};",
                    da.clamp(0.0, 1.0)
                ));
            }
            if let Some(blur) = t.blur.filter(|v| v.is_finite()) {
                root_decls.push(format!(
                    "  --glass-tier-{s}-blur: {:.2}px;",
                    blur.clamp(0.0, 64.0)
                ));
            }
            if let Some(sat) = t.saturate.filter(|v| v.is_finite()) {
                root_decls.push(format!(
                    "  --glass-tier-{s}-saturate: {:.3};",
                    sat.clamp(0.5, 3.0)
                ));
            }
        }

        for (k, v) in &bundle.css_var_overrides {
            if is_safe_css_var_name(k) && is_safe_css_value(v) {
                root_decls.push(format!("  {k}: {v};"));
            }
        }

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
    !lower.contains("/*")
        && !lower.contains("*/")
        && !lower.contains("url(")
        && !lower.contains("image-set(")
        && !lower.contains("@import")
        && !lower.contains("expression(")
        && !lower.contains("javascript:")
        && !lower.contains("vbscript:")
        && !lower.contains("behavior:")
        && !lower.contains("-moz-binding")
}

/// Defense-in-depth allowlist sanitizer ensuring runtime custom icon SVG fragments cannot inject scripts,
/// styles, external images, links, closing `</svg>` breakouts, HTML entities, or event handlers.
pub fn is_safe_svg_fragment(raw: &str) -> bool {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return false;
    }
    if !trimmed.starts_with('<') {
        // Bare SVG path `d` string: allow ONLY valid SVG path commands, digits, separators, and whitespace.
        return trimmed.bytes().all(|b| {
            matches!(
                b,
                b'M' | b'm'
                    | b'L'
                    | b'l'
                    | b'H'
                    | b'h'
                    | b'V'
                    | b'v'
                    | b'C'
                    | b'c'
                    | b'S'
                    | b's'
                    | b'Q'
                    | b'q'
                    | b'T'
                    | b't'
                    | b'A'
                    | b'a'
                    | b'Z'
                    | b'z'
                    | b'0'..=b'9'
                    | b' '
                    | b'\t'
                    | b'\n'
                    | b'\r'
                    | b'.'
                    | b','
                    | b'+'
                    | b'-'
                    | b'e'
                    | b'E'
            )
        });
    }

    // Reject HTML/XML entities (prevents entity-encoded event handlers or javascript: schemes)
    if trimmed.contains('&') {
        return false;
    }

    let lower = trimmed.to_ascii_lowercase();
    const FORBIDDEN_SUBSTRINGS: &[&str] = &[
        "javascript:",
        "vbscript:",
        "data:",
        "xlink:href",
        "href=",
        "style=",
        "<!--",
        "<![cdata[",
    ];
    if FORBIDDEN_SUBSTRINGS.iter().any(|bad| lower.contains(bad)) {
        return false;
    }

    // Enforce strict geometric SVG tag allowlist, balanced tag stack, and per-tag attribute allowlist.
    const ALLOWED_TAGS: &[&str] = &[
        "path", "circle", "rect", "line", "polyline", "polygon", "ellipse", "g",
    ];
    const ALLOWED_ATTRS: &[&str] = &[
        "d",
        "cx",
        "cy",
        "r",
        "rx",
        "ry",
        "x",
        "y",
        "x1",
        "y1",
        "x2",
        "y2",
        "width",
        "height",
        "points",
        "fill",
        "stroke",
        "stroke-width",
        "stroke-linecap",
        "stroke-linejoin",
        "stroke-miterlimit",
        "stroke-dasharray",
        "stroke-dashoffset",
        "opacity",
        "fill-opacity",
        "stroke-opacity",
        "fill-rule",
        "clip-rule",
        "transform",
    ];
    let bytes = lower.as_bytes();
    let mut i = 0;
    let mut tag_stack: Vec<&str> = Vec::new();
    let mut seen_tag = false;
    while i < bytes.len() {
        if bytes[i] == b'<' {
            seen_tag = true;
            let mut j = i + 1;
            let is_closing = if j < bytes.len() && bytes[j] == b'/' {
                j += 1;
                true
            } else {
                false
            };
            let name_start = j;
            while j < bytes.len()
                && (bytes[j].is_ascii_alphanumeric() || bytes[j] == b'-' || bytes[j] == b':')
            {
                j += 1;
            }
            let tag_name = &lower[name_start..j];
            if tag_name.is_empty() || !ALLOWED_TAGS.contains(&tag_name) {
                return false;
            }
            // Parse attributes strictly until `>` or `/>`
            let mut self_closing = false;
            loop {
                while j < bytes.len() && matches!(bytes[j], b' ' | b'\t' | b'\n' | b'\r') {
                    j += 1;
                }
                if j >= bytes.len() {
                    return false;
                }
                if bytes[j] == b'>' {
                    j += 1;
                    break;
                }
                if bytes[j] == b'/' {
                    if is_closing || j + 1 >= bytes.len() || bytes[j + 1] != b'>' {
                        return false;
                    }
                    self_closing = true;
                    j += 2;
                    break;
                }
                if is_closing {
                    // Closing tags must not contain attributes
                    return false;
                }
                let attr_start = j;
                while j < bytes.len() && (bytes[j].is_ascii_alphanumeric() || bytes[j] == b'-') {
                    j += 1;
                }
                let attr_name = &lower[attr_start..j];
                if attr_name.is_empty() || !ALLOWED_ATTRS.contains(&attr_name) {
                    return false;
                }
                // Disallow whitespace before `=` to keep attribute syntax canonical
                if j >= bytes.len() || bytes[j] != b'=' {
                    return false;
                }
                j += 1;
                if j >= bytes.len() || (bytes[j] != b'"' && bytes[j] != b'\'') {
                    return false;
                }
                let quote = bytes[j];
                j += 1;
                let val_start = j;
                while j < bytes.len() && bytes[j] != quote {
                    if bytes[j] == b'<' || bytes[j] == b'>' {
                        return false;
                    }
                    j += 1;
                }
                if j >= bytes.len() {
                    return false;
                }
                let attr_val = &lower[val_start..j];
                if attr_val.contains("url(") || attr_val.contains("expression(") {
                    return false;
                }
                j += 1; // closing quote
            }
            if is_closing {
                if tag_stack.pop() != Some(tag_name) {
                    return false;
                }
            } else if !self_closing {
                tag_stack.push(tag_name);
            }
            i = j;
        } else if matches!(bytes[i], b' ' | b'\t' | b'\n' | b'\r') {
            i += 1;
        } else {
            // Reject stray text nodes or stray '>' outside geometric tags
            return false;
        }
    }
    seen_tag && tag_stack.is_empty()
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
        "textPrimary" | "text_primary" => Some("--text-1"),
        "textSecondary" | "text_secondary" => Some("--text-2"),
        "textTertiary" | "text_tertiary" => Some("--text-3"),
        "textQuaternary" | "text_quaternary" => Some("--text-4"),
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
                let num = pair[1]
                    .as_f64()
                    .ok_or(BundleParseError::InvalidField(field))?;
                out.push((k.to_string(), num));
            }
            Ok(out)
        }
        JsonValue::Object(entries) => {
            let mut out = Vec::with_capacity(entries.len());
            for (k, v) in entries {
                let num = v.as_f64().ok_or(BundleParseError::InvalidField(field))?;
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
                for item in items {
                    let t_obj = item
                        .as_object()
                        .ok_or(BundleParseError::InvalidField("tier_overrides"))?;
                    let surface_raw = obj_get(t_obj, "surface")
                        .and_then(|v| v.as_str())
                        .ok_or(BundleParseError::InvalidField("tier_overrides"))?;
                    let surface = SurfaceKind::from_str(&surface_raw.to_ascii_lowercase())
                        .ok_or(BundleParseError::InvalidField("tier_overrides"))?;
                    tier_overrides.push(TierOverride {
                        surface,
                        light_alpha: parse_opt_f64(t_obj, "light_alpha", "tier_overrides")?,
                        dark_alpha: parse_opt_f64(t_obj, "dark_alpha", "tier_overrides")?,
                        blur: parse_opt_f64(t_obj, "blur", "tier_overrides")?,
                        saturate: parse_opt_f64(t_obj, "saturate", "tier_overrides")?,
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
            ResourceConsent::Disabled,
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
            ResourceConsent::Disabled,
            RolloutChannel::Stable,
            "install-p",
        );
        verified_restored
            .import_state_json_verified(&snapshot, Some(&verifier), None)
            .expect("verified state snapshot should restore");
        assert_eq!(verified_restored.consent, ResourceConsent::AutoApplyCompatible);
        assert_eq!(verified_restored.channel, RolloutChannel::Beta);
        assert_eq!(verified_restored.active_version(), Some("1.2.0"));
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
}
