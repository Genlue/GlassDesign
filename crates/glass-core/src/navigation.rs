//! Navigation, document tabs, toolbar overflow/customization, section wave, sticky bar, and scroll-guard routing.

use std::collections::HashMap;

/* ==========================================================================
   SectionWave & StickyBar
   ========================================================================== */

pub const WAVE_SIGMA: f64 = 1.7;
pub const WAVE_AMP: f64 = 1.5;
pub const WAVE_BASE_W: f64 = 8.0;
pub const WAVE_MAX_W: f64 = 30.0;
pub const DEFAULT_STICK_OFFSET: f64 = 56.0;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct WaveBarMetrics {
    pub height: f64,
    pub width: f64,
}

pub fn compute_wave_weights(count: usize, active_idx: usize, track_height: f64) -> Vec<WaveBarMetrics> {
    if count == 0 || track_height <= 0.0 {
        return Vec::new();
    }
    let active = active_idx.min(count - 1);
    let mut sum = 0.0;
    let mut mags = Vec::with_capacity(count);
    for i in 0..count {
        let d = i as f64 - active as f64;
        let mag = 1.0 + WAVE_AMP * (-(d * d) / (2.0 * WAVE_SIGMA * WAVE_SIGMA)).exp();
        sum += mag;
        mags.push(mag);
    }
    let unit = track_height / sum;
    mags.into_iter()
        .map(|mag| {
            let t = ((mag - 1.0) / WAVE_AMP).clamp(0.0, 1.0);
            WaveBarMetrics {
                height: unit * mag,
                width: WAVE_BASE_W + (WAVE_MAX_W - WAVE_BASE_W) * t,
            }
        })
        .collect()
}

pub fn sticky_is_stuck_at(sentinel_top: f64, container_top: f64, stick_offset: f64) -> bool {
    sentinel_top <= container_top + stick_offset + 1.0
}

/* ==========================================================================
   DocumentTabs
   ========================================================================== */

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct DocumentTabData {
    pub id: String,
    pub label: String,
    pub dirty: bool,
    pub pinned: bool,
    pub closable: bool,
}

/// Deduplicates IDs and partitions pinned tabs before normal tabs.
pub fn normalize_tabs(tabs: Vec<DocumentTabData>) -> Vec<DocumentTabData> {
    let mut pinned = Vec::new();
    let mut normal = Vec::new();
    let mut seen = Vec::new();
    for tab in tabs {
        if seen.contains(&tab.id) {
            continue;
        }
        seen.push(tab.id.clone());
        if tab.pinned {
            pinned.push(tab);
        } else {
            normal.push(tab);
        }
    }
    pinned.extend(normal);
    pinned
}

pub fn next_active_after_close(tabs: &[DocumentTabData], closing_id: &str) -> Option<String> {
    let pos = tabs.iter().position(|t| t.id == closing_id)?;
    if pos + 1 < tabs.len() {
        Some(tabs[pos + 1].id.clone())
    } else if pos > 0 {
        Some(tabs[pos - 1].id.clone())
    } else {
        None
    }
}

/* ==========================================================================
   ToolbarOverflow & ToolbarCustomization
   ========================================================================== */

/// Returns action IDs in the order they should collapse into the overflow menu.
pub fn removal_order(action_ids: &[String], priority: &[String]) -> Vec<String> {
    let mut order = Vec::with_capacity(action_ids.len());
    for id in priority {
        if action_ids.iter().any(|a| a == id) && !order.contains(id) {
            order.push(id.clone());
        }
    }
    for id in action_ids.iter().rev() {
        if !order.contains(id) {
            order.push(id.clone());
        }
    }
    order
}

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct ToolbarFieldData {
    pub id: String,
    pub label: String,
    pub visible: bool,
    pub locked: bool,
}

pub fn normalize_toolbar_fields(fields: Vec<ToolbarFieldData>) -> Vec<ToolbarFieldData> {
    fields
        .into_iter()
        .map(|mut f| {
            if f.locked {
                f.visible = true;
            }
            f
        })
        .collect()
}

pub fn merge_toolbar_fields(
    defaults: Vec<ToolbarFieldData>,
    saved: &[(String, bool)],
) -> Vec<ToolbarFieldData> {
    let mut by_id: HashMap<String, ToolbarFieldData> = defaults
        .iter()
        .cloned()
        .map(|f| (f.id.clone(), f))
        .collect();
    let mut merged = Vec::with_capacity(defaults.len());
    for (id, visible) in saved {
        if let Some(mut item) = by_id.remove(id) {
            if !item.locked {
                item.visible = *visible;
            }
            merged.push(item);
        }
    }
    for item in defaults {
        if let Some(rest) = by_id.remove(&item.id) {
            merged.push(rest);
        }
    }
    normalize_toolbar_fields(merged)
}

/* ==========================================================================
   ScrollGuard Nested Scroll Routing
   ========================================================================== */

pub const OUTER_COAST_MS: f64 = 320.0;
pub const INNER_EDGE_LATCH_MS: f64 = 220.0;
pub const INNER_SESSION_MS: f64 = 420.0;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum WheelAction {
    ForwardToOuter,
    NativeInner,
    HoldEdge,
    ChainToOuter,
}

pub fn decide_wheel_routing(
    outer_wheel_age_ms: f64,
    inner_moved_age_ms: f64,
    same_inner_engaged: bool,
    can_inner_scroll_dir: bool,
) -> WheelAction {
    if outer_wheel_age_ms < OUTER_COAST_MS && !same_inner_engaged {
        return WheelAction::ForwardToOuter;
    }
    if can_inner_scroll_dir {
        return WheelAction::NativeInner;
    }
    if inner_moved_age_ms < INNER_EDGE_LATCH_MS {
        return WheelAction::HoldEdge;
    }
    WheelAction::ChainToOuter
}

pub fn can_scroll_vertical(scroll_top: f64, client_h: f64, scroll_h: f64, dy: f64) -> bool {
    if scroll_h <= client_h + 1.0 {
        return false;
    }
    if dy < 0.0 {
        scroll_top > 0.5
    } else if dy > 0.0 {
        scroll_top + client_h < scroll_h - 1.5
    } else {
        false
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn wave_weights_preserve_total_height() {
        let bars = compute_wave_weights(5, 2, 170.0);
        let sum: f64 = bars.iter().map(|b| b.height).sum();
        assert!((sum - 170.0).abs() < 1e-6);
        assert!(bars[2].width > bars[0].width);
    }

    #[test]
    fn normalize_tabs_pins_first() {
        let tabs = vec![
            DocumentTabData { id: "a".into(), label: "A".into(), dirty: false, pinned: false, closable: true },
            DocumentTabData { id: "b".into(), label: "B".into(), dirty: false, pinned: true, closable: false },
            DocumentTabData { id: "a".into(), label: "Dup".into(), dirty: false, pinned: false, closable: true },
        ];
        let norm = normalize_tabs(tabs);
        assert_eq!(norm.len(), 2);
        assert_eq!(norm[0].id, "b");
        assert_eq!(norm[1].id, "a");
    }
}
