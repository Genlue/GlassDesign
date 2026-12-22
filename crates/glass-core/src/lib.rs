//! GlassDesign cross-platform core crate.
//!
//! Pure Rust with zero platform, DOM, Leptos, or Tauri dependencies.
//! Shared across Windows (`glass-design` / WASM), macOS (SwiftUI via `glass-ffi`),
//! and Android (Jetpack Compose via UniFFI `glass-ffi`).

pub mod anchor;
pub mod collections;
pub mod datetime;
pub mod ed25519;
pub mod generated_tokens;
pub mod i18n;
pub mod icons;
pub mod inputs;
pub mod media;
pub mod navigation;
pub mod overlay;
pub mod runtime_resources;
pub mod selection;
pub mod theme;
pub mod tokens;
pub mod types;
pub mod virtual_window;
