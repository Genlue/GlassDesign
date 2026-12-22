//! Zero-dependency Runtime Resources & Auto-Update engine for GlassDesign.
//!
//! Separates SDK code from visual runtime resources (tokens, colors, glass optics,
//! surface tiers, icons, and CSS variable overrides) so published applications can
//! independently receive visual refinements without repackaging—protected by:
//! - Explicit user consent gating (`ResourceConsent`)
//! - Schema & SemVer SDK compatibility checks
//! - Deterministic staged rollout channels & percentage bucketing
//! - Pure-Rust SHA-256 integrity & HMAC-SHA256 / pluggable Ed25519 signature verification
//! - Atomic activation, instant rollback, failure circuit-breaker, and offline embedded fallback

use crate::icons::icon_path;
use crate::tokens::{GlassOptics, GlassTierSpec, SurfaceKind};

/// Current schema version supported by this SDK.
pub const RUNTIME_RESOURCE_SCHEMA_VERSION: u32 = 1;

/// Default consecutive render failure threshold before automatic rollback.
pub const DEFAULT_MAX_FAILURES_BEFORE_ROLLBACK: u32 = 3;

/* ==========================================================================
   SemVer Compatibility
   ========================================================================== */

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct SemVer {
    pub major: u32,
    pub minor: u32,
    pub patch: u32,
}

impl SemVer {
    pub const fn new(major: u32, minor: u32, patch: u32) -> Self {
        Self {
            major,
            minor,
            patch,
        }
    }

    /// Parses `"major.minor.patch"` (optionally prefixed with `'v'` or suffixed with `"-..."` / `"+..."`).
    pub fn parse(raw: &str) -> Option<Self> {
        let trimmed = raw.trim().strip_prefix('v').unwrap_or(raw.trim());
        let core = trimmed
            .split(|c| c == '-' || c == '+')
            .next()
            .unwrap_or(trimmed);
        let mut parts = core.split('.');
        let major = parts.next()?.parse::<u32>().ok()?;
        let minor = parts.next()?.parse::<u32>().ok()?;
        let patch = parts.next()?.parse::<u32>().ok()?;
        if parts.next().is_some() {
            return None;
        }
        Some(Self {
            major,
            minor,
            patch,
        })
    }

    pub fn format(self) -> String {
        format!("{}.{}.{}", self.major, self.minor, self.patch)
    }
}

/// Checks whether `sdk` satisfies `[min_sdk, max_sdk]` (inclusive).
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
    /// Lowercase SHA-256 hex digest of `canonical_payload()`.
    pub sha256: String,
    /// Signature algorithm: `"hmac-sha256"`, `"ed25519"`, or `"none"` (rejected when key/verifier required).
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

