//! Shared data-table sorting, tree flattening, and pagination window algorithms.

use std::cmp::Ordering;
use std::collections::{BTreeSet, HashMap, HashSet};

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum ColAlign {
    #[default]
    Left,
    Center,
    Right,
}

impl ColAlign {
    pub const fn as_str(self) -> &'static str {
        match self {
            ColAlign::Left => "left",
            ColAlign::Center => "center",
            ColAlign::Right => "right",
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Default, Debug)]
pub enum SortDir {
    #[default]
    Asc,
    Desc,
}

impl SortDir {
    pub const fn opposite(self) -> Self {
        match self {
            Self::Asc => Self::Desc,
            Self::Desc => Self::Asc,
        }
    }

    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Asc => "ascending",
            Self::Desc => "descending",
        }
    }
}

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct SortSpec {
    pub key: String,
    pub dir: SortDir,
}

impl SortSpec {
    pub fn new(key: impl Into<String>, dir: SortDir) -> Self {
        Self { key: key.into(), dir }
    }
}

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct DataTableRowData {
    pub id: String,
    pub cells: Vec<String>,
}

pub fn normalize_col_width(width: f64, min_width: f64) -> f64 {
    let min = if min_width > 0.0 { min_width } else { 1.0 };
    if width > 0.0 {
        width.max(min)
    } else {
        160.0_f64.max(min)
    }
}

/// Empty cells always sink to the end; numeric strings compare numerically, otherwise lexicographically.
pub fn cmp_cell(a: &str, b: &str) -> Ordering {
    let ea = a.is_empty();
    let eb = b.is_empty();
    if ea || eb {
        return ea.cmp(&eb);
    }
    match (a.trim().parse::<f64>(), b.trim().parse::<f64>()) {
        (Ok(x), Ok(y)) => x
            .partial_cmp(&y)
            .unwrap_or(Ordering::Equal)
            .then_with(|| a.cmp(b)),
        _ => a.cmp(b),
    }
}

pub fn cycle_sort(current: Option<&SortSpec>, key: &str, server: bool) -> Option<SortSpec> {
    match current {
        Some(s) if s.key == key => match s.dir {
            SortDir::Asc => Some(SortSpec::new(key, SortDir::Desc)),
            SortDir::Desc if server => Some(SortSpec::new(key, SortDir::Asc)),
            SortDir::Desc => None,
        },
        _ => Some(SortSpec::new(key, SortDir::Asc)),
    }
}

pub fn sorted_row_indices(
    rows: &[DataTableRowData],
    col_keys: &[String],
    spec: Option<&SortSpec>,
) -> Vec<usize> {
    let mut indices: Vec<usize> = (0..rows.len()).collect();
    let Some(spec) = spec else {
        return indices;
    };
    let col_index: HashMap<&str, usize> = col_keys
        .iter()
        .enumerate()
        .map(|(i, k)| (k.as_str(), i))
        .collect();
    let Some(&ci) = col_index.get(spec.key.as_str()) else {
        return indices;
    };
    indices.sort_by(|&ai, &bi| {
        let ca = rows[ai].cells.get(ci).map(String::as_str).unwrap_or("");
        let cb = rows[bi].cells.get(ci).map(String::as_str).unwrap_or("");
        let base = cmp_cell(ca, cb);
        let empty = ca.is_empty() || cb.is_empty();
        if empty || spec.dir == SortDir::Asc {
            base
        } else {
            base.reverse()
        }
    });
    indices
}

pub fn reorder_columns(order: &mut Vec<String>, from: usize, insert: usize) -> bool {
    let n = order.len();
    if from >= n || insert > n || insert == from || insert == from + 1 {
        return false;
    }
    let key = order.remove(from);
    let at = (if insert > from { insert - 1 } else { insert }).min(order.len());
    order.insert(at, key);
    true
}

/* ==========================================================================
   Tree Flattening
   ========================================================================== */

#[derive(Clone, PartialEq, Eq, Debug)]
pub enum TreeState {
    Loading,
    Error(String),
}

#[derive(Clone, PartialEq, Debug)]
pub struct TreeNodeData {
    pub id: String,
    pub label: String,
    pub icon: Option<String>,
    pub badge: Option<String>,
    pub children: Vec<TreeNodeData>,
    pub disabled: bool,
    pub state: Option<TreeState>,
}

#[derive(Clone, PartialEq, Debug)]
pub enum RowKind {
    Node,
    Loading,
    Error(String),
}

#[derive(Clone, PartialEq, Debug)]
pub struct FlatTreeRow {
    pub key: String,
    pub label: String,
    pub icon: Option<String>,
    pub badge: Option<String>,
    pub disabled: bool,
    pub branch: bool,
    pub expanded: bool,
    pub depth: usize,
    pub level: usize,
    pub parent: Option<String>,
    pub first_child: Option<String>,
    pub kind: RowKind,
}

