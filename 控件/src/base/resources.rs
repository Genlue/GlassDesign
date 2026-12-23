//! Runtime Resources & Auto-Update integration for Windows / Web (`glass-design`).
//!
//! Wraps `glass_core::runtime_resources::ResourceManager` + `Ed25519KeyRing` in a reactive
//! Leptos context, persists consent/channel/verified bundles to `localStorage`, atomically
//! injects / removes `<style id="gd-runtime-resources">` in `<head>`, and syncs the active
//! bundle's `accent_default` into `Theme`'s runtime accent layer automatically.
//!
//! Manifest update flow (WASM): `check_for_updates()` fetches and verifies the signed Ed25519
//! manifest (pure-Rust `verify_and_select_manifest`), then either stores a pending candidate
//! (`NotifyOnly`) or downloads and activates it (`AutoApplyCompatible`). `apply_pending_update()`
//! performs explicit user-approved download + SHA-256 verification + bundle activation.

use leptos::prelude::*;
#[cfg(target_arch = "wasm32")]
use wasm_bindgen::JsCast;

pub use glass_core::runtime_resources::{
    is_eligible_for_rollout, is_safe_css_value, is_safe_svg_fragment, is_sdk_compatible,
    sha256_hex, ActivationReceipt, BundleParseError, BundleValidationError, Ed25519KeyRing,
    HmacVerifier, ResourceConsent, ResourceManager, RollbackResult, RolloutChannel,
    RuntimeResourceBundle, SignatureVerifier, TierOverride, RUNTIME_RESOURCE_SCHEMA_VERSION,
};

use glass_core::runtime_resources::SemVer;

use crate::base::install::VERSION;
use crate::base::theme::{Theme, ACCENT_CSS_VARS};

#[cfg(target_arch = "wasm32")]
const RUNTIME_STYLE_ID: &str = "gd-runtime-resources";
#[cfg(target_arch = "wasm32")]
const STORAGE_KEY: &str = "gd.runtime_resources.v1";
#[cfg(target_arch = "wasm32")]
const INSTALL_ID_STORAGE_KEY: &str = "gd.install_id.v1";
const MAX_MANIFEST_BYTES: usize = 64 * 1024;
const MAX_BUNDLE_BYTES: usize = 2 * 1024 * 1024;
const MANIFEST_CLOCK_SKEW_S: u64 = 300;

/// Options for [`RuntimeResources::provide_with_options`].
///
/// Offline cold-start: embed the app's trusted Ed25519 public keys in code via
/// `trusted_ed25519_keys` so `import_state_json_verified` can re-verify and immediately restore
/// previously activated `active`/`previous` bundles from `localStorage` without network access.
/// Public keys are NEVER trusted from `localStorage` — only compile-time / in-memory keys count.
#[derive(Clone, Debug)]
pub struct RuntimeResourceOptions {
    pub consent: ResourceConsent,
    pub channel: RolloutChannel,
    /// Explicit install id. `None`, empty, or `"local"` resolves to a persistent random UUID v4.
    pub install_id: Option<String>,
    pub manifest_url: Option<String>,
    /// `(key_id, public_key_hex)` pairs trusted by this app build.
    pub trusted_ed25519_keys: Vec<(String, String)>,
}

impl Default for RuntimeResourceOptions {
    fn default() -> Self {
        Self {
            consent: ResourceConsent::Disabled,
            channel: RolloutChannel::Stable,
            install_id: None,
            manifest_url: None,
            trusted_ed25519_keys: Vec::new(),
        }
    }
}

/// A manifest that passed signature verification and rollout/channel/SDK/replay policy checks.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct ManifestCandidate {
    pub file: String,
    pub file_sha256: String,
    pub version: String,
    pub bundle_sha256: String,
    pub generated_at_epoch_s: u64,
}

struct PendingUpdate {
    candidate: ManifestCandidate,
    #[cfg_attr(not(target_arch = "wasm32"), allow(dead_code))]
    manifest_url: String,
}

struct RuntimeResourcesState {
    manager: ResourceManager,
    keyring: Ed25519KeyRing,
    last_manifest_generated_at: u64,
    manifest_url: Option<String>,
    pending: Option<PendingUpdate>,
}

/// Reactive runtime visual resource controller provided by `GlassApp`, `GlassFrameworkApp`, and `bootstrap_with`.
#[derive(Clone, Copy)]
pub struct RuntimeResources {
    state: RwSignal<RuntimeResourcesState, LocalStorage>,
    revision: RwSignal<u64>,
    status: RwSignal<String>,
}

thread_local! {
    /// Process-wide fallback instance used only when no `RuntimeResources` context was provided
    /// above the caller. Anchored to its own long-lived root `Owner` so switching pages never
    /// disposes its sync `Effect`, and shared across all components so sibling subtrees (e.g. sidebar
    /// `Icon` vs a settings card) never end up with split-brain private resource managers.
    static SHARED_RESOURCES_FALLBACK: std::cell::RefCell<Option<(leptos::reactive::owner::Owner, RuntimeResources)>> =
        const { std::cell::RefCell::new(None) };
}

fn shared_resources_fallback() -> RuntimeResources {
    SHARED_RESOURCES_FALLBACK.with(|cell| {
        let mut slot = cell.borrow_mut();
        if let Some((_, ctx)) = slot.as_ref() {
            return *ctx;
        }
        let owner = leptos::reactive::owner::Owner::new_root(None);
        let ctx = owner.with(|| {
            let _theme = use_context::<Theme>().unwrap_or_else(Theme::provide);
            RuntimeResources::create_with_options(RuntimeResourceOptions::default(), true)
        });
        *slot = Some((owner, ctx));
        ctx
    })
}

impl RuntimeResources {
    /// Creates and provides a `RuntimeResources` context with explicit consent/channel/install_id.
    ///
    /// Explicit `install_id` values other than empty/`"local"` are honored; otherwise a persistent
    /// random UUID v4 stored in `localStorage` is used. Persisted safe preferences/quarantine and
    /// (if keys are already trusted in this call path) verified bundles are restored from storage.
    pub fn provide(
        consent: ResourceConsent,
        channel: RolloutChannel,
        install_id: impl Into<String>,
    ) -> Self {
        Self::create_with_options(
            RuntimeResourceOptions {
                consent,
                channel,
                install_id: Some(install_id.into()),
                manifest_url: None,
                trusted_ed25519_keys: Vec::new(),
            },
            false,
        )
    }

    /// Creates and provides a `RuntimeResources` context from full [`RuntimeResourceOptions`].
    ///
    /// Registers `options.trusted_ed25519_keys` in memory first, then runs verified restore of
    /// persisted state (`import_state_json_verified`), so offline cold start recovers previously
    /// verified bundles without ever trusting a stored public key. Explicit `options.consent` /
    /// `options.channel` win over persisted preferences; `Disabled` clears any restored bundles.
    pub fn provide_with_options(options: RuntimeResourceOptions) -> Self {
        Self::create_with_options(options, false)
    }

    /// Returns the existing context, or a single process-wide fallback instance with a persistent
    /// random `install_id` (restoring persisted preferences fail-closed). Using the shared fallback
    /// when no root context was provided prevents sibling subtrees (settings card vs sidebar icons)
    /// from each creating isolated private managers that never see each other's updates.
    pub fn use_or_provide() -> Self {
        use_context::<Self>().unwrap_or_else(shared_resources_fallback)
    }

    fn create_with_options(options: RuntimeResourceOptions, persisted_prefs_win: bool) -> Self {
        let install_id = options
            .install_id
            .as_deref()
            .map(str::trim)
            .filter(|id| !id.is_empty() && *id != "local")
            .map(str::to_string)
            .unwrap_or_else(persistent_install_id);

        let mut mgr = ResourceManager::new(VERSION, options.consent, options.channel, install_id);
        let mut keyring = Ed25519KeyRing::new();
        for (key_id, public_key_hex) in &options.trusted_ed25519_keys {
            keyring.add_key_hex(key_id.trim(), public_key_hex);
        }

        let mut last_manifest_generated_at = 0u64;
        let mut saved_manifest_url: Option<String> = None;
        if let Some(saved) = load_from_storage() {
            let (lg, mu) = decode_persisted_extras(&saved);
            if let Some(v) = lg {
                last_manifest_generated_at = last_manifest_generated_at.max(v);
            }
            saved_manifest_url = mu.filter(|u| is_valid_manifest_url(u));
            let now = current_epoch_s();
            if keyring.is_empty() {
                // Fail-closed: restores only safe preferences, quarantine, and high-water version.
                let _ = mgr.import_state_json(&saved);
            } else {
                let verifier = Some(&keyring as &dyn SignatureVerifier);
                let _ = mgr.import_state_json_verified(&saved, verifier, now);
            }
        }

        if persisted_prefs_win {
            if mgr.consent == ResourceConsent::Disabled {
                apply_consent_to_manager(&mut mgr, ResourceConsent::Disabled);
            }
        } else {
            mgr.channel = options.channel;
            apply_consent_to_manager(&mut mgr, options.consent);
        }

        let initial_url = options
            .manifest_url
            .as_deref()
            .map(str::trim)
            .filter(|u| !u.is_empty() && is_valid_manifest_url(u))
            .map(str::to_string)
            .or(saved_manifest_url);

        let initial_status = String::new();
        let ctx = Self {
            state: RwSignal::new_local(RuntimeResourcesState {
                manager: mgr,
                keyring,
                last_manifest_generated_at,
                manifest_url: initial_url,
                pending: None,
            }),
            revision: RwSignal::new(0),
            status: RwSignal::new(initial_status),
        };
        provide_context(ctx);

        // Single reactive sync point: every revision bump (activate / rollback / reset /
        // disable / key restore) reconciles <style id="gd-runtime-resources"> and Theme accent.
        // Reads only `revision` reactively; DOM/Theme writes never bump `revision` -> no loops.
        Effect::new(move |_| {
            let _ = ctx.revision.get();
            ctx.sync_visuals();
        });
        ctx.sync_visuals();
        ctx
    }

    fn sync_visuals(&self) {
        let (css, accent, accent_css_vars) = self.state.with_untracked(|s| {
            (
                css_override_for_manager(&s.manager),
                runtime_accent_for_manager(&s.manager),
                css_owned_accent_vars_for_manager(&s.manager),
            )
        });
        apply_runtime_css(&css);
        if let Some(theme) = use_context::<Theme>() {
            theme.apply_runtime_accent_layer(accent.as_deref(), &accent_css_vars);
        }
    }

    fn persist(&self) {
        let json = self.state.with_untracked(|s| {
            encode_persisted_json(
                &s.manager.export_state_json(),
                s.last_manifest_generated_at,
                s.manifest_url.as_deref(),
            )
        });
        save_to_storage(&json);
    }

    fn bump_revision(&self) {
        self.revision.update(|r| *r = r.wrapping_add(1));
    }

    fn set_status(&self, msg: impl Into<String>) {
        self.status.set(msg.into());
    }

    /// Registers a trusted Ed25519 public key (64-char hex) in memory (never persisted as trusted),
    /// then attempts verified restore of any persisted bundles from `localStorage`.
    pub fn add_trusted_ed25519_key(&self, key_id: impl Into<String>, public_key_hex: &str) -> bool {
        let key_id = key_id.into();
        let trimmed_id = key_id.trim();
        if trimmed_id.is_empty() {
            return false;
        }
        let mut ok = false;
        self.state.update(|s| {
            ok = s.keyring.add_key_hex(trimmed_id, public_key_hex);
        });
        if ok {
            self.restore_verified();
        }
        ok
    }

    /// Removes a trusted Ed25519 public key by `key_id` from the in-memory keyring.
    pub fn remove_trusted_ed25519_key(&self, key_id: &str) -> bool {
        let mut removed = false;
        self.state.update(|s| {
            removed = s.keyring.remove_key(key_id);
        });
        removed
    }

    /// Re-verifies the `localStorage` snapshot with the current in-memory keyring via
    /// `import_state_json_verified` and restores verified `active`/`previous` bundles.
    ///
    /// Never trusts keys from storage; tampered/expired/unsigned bundles are dropped by core,
    /// parse failures leave state untouched without panicking, and storage is not overwritten
    /// on failure so the correct key can still be registered later. Returns `true` if a verified
    /// bundle is active after the attempt.
    pub fn restore_verified(&self) -> bool {
        let mut ok = false;
        self.state.update(|s| {
            // Disabled consent never restores remote active bundles.
            if s.keyring.is_empty() || s.manager.consent == ResourceConsent::Disabled {
                return;
            }
            if let Some(saved) = load_from_storage() {
                let verifier = Some(&s.keyring as &dyn SignatureVerifier);
                if s.manager
                    .import_state_json_verified(&saved, verifier, current_epoch_s())
                    .is_ok()
                {
                    if let (Some(lg), _) = decode_persisted_extras(&saved) {
                        s.last_manifest_generated_at = s.last_manifest_generated_at.max(lg);
                    }
                    ok = s.manager.active.is_some();
                }
            }
        });
        self.bump_revision();
        ok
    }

    /// Non-reactive peek of whether any runtime bundle is currently active.
    pub fn has_active_bundle_untracked(&self) -> bool {
        self.state.with_untracked(|s| s.manager.active.is_some())
    }

    /// Reactive revision counter incremented whenever consent, channel, or active bundle changes.
    pub fn revision(&self) -> ReadSignal<u64> {
        self.revision.read_only()
    }

    /// Current user consent mode for runtime visual resource updates (reactive).
    pub fn consent(&self) -> ResourceConsent {
        let _ = self.revision.get();
        self.state.with_untracked(|s| s.manager.consent)
    }

