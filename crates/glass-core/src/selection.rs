//! Shared collection selection state machine (`None`, `Single`, `Multiple`, Ctrl/Shift range).

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum SelectionMode {
    #[default]
    None,
    Single,
    Multiple,
}

impl SelectionMode {
    pub const fn is_multiple(self) -> bool {
        matches!(self, SelectionMode::Multiple)
    }

    pub const fn is_selectable(self) -> bool {
        !matches!(self, SelectionMode::None)
    }
}

#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct SelectionState {
    selected: Vec<String>,
    anchor: Option<String>,
}

impl SelectionState {
    pub fn with_selected(ids: impl IntoIterator<Item = String>) -> Self {
        let selected: Vec<String> = ids.into_iter().collect();
        let anchor = selected.first().cloned();
        Self { selected, anchor }
    }

    pub fn from_parts(selected: Vec<String>, anchor: Option<String>) -> Self {
        Self { selected, anchor }
    }

    pub fn anchor(&self) -> Option<&str> {
        self.anchor.as_deref()
    }

    pub fn contains(&self, id: &str) -> bool {
        self.selected.iter().any(|k| k == id)
    }

    pub fn selected(&self) -> &[String] {
        &self.selected
    }

    pub fn ordered(&self, order: &[String]) -> Vec<String> {
        let mut out: Vec<String> = order
            .iter()
            .filter(|k| self.selected.iter().any(|s| s == *k))
            .cloned()
            .collect();
        for key in &self.selected {
            if !out.iter().any(|k| k == key) {
                out.push(key.clone());
            }
        }
        out
    }

    pub fn select_only(&mut self, id: &str) -> bool {
        let changed =
            self.selected.len() != 1 || self.selected.first().map(String::as_str) != Some(id);
        self.selected = vec![id.to_string()];
        self.anchor = Some(id.to_string());
        changed
    }

    pub fn toggle(&mut self, id: &str) -> bool {
        if let Some(pos) = self.selected.iter().position(|k| k == id) {
            self.selected.remove(pos);
        } else {
            self.selected.push(id.to_string());
        }
        self.anchor = Some(id.to_string());
        true
    }

    pub fn range_to(&mut self, id: &str, order: &[String]) -> bool {
        let Some(anchor) = self.anchor.clone() else {
            return self.select_only(id);
        };
        let a = order.iter().position(|k| k == &anchor);
        let b = order.iter().position(|k| k == id);
        let (Some(a), Some(b)) = (a, b) else {
            return self.select_only(id);
        };
        let (lo, hi) = if a <= b { (a, b) } else { (b, a) };
        let next: Vec<String> = order[lo..=hi].to_vec();
        if self.selected == next {
            return false;
        }
        self.selected = next;
        true
    }

    pub fn click(
        &mut self,
        mode: SelectionMode,
        id: &str,
        order: &[String],
        toggle: bool,
        range: bool,
    ) -> bool {
        match mode {
            SelectionMode::None => false,
            SelectionMode::Single => self.select_only(id),
            SelectionMode::Multiple => {
                if range {
                    self.range_to(id, order)
                } else if toggle {
                    self.toggle(id)
                } else {
                    self.select_only(id)
                }
            }
        }
    }

    pub fn select_all(&mut self, order: &[String]) -> bool {
        if self.selected == order {
            return false;
        }
        self.selected = order.to_vec();
        if self.anchor.is_none() {
            self.anchor = order.first().cloned();
        }
        true
    }

    pub fn clear(&mut self) -> bool {
        if self.selected.is_empty() && self.anchor.is_none() {
            return false;
        }
        self.selected.clear();
        self.anchor = None;
        true
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn selection_shift_range_and_ctrl_toggle() {
        let order: Vec<String> = ["a", "b", "c", "d"].into_iter().map(String::from).collect();
        let mut s = SelectionState::default();
        assert!(s.click(SelectionMode::Multiple, "b", &order, false, false));
        assert_eq!(s.selected(), &["b"]);
        assert!(s.click(SelectionMode::Multiple, "d", &order, false, true));
        assert_eq!(s.selected(), &["b", "c", "d"]);
        assert!(s.click(SelectionMode::Multiple, "a", &order, true, false));
        assert_eq!(s.ordered(&order), vec!["a", "b", "c", "d"]);
    }
}