impl RuntimeResourceBundle {
    /// Deterministic canonical serialization of all resource fields (excluding `sha256` and `signature`).
    /// Identical across Rust, Swift, Kotlin, and Node.js (`scripts/build-resource-bundle.mjs`).
    pub fn canonical_payload(&self) -> String {
        let mut out = String::new();
        out.push_str(&format!("schema={}\n", self.schema_version));
        out.push_str(&format!("id={}\n", self.bundle_id));
        out.push_str(&format!("version={}\n", self.version));
        out.push_str(&format!("min_sdk={}\n", self.min_sdk_version));
        out.push_str(&format!(
            "max_sdk={}\n",
            self.max_sdk_version.as_deref().unwrap_or("")
        ));
        out.push_str(&format!("channel={}\n", self.channel.as_str()));
        out.push_str(&format!("rollout={}\n", self.rollout_percent));
        out.push_str(&format!("published_at={}\n", self.published_at_epoch_s));
        out.push_str(&format!(
            "accent={}\n",
            self.accent_default.as_deref().unwrap_or("")
        ));

        let mut light = self.light_color_overrides.clone();
        light.sort_by(|a, b| a.0.cmp(&b.0));
        for (k, v) in light {
            out.push_str(&format!("light.{k}={v}\n"));
        }

        let mut dark = self.dark_color_overrides.clone();
        dark.sort_by(|a, b| a.0.cmp(&b.0));
        for (k, v) in dark {
            out.push_str(&format!("dark.{k}={v}\n"));
        }

        let mut optics = self.optics_overrides.clone();
        optics.sort_by(|a, b| a.0.cmp(&b.0));
        for (k, v) in optics {
            out.push_str(&format!("optics.{k}={v:.6}\n"));
        }

        let mut tiers = self.tier_overrides.clone();
        tiers.sort_by(|a, b| a.surface.as_str().cmp(b.surface.as_str()));
        for t in tiers {
            out.push_str(&format!(
                "tier.{}={},{},{},{}\n",
                t.surface.as_str(),
                t.light_alpha.map(|v| format!("{v:.4}")).unwrap_or_default(),
                t.dark_alpha.map(|v| format!("{v:.4}")).unwrap_or_default(),
                t.blur.map(|v| format!("{v:.4}")).unwrap_or_default(),
                t.saturate.map(|v| format!("{v:.4}")).unwrap_or_default(),
            ));
        }

        let mut icons = self.custom_icons.clone();
        icons.sort_by(|a, b| a.0.cmp(&b.0));
        for (k, v) in icons {
            out.push_str(&format!("icon.{k}={v}\n"));
        }

        let mut css_vars = self.css_var_overrides.clone();
        css_vars.sort_by(|a, b| a.0.cmp(&b.0));
        for (k, v) in css_vars {
            out.push_str(&format!("css.{k}={v}\n"));
        }

        out
    }

    /// Computes the canonical SHA-256 hex digest of this bundle's payload.
    pub fn compute_sha256(&self) -> String {
        sha256_hex(self.canonical_payload().as_bytes())
    }

    /// Signs the canonical payload using HMAC-SHA256 and populates `sha256`, `signature_alg`, `signature`.
    pub fn sign_hmac(&mut self, secret_key: &[u8]) {
        let payload = self.canonical_payload();
        self.sha256 = sha256_hex(payload.as_bytes());
        self.signature_alg = "hmac-sha256".to_string();
        self.signature = hmac_sha256_hex(secret_key, payload.as_bytes());
    }
}

/// Pluggable signature verifier so host platforms (CryptoKit / Android KeyStore / WebCrypto)
/// can supply native Ed25519 public-key verification alongside built-in HMAC-SHA256.
pub trait SignatureVerifier {
    fn verify(&self, algorithm: &str, payload: &[u8], signature_hex: &str) -> bool;
}

/// Built-in HMAC-SHA256 verifier.
pub struct HmacVerifier<'a>(pub &'a [u8]);