    /// Updates user consent, persists to `localStorage`, and increments `revision`.
    ///
    /// `Disabled` immediately unloads remote resources via `manager.disable_and_clear()`
    /// (clears active/previous bundles, failure count, and circuit breaker; preserves high-water
    /// and quarantine). The `revision` Effect removes the injected `<style>` and clears the
    /// runtime accent override, restoring embedded defaults and the user's base accent.
    pub fn set_consent(&self, consent: ResourceConsent) {
        self.state.update(|s| {
            apply_consent_to_manager(&mut s.manager, consent);
            if consent == ResourceConsent::Disabled {
                s.pending = None;
            }
        });
        self.persist();
        match consent {
            ResourceConsent::Disabled => {
                self.set_status("已停用远程资源并恢复内置默认");
            }
            ResourceConsent::NotifyOnly => {
                self.set_status("已启用「仅通知」模式，手动检查更新后由你确认应用");
            }
            ResourceConsent::AutoApplyCompatible => {
                self.set_status("已启用自动应用兼容的已验签资源");
            }
        }
        self.bump_revision();
    }

    /// Current rollout channel (`Stable` / `Beta` / `Canary`) (reactive).
    pub fn channel(&self) -> RolloutChannel {
        let _ = self.revision.get();
        self.state.with_untracked(|s| s.manager.channel)
    }

    /// Updates rollout channel, persists to `localStorage`, and increments `revision`.
    pub fn set_channel(&self, channel: RolloutChannel) {
        self.state.update(|s| {
            s.manager.channel = channel;
            // Channel change invalidates any pending candidate verified for the old channel.
            s.pending = None;
        });
        self.persist();
        self.bump_revision();
    }

    /// Returns `true` when serving embedded SDK defaults (offline or rolled back).
    pub fn is_using_embedded_fallback(&self) -> bool {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.manager.is_using_embedded_fallback())
    }

    /// Returns `true` when automatic rollback to embedded fallback has tripped the circuit breaker.
    pub fn is_circuit_breaker_tripped(&self) -> bool {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.manager.circuit_breaker_tripped)
    }

    /// Active runtime bundle version, or `None` if using embedded defaults (reactive).
    pub fn active_version(&self) -> Option<String> {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.manager.active_version().map(|v| v.to_string()))
    }

    /// Version of the `previous` bundle available for rollback, if any (reactive).
    pub fn previous_version(&self) -> Option<String> {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.manager.previous.as_ref().map(|b| b.version.clone()))
    }

    /// Whether `rollback()` has a `previous` bundle to return to (reactive).
    pub fn can_rollback(&self) -> bool {
        self.previous_version().is_some()
    }

    /// Serialized JSON of the currently active bundle (unsigned/export representation), if any.
    pub fn active_bundle_json(&self) -> Option<String> {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.manager.active.as_ref().map(|b| b.to_json()))
    }

    /// Install id used for rollout bucketing in this instance.
    pub fn install_id(&self) -> String {
        self.state.with_untracked(|s| s.manager.install_id.clone())
    }

    /// Validates and atomically activates a runtime resource bundle using either an explicit
    /// `verifier` or the registered Ed25519 keyring (fail-closed when neither is present).
    pub fn activate_bundle(
        &self,
        bundle: RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        let now = current_epoch_s();
        let mut outcome: Result<ActivationReceipt, BundleValidationError> =
            Err(BundleValidationError::ConsentRequired);
        self.state.update(|s| {
            let eff_verifier: Option<&dyn SignatureVerifier> = match verifier {
                Some(v) => Some(v),
                None if !s.keyring.is_empty() => Some(&s.keyring),
                None => None,
            };
            outcome =
                s.manager
                    .activate_bundle_at(bundle, eff_verifier, now, explicit_user_approval);
        });
        if let Ok(receipt) = &outcome {
            self.persist();
            self.set_status(format!("已应用 v{}", receipt.version));
            self.bump_revision();
        }
        outcome
    }

    /// Parses a JSON runtime resource bundle (matching `scripts/build-resource-bundle.mjs`)
    /// and atomically activates it with DOM stylesheet patching.
    pub fn activate_json_bundle(
        &self,
        raw_json: &str,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        let bundle = RuntimeResourceBundle::from_json(raw_json)
            .map_err(|_| BundleValidationError::InvalidBundleJson)?;
        self.activate_bundle(bundle, verifier, explicit_user_approval)
    }

    /// Rolls back to the previous verified bundle (`previous`).
    ///
    /// Per locked cross-platform contract, when there is no `previous` bundle this returns
    /// `rolled_back = false` and leaves `active` unchanged. Use `reset_to_embedded()` to return
    /// to built-in defaults unconditionally.
    pub fn rollback(&self) -> RollbackResult {
        let mut res = RollbackResult {
            rolled_back: false,
            active_version: None,
            using_embedded_fallback: true,
        };
        self.state.update(|s| {
            res = s.manager.rollback();
        });
        self.persist();
        if res.rolled_back {
            self.set_status(match &res.active_version {
                Some(v) => format!("已回滚至 v{v}"),
                None => "已回滚至内置默认".to_string(),
            });
        } else {
            self.set_status("没有可回退的上一版本（如需回到内置默认请使用恢复内置默认）");
        }
        self.bump_revision();
        res
    }

    /// Resets directly to embedded offline defaults and clears the circuit breaker
    /// (keeps the current `consent` setting).
    pub fn reset_to_embedded(&self) {
        self.state.update(|s| {
            s.manager.reset_to_embedded();
        });
        self.persist();
        self.set_status("已恢复内置默认视觉资源");
        self.bump_revision();
    }

    /// Clears the circuit breaker after an incident has been resolved.
    pub fn reset_circuit_breaker(&self) {
        self.state.update(|s| {
            s.manager.reset_circuit_breaker();
        });
        self.persist();
        self.bump_revision();
    }

    /// Reports a render failure; automatically rolls back and clears overrides when threshold is met.
    pub fn report_render_failure(&self) -> bool {
        let mut triggered = false;
        self.state.update(|s| {
            triggered = s.manager.report_render_failure();
        });
        if triggered {
            self.persist();
            self.bump_revision();
        }
        triggered
    }

    /// Resolves an icon SVG `d` path with active runtime bundle custom icons taking precedence.
    pub fn resolve_icon(&self, key: &str) -> Option<String> {
        let _ = self.revision.get();
        self.state.with_untracked(|s| s.manager.resolve_icon(key))
    }

    /// Resolves an active runtime bundle custom icon override without falling back to built-ins.
    pub fn resolve_custom_icon(&self, key: &str) -> Option<String> {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.manager.resolve_custom_icon(key))
    }

    // ==========================================================================
    // Manifest URL / status / pending state & HTTP update flow
    // ==========================================================================

    /// Sets or clears the manifest URL. Accepts only `https://...` or local development
    /// `http://127.0.0.1` / `http://localhost` (rejects remote plaintext HTTP). Persisted locally.
    pub fn set_manifest_url(&self, url: Option<String>) {
        match normalize_manifest_url_input(url) {
            Ok(None) => {
                self.state.update(|s| s.manifest_url = None);
                self.persist();
                self.bump_revision();
                self.set_status("已清除更新地址");
            }
            Ok(Some(clean)) => {
                self.state.update(|s| s.manifest_url = Some(clean));
                self.persist();
                self.bump_revision();
                self.set_status("更新地址已保存");
            }
            Err(()) => {
                self.set_status(
                    "更新地址无效：仅支持 https:// 或本机 http://127.0.0.1 / http://localhost",
                );
            }
        }
    }

    /// Current manifest URL, if configured (reactive via `revision`).
    pub fn manifest_url(&self) -> Option<String> {
        let _ = self.revision.get();
        self.state.with_untracked(|s| s.manifest_url.clone())
    }

    /// Human-readable status message from the last update/consent/rollback operation (reactive).
    pub fn status_message(&self) -> String {
        self.status.get()
    }

    /// Reactive read-only handle for [`RuntimeResources::status_message`].
    pub fn status_signal(&self) -> ReadSignal<String> {
        self.status.read_only()
    }

    /// Whether a verified `NotifyOnly` candidate is waiting for user confirmation (reactive).
    pub fn has_pending_update(&self) -> bool {
        let _ = self.revision.get();
        self.state.with_untracked(|s| s.pending.is_some())
    }

    /// Version string of the pending verified candidate, if any (reactive).
    pub fn pending_version(&self) -> Option<String> {
        let _ = self.revision.get();
        self.state
            .with_untracked(|s| s.pending.as_ref().map(|p| p.candidate.version.clone()))
    }

    /// Checks the configured manifest URL for updates. Never contacts the network when consent
    /// is `Disabled`, `manifest_url` is missing, or no trusted Ed25519 public key is registered.
    ///
    /// `NotifyOnly` stores a verified candidate for `apply_pending_update()`; `AutoApplyCompatible`
    /// downloads, hash-checks, signature-verifies, and activates compatible updates automatically.
    pub fn check_for_updates(&self) {
        #[cfg(target_arch = "wasm32")]
        {
            let (consent, url, has_keys) = self.state.with_untracked(|s| {
                (
                    s.manager.consent,
                    s.manifest_url.clone(),
                    !s.keyring.is_empty(),
                )
            });
            if consent == ResourceConsent::Disabled {
                self.set_status("未开启远程资源授权（Disabled 绝不联网）");
                return;
            }
            let Some(url) = url.filter(|u| is_valid_manifest_url(u)) else {
                self.set_status("未配置有效的更新地址");
                return;
            };
            if !has_keys {
                self.set_status("未配置可信公钥，无法验签清单");
                return;
            }
            self.set_status("正在检查更新…");
            let this = *self;
            wasm_bindgen_futures::spawn_local(async move {
                let raw_manifest = match fetch_text_limited(&url, MAX_MANIFEST_BYTES).await {
                    Ok(t) => t,
                    Err(e) => {
                        this.set_status(format!("拉取清单失败：{e}"));
                        return;
                    }
                };
                let (keyring, channel, install_id, sdk, high_water, active_bundle, last_gen) =
                    this.state.with_untracked(|s| {
                        (
                            s.keyring.clone(),
                            s.manager.channel,
                            s.manager.install_id.clone(),
                            s.manager.sdk_version.clone(),
                            s.manager.high_water_version.clone(),
                            s.manager.active.clone(),
                            s.last_manifest_generated_at,
                        )
                    });
                let now = current_epoch_s().unwrap_or(0);
                let checked = verify_and_select_manifest(
                    &raw_manifest,
                    &keyring,
                    channel,
                    &sdk,
                    &install_id,
                    high_water.as_deref(),
                    active_bundle.as_ref(),
                    last_gen,
                    now,
                );
                let candidate = match checked {
                    Ok(c) => c,
                    Err(code) => {
                        let msg = match code.as_str() {
                            "rollout_not_eligible" => "当前设备不在本次灰度范围内".to_string(),
                            "version_replay" => "当前已是最新版本或不允许降级".to_string(),
                            _ => format!("清单校验未通过：{code}"),
                        };
                        this.set_status(msg);
                        return;
                    }
                };

                // NOTE: do NOT advance `last_manifest_generated_at` on manifest verification alone
                // (or NotifyOnly PendingApproval): a failed download/404 must never lock out updates.
                let latest_consent = this.consent_untracked();
                if latest_consent == ResourceConsent::Disabled {
                    return;
                }
                // Already running the exact same bundle (same precedence + sha) -> idempotent no-op.
                let already_active = this.state.with_untracked(|s| {
                    s.manager.active.as_ref().map(|b| {
                        b.sha256.eq_ignore_ascii_case(&candidate.bundle_sha256)
                            && same_version_precedence(&b.version, &candidate.version)
                    })
                });
                if already_active == Some(true) {
                    this.state.update(|s| {
                        s.last_manifest_generated_at = advance_manifest_watermark(
                            s.last_manifest_generated_at,
                            candidate.generated_at_epoch_s,
                        );
                    });
                    this.persist();
                    this.set_status(format!("当前已是最新版本 v{}", candidate.version));
                    this.bump_revision();
                    return;
                }

                match latest_consent {
                    ResourceConsent::NotifyOnly => {
                        let ver = candidate.version.clone();
                        this.state.update(|s| {
                            s.pending = Some(PendingUpdate {
                                candidate,
                                manifest_url: url,
                            });
                        });
                        this.persist();
                        this.set_status(format!("发现新版 v{ver}，点击应用"));
                        this.bump_revision();
                    }
                    ResourceConsent::AutoApplyCompatible => {
                        this.state.update(|s| {
                            s.pending = Some(PendingUpdate {
                                candidate,
                                manifest_url: url,
                            });
                        });
                        this.persist();
                        this.bump_revision();
                        this.download_and_apply_pending(false).await;
                    }
                    ResourceConsent::Disabled => {}
                }
            });
        }
        #[cfg(not(target_arch = "wasm32"))]
        {
            self.set_status("当前平台不支持在线检查更新");
        }
    }

    #[cfg(target_arch = "wasm32")]
    fn consent_untracked(&self) -> ResourceConsent {
        self.state.with_untracked(|s| s.manager.consent)
    }

    /// Applies the pending verified candidate (for `NotifyOnly` user confirmation). Downloads the
    /// bundle, verifies raw-byte SHA-256 against the signed manifest, and activates via core's
    /// `activate_json_bundle` (which re-verifies canonical SHA-256, Ed25519 signature, consent, etc.).
    pub fn apply_pending_update(&self) {
        #[cfg(target_arch = "wasm32")]
        {
            if self.consent_untracked() == ResourceConsent::Disabled {
                self.set_status("未开启远程资源授权，未执行下载");
                return;
            }
            let has_pending = self.state.with_untracked(|s| s.pending.is_some());
            if !has_pending {
                self.set_status("暂无待应用的更新");
                return;
            }
            let this = *self;
            wasm_bindgen_futures::spawn_local(async move {
                this.download_and_apply_pending(true).await;
            });
        }
        #[cfg(not(target_arch = "wasm32"))]
        {
            self.set_status("当前平台不支持在线更新");
        }
    }

    #[cfg(target_arch = "wasm32")]
    async fn download_and_apply_pending(&self, explicit_user_approval: bool) {
        if self.consent_untracked() == ResourceConsent::Disabled {
            self.set_status("未开启远程资源授权，未执行下载");
            return;
        }
        let pending_info = self.state.with_untracked(|s| {
            s.pending
                .as_ref()
                .map(|p| (p.candidate.clone(), p.manifest_url.clone()))
        });
        let Some((candidate, manifest_url)) = pending_info else {
            self.set_status("暂无待应用的更新");
            return;
        };
        if !is_safe_bundle_file(&candidate.file) || !is_valid_manifest_url(&manifest_url) {
            self.set_status("更新包文件名或来源地址不安全，已拒绝下载");
            return;
        }
        let Some(bundle_url) = resolve_bundle_url(&manifest_url, &candidate.file) else {
            self.set_status("无法解析更新包下载地址");
            return;
        };

        self.set_status(format!("正在下载更新包 v{}…", candidate.version));
        let bytes = match fetch_bytes_limited(&bundle_url, MAX_BUNDLE_BYTES).await {
            Ok(b) => b,
            Err(e) => {
                self.set_status(format!("下载更新包失败：{e}"));
                return;
            }
        };
        // Hash the EXACT raw response bytes BEFORE any UTF-8 decoding / BOM stripping / re-encoding.
        let raw_sha = sha256_hex(&bytes);
        if !raw_sha.eq_ignore_ascii_case(&candidate.file_sha256) {
            self.set_status("更新包 SHA-256 与签名清单不符，已拒绝");
            return;
        }
        let raw = match decode_utf8_json_bytes(&bytes) {
            Ok(text) => text,
            Err(e) => {
                self.set_status(format!("更新包编码无效：{e}"));
                return;
            }
        };
        // Bind bundle's canonical sha256 and version to what the manifest attested.
        match RuntimeResourceBundle::from_json(&raw) {
            Ok(b)
                if b.sha256.eq_ignore_ascii_case(&candidate.bundle_sha256)
                    && b.version == candidate.version => {}
            Ok(_) => {
                self.set_status("更新包内容与签名清单摘要不一致，已拒绝");
                return;
            }
            Err(_) => {
                self.set_status("更新包 JSON 解析失败，已拒绝");
                return;
            }
        }

        // Re-check consent right before applying (user may have disabled mid-download).
        if self.consent_untracked() == ResourceConsent::Disabled {
            self.set_status("授权已关闭，已取消应用更新");
            return;
        }
        match self.activate_json_bundle(&raw, None, explicit_user_approval) {
            Ok(receipt) => {
                self.state.update(|s| {
                    s.pending = None;
                    s.last_manifest_generated_at = advance_manifest_watermark(
                        s.last_manifest_generated_at,
                        candidate.generated_at_epoch_s,
                    );
                });
                self.persist();
                self.set_status(format!("已应用 v{}", receipt.version));
                self.bump_revision();
            }
            Err(e) => {
                self.set_status(format!("应用更新失败：{}", e.as_str()));
                self.bump_revision();
            }
        }
    }
}

