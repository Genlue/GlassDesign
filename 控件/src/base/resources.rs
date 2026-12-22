//! Runtime Resources & Auto-Update integration for Windows / Web (`glass-design`).
//!
//! Wraps `glass_core::runtime_resources::ResourceManager` + `Ed25519KeyRing` in a reactive
//! Leptos context, persists consent/channel/active bundle to `localStorage`, and atomically
//! injects / rolls back `<style id="gd-runtime-resources">` in `<head>`.

use leptos::prelude::*;
use wasm_bindgen::JsCast;

pub use glass_core::runtime_resources::{
    is_eligible_for_rollout, is_safe_css_value, is_safe_svg_fragment, is_sdk_compatible,
    sha256_hex, ActivationReceipt, BundleParseError, BundleValidationError, Ed25519KeyRing,
    HmacVerifier, ResourceConsent, ResourceManager, RollbackResult, RolloutChannel,
    RuntimeResourceBundle, SignatureVerifier, TierOverride, RUNTIME_RESOURCE_SCHEMA_VERSION,
};

use crate::base::install::VERSION;

const RUNTIME_STYLE_ID: &str = "gd-runtime-resources";
const STORAGE_KEY: &str = "gd.runtime_resources.v1";

struct RuntimeResourcesState {
    manager: ResourceManager,
    keyring: Ed25519KeyRing,
}

/// Reactive runtime visual resource controller provided by `GlassApp`, `GlassFrameworkApp`, and `bootstrap_with`.
#[derive(Clone, Copy)]
pub struct RuntimeResources {
    state: RwSignal<RuntimeResourcesState, LocalStorage>,
    revision: RwSignal<u64>,
}

impl RuntimeResources {
    /// Creates and provides a `RuntimeResources` context anchored to the current SDK version.
    /// Fail-closed: restores only safe preferences, quarantine, and high-water version from
    /// `localStorage` on boot; persisted bundles are only activated once trusted keys are
    /// registered via `add_trusted_ed25519_key` (or `restore_verified_from_storage`).
    pub fn provide(
        consent: ResourceConsent,
        channel: RolloutChannel,
        install_id: impl Into<String>,
    ) -> Self {
        let mut mgr = ResourceManager::new(VERSION, consent, channel, install_id);
        if let Some(saved) = load_from_storage() {
            let _ = mgr.import_state_json(&saved);
        }
        let initial_css = mgr.to_css_override_stylesheet();
        apply_runtime_css(&initial_css);

        let ctx = Self {
            state: RwSignal::new_local(RuntimeResourcesState {
                manager: mgr,
                keyring: Ed25519KeyRing::new(),
            }),
            revision: RwSignal::new(0),
        };
        provide_context(ctx);
        ctx
    }

    /// Returns the existing context or provides a default offline-safe instance.
    pub fn use_or_provide() -> Self {
        use_context::<Self>().unwrap_or_else(|| {
            Self::provide(ResourceConsent::Disabled, RolloutChannel::Stable, "local")
        })
    }

    /// Registers a trusted Ed25519 public key (64-char hex) for fail-closed bundle verification,
    /// and automatically re-verifies any previously persisted bundle in `localStorage`.
    pub fn add_trusted_ed25519_key(&self, key_id: impl Into<String>, public_key_hex: &str) -> bool {
        let mut ok = false;
        let mut restored_css: Option<String> = None;
        let now = current_epoch_s();
        self.state.update(|s| {
            ok = s.keyring.add_key_hex(key_id, public_key_hex);
            if ok && s.manager.active.is_none() {
                if let Some(saved) = load_from_storage() {
                    if s.manager
                        .import_state_json_verified(&saved, Some(&s.keyring), now)
                        .is_ok()
                        && s.manager.active.is_some()
                    {
                        restored_css = Some(s.manager.to_css_override_stylesheet());
                    }
                }
            }
        });
        if let Some(css) = restored_css {
            apply_runtime_css(&css);
            self.revision.update(|r| *r = r.wrapping_add(1));
        }
        ok
    }

    /// Removes a trusted Ed25519 public key by `key_id`.
    pub fn remove_trusted_ed25519_key(&self, key_id: &str) -> bool {
        let mut removed = false;
        self.state.update(|s| {
            removed = s.keyring.remove_key(key_id);
        });
        removed
    }

    /// Non-reactive peek of whether any runtime bundle is currently active (avoids unnecessary
    /// signal subscriptions in static icon lookups when no bundle is loaded).
    pub fn has_active_bundle_untracked(&self) -> bool {
        self.state.with_untracked(|s| s.manager.active.is_some())
    }

    /// Reactive revision counter incremented whenever consent, channel, or active bundle changes.
    pub fn revision(&self) -> ReadSignal<u64> {
        self.revision.read_only()
    }

    /// Current user consent mode for runtime visual resource updates.
    pub fn consent(&self) -> ResourceConsent {
        let _ = self.revision.get();
        self.state.with(|s| s.manager.consent)
    }

    /// Updates user consent, persists to `localStorage`, and increments `revision`.
    pub fn set_consent(&self, consent: ResourceConsent) {
        let mut snapshot = String::new();
        self.state.update(|s| {
            s.manager.consent = consent;
            snapshot = s.manager.export_state_json();
        });
        save_to_storage(&snapshot);
        self.revision.update(|r| *r = r.wrapping_add(1));
    }