impl<'a> SignatureVerifier for HmacVerifier<'a> {
    fn verify(&self, algorithm: &str, payload: &[u8], signature_hex: &str) -> bool {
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
    if rollout_percent >= 100 {
        return true;
    }
    if rollout_percent == 0 {
        return false;
    }
    rollout_bucket(bundle_id, install_id) < rollout_percent
}

/* ==========================================================================
   Validation, Activation, Rollback & Circuit Breaker
   ========================================================================== */

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum BundleParseError {
    InvalidJson,
    MissingField(&'static str),
    InvalidField(&'static str),
}

impl BundleParseError {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::InvalidJson => "invalid_json",
            Self::MissingField(_) => "missing_field",
            Self::InvalidField(_) => "invalid_field",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum BundleValidationError {
    ConsentRequired,
    UnsupportedSchemaVersion,
    EmptyBundleId,
    InvalidVersion,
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
            Self::UnsupportedSchemaVersion => "unsupported_schema_version",
            Self::EmptyBundleId => "empty_bundle_id",
            Self::InvalidVersion => "invalid_version",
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
        }
    }

    /// True when no remote bundle is active and embedded SDK defaults are serving all resources.
    pub fn is_using_embedded_fallback(&self) -> bool {
        self.active.is_none()
    }

    pub fn active_version(&self) -> Option<&str> {
        self.active.as_ref().map(|b| b.version.as_str())
    }

    /// Validates a candidate bundle against consent, schema, SDK SemVer, channel, rollout,
    /// SHA-256 digest, and optional cryptographic signature verifier.
    pub fn validate_bundle(
        &self,
        bundle: &RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<(), BundleValidationError> {
        if self.circuit_breaker_tripped && !explicit_user_approval {
            return Err(BundleValidationError::CircuitBreakerTripped);
        }
        match self.consent {
            ResourceConsent::Disabled => return Err(BundleValidationError::ConsentRequired),
            ResourceConsent::NotifyOnly if !explicit_user_approval => {
                return Err(BundleValidationError::ConsentRequired);
            }
            _ => {}
        }
        if bundle.schema_version != RUNTIME_RESOURCE_SCHEMA_VERSION {
            return Err(BundleValidationError::UnsupportedSchemaVersion);
        }
        if bundle.bundle_id.trim().is_empty() {
            return Err(BundleValidationError::EmptyBundleId);
        }
        if SemVer::parse(&bundle.version).is_none() {
            return Err(BundleValidationError::InvalidVersion);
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

        let payload = bundle.canonical_payload();
        let computed = sha256_hex(payload.as_bytes());
        if !constant_time_eq_ignore_ascii_case(&computed, &bundle.sha256) {
            return Err(BundleValidationError::IntegrityMismatch);
        }

        if let Some(v) = verifier {
            if !v.verify(&bundle.signature_alg, payload.as_bytes(), &bundle.signature) {
                return Err(BundleValidationError::InvalidSignature);
            }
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
        self.validate_bundle(&bundle, verifier, explicit_user_approval)?;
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
        let bundle = RuntimeResourceBundle::from_json(raw_json)
            .map_err(|_| BundleValidationError::InvalidBundleJson)?;
        self.activate_bundle(bundle, verifier, explicit_user_approval)
    }

    /// Atomically rolls back to the previous verified bundle, or to embedded SDK defaults if none exists.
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
        RollbackResult {
            rolled_back: true,
            active_version: self.active.as_ref().map(|b| b.version.clone()),
            using_embedded_fallback: self.active.is_none(),
        }
    }

    /// Resets directly to embedded offline defaults (clearing both active and previous).
    pub fn reset_to_embedded(&mut self) {
        self.active = None;
        self.previous = None;
        self.consecutive_failures = 0;
    }

    /// Reports a render/application failure while a runtime bundle is active.
    /// Automatically rolls back and trips the circuit breaker once the failure threshold is reached.
    /// Returns `true` if automatic rollback was triggered.
    pub fn report_render_failure(&mut self) -> bool {
        if self.active.is_none() {
            return false;
        }
        self.consecutive_failures = self.consecutive_failures.saturating_add(1);
        if self.consecutive_failures >= self.max_failures_before_rollback.max(1) {
            self.rollback();
            self.circuit_breaker_tripped = true;
            return true;
        }
        false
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
    /// Returns an empty string when using embedded defaults.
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

fn is_safe_css_var_name(name: &str) -> bool {
    name.starts_with("--")
        && name.len() > 2
        && name
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'-' || b == b'_')
}

fn is_safe_css_value(val: &str) -> bool {
    let trimmed = val.trim();
    if trimmed.is_empty() {
        return false;
    }
    if trimmed
        .bytes()
        .any(|b| matches!(b, b';' | b'{' | b'}' | b'<' | b'>' | b'\r' | b'\n'))
    {
        return false;
    }
    let lower = trimmed.to_ascii_lowercase();
    !lower.contains("/*")
        && !lower.contains("url(")
        && !lower.contains("@import")
        && !lower.contains("expression(")
        && !lower.contains("javascript:")
}

/// Defense-in-depth sanitizer ensuring runtime custom icon SVG fragments cannot inject scripts
/// or break out of `<path d="..."/>` attributes.
fn is_safe_svg_fragment(raw: &str) -> bool {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return false;
    }
    if !trimmed.starts_with('<') {
        // Bare SVG path `d` string: allow only path commands, numbers, separators, and whitespace.
        return trimmed.bytes().all(|b| {
            b.is_ascii_alphanumeric()
                || matches!(b, b' ' | b'\t' | b'\n' | b'\r' | b'.' | b',' | b'+' | b'-')
        });
    }
    let lower = trimmed.to_ascii_lowercase();
    const FORBIDDEN: &[&str] = &[
        "<script",
        "<foreignobject",
        "<iframe",
        "<object",
        "<embed",
        "<animate",
        "<set",
        "<use",
        "<image",
        "<handler",
        "javascript:",
        "data:",
        "xlink:href",
        "href=",
    ];
    if FORBIDDEN.iter().any(|bad| lower.contains(bad)) {
        return false;
    }
    // Block any `on<event>=` attribute (including whitespace before `=`).
    let bytes = lower.as_bytes();
    let mut i = 0;
    while i + 3 < bytes.len() {
        let prev_is_sep = i == 0 || matches!(bytes[i - 1], b' ' | b'\t' | b'\n' | b'\r' | b'/' | b'"' | b'\'');
        if prev_is_sep && bytes[i] == b'o' && bytes[i + 1] == b'n' && bytes[i + 2].is_ascii_alphabetic() {
            let mut j = i + 2;
            while j < bytes.len() && bytes[j].is_ascii_alphabetic() {
                j += 1;
            }
            while j < bytes.len() && matches!(bytes[j], b' ' | b'\t' | b'\n' | b'\r') {
                j += 1;
            }
            if j < bytes.len() && bytes[j] == b'=' {
                return false;
            }
        }
        i += 1;
    }
    true
}

fn semantic_color_to_css_var(key: &str) -> Option<&'static str> {
    match key {
        "surfaceWindow" | "surface_window" => Some("--surface-window"),
        "surfaceContent" | "surface_content" => Some("--surface-content"),
        "surfaceElevated" | "surface_elevated" => Some("--surface-elevated"),
        "surfaceSunken" | "surface_sunken" => Some("--surface-sunken"),
        "surfaceCard" | "surface_card" => Some("--surface-card"),
        "surfaceCardHover" | "surface_card_hover" => Some("--surface-card-hover"),
        "textPrimary" | "text_primary" => Some("--text-1"),
        "textSecondary" | "text_secondary" => Some("--text-2"),
        "textTertiary" | "text_tertiary" => Some("--text-3"),
        "textGlass1" | "text_glass_1" => Some("--text-glass-1"),
        "textGlass2" | "text_glass_2" => Some("--text-glass-2"),
        "line" => Some("--line"),
        "lineSoft" | "line_soft" => Some("--line-soft"),
        "lineStrong" | "line_strong" => Some("--line-strong"),
        "lineHighlight" | "line_highlight" => Some("--line-highlight"),
        "accent" => Some("--accent"),
        "accentHover" | "accent_hover" => Some("--accent-hover"),
        "accentSoft" | "accent_soft" => Some("--accent-soft"),
        "danger" => Some("--danger"),
        "warning" => Some("--warning"),
        "success" => Some("--success"),
        _ => None,
    }
}

/* ==========================================================================
   Zero-Dependency RFC 8259 JSON Deserializer for RuntimeResourceBundle
   ========================================================================== */

const MAX_JSON_DEPTH: usize = 32;

#[allow(dead_code)]
#[derive(Debug, Clone)]
enum JsonValue {
    Null,
    Bool(bool),
    Number(f64),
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
            Self::Number(n) if n.is_finite() => Some(*n),
            _ => None,
        }
    }

    fn as_u64(&self) -> Option<u64> {
        let n = self.as_f64()?;
        if n >= 0.0 && n.fract() == 0.0 && n <= u64::MAX as f64 {
            Some(n as u64)
        } else {
            None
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
        let mut entries = Vec::new();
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
        if self.peek() == Some(b'-') {
            self.pos += 1;
        }
        let digits_start = self.pos;
        while matches!(self.peek(), Some(b'0'..=b'9')) {
            self.pos += 1;
        }
        if self.pos == digits_start {
            return Err(BundleParseError::InvalidJson);
        }
        if self.peek() == Some(b'.') {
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
        let num = raw
            .parse::<f64>()
            .map_err(|_| BundleParseError::InvalidJson)?;
        if !num.is_finite() {
            return Err(BundleParseError::InvalidJson);
        }
        Ok(JsonValue::Number(num))
    }
}

fn obj_get<'a>(entries: &'a [(String, JsonValue)], key: &str) -> Option<&'a JsonValue> {
    entries.iter().rev().find(|(k, _)| k == key).map(|(_, v)| v)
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
    /// Accepts both tuple arrays (`[["k", "v"]]`) and object maps (`{"k": "v"}`) for override collections.
    pub fn from_json(raw: &str) -> Result<Self, BundleParseError> {
        let root = JsonParser::new(raw).parse_root()?;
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
        let channel = obj_get(obj, "channel")
            .and_then(|v| v.as_str())
            .and_then(RolloutChannel::from_str)
            .unwrap_or(RolloutChannel::Stable);
        let rollout_percent = match obj_get(obj, "rollout_percent") {
            None => 100,
            Some(v) => v
                .as_u64()
                .and_then(|n| u8::try_from(n).ok())
                .ok_or(BundleParseError::InvalidField("rollout_percent"))?,
        };
        let published_at_epoch_s = match obj_get(obj, "published_at_epoch_s") {
            None => 0,
            Some(v) => v
                .as_u64()
                .ok_or(BundleParseError::InvalidField("published_at_epoch_s"))?,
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
            custom_icons: vec![("brand_spark".to_string(), "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z".to_string())],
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
    fn semver_compatibility_works() {
        assert!(is_sdk_compatible("0.15.16", "0.15.0", Some("0.16.0")));
        assert!(!is_sdk_compatible("0.14.9", "0.15.0", None));
        assert!(!is_sdk_compatible("0.17.0", "0.15.0", Some("0.16.9")));
        assert!(is_sdk_compatible("v0.15.16-rc.1", "0.15.0", None));
    }

    #[test]
    fn consent_and_signature_and_rollback_lifecycle() {
        let secret = b"glass-design-test-signing-key";
        let verifier = HmacVerifier(secret);
        let bundle = sample_bundle(secret);

        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::Disabled,
            RolloutChannel::Stable,
            "install-abc",
        );
        assert_eq!(
            mgr.activate_bundle(bundle.clone(), Some(&verifier), false),
            Err(BundleValidationError::ConsentRequired)
        );

        mgr.consent = ResourceConsent::AutoApplyCompatible;
        let receipt = mgr
            .activate_bundle(bundle.clone(), Some(&verifier), false)
            .expect("verified bundle should activate");
        assert_eq!(receipt.version, "1.2.0");
        assert!(!mgr.is_using_embedded_fallback());
        assert_eq!(
            mgr.resolve_icon("brand_spark").as_deref(),
            Some("M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z")
        );
        assert!((mgr.resolve_optics(GlassOptics::CAPSULE).dispersion - 0.25).abs() < 1e-6);
        assert!((mgr.resolve_tier(SurfaceKind::Capsule).blur - 9.5).abs() < 1e-6);

        let css = mgr.to_css_override_stylesheet();
        assert!(css.contains("--surface-card: #f7f8fa;"));
        assert!(css.contains("--r-md: 18px;"));

        // Tampered signature must fail
        let mut tampered = bundle.clone();
        tampered.signature = "00".repeat(32);
        assert_eq!(
            mgr.validate_bundle(&tampered, Some(&verifier), false),
            Err(BundleValidationError::InvalidSignature)
        );

        // Circuit breaker auto-rollback after 3 failures
        assert!(!mgr.report_render_failure());
        assert!(!mgr.report_render_failure());
        assert!(mgr.report_render_failure());
        assert!(mgr.is_using_embedded_fallback());
        assert!(mgr.circuit_breaker_tripped);
        assert_eq!(
            mgr.validate_bundle(&bundle, Some(&verifier), false),
            Err(BundleValidationError::CircuitBreakerTripped)
        );
    }

    #[test]
    fn css_injection_is_blocked() {
        let secret = b"k";
        let mut b = sample_bundle(secret);
        b.css_var_overrides
            .push(("--evil".to_string(), "red; } body { display:none".to_string()));
        b.sign_hmac(secret);
        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Stable,
            "u1",
        );
        mgr.activate_bundle(b, Some(&HmacVerifier(secret)), false)
            .unwrap();
        let css = mgr.to_css_override_stylesheet();
        assert!(!css.contains("--evil"));
    }

    #[test]
    fn json_bundle_round_trip_and_activation() {
        let secret = b"json-bundle-test-key";
        let expected = sample_bundle(secret);
        let json = format!(
            r##"{{
                "schema_version": 1,
                "bundle_id": "gd-liquid-27",
                "version": "1.2.0",
                "min_sdk_version": "0.15.0",
                "max_sdk_version": "0.99.0",
                "channel": "stable",
                "rollout_percent": 100,
                "published_at_epoch_s": 1766000000,
                "sha256": "{}",
                "signature_alg": "hmac-sha256",
                "signature": "{}",
                "accent_default": "#0a84ff",
                "light_color_overrides": [["surfaceCard", "#f7f8fa"]],
                "dark_color_overrides": {{"surfaceCard": "#24252a"}},
                "optics_overrides": [["dispersion", 0.25]],
                "tier_overrides": [{{"surface": "capsule", "light_alpha": 0.36, "dark_alpha": 0.38, "blur": 9.5, "saturate": 1.9}}],
                "custom_icons": [["brand_spark", "M12 2L15 9L22 12L15 15L12 22L9 15L2 12L9 9Z"]],
                "css_var_overrides": [["--r-md", "18px"]]
            }}"##,
            expected.sha256, expected.signature
        );