fn is_branch(node: &TreeNodeData) -> bool {
    !node.children.is_empty() || node.state.is_some()
}

pub fn flatten_tree(
    nodes: &[TreeNodeData],
    expanded: &HashSet<String>,
    loading_label: &str,
) -> Vec<FlatTreeRow> {
    let mut out = Vec::new();
    flatten_inner(nodes, expanded, None, 0, &mut out, loading_label);
    out
}

fn flatten_inner(
    nodes: &[TreeNodeData],
    expanded: &HashSet<String>,
    parent: Option<&str>,
    depth: usize,
    out: &mut Vec<FlatTreeRow>,
    loading_label: &str,
) {
    if depth > 64 {
        return;
    }
    for node in nodes {
        let branch = is_branch(node);
        let open = branch && expanded.contains(&node.id);
        out.push(FlatTreeRow {
            key: node.id.clone(),
            label: node.label.clone(),
            icon: node.icon.clone(),
            badge: node.badge.clone(),
            disabled: node.disabled,
            branch,
            expanded: open,
            depth,
            level: depth + 1,
            parent: parent.map(str::to_string),
            first_child: node.children.first().map(|c| c.id.clone()),
            kind: RowKind::Node,
        });
        if !open {
            continue;
        }
        match &node.state {
            Some(TreeState::Loading) => out.push(FlatTreeRow {
                key: format!("{}::state", node.id),
                label: loading_label.to_string(),
                icon: None,
                badge: None,
                disabled: true,
                branch: false,
                expanded: false,
                depth: depth + 1,
                level: depth + 2,
                parent: Some(node.id.clone()),
                first_child: None,
                kind: RowKind::Loading,
            }),
            Some(TreeState::Error(msg)) => out.push(FlatTreeRow {
                key: format!("{}::state", node.id),
                label: msg.clone(),
                icon: None,
                badge: None,
                disabled: false,
                branch: false,
                expanded: false,
                depth: depth + 1,
                level: depth + 2,
                parent: Some(node.id.clone()),
                first_child: None,
                kind: RowKind::Error(msg.clone()),
            }),
            None => flatten_inner(
                &node.children,
                expanded,
                Some(&node.id),
                depth + 1,
                out,
                loading_label,
            ),
        }
    }
}

pub fn collect_branch_ids(nodes: &[TreeNodeData]) -> Vec<String> {
    let mut out = Vec::new();
    fn walk(nodes: &[TreeNodeData], depth: usize, out: &mut Vec<String>) {
        if depth > 64 {
            return;
        }
        for n in nodes {
            if is_branch(n) {
                out.push(n.id.clone());
                walk(&n.children, depth + 1, out);
            }
        }
    }
    walk(nodes, 0, &mut out);
    out
}

/* ==========================================================================
   Pagination Window
   ========================================================================== */

/// Returns visible page buttons (`Some(n)`) and ellipsis gaps (`None`).
pub fn window_pages(current: u32, total: u32) -> Vec<Option<u32>> {
    let total = total.max(1);
    let current = current.clamp(1, total);
    if total <= 7 {
        return (1..=total).map(Some).collect();
    }
    let mut set = BTreeSet::new();
    set.insert(1);
    set.insert(total);
    for d in -1i32..=1 {
        let p = current as i32 + d;
        if p >= 1 && p <= total as i32 {
            set.insert(p as u32);
        }
    }
    let mut out = Vec::new();
    let mut prev = 0;
    for p in set {
        if p > prev + 1 {
            out.push(None);
        }
        out.push(Some(p));
        prev = p;
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn numeric_sorting_sinks_empty_cells() {
        let rows = vec![
            DataTableRowData { id: "1".into(), cells: vec!["".into()] },
            DataTableRowData { id: "2".into(), cells: vec!["10".into()] },
            DataTableRowData { id: "3".into(), cells: vec!["2".into()] },
        ];
        let cols = vec!["v".to_string()];
        let idx = sorted_row_indices(&rows, &cols, Some(&SortSpec::new("v", SortDir::Asc)));
        assert_eq!(idx, vec![2, 1, 0]);
        let idx_desc = sorted_row_indices(&rows, &cols, Some(&SortSpec::new("v", SortDir::Desc)));
        assert_eq!(idx_desc, vec![1, 2, 0]);
    }

    #[test]
    fn pagination_window_inserts_ellipsis() {
        assert_eq!(
            window_pages(5, 10),
            vec![Some(1), None, Some(4), Some(5), Some(6), None, Some(10)]
        );
    }
}