/* ==========================================================================
Pure policy helpers (native-testable)
========================================================================== */

fn apply_consent_to_manager(mgr: &mut ResourceManager, consent: ResourceConsent) {
    if consent == ResourceConsent::Disabled {
        mgr.disable_and_clear();
    } else {
        mgr.consent = consent;
    }
}

fn css_override_for_manager(mgr: &ResourceManager) -> String {
    if mgr.consent == ResourceConsent::Disabled || mgr.active.is_none() {
        String::new()
    } else {
        mgr.to_css_override_stylesheet()
    }
}

/// Only a valid hex `accent_default` participates in inline accent derivation. Never falls back
/// to `light_color_overrides["accent"]` (which belongs to the stylesheet layer).
fn runtime_accent_for_manager(mgr: &ResourceManager) -> Option<String> {
    if mgr.consent == ResourceConsent::Disabled {
        return None;
    }
    let active = mgr.active.as_ref()?;
    accent_default_hex(active.accent_default.as_deref())
}

fn accent_default_hex(raw: Option<&str>) -> Option<String> {
    raw.map(str::trim)
        .filter(|s| !s.is_empty() && glass_core::theme::parse_hex(s).is_some())
        .map(str::to_string)
}

fn css_owned_accent_vars_for_manager(mgr: &ResourceManager) -> Vec<&'static str> {
    if mgr.consent == ResourceConsent::Disabled {
        return Vec::new();
    }
    match mgr.active.as_ref() {
        Some(bundle) => css_owned_accent_vars_for_bundle(bundle),
        None => Vec::new(),
    }
}

/// Accent CSS variables emitted into `<style id="gd-runtime-resources">` by core's
/// `to_css_override_stylesheet` (from `accent_default`, semantic light/dark color overrides, or
/// `css_var_overrides`). These variables must NOT be set on `<html>` inline style.
fn css_owned_accent_vars_for_bundle(bundle: &RuntimeResourceBundle) -> Vec<&'static str> {
    let semantic_var = |key: &str| -> Option<&'static str> {
        match key {
            "accent" => Some("--accent"),
            "accentHover" | "accent_hover" => Some("--accent-hover"),
            "accentSoft" | "accent_soft" => Some("--accent-soft"),
            "accentRing" | "accent_ring" => Some("--accent-ring"),
            "textOnAccent" | "text_on_accent" => Some("--text-on-accent"),
            _ => None,
        }
    };
    ACCENT_CSS_VARS
        .iter()
        .copied()
        .filter(|var| {
            if *var == "--accent" {
                if let Some(a) = bundle.accent_default.as_deref() {
                    if is_safe_css_value(a) {
                        return true;
                    }
                }
            }
            if *var == "--accent-rgb" {
                if let Some(a) = bundle.accent_default.as_deref() {
                    let s = a.trim();
                    if s.len() == 7
                        && s.starts_with('#')
                        && s[1..].bytes().all(|b| b.is_ascii_hexdigit())
                    {
                        return true;
                    }
                }
            }
            let in_color_overrides = bundle
                .light_color_overrides
                .iter()
                .chain(bundle.dark_color_overrides.iter())
                .any(|(k, v)| {
                    semantic_var(k.as_str()) == Some(*var) && is_safe_css_value(v)
                });
            let in_css_var_overrides = bundle.css_var_overrides.iter().any(|(k, v)| {
                k == var
                    && glass_core::runtime_resources::is_safe_css_var_name(k)
                    && is_safe_css_value(v)
            });
            in_color_overrides || in_css_var_overrides
        })
        .collect()
}

fn same_version_precedence(a: &str, b: &str) -> bool {
    match (SemVer::parse(a), SemVer::parse(b)) {
        (Some(x), Some(y)) => x == y,
        _ => false,
    }
}

/// Monotonic `max` merge for `last_manifest_generated_at`. Only called after activation succeeds
/// (or when candidate is already the exact active bundle), never on manifest check / pending only.
#[cfg(any(target_arch = "wasm32", test))]
fn advance_manifest_watermark(current: u64, applied_generated_at: u64) -> u64 {
    current.max(applied_generated_at)
}

/// Pure filename validation matching `^[A-Za-z0-9][A-Za-z0-9._-]*\.json$` (len <= 128, no `..`).
pub fn is_safe_bundle_file(file: &str) -> bool {
    if file.is_empty() || file.len() > 128 || file.contains("..") || !file.ends_with(".json") {
        return false;
    }
    let Some(prefix) = file.strip_suffix(".json") else {
        return false;
    };
    let mut bytes = prefix.bytes();
    match bytes.next() {
        Some(b) if b.is_ascii_alphanumeric() => {}
        _ => return false,
    }
    bytes.all(|b| b.is_ascii_alphanumeric() || matches!(b, b'.' | b'_' | b'-'))
}

fn normalize_manifest_url_input(url: Option<String>) -> Result<Option<String>, ()> {
    match url.as_deref().map(str::trim) {
        None | Some("") => Ok(None),
        Some(raw) if is_valid_manifest_url(raw) => Ok(Some(raw.to_string())),
        Some(_) => Err(()),
    }
}

/// Only `https://` with a non-empty host (and no embedded credentials), or development loopback
/// `http://127.0.0.1` / `http://localhost`.
pub fn is_valid_manifest_url(url: &str) -> bool {
    if url.is_empty()
        || url != url.trim()
        || url
            .bytes()
            .any(|b| b.is_ascii_whitespace() || b < 0x20 || b >= 0x7f)
    {
        return false;
    }
    if let Some(rest) = url.strip_prefix("https://") {
        let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
        return !authority.is_empty() && !authority.contains('@') && !authority.starts_with(':');
    }
    for host in ["127.0.0.1", "localhost"] {
        let prefix = format!("http://{host}");
        if let Some(tail) = url.strip_prefix(&prefix) {
            return tail.is_empty()
                || tail.starts_with('/')
                || tail.starts_with(':')
                || tail.starts_with('?')
                || tail.starts_with('#');
        }
    }
    false
}

/// Pure, fail-closed manifest verifier + policy filter. Callable natively and in WASM.
///
/// Steps:
/// 1. Size cap (64 KB) + strict RFC 8259 parse (rejects duplicate keys, invalid types, bad numbers,
///    unsafe `bundle_file`, non-lowercase channel, non-ed25519 shape, >100 `rollout_percent`).
/// 2. `signature_alg == "ed25519"` and exact trimmed `key_id` match in `Ed25519KeyRing` (no
///    `count == 1` fallback) over the canonical 13-line payload.
/// 3. Schema == 1, exact channel match, SDK compatibility, expiry, `published_at <= now + 300`.
/// 4. Anti-downgrade / version replay by SemVer precedence: candidate `< high_water` rejected;
///    `== high_water` allowed ONLY if `active` has equal version precedence and equal `sha256`
///    (ASCII case-insensitive). Same precedence as `active` with different sha -> `version_replay`.
///    `generated_at < last_manifest_generated_at` rejected (`manifest_stale_generated_at`);
///    `>=` accepted (same-second signed releases pass; `version_replay`/high_water gate content).
/// 5. Rollout bucketing on `bundle_file` (`is_eligible_for_rollout(&bundle_file, install_id, rollout_percent)`).
#[allow(clippy::too_many_arguments)]
pub fn verify_and_select_manifest(
    raw_manifest: &str,
    keyring: &Ed25519KeyRing,
    expected_channel: RolloutChannel,
    sdk_version: &str,
    install_id: &str,
    high_water_version: Option<&str>,
    active_bundle: Option<&RuntimeResourceBundle>,
    last_manifest_generated_at: u64,
    now_epoch_s: u64,
) -> Result<ManifestCandidate, String> {
    if raw_manifest.len() > MAX_MANIFEST_BYTES {
        return Err("manifest_too_large".to_string());
    }
    let doc = ManifestDoc::from_json(raw_manifest)?;
    if doc.signature_alg != "ed25519" {
        return Err("unsupported_signature_alg".to_string());
    }
    if keyring.is_empty() {
        return Err("no_trusted_keys".to_string());
    }
    let key_id = doc.key_id.trim();
    if key_id.is_empty() {
        return Err("invalid_field:key_id".to_string());
    }
    let canonical = doc.canonical_payload();
    if !SignatureVerifier::verify(
        keyring,
        "ed25519",
        Some(key_id),
        canonical.as_bytes(),
        &doc.signature,
    ) {
        return Err("invalid_signature".to_string());
    }

    if doc.schema_version != u64::from(RUNTIME_RESOURCE_SCHEMA_VERSION) {
        return Err("unsupported_schema_version".to_string());
    }
    if doc.channel != expected_channel {
        return Err("channel_mismatch".to_string());
    }
    if !is_sdk_compatible(
        sdk_version,
        &doc.min_sdk_version,
        doc.max_sdk_version.as_deref(),
    ) {
        return Err("sdk_incompatible".to_string());
    }
    if let Some(exp) = doc.expires_at_epoch_s {
        if now_epoch_s > exp {
            return Err("manifest_expired".to_string());
        }
    }
    if doc.published_at_epoch_s > now_epoch_s.saturating_add(MANIFEST_CLOCK_SKEW_S) {
        return Err("published_in_future".to_string());
    }

    let cand_ver = SemVer::parse(&doc.version).ok_or_else(|| "invalid_version".to_string())?;
    if let Some(hw_raw) = high_water_version {
        let hw = SemVer::parse(hw_raw).ok_or_else(|| "version_replay".to_string())?;
        if cand_ver < hw {
            return Err("version_replay".to_string());
        }
        if cand_ver == hw {
            let idempotent = active_bundle
                .map(|active| {
                    same_version_precedence(&active.version, &doc.version)
                        && active.sha256.eq_ignore_ascii_case(&doc.bundle_sha256)
                })
                .unwrap_or(false);
            if !idempotent {
                return Err("version_replay".to_string());
            }
        }
    }

    if let Some(active) = active_bundle {
        if same_version_precedence(&active.version, &doc.version)
            && !active.sha256.eq_ignore_ascii_case(&doc.bundle_sha256)
        {
            return Err("version_replay".to_string());
        }
    }

    if doc.generated_at_epoch_s < last_manifest_generated_at {
        return Err("manifest_stale_generated_at".to_string());
    }

    // Locked cross-platform rollout key: `bundle_file`.
    if !is_eligible_for_rollout(&doc.bundle_file, install_id, doc.rollout_percent) {
        return Err("rollout_not_eligible".to_string());
    }

    Ok(ManifestCandidate {
        file: doc.bundle_file,
        file_sha256: doc.bundle_file_sha256,
        version: doc.version,
        bundle_sha256: doc.bundle_sha256,
        generated_at_epoch_s: doc.generated_at_epoch_s,
    })
}