        let parsed = RuntimeResourceBundle::from_json(&json).expect("valid json should parse");
        assert_eq!(parsed, expected);

        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Stable,
            "install-json",
        );
        let receipt = mgr
            .activate_json_bundle(&json, Some(&HmacVerifier(secret)), false)
            .expect("signed json bundle should activate");
        assert_eq!(receipt.version, "1.2.0");

        assert_eq!(
            mgr.activate_json_bundle("{not valid json", None, true),
            Err(BundleValidationError::InvalidBundleJson)
        );
    }

    #[test]
    fn custom_icon_svg_and_css_breakout_injection_are_blocked() {
        let secret = b"svg-safety-key";
        let mut b = sample_bundle(secret);
        b.custom_icons.push((
            "evil_script".to_string(),
            "<script>alert(1)</script><path d=\"M0 0\"/>".to_string(),
        ));
        b.custom_icons.push((
            "evil_event".to_string(),
            "<path d=\"M0 0\" onFocus =\"alert(1)\"/>".to_string(),
        ));
        b.custom_icons.push((
            "evil_quote".to_string(),
            "M0 0\" onload=\"alert(1)".to_string(),
        ));
        b.css_var_overrides.push((
            "--evil-style".to_string(),
            "red</style><script>alert(1)</script>".to_string(),
        ));
        b.css_var_overrides.push((
            "--evil-url".to_string(),
            "URL(javascript:alert(1))".to_string(),
        ));
        b.sign_hmac(secret);
        let mut mgr = ResourceManager::new(
            "0.15.16",
            ResourceConsent::AutoApplyCompatible,
            RolloutChannel::Stable,
            "u-svg",
        );
        mgr.activate_bundle(b, Some(&HmacVerifier(secret)), false)
            .unwrap();
        assert!(mgr.resolve_custom_icon("brand_spark").is_some());
        assert!(mgr.resolve_custom_icon("evil_script").is_none());
        assert!(mgr.resolve_custom_icon("evil_event").is_none());
        assert!(mgr.resolve_custom_icon("evil_quote").is_none());
        let css = mgr.to_css_override_stylesheet();
        assert!(!css.contains("--evil-style"));
        assert!(!css.contains("--evil-url"));
    }
}
