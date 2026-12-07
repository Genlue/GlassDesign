//! Cross-platform 24×24 SVG icon registry (97 built-in + 11 media icons).

use crate::generated_tokens::{BUILTIN_ICONS, MEDIA_ICONS};

pub use crate::generated_tokens::ICON_COUNT;

/// Lookup SVG inner markup (`<path>`, `<circle>`, `<rect>`, `<polygon>`, `<line>`, `<polyline>`)
/// in a 24×24 viewBox for any built-in or media icon key.
pub fn icon_path(key: &str) -> Option<&'static str> {
    for (k, path) in BUILTIN_ICONS {
        if *k == key {
            return Some(*path);
        }
    }
    for (k, path) in MEDIA_ICONS {
        if *k == key {
            return Some(*path);
        }
    }
    None
}

pub fn all_builtin_keys() -> Vec<&'static str> {
    BUILTIN_ICONS.iter().map(|(k, _)| *k).collect()
}

pub fn all_media_keys() -> Vec<&'static str> {
    MEDIA_ICONS.iter().map(|(k, _)| *k).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn icon_registry_has_97_builtins_and_11_media_icons() {
        assert_eq!(ICON_COUNT, 97);
        assert_eq!(all_builtin_keys().len(), 97);
        assert_eq!(all_media_keys().len(), 11);
        assert!(icon_path("house").is_some());
        assert!(icon_path("media-disc").is_some());
        assert!(icon_path("nonexistent").is_none());
    }
}