#[derive(Debug)]
struct ManifestDoc {
    schema_version: u64,
    generated_at_epoch_s: u64,
    channel: RolloutChannel,
    key_id: String,
    bundle_file: String,
    bundle_file_sha256: String,
    bundle_sha256: String,
    version: String,
    min_sdk_version: String,
    max_sdk_version: Option<String>,
    rollout_percent: u8,
    published_at_epoch_s: u64,
    expires_at_epoch_s: Option<u64>,
    signature_alg: String,
    signature: String,
}

fn is_hex_of_len(s: &str, n: usize) -> bool {
    s.len() == n && s.bytes().all(|b| b.is_ascii_hexdigit())
}

/// Strict SemVer 2.0 validation for signed manifests: `major.minor.patch` in `0..=i32::MAX`
/// without leading zeros, optional valid prerelease, and build metadata containing only
/// `[0-9A-Za-z-]` identifiers in non-empty dot-separated segments (overall charset `[0-9A-Za-z.-]`).
fn is_valid_semver_text(s: &str) -> bool {
    if s.is_empty() || s != s.trim() || s.len() > 64 || !s.is_ascii() {
        return false;
    }
    let (core_pre, build) = match s.split_once('+') {
        Some((cp, b)) => (cp, Some(b)),
        None => (s, None),
    };
    if let Some(b) = build {
        if !valid_semver_identifiers(b, false) {
            return false;
        }
    }
    let (core, pre) = match core_pre.split_once('-') {
        Some((c, p)) => (c, Some(p)),
        None => (core_pre, None),
    };
    if let Some(p) = pre {
        if !valid_semver_identifiers(p, true) {
            return false;
        }
    }
    let mut parts = core.split('.');
    let (a, b, c) = (parts.next(), parts.next(), parts.next());
    if parts.next().is_some() {
        return false;
    }
    let valid_num = |p: &str| -> bool {
        !p.is_empty()
            && p.bytes().all(|ch| ch.is_ascii_digit())
            && !(p.len() > 1 && p.starts_with('0'))
            && p.parse::<u64>()
                .map(|n| n <= 2_147_483_647)
                .unwrap_or(false)
    };
    matches!(
        (a, b, c),
        (Some(x), Some(y), Some(z)) if valid_num(x) && valid_num(y) && valid_num(z)
    ) && SemVer::parse(s).is_some()
}

fn valid_semver_identifiers(text: &str, reject_numeric_leading_zero: bool) -> bool {
    if text.is_empty() {
        return false;
    }
    text.split('.').all(|seg| {
        if seg.is_empty()
            || !seg
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b == b'-')
        {
            return false;
        }
        !(reject_numeric_leading_zero
            && seg.len() > 1
            && seg.starts_with('0')
            && seg.bytes().all(|b| b.is_ascii_digit()))
    })
}

impl ManifestDoc {
    fn from_json(raw: &str) -> Result<Self, String> {
        let root = parse_json_strict(raw, MAX_MANIFEST_BYTES)
            .map_err(|e| format!("invalid_manifest_json:{e}"))?;
        let obj = root
            .as_object()
            .ok_or_else(|| "manifest_root_not_object".to_string())?;
        let get = |key: &str| -> Result<&JVal, String> {
            obj.iter()
                .find(|(k, _)| k == key)
                .map(|(_, v)| v)
                .ok_or_else(|| format!("missing_field:{key}"))
        };
        let req_str = |key: &str| -> Result<String, String> {
            get(key)?
                .as_str()
                .map(str::to_string)
                .ok_or_else(|| format!("invalid_field:{key}"))
        };
        let req_u64 = |key: &str| -> Result<u64, String> {
            get(key)?
                .as_u64()
                .ok_or_else(|| format!("invalid_field:{key}"))
        };

        let schema_version = req_u64("schema_version")?;
        let generated_at_epoch_s = req_u64("generated_at_epoch_s")?;
        let channel_raw = req_str("channel")?;
        let channel = RolloutChannel::from_str(&channel_raw)
            .filter(|c| c.as_str() == channel_raw)
            .ok_or_else(|| "invalid_field:channel".to_string())?;
        let key_id = req_str("key_id")?;
        if key_id.trim().is_empty() || key_id.len() > 128 || key_id.chars().any(|c| c.is_control())
        {
            return Err("invalid_field:key_id".to_string());
        }
        let bundle_file = req_str("bundle_file")?;
        if !is_safe_bundle_file(&bundle_file) {
            return Err("invalid_bundle_file".to_string());
        }
        let bundle_file_sha256 = req_str("bundle_file_sha256")?;
        if !is_hex_of_len(&bundle_file_sha256, 64) {
            return Err("invalid_field:bundle_file_sha256".to_string());
        }
        let bundle_sha256 = req_str("bundle_sha256")?;
        if !is_hex_of_len(&bundle_sha256, 64) {
            return Err("invalid_field:bundle_sha256".to_string());
        }
        let version = req_str("version")?;
        if !is_valid_semver_text(&version) {
            return Err("invalid_version".to_string());
        }
        let min_sdk_version = req_str("min_sdk_version")?;
        if !is_valid_semver_text(&min_sdk_version) {
            return Err("invalid_field:min_sdk_version".to_string());
        }
        let max_sdk_version = match get("max_sdk_version")? {
            JVal::Null => None,
            JVal::Str(s) if is_valid_semver_text(s) => Some(s.clone()),
            _ => return Err("invalid_field:max_sdk_version".to_string()),
        };
        let rollout_u64 = req_u64("rollout_percent")?;
        if rollout_u64 > 100 {
            return Err("invalid_field:rollout_percent".to_string());
        }
        let published_at_epoch_s = req_u64("published_at_epoch_s")?;
        let expires_at_epoch_s = match get("expires_at_epoch_s")? {
            JVal::Null => None,
            v => Some(
                v.as_u64()
                    .ok_or_else(|| "invalid_field:expires_at_epoch_s".to_string())?,
            ),
        };
        let signature_alg = req_str("signature_alg")?;
        let signature = req_str("signature")?;
        if !is_hex_of_len(&signature, 128) {
            return Err("invalid_field:signature".to_string());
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
            rollout_percent: rollout_u64 as u8,
            published_at_epoch_s,
            expires_at_epoch_s,
            signature_alg,
            signature,
        })
    }

    fn canonical_payload(&self) -> String {
        let max_sdk = self
            .max_sdk_version
            .as_deref()
            .map(escape_canonical)
            .unwrap_or_default();
        let expires_at = self
            .expires_at_epoch_s
            .map(|v| v.to_string())
            .unwrap_or_default();
        format!(
            "schema={}\ngenerated_at={}\nchannel={}\nkey_id={}\nfile={}\nfile_sha256={}\nbundle_sha256={}\nversion={}\nmin_sdk={}\nmax_sdk={}\nrollout={}\npublished_at={}\nexpires_at={}\n",
            self.schema_version,
            self.generated_at_epoch_s,
            self.channel.as_str(),
            escape_canonical(&self.key_id),
            escape_canonical(&self.bundle_file),
            escape_canonical(&self.bundle_file_sha256),
            escape_canonical(&self.bundle_sha256),
            escape_canonical(&self.version),
            escape_canonical(&self.min_sdk_version),
            max_sdk,
            self.rollout_percent,
            self.published_at_epoch_s,
            expires_at,
        )
    }
}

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

/* ==========================================================================
Minimal strict RFC 8259 JSON parser (duplicate-key rejecting, exact u64)
========================================================================== */

#[allow(dead_code)]
#[derive(Debug, Clone, PartialEq)]
enum JVal {
    Null,
    Bool(bool),
    Num(String),
    Str(String),
    Arr(Vec<JVal>),
    Obj(Vec<(String, JVal)>),
}

impl JVal {
    fn as_str(&self) -> Option<&str> {
        match self {
            JVal::Str(s) => Some(s.as_str()),
            _ => None,
        }
    }
    fn as_u64(&self) -> Option<u64> {
        match self {
            JVal::Num(s) if !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit()) => {
                s.parse::<u64>().ok()
            }
            _ => None,
        }
    }
    fn as_object(&self) -> Option<&[(String, JVal)]> {
        match self {
            JVal::Obj(entries) => Some(entries.as_slice()),
            _ => None,
        }
    }
}

fn parse_json_strict(raw: &str, max_bytes: usize) -> Result<JVal, &'static str> {
    if raw.len() > max_bytes || raw.is_empty() {
        return Err("size");
    }
    let mut p = JsonCursor {
        bytes: raw.as_bytes(),
        pos: 0,
    };
    p.skip_ws();
    let v = p.value(0)?;
    p.skip_ws();
    if p.pos != p.bytes.len() {
        return Err("trailing");
    }
    Ok(v)
}

struct JsonCursor<'a> {
    bytes: &'a [u8],
    pos: usize,
}

impl<'a> JsonCursor<'a> {
    fn skip_ws(&mut self) {
        while let Some(b) = self.bytes.get(self.pos) {
            if matches!(b, b' ' | b'\t' | b'\r' | b'\n') {
                self.pos += 1;
            } else {
                break;
            }
        }
    }

    fn peek(&self) -> Option<u8> {
        self.bytes.get(self.pos).copied()
    }

    fn value(&mut self, depth: usize) -> Result<JVal, &'static str> {
        if depth > 16 {
            return Err("depth");
        }
        self.skip_ws();
        match self.peek() {
            Some(b'{') => self.object(depth + 1),
            Some(b'[') => self.array(depth + 1),
            Some(b'"') => self.string().map(JVal::Str),
            Some(b't') => {
                self.expect(b"true")?;
                Ok(JVal::Bool(true))
            }
            Some(b'f') => {
                self.expect(b"false")?;
                Ok(JVal::Bool(false))
            }
            Some(b'n') => {
                self.expect(b"null")?;
                Ok(JVal::Null)
            }
            Some(b'-' | b'0'..=b'9') => self.number().map(JVal::Num),
            _ => Err("value"),
        }
    }

    fn expect(&mut self, lit: &[u8]) -> Result<(), &'static str> {
        if self
            .bytes
            .get(self.pos..)
            .map(|s| s.starts_with(lit))
            .unwrap_or(false)
        {
            self.pos += lit.len();
            Ok(())
        } else {
            Err("literal")
        }
    }

    fn object(&mut self, depth: usize) -> Result<JVal, &'static str> {
        self.pos += 1;
        self.skip_ws();
        let mut entries: Vec<(String, JVal)> = Vec::new();
        if self.peek() == Some(b'}') {
            self.pos += 1;
            return Ok(JVal::Obj(entries));
        }
        loop {
            self.skip_ws();
            if self.peek() != Some(b'"') {
                return Err("key");
            }
            let key = self.string()?;
            if entries.iter().any(|(k, _)| k == &key) {
                return Err("duplicate_key");
            }
            self.skip_ws();
            if self.peek() != Some(b':') {
                return Err("colon");
            }
            self.pos += 1;
            let val = self.value(depth)?;
            entries.push((key, val));
            self.skip_ws();
            match self.peek() {
                Some(b',') => self.pos += 1,
                Some(b'}') => {
                    self.pos += 1;
                    return Ok(JVal::Obj(entries));
                }
                _ => return Err("object_end"),
            }
        }
    }

    fn array(&mut self, depth: usize) -> Result<JVal, &'static str> {
        self.pos += 1;
        self.skip_ws();
        let mut items = Vec::new();
        if self.peek() == Some(b']') {
            self.pos += 1;
            return Ok(JVal::Arr(items));
        }
        loop {
            items.push(self.value(depth)?);
            self.skip_ws();
            match self.peek() {
                Some(b',') => self.pos += 1,
                Some(b']') => {
                    self.pos += 1;
                    return Ok(JVal::Arr(items));
                }
                _ => return Err("array_end"),
            }
        }
    }

    fn hex4(&mut self) -> Result<u16, &'static str> {
        let slice = self.bytes.get(self.pos..self.pos + 4).ok_or("hex4")?;
        let mut v = 0u16;
        for b in slice {
            let nib = match b {
                b'0'..=b'9' => b - b'0',
                b'a'..=b'f' => b - b'a' + 10,
                b'A'..=b'F' => b - b'A' + 10,
                _ => return Err("hex_digit"),
            };
            v = (v << 4) | u16::from(nib);
        }
        self.pos += 4;
        Ok(v)
    }

    fn string(&mut self) -> Result<String, &'static str> {
        self.pos += 1; // '"'
        let mut out = String::new();
        let mut seg_start = self.pos;
        loop {
            let Some(b) = self.peek() else {
                return Err("eof_str");
            };
            if b == b'"' {
                let seg =
                    std::str::from_utf8(&self.bytes[seg_start..self.pos]).map_err(|_| "utf8")?;
                out.push_str(seg);
                self.pos += 1;
                return Ok(out);
            }
            if b < 0x20 {
                return Err("control_char");
            }
            if b == b'\\' {
                let seg =
                    std::str::from_utf8(&self.bytes[seg_start..self.pos]).map_err(|_| "utf8")?;
                out.push_str(seg);
                self.pos += 1;
                match self.peek() {
                    Some(b'"') => {
                        out.push('"');
                        self.pos += 1;
                    }
                    Some(b'\\') => {
                        out.push('\\');
                        self.pos += 1;
                    }
                    Some(b'/') => {
                        out.push('/');
                        self.pos += 1;
                    }
                    Some(b'b') => {
                        out.push('\u{0008}');
                        self.pos += 1;
                    }
                    Some(b'f') => {
                        out.push('\u{000c}');
                        self.pos += 1;
                    }
                    Some(b'n') => {
                        out.push('\n');
                        self.pos += 1;
                    }
                    Some(b'r') => {
                        out.push('\r');
                        self.pos += 1;
                    }
                    Some(b't') => {
                        out.push('\t');
                        self.pos += 1;
                    }
                    Some(b'u') => {
                        self.pos += 1;
                        let u = self.hex4()?;
                        let code = if (0xD800..=0xDBFF).contains(&u) {
                            self.expect(b"\\u")?;
                            let low = self.hex4()?;
                            if !(0xDC00..=0xDFFF).contains(&low) {
                                return Err("surrogate");
                            }
                            0x10000 + (u32::from(u - 0xD800) << 10) + u32::from(low - 0xDC00)
                        } else if (0xDC00..=0xDFFF).contains(&u) {
                            return Err("lone_low_surrogate");
                        } else {
                            u32::from(u)
                        };
                        out.push(char::from_u32(code).ok_or("char_code")?);
                    }
                    _ => return Err("escape"),
                }
                seg_start = self.pos;
            } else {
                self.pos += 1;
            }
        }
    }

    fn number(&mut self) -> Result<String, &'static str> {
        let start = self.pos;
        if self.peek() == Some(b'-') {
            self.pos += 1;
        }
        match self.peek() {
            Some(b'0') => {
                self.pos += 1;
            }
            Some(b'1'..=b'9') => {
                self.pos += 1;
                while matches!(self.peek(), Some(b'0'..=b'9')) {
                    self.pos += 1;
                }
            }
            _ => return Err("num_int"),
        }
        if self.peek() == Some(b'.') {
            self.pos += 1;
            let frac_start = self.pos;
            while matches!(self.peek(), Some(b'0'..=b'9')) {
                self.pos += 1;
            }
            if self.pos == frac_start {
                return Err("num_frac");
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
                return Err("num_exp");
            }
        }
        std::str::from_utf8(&self.bytes[start..self.pos])
            .map(str::to_string)
            .map_err(|_| "num_utf8")
    }
}