    /// Current rollout channel (`Stable` / `Beta` / `Canary`).
    pub fn channel(&self) -> RolloutChannel {
        let _ = self.revision.get();
        self.state.with(|s| s.manager.channel)
    }

    /// Updates rollout channel, persists to `localStorage`, and increments `revision`.
    pub fn set_channel(&self, channel: RolloutChannel) {
        let mut snapshot = String::new();
        self.state.update(|s| {
            s.manager.channel = channel;
            snapshot = s.manager.export_state_json();
        });
        save_to_storage(&snapshot);
        self.revision.update(|r| *r = r.wrapping_add(1));
    }

    /// Returns `true` when serving embedded SDK defaults (offline or rolled back).
    pub fn is_using_embedded_fallback(&self) -> bool {
        let _ = self.revision.get();
        self.state.with(|s| s.manager.is_using_embedded_fallback())
    }

    /// Returns `true` when automatic rollback to embedded fallback has tripped the circuit breaker.
    pub fn is_circuit_breaker_tripped(&self) -> bool {
        let _ = self.revision.get();
        self.state.with(|s| s.manager.circuit_breaker_tripped)
    }

    /// Active runtime bundle version, or `None` if using embedded defaults.
    pub fn active_version(&self) -> Option<String> {
        let _ = self.revision.get();
        self.state
            .with(|s| s.manager.active_version().map(|v| v.to_string()))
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
        let mut css = String::new();
        let mut snapshot = String::new();
        self.state.update(|s| {
            let eff_verifier: Option<&dyn SignatureVerifier> = match verifier {
                Some(v) => Some(v),
                None if !s.keyring.is_empty() => Some(&s.keyring),
                None => None,
            };
            outcome = s
                .manager
                .activate_bundle_at(bundle, eff_verifier, now, explicit_user_approval);
            if outcome.is_ok() {
                css = s.manager.to_css_override_stylesheet();
                snapshot = s.manager.export_state_json();
            }
        });
        if outcome.is_ok() {
            apply_runtime_css(&css);
            save_to_storage(&snapshot);
            self.revision.update(|r| *r = r.wrapping_add(1));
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

    /// Instantly rolls back to the previous verified bundle or embedded SDK defaults.
    pub fn rollback(&self) -> RollbackResult {
        let mut res = RollbackResult {
            rolled_back: false,
            active_version: None,
            using_embedded_fallback: true,
        };
        let mut css = String::new();
        let mut snapshot = String::new();
        self.state.update(|s| {
            res = s.manager.rollback();
            css = s.manager.to_css_override_stylesheet();
            snapshot = s.manager.export_state_json();
        });
        apply_runtime_css(&css);
        save_to_storage(&snapshot);
        self.revision.update(|r| *r = r.wrapping_add(1));
        res
    }

    /// Resets directly to embedded offline defaults and clears the circuit breaker.
    pub fn reset_to_embedded(&self) {
        let mut snapshot = String::new();
        self.state.update(|s| {
            s.manager.reset_to_embedded();
            snapshot = s.manager.export_state_json();
        });
        apply_runtime_css("");
        save_to_storage(&snapshot);
        self.revision.update(|r| *r = r.wrapping_add(1));
    }

    /// Clears the circuit breaker after an incident has been resolved.
    pub fn reset_circuit_breaker(&self) {
        let mut snapshot = String::new();
        self.state.update(|s| {
            s.manager.reset_circuit_breaker();
            snapshot = s.manager.export_state_json();
        });
        save_to_storage(&snapshot);
        self.revision.update(|r| *r = r.wrapping_add(1));
    }

    /// Reports a render failure; automatically rolls back and clears overrides when threshold is met.
    pub fn report_render_failure(&self) -> bool {
        let mut triggered = false;
        let mut css = String::new();
        let mut snapshot = String::new();
        self.state.update(|s| {
            triggered = s.manager.report_render_failure();
            if triggered {
                css = s.manager.to_css_override_stylesheet();
                snapshot = s.manager.export_state_json();
            }
        });
        if triggered {
            apply_runtime_css(&css);
            save_to_storage(&snapshot);
            self.revision.update(|r| *r = r.wrapping_add(1));
        }
        triggered
    }

    /// Resolves an icon SVG `d` path with active runtime bundle custom icons taking precedence.
    pub fn resolve_icon(&self, key: &str) -> Option<String> {
        let _ = self.revision.get();
        self.state.with(|s| s.manager.resolve_icon(key))
    }

    /// Resolves an active runtime bundle custom icon override without falling back to built-ins.
    pub fn resolve_custom_icon(&self, key: &str) -> Option<String> {
        let _ = self.revision.get();
        self.state.with(|s| s.manager.resolve_custom_icon(key))
    }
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

fn load_from_storage() -> Option<String> {
    web_sys::window()
        .and_then(|w| w.local_storage().ok().flatten())
        .and_then(|st| st.get_item(STORAGE_KEY).ok().flatten())
}

fn save_to_storage(json: &str) {
    if let Some(st) = web_sys::window().and_then(|w| w.local_storage().ok().flatten()) {
        let _ = st.set_item(STORAGE_KEY, json);
    }
}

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
            let _ = head.append_child(style.unchecked_ref::<web_sys::Node>());
        }
    }
}
