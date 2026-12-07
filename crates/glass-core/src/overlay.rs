//! Pure-Rust unified overlay stack arbitration, z-order, lineage, and exit-skipping logic.

pub const Z_BASE: i32 = 1000;
pub const Z_STEP: i32 = 100;
pub const Z_TOAST: i32 = 4000;
pub const EXIT_MS: f64 = 140.0;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum OverlayKind {
    Menu,
    Popover,
    Tooltip,
    Dialog,
    Sheet,
    Drawer,
}

impl OverlayKind {
    pub const fn is_modal(self) -> bool {
        matches!(self, Self::Dialog | Self::Sheet | Self::Drawer)
    }

    pub const fn base_z(self) -> i32 {
        Z_BASE + self.rank()
    }

    pub const fn rank(self) -> i32 {
        match self {
            Self::Dialog | Self::Sheet | Self::Drawer => 0,
            Self::Menu | Self::Popover => 1,
            Self::Tooltip => 2,
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Hash, Debug)]
pub struct OverlayId(pub u32);

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct OverlayEntryMeta {
    pub id: OverlayId,
    pub kind: OverlayKind,
    pub parent: Option<OverlayId>,
    pub closing: bool,
}

/// Computes ancestor chain from root to `id` (inclusive), cycle-safe.
pub fn chain(entries: &[OverlayEntryMeta], id: OverlayId) -> Vec<OverlayId> {
    let mut out = Vec::new();
    let mut cur = Some(id);
    while let Some(now) = cur {
        if out.contains(&now) {
            break;
        }
        out.push(now);
        cur = entries.iter().find(|e| e.id == now).and_then(|e| e.parent);
    }
    out.reverse();
    out
}

/// Returns IDs of non-modal overlay roots outside `keep` that must vacate when a new overlay pushes.
pub fn vacate_target_ids(entries: &[OverlayEntryMeta], keep: &[OverlayId]) -> Vec<OverlayId> {
    let doomed: Vec<OverlayId> = entries
        .iter()
        .filter(|e| !e.kind.is_modal() && !keep.contains(&e.id))
        .map(|e| e.id)
        .collect();
    if doomed.is_empty() {
        return Vec::new();
    }
    entries
        .iter()
        .filter(|e| doomed.contains(&e.id))
        .filter(|e| {
            chain(entries, e.id)
                .iter()
                .all(|a| *a == e.id || !doomed.contains(a))
        })
        .map(|e| e.id)
        .collect()
}

/// Platform-agnostic overlay stack model usable by Swift, Kotlin, and Windows.
#[derive(Clone, Debug, Default)]
pub struct OverlayStack {
    entries: Vec<OverlayEntryMeta>,
    next_id: u32,
}

impl OverlayStack {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn push(&mut self, kind: OverlayKind, parent: Option<OverlayId>) -> (OverlayId, Vec<OverlayId>) {
        let valid_parent = parent.filter(|p| self.is_open(*p));
        let keep = valid_parent
            .map(|p| chain(&self.entries, p))
            .unwrap_or_default();
        let vacated = vacate_target_ids(&self.entries, &keep);

        self.next_id += 1;
        let id = OverlayId(self.next_id);
        self.entries.push(OverlayEntryMeta {
            id,
            kind,
            parent: valid_parent,
            closing: false,
        });
        (id, vacated)
    }

    pub fn mark_closing(&mut self, id: OverlayId) -> bool {
        if let Some(entry) = self.entries.iter_mut().find(|e| e.id == id) {
            entry.closing = true;
            true
        } else {
            false
        }
    }

    pub fn remove(&mut self, id: OverlayId) -> Option<OverlayEntryMeta> {
        let pos = self.entries.iter().position(|e| e.id == id)?;
        Some(self.entries.remove(pos))
    }

    pub fn is_open(&self, id: OverlayId) -> bool {
        self.entries.iter().any(|e| e.id == id)
    }

    pub fn is_top(&self, id: OverlayId) -> bool {
        self.entries.last().map(|e| e.id) == Some(id)
    }

    /// Topmost active (non-closing) overlay ID for Escape / outside dismissal.
    pub fn top_dismiss_target(&self) -> Option<OverlayId> {
        self.entries.iter().rev().find(|e| !e.closing).map(|e| e.id)
    }

    pub fn z_index(&self, id: OverlayId) -> i32 {
        self.entries
            .iter()
            .position(|e| e.id == id)
            .map(|idx| Z_BASE + idx as i32 * Z_STEP + self.entries[idx].kind.rank())
            .unwrap_or(Z_BASE)
    }

    pub fn modal_depth(&self) -> usize {
        self.entries.iter().filter(|e| e.kind.is_modal()).count()
    }

    pub fn has_modal(&self) -> bool {
        self.modal_depth() > 0
    }

    pub fn is_descendant(&self, ancestor: OverlayId, candidate: OverlayId) -> bool {
        candidate != ancestor && chain(&self.entries, candidate).contains(&ancestor)
    }

    pub fn has_active_descendant(&self, ancestor: OverlayId) -> bool {
        self.entries
            .iter()
            .any(|e| e.id != ancestor && !e.closing && chain(&self.entries, e.id).contains(&ancestor))
    }

    pub fn entries(&self) -> &[OverlayEntryMeta] {
        &self.entries
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lineage_protects_parent_while_vacating_siblings() {
        let mut stack = OverlayStack::new();
        let (menu_a, v0) = stack.push(OverlayKind::Menu, None);
        assert!(v0.is_empty());
        let (sub_a, v1) = stack.push(OverlayKind::Menu, Some(menu_a));
        assert!(v1.is_empty());
        assert!(stack.is_descendant(menu_a, sub_a));

        let (menu_b, v2) = stack.push(OverlayKind::Menu, None);
        assert_eq!(v2, vec![menu_a]);
        assert!(stack.z_index(menu_b) > stack.z_index(sub_a));

        stack.mark_closing(menu_b);
        assert_eq!(stack.top_dismiss_target(), Some(sub_a));
    }
}
