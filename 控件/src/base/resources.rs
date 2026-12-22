//! Runtime Resources & Auto-Update integration for Windows / Web (`glass-design`).
//!
//! Wraps `glass_core::runtime_resources::ResourceManager` in a reactive Leptos context
//! and atomically injects / rolls back `<style id="gd-runtime-resources">` in `<head>`.

use leptos::prelude::*;
use wasm_bindgen::JsCast;

pub use glass_core::runtime_resources::{
    is_eligible_for_rollout, is_sdk_compatible, sha256_hex, ActivationReceipt,
    BundleParseError, BundleValidationError, HmacVerifier, ResourceConsent, ResourceManager,
    RollbackResult, RolloutChannel, RuntimeResourceBundle, SignatureVerifier, TierOverride,
    RUNTIME_RESOURCE_SCHEMA_VERSION,
};

use crate::base::install::VERSION;

const RUNTIME_STYLE_ID: &str = "gd-runtime-resources";

/// Reactive runtime visual resource controller provided by `GlassApp` and `bootstrap_with`.
#[derive(Clone, Copy)]
pub struct RuntimeResources {
    manager: RwSignal<ResourceManager, LocalStorage>,
    revision: RwSignal<u64>,
}

impl RuntimeResources {
    /// Creates and provides a `RuntimeResources` context anchored to the current SDK version.
    /// Defaults to `ResourceConsent::Disabled` (offline embedded defaults) until the user opts in.
    pub fn provide(
        consent: ResourceConsent,
        channel: RolloutChannel,
        install_id: impl Into<String>,
    ) -> Self {
        let mgr = ResourceManager::new(VERSION, consent, channel, install_id);
        let ctx = Self {
            manager: RwSignal::new_local(mgr),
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

    /// Reactive revision counter incremented whenever runtime resources change or roll back.
    pub fn revision(&self) -> ReadSignal<u64> {
        self.revision.read_only()
    }

    /// Current user consent mode for runtime visual resource updates.
    pub fn consent(&self) -> ResourceConsent {
        self.manager.with(|m| m.consent)
    }

    /// Updates user consent for runtime visual resource updates.
    pub fn set_consent(&self, consent: ResourceConsent) {
        self.manager.update(|m| m.consent = consent);
    }

    /// Current rollout channel (`Stable` / `Beta` / `Canary`).
    pub fn channel(&self) -> RolloutChannel {
        self.manager.with(|m| m.channel)
    }

    /// Updates rollout channel (`Stable` / `Beta` / `Canary`).
    pub fn set_channel(&self, channel: RolloutChannel) {
        self.manager.update(|m| m.channel = channel);
    }

    /// Returns `true` when serving embedded SDK defaults (offline or rolled back).
    pub fn is_using_embedded_fallback(&self) -> bool {
        let _ = self.revision.get();
        self.manager.with(|m| m.is_using_embedded_fallback())
    }

    /// Active runtime bundle version, or `None` if using embedded defaults.
    pub fn active_version(&self) -> Option<String> {
        let _ = self.revision.get();
        self.manager
            .with(|m| m.active_version().map(|s| s.to_string()))
    }

    /// Validates and atomically activates a runtime resource bundle, updating the DOM stylesheet.
    pub fn activate_bundle(
        &self,
        bundle: RuntimeResourceBundle,
        verifier: Option<&dyn SignatureVerifier>,
        explicit_user_approval: bool,
    ) -> Result<ActivationReceipt, BundleValidationError> {
        let mut outcome: Result<ActivationReceipt, BundleValidationError> =
            Err(BundleValidationError::ConsentRequired);
        let mut css = String::new();
        self.manager.update(|m| {
            outcome = m.activate_bundle(bundle, verifier, explicit_user_approval);
            if outcome.is_ok() {
                css = m.to_css_override_stylesheet();
            }
        });
        if outcome.is_ok() {
            apply_runtime_css(&css);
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
        self.manager.update(|m| {
            res = m.rollback();
            css = m.to_css_override_stylesheet();
        });
        apply_runtime_css(&css);
        self.revision.update(|r| *r = r.wrapping_add(1));
        res
    }

    /// Reports a render failure; automatically rolls back and clears overrides when threshold is met.
    pub fn report_render_failure(&self) -> bool {
        let mut triggered = false;
        let mut css = String::new();
        self.manager.update(|m| {
            triggered = m.report_render_failure();
            if triggered {
                css = m.to_css_override_stylesheet();
            }
        });
        if triggered {
            apply_runtime_css(&css);
            self.revision.update(|r| *r = r.wrapping_add(1));
        }
        triggered
    }

    /// Resolves an icon SVG `d` path with active runtime bundle custom icons taking precedence.
    pub fn resolve_icon(&self, key: &str) -> Option<String> {
        let _ = self.revision.get();
        self.manager.with(|m| m.resolve_icon(key))
    }

    /// Resolves an active runtime bundle custom icon override without falling back to built-ins.
    pub fn resolve_custom_icon(&self, key: &str) -> Option<String> {
        let _ = self.revision.get();
        self.manager.with(|m| m.resolve_custom_icon(key))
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