/// Appends adapter metadata (`last_manifest_generated_at`, `manifest_url`) to core's
/// `export_state_json` object without altering core's schema (core's importer ignores unknown keys).
fn encode_persisted_json(
    manager_json: &str,
    last_manifest_generated_at: u64,
    manifest_url: Option<&str>,
) -> String {
    let trimmed = manager_json.trim_end();
    if !trimmed.starts_with('{') || !trimmed.ends_with('}') || trimmed.len() < 2 {
        return manager_json.to_string();
    }
    let url_field = match manifest_url {
        Some(u) => format!("\"{}\"", escape_json_str(u)),
        None => "null".to_string(),
    };
    let body = &trimmed[..trimmed.len() - 1];
    format!(
        "{body},\"last_manifest_generated_at\":{last_manifest_generated_at},\"manifest_url\":{url_field}}}"
    )
}

fn escape_json_str(input: &str) -> String {
    let mut out = String::with_capacity(input.len() + 2);
    for ch in input.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out
}

fn decode_persisted_extras(raw: &str) -> (Option<u64>, Option<String>) {
    let Ok(v) = parse_json_strict(raw, MAX_BUNDLE_BYTES) else {
        return (None, None);
    };
    let Some(obj) = v.as_object() else {
        return (None, None);
    };
    let mut lg = None;
    let mut url = None;
    for (k, val) in obj {
        if k == "last_manifest_generated_at" {
            lg = val.as_u64();
        } else if k == "manifest_url" {
            if let JVal::Str(s) = val {
                url = Some(s.clone());
            }
        }
    }
    (lg, url)
}

fn format_uuid_v4(bytes: &[u8; 16]) -> String {
    let mut b = *bytes;
    b[6] = (b[6] & 0x0f) | 0x40; // version 4
    b[8] = (b[8] & 0x3f) | 0x80; // variant 10
    let hex: String = b.iter().map(|byte| format!("{byte:02x}")).collect();
    format!(
        "{}-{}-{}-{}-{}",
        &hex[0..8],
        &hex[8..12],
        &hex[12..16],
        &hex[16..20],
        &hex[20..32]
    )
}

#[cfg(any(target_arch = "wasm32", test))]
fn is_usable_persisted_install_id(s: &str) -> bool {
    let t = s.trim();
    !t.is_empty() && t != "local" && t.len() <= 128 && !t.chars().any(char::is_control)
}

fn current_epoch_s() -> Option<u64> {
    #[cfg(target_arch = "wasm32")]
    {
        let ms = js_sys::Date::now();
        if ms.is_finite() && ms >= 0.0 {
            Some((ms / 1000.0) as u64)
        } else {
            None
        }
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .ok()
            .map(|d| d.as_secs())
    }
}

#[cfg(target_arch = "wasm32")]
fn persistent_install_id() -> String {
    if let Some(st) = web_sys::window().and_then(|w| w.local_storage().ok().flatten()) {
        if let Ok(Some(existing)) = st.get_item(INSTALL_ID_STORAGE_KEY) {
            if is_usable_persisted_install_id(&existing) {
                return existing;
            }
        }
        let fresh = generate_random_install_id();
        let _ = st.set_item(INSTALL_ID_STORAGE_KEY, &fresh);
        return fresh;
    }
    generate_random_install_id()
}

#[cfg(not(target_arch = "wasm32"))]
fn persistent_install_id() -> String {
    generate_random_install_id()
}

fn generate_random_install_id() -> String {
    let mut bytes = [0u8; 16];
    #[cfg(target_arch = "wasm32")]
    {
        if let Some(crypto) = web_sys::window().and_then(|w| w.crypto().ok()) {
            if crypto.get_random_values_with_u8_array(&mut bytes).is_ok() {
                return format_uuid_v4(&bytes);
            }
        }
        // Fallback when crypto is unavailable: Math.random + timestamp entropy.
        let now = js_sys::Date::now().to_bits();
        for (i, b) in bytes.iter_mut().enumerate() {
            *b = ((js_sys::Math::random() * 256.0) as u8) ^ ((now >> ((i % 8) * 8)) as u8);
        }
        format_uuid_v4(&bytes)
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        let now = current_epoch_s().unwrap_or(0);
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos() as u64)
            .unwrap_or(now);
        let mut x = now ^ nanos.rotate_left(17) ^ 0x9e3779b97f4a7c15;
        for b in bytes.iter_mut() {
            x ^= x << 13;
            x ^= x >> 7;
            x ^= x << 17;
            *b = (x & 0xff) as u8;
        }
        format_uuid_v4(&bytes)
    }
}

#[cfg(target_arch = "wasm32")]
fn load_from_storage() -> Option<String> {
    web_sys::window()
        .and_then(|w| w.local_storage().ok().flatten())
        .and_then(|st| st.get_item(STORAGE_KEY).ok().flatten())
}

#[cfg(not(target_arch = "wasm32"))]
fn load_from_storage() -> Option<String> {
    None
}

#[cfg(target_arch = "wasm32")]
fn save_to_storage(json: &str) {
    if let Some(st) = web_sys::window().and_then(|w| w.local_storage().ok().flatten()) {
        let _ = st.set_item(STORAGE_KEY, json);
    }
}

#[cfg(not(target_arch = "wasm32"))]
fn save_to_storage(_json: &str) {}

#[cfg(target_arch = "wasm32")]
fn apply_runtime_css(css: &str) {
    let Some(doc) = web_sys::window().and_then(|w| w.document()) else {
        return;
    };
    if css.is_empty() {
        if let Some(el) = doc.get_element_by_id(RUNTIME_STYLE_ID) {
            el.remove();
        }
        return;
    }
    if let Some(el) = doc.get_element_by_id(RUNTIME_STYLE_ID) {
        el.set_text_content(Some(css));
    } else if let Ok(style) = doc.create_element("style") {
        style.set_id(RUNTIME_STYLE_ID);
        style.set_text_content(Some(css));
        if let Some(head) = doc.head() {
            if let Ok(node) = style.clone().dyn_into::<web_sys::Node>() {
                let _ = head.append_child(&node);
            }
        }
    }
}

#[cfg(not(target_arch = "wasm32"))]
fn apply_runtime_css(_css: &str) {}

/* ==========================================================================
Browser HTTP fetch (WASM only)
========================================================================== */

#[cfg(target_arch = "wasm32")]
fn resolve_bundle_url(manifest_url: &str, file: &str) -> Option<String> {
    if !is_safe_bundle_file(file) {
        return None;
    }
    web_sys::Url::new_with_base(file, manifest_url)
        .ok()
        .map(|u| u.href())
}

/// Final response URL after redirects must be HTTPS or loopback HTTP (or empty for opaque
/// synthetic responses). Prevents a trusted URL from 302-redirecting to remote plaintext HTTP.
#[cfg(any(target_arch = "wasm32", test))]
fn is_allowed_response_url(url: &str) -> bool {
    url.is_empty() || is_valid_manifest_url(url)
}

#[cfg(any(target_arch = "wasm32", test))]
fn decode_utf8_json_bytes(bytes: &[u8]) -> Result<String, String> {
    let text = std::str::from_utf8(bytes).map_err(|_| "响应不是有效 UTF-8".to_string())?;
    Ok(text.strip_prefix('\u{FEFF}').unwrap_or(text).to_string())
}

#[cfg(target_arch = "wasm32")]
async fn fetch_bytes_limited(url: &str, max_bytes: usize) -> Result<Vec<u8>, String> {
    let init = web_sys::RequestInit::new();
    init.set_method("GET");
    init.set_credentials(web_sys::RequestCredentials::Omit);
    init.set_redirect(web_sys::RequestRedirect::Follow);
    let req = web_sys::Request::new_with_str_and_init(url, &init).map_err(|_| "请求构造失败")?;
    let _ = req.headers().set("Accept", "application/json");
    let window = web_sys::window().ok_or_else(|| "无浏览器窗口".to_string())?;
    let resp_val = wasm_bindgen_futures::JsFuture::from(window.fetch_with_request(&req))
        .await
        .map_err(|_| "网络请求失败（跨域或断网）".to_string())?;
    let resp: web_sys::Response = resp_val
        .dyn_into()
        .map_err(|_| "响应类型错误".to_string())?;
    if !resp.ok() {
        return Err(format!("HTTP {}", resp.status()));
    }
    if !is_allowed_response_url(&resp.url()) {
        return Err("重定向目标地址不受信任".to_string());
    }
    if let Some(cl) = resp.headers().get("content-length").ok().flatten() {
        if let Ok(n) = cl.trim().parse::<usize>() {
            if n > max_bytes {
                return Err("响应超出大小限制".to_string());
            }
        }
    }
    let ab_promise = resp.array_buffer().map_err(|_| "读取响应二进制失败".to_string())?;
    let ab_val = wasm_bindgen_futures::JsFuture::from(ab_promise)
        .await
        .map_err(|_| "读取响应二进制失败".to_string())?;
    let bytes = js_sys::Uint8Array::new(&ab_val).to_vec();
    if bytes.len() > max_bytes {
        return Err("响应超出大小限制".to_string());
    }
    Ok(bytes)
}

#[cfg(target_arch = "wasm32")]
async fn fetch_text_limited(url: &str, max_bytes: usize) -> Result<String, String> {
    let bytes = fetch_bytes_limited(url, max_bytes).await?;
    decode_utf8_json_bytes(&bytes)
}

#[cfg(test)]
mod tests {
    use super::*;

    const GOLDEN: &str = include_str!("../../../spec/runtime-manifest-golden.json");

    fn golden_field<'a>(doc: &'a JVal, key: &str) -> Option<&'a JVal> {
        doc.as_object()?
            .iter()
            .find(|(k, _)| k == key)
            .map(|(_, v)| v)
    }

    fn golden_str<'a>(doc: &'a JVal, key: &str) -> &'a str {
        golden_field(doc, key).and_then(JVal::as_str).unwrap()
    }

    fn golden_keyring() -> Ed25519KeyRing {
        let g = parse_json_strict(GOLDEN, MAX_MANIFEST_BYTES).unwrap();
        let mut ring = Ed25519KeyRing::new();
        let m = golden_field(&g, "manifest").unwrap();
        let kid = golden_str(m, "key_id");
        assert!(ring.add_key_hex(kid.to_string(), golden_str(&g, "public_key_hex")));
        ring
    }

    const V130: &str = "{\"schema_version\":1,\"generated_at_epoch_s\":1767225600,\"channel\":\"stable\",\"key_id\":\"test-key-2026\",\"bundle_file\":\"runtime-bundle.stable.v1.3.0.json\",\"bundle_file_sha256\":\"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38\",\"bundle_sha256\":\"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf\",\"version\":\"1.3.0\",\"min_sdk_version\":\"0.15.0\",\"max_sdk_version\":\"2.0.0\",\"rollout_percent\":100,\"published_at_epoch_s\":1767225600,\"expires_at_epoch_s\":1798761600,\"signature_alg\":\"ed25519\",\"signature\":\"f9a5596de58cf3a99b4e9fe1fbb8e595bb131a0c7b60d3ea5c66a4bcd5316363a021f1ac9b62efa1049a00287360955c86215e157e36af9074bf0acb012afc09\"}";
    const ROLLOUT0: &str = "{\"schema_version\":1,\"generated_at_epoch_s\":1767225600,\"channel\":\"stable\",\"key_id\":\"test-key-2026\",\"bundle_file\":\"runtime-bundle.stable.v1.3.0.json\",\"bundle_file_sha256\":\"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38\",\"bundle_sha256\":\"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf\",\"version\":\"1.3.1\",\"min_sdk_version\":\"0.15.0\",\"max_sdk_version\":\"2.0.0\",\"rollout_percent\":0,\"published_at_epoch_s\":1767225600,\"expires_at_epoch_s\":1798761600,\"signature_alg\":\"ed25519\",\"signature\":\"1f883b4ed56bc2c88c09403950890bfdec34cbc976a4da779e58700ad346488d80929a5140c535f0331cda380f143e3fa23d34f08ef5a787ae6da444899c4109\"}";
    const ROLLOUT50: &str = "{\"schema_version\":1,\"generated_at_epoch_s\":1767225600,\"channel\":\"stable\",\"key_id\":\"test-key-2026\",\"bundle_file\":\"runtime-bundle.stable.v1.3.4.json\",\"bundle_file_sha256\":\"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38\",\"bundle_sha256\":\"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf\",\"version\":\"1.3.4\",\"min_sdk_version\":\"0.15.0\",\"max_sdk_version\":\"2.0.0\",\"rollout_percent\":50,\"published_at_epoch_s\":1767225600,\"expires_at_epoch_s\":1798761600,\"signature_alg\":\"ed25519\",\"signature\":\"70fbbdab41b5d65aa39791d8215acf13158b14ce9a4e240e60700a7c9ad5943a9292170c7af2301e04149fccc96aa741bf00d7cf102fb1f280f085ff34589804\"}";
    const BETA_MANIFEST: &str = "{\"schema_version\":1,\"generated_at_epoch_s\":1767225600,\"channel\":\"beta\",\"key_id\":\"test-key-2026\",\"bundle_file\":\"runtime-bundle.beta.v1.3.2.json\",\"bundle_file_sha256\":\"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38\",\"bundle_sha256\":\"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf\",\"version\":\"1.3.2\",\"min_sdk_version\":\"0.15.0\",\"max_sdk_version\":\"2.0.0\",\"rollout_percent\":100,\"published_at_epoch_s\":1767225600,\"expires_at_epoch_s\":1798761600,\"signature_alg\":\"ed25519\",\"signature\":\"0c5a2ff13c6d299623e499910d332286f1fffe28585c1acd993d9fa12de3bac5d67871b51da6e17dddba7ab3121103ff10f569f61b20d1262f2e245e1fbaed0a\"}";
    const EXPIRY_NULL: &str = "{\"schema_version\":1,\"generated_at_epoch_s\":1767225600,\"channel\":\"stable\",\"key_id\":\"test-key-2026\",\"bundle_file\":\"runtime-bundle.stable.v1.3.0.json\",\"bundle_file_sha256\":\"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38\",\"bundle_sha256\":\"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf\",\"version\":\"1.3.3\",\"min_sdk_version\":\"0.15.0\",\"max_sdk_version\":null,\"rollout_percent\":100,\"published_at_epoch_s\":1767225600,\"expires_at_epoch_s\":null,\"signature_alg\":\"ed25519\",\"signature\":\"76f6cce7763d23416071f4ffa41ae049e3f3ba6eedf5ae474e9a871afefc9f092138b1b86eb067c4ca0c024a7253c9fe8f5a2766ee23be49d8c2924477093f0d\"}";

    const GOLDEN_NOW: u64 = 1_767_225_600; // published_at == now (within skew)
    const ACTIVE_SHA: &str = "e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf";

    #[test]
    fn golden_manifest_canonical_and_signature_match() {
        let g = parse_json_strict(GOLDEN, MAX_MANIFEST_BYTES).unwrap();
        let m = golden_field(&g, "manifest").unwrap();
        let manifest_json = serde_like_reserialize_manifest(m);
        let doc = ManifestDoc::from_json(&manifest_json).expect("parse golden manifest");
        assert_eq!(
            doc.canonical_payload(),
            golden_str(&g, "expected_canonical_payload")
        );
        let ring = golden_keyring();
        assert!(ring.verify(
            "ed25519",
            Some(doc.key_id.as_str()),
            doc.canonical_payload().as_bytes(),
            &doc.signature
        ));
        let sig = golden_str(&g, "expected_signature");
        assert_eq!(sig, doc.signature);

        // Full pure-function selection passes with expected policy inputs.
        let sel = verify_and_select_manifest(
            &manifest_json,
            &ring,
            RolloutChannel::Stable,
            VERSION,
            "install-abc",
            Some("1.2.2"),
            None,
            0,
            GOLDEN_NOW + 60,
        )
        .expect("golden manifest should be selected");
        assert_eq!(sel.version, "1.2.3");
        assert_eq!(sel.file, "runtime-bundle.stable.v1.2.3.json");

        // Bundle file text sha256 also matches manifest bundle_file_sha256.
        let bundle_text = golden_str(&g, "bundle_file_text");
        assert_eq!(sha256_hex(bundle_text.as_bytes()), sel.file_sha256);

        // Tampering version breaks signature.
        let tampered = manifest_json.replace("\"version\":\"1.2.3\"", "\"version\":\"1.2.4\"");
        assert!(tampered != manifest_json);
        assert_eq!(
            verify_and_select_manifest(
                &tampered,
                &ring,
                RolloutChannel::Stable,
                VERSION,
                "install-abc",
                None,
                None,
                0,
                GOLDEN_NOW + 60,
            ),
            Err("invalid_signature".to_string())
        );
    }

    /// Build compact manifest JSON text from the golden `manifest` sub-object (preserving fields).
    fn serde_like_reserialize_manifest(m: &JVal) -> String {
        let obj = m.as_object().unwrap();
        let mut s = String::from("{");
        for (i, (k, v)) in obj.iter().enumerate() {
            if i > 0 {
                s.push(',');
            }
            s.push_str(&format!("\"{k}\":"));
            match v {
                JVal::Str(x) => s.push_str(&format!("\"{}\"", escape_json_str(x))),
                JVal::Num(n) => s.push_str(n),
                JVal::Null => s.push_str("null"),
                JVal::Bool(b) => s.push_str(if *b { "true" } else { "false" }),
                _ => panic!("unexpected nested value"),
            }
        }
        s.push('}');
        s
    }

    #[test]
    fn manifest_policy_rejections_and_idempotence() {
        let ring = golden_keyring();
        let active_good = make_active_with("1.3.0", ACTIVE_SHA);
        let active_bad = make_active_with("1.3.0", "deadbeef");
        let run = |raw: &str,
                   ch: RolloutChannel,
                   sdk: &str,
                   hw: Option<&str>,
                   active: Option<&RuntimeResourceBundle>,
                   last_gen: u64,
                   now: u64| {
            verify_and_select_manifest(
                raw,
                &ring,
                ch,
                sdk,
                "dev-install-1",
                hw,
                active,
                last_gen,
                now,
            )
        };

        assert!(run(
            V130,
            RolloutChannel::Stable,
            VERSION,
            None,
            None,
            0,
            GOLDEN_NOW
        )
        .is_ok());
        assert!(run(
            EXPIRY_NULL,
            RolloutChannel::Stable,
            VERSION,
            None,
            None,
            0,
            GOLDEN_NOW
        )
        .is_ok());

        // Unsupported signature algorithm
        let rsa = V130.replace(
            "\"signature_alg\":\"ed25519\"",
            "\"signature_alg\":\"rsa-pkcs1\"",
        );
        assert_eq!(
            run(
                &rsa,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("unsupported_signature_alg".into())
        );

        // Cross-channel protection (beta signed manifest to stable client)
        assert_eq!(
            run(
                BETA_MANIFEST,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("channel_mismatch".into())
        );

        // SDK bounds: sdk below min / above max -> sdk_incompatible
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                "0.14.0",
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("sdk_incompatible".into())
        );
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                "2.0.1",
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("sdk_incompatible".into())
        );

        // Expiry and future published_at
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                0,
                1_798_761_601
            ),
            Err("manifest_expired".into())
        );
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                0,
                1_767_225_600 - 301
            ),
            Err("published_in_future".into())
        );

        // SemVer downgrade vs high-water and same-version different sha256
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                VERSION,
                Some("1.3.1"),
                None,
                0,
                GOLDEN_NOW
            ),
            Err("version_replay".into())
        );
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                VERSION,
                Some("1.3.0"),
                Some(&active_bad),
                0,
                GOLDEN_NOW
            ),
            Err("version_replay".into())
        );
        // Same version + same sha256 as active is idempotent -> allowed.
        assert!(run(
            V130,
            RolloutChannel::Stable,
            VERSION,
            Some("1.3.0"),
            Some(&active_good),
            0,
            GOLDEN_NOW
        )
        .is_ok());

        // generated_at < last rejected with manifest_stale_generated_at even for same active sha.
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                GOLDEN_NOW + 1,
                GOLDEN_NOW
            ),
            Err("manifest_stale_generated_at".into())
        );
        assert_eq!(
            run(
                V130,
                RolloutChannel::Stable,
                VERSION,
                None,
                Some(&active_good),
                GOLDEN_NOW + 1,
                GOLDEN_NOW
            ),
            Err("manifest_stale_generated_at".into())
        );
        // generated_at == last passes freshness even for a different bundle sha (same-second signed release).
        assert!(run(
            V130,
            RolloutChannel::Stable,
            VERSION,
            None,
            None,
            GOLDEN_NOW,
            GOLDEN_NOW
        )
        .is_ok());
        assert!(run(
            V130,
            RolloutChannel::Stable,
            VERSION,
            None,
            Some(&active_good),
            GOLDEN_NOW,
            GOLDEN_NOW
        )
        .is_ok());

        // Rollout 0 always rejected even with valid signature
        assert_eq!(
            run(
                ROLLOUT0,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("rollout_not_eligible".into())
        );

        // Rollout 50 deterministic by (bundle_file, install_id)
        let mut in_id = None;
        let mut out_id = None;
        for i in 0..5000 {
            let id = format!("uuid-test-{i}");
            let elig = is_eligible_for_rollout("runtime-bundle.stable.v1.3.4.json", &id, 50);
            if elig && in_id.is_none() {
                in_id = Some(id);
            } else if !elig && out_id.is_none() {
                out_id = Some(id);
            }
        }
        let in_id = in_id.unwrap();
        let out_id = out_id.unwrap();
        assert!(verify_and_select_manifest(
            ROLLOUT50,
            &ring,
            RolloutChannel::Stable,
            VERSION,
            &in_id,
            None,
            None,
            0,
            GOLDEN_NOW
        )
        .is_ok());
        assert_eq!(
            verify_and_select_manifest(
                ROLLOUT50,
                &ring,
                RolloutChannel::Stable,
                VERSION,
                &out_id,
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("rollout_not_eligible".to_string())
        );
        // Deterministic: repeated call same result
        assert_eq!(
            is_eligible_for_rollout("runtime-bundle.stable.v1.3.4.json", &out_id, 50),
            is_eligible_for_rollout("runtime-bundle.stable.v1.3.4.json", &out_id, 50),
        );

        // Size cap and missing trusted keys
        let oversized = format!("{{\"pad\":\"{}\"}}", "x".repeat(MAX_MANIFEST_BYTES));
        assert_eq!(
            run(
                &oversized,
                RolloutChannel::Stable,
                VERSION,
                None,
                None,
                0,
                GOLDEN_NOW
            ),
            Err("manifest_too_large".into())
        );
        let empty_ring = Ed25519KeyRing::new();
        assert!(verify_and_select_manifest(
            V130,
            &empty_ring,
            RolloutChannel::Stable,
            VERSION,
            "id",
            None,
            None,
            0,
            GOLDEN_NOW
        )
        .is_err());
    }

    #[test]
    fn strict_json_parser_and_manifest_filename_rules() {
        assert!(parse_json_strict("{\"a\":1,\"a\":2}", 1024).is_err());
        assert!(parse_json_strict("{\"a\":01}", 1024).is_err());
        assert!(parse_json_strict("[1,]", 1024).is_err());
        assert!(parse_json_strict("\"\\ud800\"", 1024).is_err());
        assert_eq!(
            parse_json_strict("\"\\ud83d\\ude00\"", 1024).unwrap(),
            JVal::Str("😀".to_string())
        );
        assert_eq!(parse_json_strict("1.5", 1024).unwrap().as_u64(), None);
        assert_eq!(parse_json_strict("42", 1024).unwrap().as_u64(), Some(42));

        assert!(is_safe_bundle_file("runtime-bundle.stable.v1.2.3.json"));
        assert!(!is_safe_bundle_file("../secret.json"));
        assert!(!is_safe_bundle_file("a/b.json"));
        assert!(!is_safe_bundle_file("a\\b.json"));
        assert!(!is_safe_bundle_file("a..b.json"));
        assert!(!is_safe_bundle_file(".hidden.json"));
        assert!(!is_safe_bundle_file("a.json?x=1"));

        // Path traversal inside a signed manifest is rejected at parse stage before any network use.
        let bad_file = V130.replace("runtime-bundle.stable.v1.3.0.json", "../evil.json");
        assert!(ManifestDoc::from_json(&bad_file).is_err());

        assert!(is_valid_manifest_url("https://example.com/manifest.json"));
        assert!(is_valid_manifest_url("http://127.0.0.1:8080/manifest.json"));
        assert!(is_valid_manifest_url("http://localhost:3000/m.json"));
        assert!(!is_valid_manifest_url("http://example.com/manifest.json"));
        assert!(!is_valid_manifest_url("http://127.0.0.1.evil.com/m.json"));
        assert!(!is_valid_manifest_url("https://user:pw@example.com/m.json"));
        assert!(!is_valid_manifest_url("https://"));
        assert!(!is_valid_manifest_url("javascript:alert(1)"));
    }

    fn make_test_bundle(version: &str) -> RuntimeResourceBundle {
        let g = parse_json_strict(GOLDEN, MAX_MANIFEST_BYTES).unwrap();
        let base = golden_str(&g, "bundle_file_text");
        let json = base.replace(
            "\"version\": \"1.2.3\"",
            &format!("\"version\": \"{version}\""),
        );
        RuntimeResourceBundle::from_json(&json).expect("golden bundle text parses")
    }

    fn make_active_with(version: &str, sha: &str) -> RuntimeResourceBundle {
        let mut b = make_test_bundle(version);
        b.version = version.to_string();
        b.sha256 = sha.to_string();
        b
    }

    #[test]
    fn consent_disable_clears_bundles_and_preserves_watermark() {
        let mut mgr = ResourceManager::new(
            VERSION,
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "dev-1",
        );
        let b1 = make_test_bundle("1.2.0");
        let b2 = make_test_bundle("1.2.3");
        mgr.active = Some(b2);
        mgr.previous = Some(b1);
        mgr.consecutive_failures = 3;
        mgr.circuit_breaker_tripped = true;
        mgr.high_water_version = Some("1.2.3".to_string());
        mgr.quarantined_versions
            .push(("pkg".to_string(), "1.1.0".to_string()));

        apply_consent_to_manager(&mut mgr, ResourceConsent::Disabled);
        assert_eq!(mgr.consent, ResourceConsent::Disabled);
        assert!(mgr.active.is_none());
        assert!(mgr.previous.is_none());
        assert_eq!(mgr.consecutive_failures, 0);
        assert!(!mgr.circuit_breaker_tripped);
        assert_eq!(mgr.high_water_version.as_deref(), Some("1.2.3"));
        assert_eq!(mgr.quarantined_versions.len(), 1);
        assert_eq!(css_override_for_manager(&mgr), "");
        assert_eq!(runtime_accent_for_manager(&mgr), None);

        apply_consent_to_manager(&mut mgr, ResourceConsent::NotifyOnly);
        assert_eq!(mgr.consent, ResourceConsent::NotifyOnly);
    }

    #[test]
    fn locked_rollback_semantics_and_css_accent_sync_helpers() {
        let mut mgr = ResourceManager::new(
            VERSION,
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "dev-1",
        );
        // No previous: rollback returns false and keeps active unchanged.
        let b2 = make_test_bundle("1.2.3");
        mgr.active = Some(b2);
        let r0 = mgr.rollback();
        assert!(!r0.rolled_back);
        assert_eq!(mgr.active_version(), Some("1.2.3"));

        let mut b1 = make_test_bundle("1.2.0");
        b1.accent_default = Some("#ff9500".to_string());
        mgr.previous = Some(b1);
        assert_eq!(runtime_accent_for_manager(&mgr).as_deref(), Some("#0a84ff"));
        let r1 = mgr.rollback();
        assert!(r1.rolled_back);
        assert_eq!(mgr.active_version(), Some("1.2.0"));
        assert!(mgr.previous.is_none());
        assert_eq!(runtime_accent_for_manager(&mgr).as_deref(), Some("#ff9500"));
        assert!(!css_override_for_manager(&mgr).is_empty());

        // Second rollback has no previous -> active stays 1.2.0
        let r2 = mgr.rollback();
        assert!(!r2.rolled_back);
        assert_eq!(mgr.active_version(), Some("1.2.0"));

        mgr.reset_to_embedded();
        assert!(mgr.active.is_none());
        assert_eq!(css_override_for_manager(&mgr), "");
        assert_eq!(runtime_accent_for_manager(&mgr), None);
    }

    #[test]
    fn persisted_wrapper_roundtrips_extras_and_core_state() {
        let mut mgr = ResourceManager::new(
            VERSION,
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "dev-1",
        );
        mgr.high_water_version = Some("1.2.3".to_string());
        mgr.quarantined_versions
            .push(("pkg".into(), "1.1.0".into()));
        let wrapped = encode_persisted_json(
            &mgr.export_state_json(),
            1_767_999_999,
            Some("https://example.com/manifest.json"),
        );
        let (lg, url) = decode_persisted_extras(&wrapped);
        assert_eq!(lg, Some(1_767_999_999));
        assert_eq!(url.as_deref(), Some("https://example.com/manifest.json"));

        let mut restored = ResourceManager::new(
            VERSION,
            ResourceConsent::Disabled,
            RolloutChannel::Canary,
            "dev-2",
        );
        restored
            .import_state_json(&wrapped)
            .expect("core import accepts wrapper JSON");
        // Core never promotes a Disabled in-memory consent from an imported snapshot.
        assert_eq!(restored.consent, ResourceConsent::Disabled);
        assert_eq!(restored.high_water_version.as_deref(), Some("1.2.3"));
        assert_eq!(restored.quarantined_versions.len(), 1);
        assert!(restored.active.is_none()); // unverified import never activates bundles

        assert_eq!(
            format_uuid_v4(&[0u8; 16]),
            "00000000-0000-4000-8000-000000000000"
        );
        assert!(is_usable_persisted_install_id(
            "550e8400-e29b-41d4-a716-446655440000"
        ));
        assert!(!is_usable_persisted_install_id("local"));
        assert!(!is_usable_persisted_install_id("  "));
    }

    #[test]
    fn manifest_url_input_normalization_rules() {
        assert_eq!(normalize_manifest_url_input(None), Ok(None));
        assert_eq!(normalize_manifest_url_input(Some("  ".into())), Ok(None));
        assert_eq!(
            normalize_manifest_url_input(Some(" https://example.com/a.json ".into())),
            Ok(Some("https://example.com/a.json".to_string()))
        );
        assert_eq!(
            normalize_manifest_url_input(Some("http://localhost:8080/m.json".into())),
            Ok(Some("http://localhost:8080/m.json".to_string()))
        );
        assert_eq!(
            normalize_manifest_url_input(Some("http://remote.example.com/m.json".into())),
            Err(())
        );
        assert_eq!(
            normalize_manifest_url_input(Some("file:///etc/passwd".into())),
            Err(())
        );
    }

    // Signed Ed25519 test vectors produced with the golden RFC 8032 test private key.
    const M_123_META: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225700,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3+meta","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"4e7f0cf8b48ff9af3ecfe13c8460d8cf7ac249aa6c5dba900ba181e3e331349bd2e95396d88621d15d914d77ed110765d5d83db0a894174c6c284643995ed90d"}"#;
    const M_123_DIFFSHA: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225701,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"889cde39e440789646402c0e045de6978293ba1e6c1d89c9e7f7684b7a25c9815894f248f187d3bd4864919d7954518fee2f3097a45fb11cb4c2c4f0ef63ea0b"}"#;
    const M_123_UCASE_SHA: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225702,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"E03F7DDB48909749CBE79C29EE13F5E112AB718F0045B56D34C6A71975E6F6BF","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"59e75295d7a92971f095bfaedca512f6a5b60fde4807e9378228d7028e7d9edd046140e603cc79b74531a6733adf2cb9486d5f7f2f6211ae9662b14ce3a1200e"}"#;
    const M_KEYID_PADDED: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":" test-key-2026 ","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"ba4819c716cfbfe107b4519531698b1e3ef684eaf0de2c1d9f9e34260b40a8e11032d23cabe6e26ac8b6e1d8f6ea9f9f337f3be25f6a88f80419fdd57e14220e"}"#;
    const M_KEYID_BLANK: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"   ","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"6c4fbdd85f33bdfee2239bbd4e074a52a181c3041ddbe0ddf2363f05bf6434682fcef592f56dc4eb578a2388bac8df737f62d2cde6ee7d0769b324475930910f"}"#;
    const M_ROLLOUT_BIG: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":4294967297,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"425ed75326384eda09500ef59480760808f37b43b9a27989d406d7405ea3ea9d1ce065451fc986cddc0d141f5c346c0681eb3d6aac3ff98c9ca124d27605a606"}"#;
    const M_ROLLOUT_256: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":256,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"15649d9d8c3b610f6d66a5a3d9d44635a2719b5c950d2c37e81875e42ca94c4bdc2a935b049acfd133f078784031ee7c12d1dc47cda34a7e5d8b6954f28eef03"}"#;
    const M_CH_UPPER: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"Stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"0ff8176fdfa5eca2a7ddf31b04551516fa45fe43b8d7151876b6034ed30d3a775fb4e588bb8b94e4046e3ceea9c6b7db13e9fbd47eb1f55234f6fa523e319a02"}"#;
    const M_SEMVER_MAX: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"2147483647.2147483647.2147483647+build-1.a","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"4e618960cf536bd8b10da9062e4293a5dd5b750ce059bace6d9416b08fef9ff8a09b021425b9c859729a7df75f7da7d37b34737b6783fefbbb53e0f35871b000"}"#;
    const M_SEMVER_OVERFLOW: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"2147483648.0.0","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"92d2434922bc520380c2d99e7a20adf7af57aa5cb7abe87391b87fa1824d5e19b0be9a0bc316216c620aca7ecf0e6c75b7a538e728daf37e46475c356558ba08"}"#;
    const M_SEMVER_BADBUILD: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3+a..b","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"f60bc86f72cb16352b87c75c40e1284dfbc3004f871d5078ce0f3beb7203aa1b59920225ca1b795b53cd4cd484fa9fad3621ae17e2da16a2b89915a5c773370e"}"#;
    const M_SEMVER_BUILD_UNDERSCORE: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3+a_b","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"4a51ab50f42213c46514a8e0426a426c091820731aa9f65642ed6d8e5b434fde5d342f7f6bdb8ed7ad20020c293281f136d5b550b3f3a480633383d4fe51960b"}"#;
    const M_FILE_QUERY: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json?x=1","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"e14a803d80afd8722c6e2bacc31d96cb448b7befcd7be3072735bb750e59d7fd7e3d75597652e02aa65727d93ba2691c703a3872d6937facd9c753e111558e03"}"#;
    const M_FILE_HASH: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"foo#bar.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.3","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"aab215563cb8bb941a64f35359c1e4b2740f5a3fb51501c53c65eef4de50eb3b47c8cc12ea26dfc2af1d0dacd0ba9865e9ba21d3202d3672ed0af4e2975de409"}"#;
    const M_HIGH_GEN: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767226600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.3.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.4","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"3d0a932bc9f2132636cd00a139118da1c7d6550ac50d7b3afcbc53ff41dc9fadb11d4713121c3cd6452d7df6c65a19cfa595cb0a6473f45fe294f00795953609"}"#;
    const M_LOW_GEN: &str = r#"{"schema_version":1,"generated_at_epoch_s":1767225600,"channel":"stable","key_id":"test-key-2026","bundle_file":"runtime-bundle.stable.v1.2.5.json","bundle_file_sha256":"438e24fe2a7c135cdeb237666e43a1cbcc2133580874a1e55e768032986c1f38","bundle_sha256":"e03f7ddb48909749cbe79c29ee13f5e112ab718f0045b56d34c6a71975e6f6bf","version":"1.2.5","min_sdk_version":"0.15.0","max_sdk_version":"2.0.0","rollout_percent":100,"published_at_epoch_s":1767225600,"expires_at_epoch_s":1798761600,"signature_alg":"ed25519","signature":"d458d32e66982e9c295cd0a40f9e852c95a1cd535b2d04fe46267e0d693439812b8348764648a1704646df3d5cec281ca25ddc274921867706aa0968077c6c07"}"#;

    fn run_verify(
        raw: &str,
        ring: &Ed25519KeyRing,
        hw: Option<&str>,
        active: Option<&RuntimeResourceBundle>,
        last_gen: u64,
    ) -> Result<ManifestCandidate, String> {
        verify_and_select_manifest(
            raw,
            ring,
            RolloutChannel::Stable,
            VERSION,
            "dev-install-1",
            hw,
            active,
            last_gen,
            GOLDEN_NOW,
        )
    }

    #[test]
    fn canonical_payload_escapes_all_string_fields() {
        assert_eq!(escape_canonical("a\\b=c\nd\re"), "a\\\\b\\=c\\nd\\re");
        let doc = ManifestDoc {
            schema_version: 1,
            generated_at_epoch_s: 1,
            channel: RolloutChannel::Stable,
            key_id: "kid=x".into(),
            bundle_file: "f.json".into(),
            bundle_file_sha256: "ab=cd".into(),
            bundle_sha256: "ef\\gh".into(),
            version: "1.2.3=x".into(),
            min_sdk_version: "0.15.0\n".into(),
            max_sdk_version: Some("2.0.0\\".into()),
            rollout_percent: 100,
            published_at_epoch_s: 1,
            expires_at_epoch_s: None,
            signature_alg: "ed25519".into(),
            signature: String::new(),
        };
        let c = doc.canonical_payload();
        assert!(c.contains("key_id=kid\\=x\n"), "{c}");
        assert!(c.contains("bundle_sha256=ef\\\\gh\n"), "{c}");
        assert!(c.contains("version=1.2.3\\=x\n"), "{c}");
        assert!(c.contains("min_sdk=0.15.0\\n\n"), "{c}");
        assert!(c.contains("max_sdk=2.0.0\\\\\n"), "{c}");
        // Golden canonical bytes unchanged (no special chars in golden -> escaping is identity).
        let g = parse_json_strict(GOLDEN, MAX_MANIFEST_BYTES).unwrap();
        let m = golden_field(&g, "manifest").unwrap();
        let gd = ManifestDoc::from_json(&serde_like_reserialize_manifest(m)).unwrap();
        assert_eq!(
            gd.canonical_payload().as_bytes(),
            golden_str(&g, "expected_canonical_payload").as_bytes()
        );
    }

    #[test]
    fn key_id_trimming_and_no_single_key_fallback() {
        let ring = golden_keyring();
        assert!(run_verify(M_KEYID_PADDED, &ring, None, None, 0).is_ok());
        assert!(ManifestDoc::from_json(M_KEYID_BLANK).is_err());

        // Only 1 trusted key in ring, but registered under a DIFFERENT key_id -> must reject.
        let mut single_wrong = Ed25519KeyRing::new();
        assert!(single_wrong.add_key_hex(
            "different-key-id",
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        ));
        assert_eq!(
            run_verify(V130, &single_wrong, None, None, 0),
            Err("invalid_signature".to_string())
        );
        // Adapter trims trusted key_id at registration (`key_id.trim()`), matching trimmed lookup.
        let reg_id = "  test-key-2026  ";
        let mut padded_reg = Ed25519KeyRing::new();
        assert!(padded_reg.add_key_hex(
            reg_id.trim(),
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a"
        ));
        assert!(run_verify(V130, &padded_reg, None, None, 0).is_ok());
    }

    #[test]
    fn high_water_reset_to_embedded_and_semver_precedence_replay() {
        let ring = golden_keyring();
        // resetToEmbedded clears active but keeps high_water -> same version with different sha rejected.
        let mut mgr = ResourceManager::new(
            VERSION,
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "dev-1",
        );
        mgr.high_water_version = Some("1.2.3".to_string());
        mgr.reset_to_embedded();
        assert!(mgr.active.is_none());
        assert_eq!(
            run_verify(M_123_DIFFSHA, &ring, mgr.high_water_version.as_deref(), mgr.active.as_ref(), 0),
            Err("version_replay".to_string())
        );
        // With hw==1.2.3 and active None, even the genuine sha is not allowed to replay as new.
        assert_eq!(
            run_verify(M_123_UCASE_SHA, &ring, Some("1.2.3"), None, 0),
            Err("version_replay".to_string())
        );

        // active "1.2.3" vs candidate "1.2.3+meta": SemVer precedence equal -> different sha rejected.
        let active_123 = make_active_with("1.2.3", ACTIVE_SHA);
        assert_eq!(
            run_verify(M_123_DIFFSHA, &ring, None, Some(&active_123), 0),
            Err("version_replay".to_string())
        );
        let active_meta_other_sha = make_active_with("1.2.3+meta", "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff");
        let active_123_plus = make_active_with("1.2.3+meta", ACTIVE_SHA);
        // M_123_DIFFSHA has version "1.2.3" (precedence == active "1.2.3+meta") and sha ffff != ACTIVE.
        assert_eq!(
            run_verify(M_123_DIFFSHA, &ring, None, Some(&active_123_plus), 0),
            Err("version_replay".to_string())
        );
        // M_123_META has version "1.2.3+meta" and sha ACTIVE -> same precedence + same sha idempotent.
        assert!(run_verify(M_123_META, &ring, None, Some(&active_123_plus), 0).is_ok());
        assert_eq!(
            run_verify(M_123_META, &ring, None, Some(&active_meta_other_sha), 0),
            Err("version_replay".to_string())
        );

        // Case-insensitive sha equality allows idempotent pass (uppercase manifest sha vs lowercase active).
        assert!(run_verify(M_123_UCASE_SHA, &ring, Some("1.2.3"), Some(&active_123), 0).is_ok());
        let active_upper = make_active_with("1.2.3", &ACTIVE_SHA.to_ascii_uppercase());
        assert!(run_verify(golden_manifest_json().as_str(), &ring, Some("1.2.3"), Some(&active_upper), 0).is_ok());
    }

    fn golden_manifest_json() -> String {
        let g = parse_json_strict(GOLDEN, MAX_MANIFEST_BYTES).unwrap();
        serde_like_reserialize_manifest(golden_field(&g, "manifest").unwrap())
    }

    #[test]
    fn manifest_generated_at_stale_exact_rules() {
        let ring = golden_keyring();
        let active = make_active_with("1.2.3", ACTIVE_SHA);
        let other = make_active_with("1.2.0", "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff");
        // GOLDEN generated_at = GOLDEN_NOW (1767225600).
        assert_eq!(
            run_verify(golden_manifest_json().as_str(), &ring, None, Some(&active), GOLDEN_NOW + 1),
            Err("manifest_stale_generated_at".to_string())
        );
        assert!(run_verify(golden_manifest_json().as_str(), &ring, None, Some(&active), GOLDEN_NOW).is_ok());
        // Equal generated_at with a newer/different bundle sha now passes freshness (same-second signed release).
        assert!(run_verify(golden_manifest_json().as_str(), &ring, None, Some(&other), GOLDEN_NOW).is_ok());
        assert!(run_verify(golden_manifest_json().as_str(), &ring, None, None, GOLDEN_NOW).is_ok());
    }

    #[test]
    fn failed_download_or_pending_does_not_lock_watermark() {
        let ring = golden_keyring();
        let mut last_gen = GOLDEN_NOW - 10;

        // 1. Manifest M_HIGH_GEN (generated_at = GOLDEN_NOW + 1000) verifies OK.
        assert!(run_verify(M_HIGH_GEN, &ring, None, None, last_gen).is_ok());
        // Neither NotifyOnly PendingApproval nor simulated bundle download/SHA-404 failure advances watermark:
        // (state update is intentionally NOT called on these paths).
        assert_eq!(last_gen, GOLDEN_NOW - 10);

        // If watermark HAD wrongly advanced on manifest verification, lower-gen legal bundle fails:
        let wrongly_advanced = advance_manifest_watermark(last_gen, GOLDEN_NOW + 1000);
        assert_eq!(
            run_verify(M_LOW_GEN, &ring, None, None, wrongly_advanced),
            Err("manifest_stale_generated_at".to_string())
        );
        // Actual unchanged watermark still accepts the lower-generated_at legal manifest:
        let m_low = run_verify(M_LOW_GEN, &ring, None, None, last_gen);
        assert!(m_low.is_ok());

        // 2. Only after successful activation do we advance with monotonic max:
        last_gen = advance_manifest_watermark(last_gen, GOLDEN_NOW + 1000);
        assert_eq!(last_gen, GOLDEN_NOW + 1000);
        assert_eq!(
            advance_manifest_watermark(last_gen, GOLDEN_NOW),
            GOLDEN_NOW + 1000,
            "watermark never decreases"
        );
    }

    #[test]
    fn semver_strict_boundaries_and_build_charset() {
        assert!(is_valid_semver_text("0.0.0"));
        assert!(is_valid_semver_text("1.2.3-alpha.1+build.01-x"));
        assert!(is_valid_semver_text("2147483647.2147483647.2147483647"));
        for bad in [
            "2147483648.0.0",
            "1.2147483648.0",
            "1.0.2147483648",
            "4294967296.0.0",
            "01.2.3",
            "1.02.3",
            "v1.2.3",
            "1.2",
            "1.2.3+",
            "1.2.3+a..b",
            "1.2.3+a_b",
            "1.2.3+a?b",
            "1.2.3-01",
            "1.2.3-",
            "1.2.3+é",
            " 1.2.3",
            "1.2.3 ",
        ] {
            assert!(!is_valid_semver_text(bad), "should reject {bad}");
        }

        let ring = golden_keyring();
        assert!(run_verify(M_SEMVER_MAX, &ring, None, None, 0).is_ok());
        assert_eq!(
            ManifestDoc::from_json(M_SEMVER_OVERFLOW).unwrap_err(),
            "invalid_version"
        );
        assert_eq!(
            ManifestDoc::from_json(M_SEMVER_BADBUILD).unwrap_err(),
            "invalid_version"
        );
        assert_eq!(
            ManifestDoc::from_json(M_SEMVER_BUILD_UNDERSCORE).unwrap_err(),
            "invalid_version"
        );
    }

    #[test]
    fn manifest_strict_fields_and_rollout_overflow() {
        assert_eq!(
            ManifestDoc::from_json(M_ROLLOUT_BIG).unwrap_err(),
            "invalid_field:rollout_percent"
        );
        assert_eq!(
            ManifestDoc::from_json(M_ROLLOUT_256).unwrap_err(),
            "invalid_field:rollout_percent"
        );
        let neg = V130.replace("\"rollout_percent\":100", "\"rollout_percent\":-1");
        assert!(ManifestDoc::from_json(&neg).is_err());
        assert_eq!(
            ManifestDoc::from_json(M_CH_UPPER).unwrap_err(),
            "invalid_field:channel"
        );
        assert_eq!(
            ManifestDoc::from_json(M_FILE_QUERY).unwrap_err(),
            "invalid_bundle_file"
        );
        assert_eq!(
            ManifestDoc::from_json(M_FILE_HASH).unwrap_err(),
            "invalid_bundle_file"
        );
        // 64 hex uppercase sha accepted and signature verifies.
        assert!(ManifestDoc::from_json(M_123_UCASE_SHA).is_ok());
    }

    #[test]
    fn bundle_file_regex_and_length_rules() {
        for ok in [
            "runtime-bundle.stable.v1.2.3.json",
            "a.json",
            "0_a-B.1.json",
        ] {
            assert!(is_safe_bundle_file(ok), "accept {ok}");
        }
        for bad in [
            "",
            ".json",
            "a.json?x=1",
            "a.json#frag",
            "foo#bar.json",
            "a..b.json",
            "..json",
            "a/b.json",
            "a\\b.json",
            ".hidden.json",
            "-lead.json",
            "_lead.json",
            "foo.txt",
            "foo.JSON",
        ] {
            assert!(!is_safe_bundle_file(bad), "reject {bad}");
        }
        let exact128 = format!("{}{}", "a".repeat(123), ".json");
        assert_eq!(exact128.len(), 128);
        assert!(is_safe_bundle_file(&exact128));
        let over129 = format!("{}{}", "a".repeat(124), ".json");
        assert!(!is_safe_bundle_file(&over129));
    }

    #[test]
    fn accent_layer_and_css_ownership_rules() {
        let mut mgr = ResourceManager::new(
            VERSION,
            ResourceConsent::NotifyOnly,
            RolloutChannel::Stable,
            "dev-1",
        );
        let mut b = make_test_bundle("1.2.3");

        // accent_default null + light override accent -> runtime_accent None (no fallback).
        b.accent_default = None;
        b.light_color_overrides = vec![("accent".into(), "#123456".into())];
        mgr.active = Some(b.clone());
        assert_eq!(runtime_accent_for_manager(&mgr), None);
        let css_vars = css_owned_accent_vars_for_manager(&mgr);
        assert!(css_vars.contains(&"--accent"));

        // Invalid accent_default "foo" -> None; css_owned still mirrors CSS, user base not forced blue.
        b.accent_default = Some("foo".to_string());
        mgr.active = Some(b.clone());
        assert_eq!(runtime_accent_for_manager(&mgr), None);
        let inline = crate::base::theme::accent_inline_assignments(
            runtime_accent_for_manager(&mgr).as_deref(),
            "#ff2d55",
            &css_owned_accent_vars_for_manager(&mgr),
            true,
        );
        let hover = inline.iter().find(|(k, _)| *k == "--accent-hover").unwrap().1.clone();
        let expected_hover = glass_core::theme::derive_accent_palette("#ff2d55", true).accent_hover.to_css_rgb();
        assert_eq!(hover.as_deref(), Some(expected_hover.as_str()));

        // Golden scenario: accent_default=#0a84ff + light/dark accent override -> --accent released inline.
        b.accent_default = Some("#0a84ff".to_string());
        b.light_color_overrides = vec![("accent".into(), "#0a84ff".into()), ("accentHover".into(), "#0066dd".into())];
        b.dark_color_overrides = vec![("accent".into(), "#409cff".into())];
        mgr.active = Some(b.clone());
        assert_eq!(runtime_accent_for_manager(&mgr).as_deref(), Some("#0a84ff"));
        let owned = css_owned_accent_vars_for_manager(&mgr);
        assert!(owned.contains(&"--accent"));
        assert!(owned.contains(&"--accent-rgb"));
        assert!(owned.contains(&"--accent-hover")); // light accentHover overrides --accent-hover
        assert!(!owned.contains(&"--accent-soft"));

        let dark_inline = crate::base::theme::accent_inline_assignments(
            runtime_accent_for_manager(&mgr).as_deref(),
            "#0a84ff",
            &owned,
            true,
        );
        assert_eq!(dark_inline.iter().find(|(k, _)| *k == "--accent").unwrap().1, None);
        assert_eq!(dark_inline.iter().find(|(k, _)| *k == "--accent-hover").unwrap().1, None);
        assert!(dark_inline.iter().find(|(k, _)| *k == "--accent-soft").unwrap().1.is_some());

        // Non-6-digit valid hex (#abc) accepted by parse_hex as runtime accent base.
        b.accent_default = Some("#abc".to_string());
        b.light_color_overrides = Vec::new();
        b.dark_color_overrides = Vec::new();
        mgr.active = Some(b);
        assert_eq!(runtime_accent_for_manager(&mgr).as_deref(), Some("#abc"));
    }

    #[test]
    fn response_url_and_raw_bytes_utf8_helpers() {
        assert!(is_allowed_response_url(""));
        assert!(is_allowed_response_url("https://cdn.example.com/b.json"));
        assert!(is_allowed_response_url("http://127.0.0.1:8080/b.json"));
        assert!(is_allowed_response_url("http://localhost:3000/b.json"));
        assert!(!is_allowed_response_url("http://evil.example.com/b.json"));
        assert!(!is_allowed_response_url("http://localhost.evil.com/b.json"));
        assert!(!is_allowed_response_url("http://127.0.0.1.evil.com/b.json"));
        assert!(!is_allowed_response_url("file:///etc/passwd"));

        let raw = b"\xef\xbb\xbf{\"a\":1}\r\n";
        let text = decode_utf8_json_bytes(raw).unwrap();
        assert_eq!(text, "{\"a\":1}\r\n");
        assert_ne!(sha256_hex(raw), sha256_hex(text.as_bytes()), "hash must use raw bytes incl. BOM");
        assert!(decode_utf8_json_bytes(&[0xff, 0xfe, 0x00]).is_err());
    }
}
