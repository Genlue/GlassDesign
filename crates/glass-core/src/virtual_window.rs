//! Fixed-height and variable-height (prefix-sum binary search) virtualization windows.

use std::ops::Range;

pub const OVERSCAN: usize = 6;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub struct Window {
    start: usize,
    end: usize,
}

impl Window {
    pub fn new(start: usize, end: usize) -> Self {
        Self {
            start,
            end: end.max(start),
        }
    }

    pub fn full(total: usize) -> Self {
        Self::new(0, total)
    }

    pub fn start(&self) -> usize {
        self.start
    }

    pub fn end(&self) -> usize {
        self.end
    }

    pub fn len(&self) -> usize {
        self.end - self.start
    }

    pub fn is_empty(&self) -> bool {
        self.end == self.start
    }

    pub fn slice(&self) -> Range<usize> {
        self.start..self.end
    }

    pub fn contains(&self, row: usize) -> bool {
        row >= self.start && row < self.end
    }

    pub fn offset(&self, row_h: f64) -> f64 {
        self.start as f64 * row_h
    }

    pub fn tail(&self, total: usize, row_h: f64) -> f64 {
        total.saturating_sub(self.end) as f64 * row_h
    }
}

pub fn window(scroll_top: f64, view_h: f64, row_h: f64, total: usize, overscan: usize) -> Window {
    if total == 0 {
        return Window::new(0, 0);
    }
    if view_h <= 0.0 || row_h <= 0.0 {
        return Window::full(total);
    }
    let top = scroll_top.max(0.0);
    let first = (top / row_h).floor() as usize;
    let visible = (view_h / row_h).ceil() as usize + 1;
    let start = first.saturating_sub(overscan).min(total);
    let end = (first + visible + overscan).min(total).max(start);
    Window::new(start, end)
}

pub fn clamp(win: Window, total: usize) -> Window {
    if total == 0 {
        return Window::new(0, 0);
    }
    let start = win.start.min(total - 1);
    let end = win.end.clamp(start, total);
    Window::new(start, end)
}

#[derive(Clone, PartialEq, Debug)]
pub struct Heights {
    prefix: Vec<f64>,
}

impl Heights {
    pub fn uniform(n: usize, h: f64) -> Self {
        let h = sane(h);
        Self {
            prefix: (0..=n).map(|i| i as f64 * h).collect(),
        }
    }

    pub fn from_heights(heights: Vec<f64>) -> Self {
        let mut prefix = Vec::with_capacity(heights.len() + 1);
        prefix.push(0.0);
        let mut acc = 0.0;
        for h in heights {
            acc += sane(h);
            prefix.push(acc);
        }
        Self { prefix }
    }

    pub fn len(&self) -> usize {
        self.prefix.len() - 1
    }

    pub fn is_empty(&self) -> bool {
        self.len() == 0
    }

    pub fn total(&self) -> f64 {
        self.prefix[self.prefix.len() - 1]
    }

    pub fn offset(&self, row: usize) -> f64 {
        self.prefix[row.min(self.len())]
    }

    pub fn height(&self, row: usize) -> f64 {
        if row >= self.len() {
            return 0.0;
        }
        self.prefix[row + 1] - self.prefix[row]
    }

    pub fn set(&mut self, row: usize, h: f64) {
        if row >= self.len() {
            return;
        }
        let delta = sane(h) - self.height(row);
        if delta == 0.0 {
            return;
        }
        for p in &mut self.prefix[row + 1..] {
            *p += delta;
        }
    }

    pub fn truncate(&mut self, n: usize) {
        if n < self.len() {
            self.prefix.truncate(n + 1);
        }
    }

    pub fn index_at(&self, y: f64) -> usize {
        let n = self.len();
        if n == 0 || !(y > 0.0) {
            return 0;
        }
        let k = self.prefix[1..].partition_point(|&p| p <= y);
        k.min(n - 1)
    }

    pub fn window(&self, scroll_top: f64, view_h: f64, overscan_px: f64) -> VarWindow {
        let n = self.len();
        if n == 0 {
            return VarWindow::new(0, 0, 0.0, 0.0);
        }
        let total = self.total();
        if view_h <= 0.0 || total <= 0.0 {
            return VarWindow::new(0, n, 0.0, 0.0);
        }
        let top = if scroll_top.is_finite() {
            scroll_top.max(0.0)
        } else {
            0.0
        };
        let ov = if overscan_px.is_finite() {
            overscan_px.max(0.0)
        } else {
            0.0
        };
        let start = self.index_at(top - ov);
        let end = (self.index_at(top + view_h + ov) + 2).min(n).max(start + 1);
        VarWindow::new(start, end, self.offset(start), total - self.offset(end))
    }
}

fn sane(h: f64) -> f64 {
    if h.is_finite() && h > 0.0 {
        h
    } else {
        0.0
    }
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub struct VarWindow {
    start: usize,
    end: usize,
    pad_top: f64,
    pad_bottom: f64,
}

impl VarWindow {
    pub fn new(start: usize, end: usize, pad_top: f64, pad_bottom: f64) -> Self {
        Self {
            start,
            end: end.max(start),
            pad_top: sane(pad_top),
            pad_bottom: sane(pad_bottom),
        }
    }

    pub fn start(&self) -> usize {
        self.start
    }

    pub fn end(&self) -> usize {
        self.end
    }

    pub fn len(&self) -> usize {
        self.end - self.start
    }

    pub fn is_empty(&self) -> bool {
        self.end == self.start
    }

    pub fn slice(&self) -> Range<usize> {
        self.start..self.end
    }

    pub fn contains(&self, row: usize) -> bool {
        row >= self.start && row < self.end
    }

    pub fn pad_top(&self) -> f64 {
        self.pad_top
    }

    pub fn pad_bottom(&self) -> f64 {
        self.pad_bottom
    }

    pub fn to_window(&self) -> Window {
        Window::new(self.start, self.end)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn fixed_and_variable_windows_stay_consistent() {
        let h = Heights::uniform(1000, 28.0);
        for top in [0.0, 280.0, 560.0, 9800.0] {
            let var = h.window(top, 300.0, 6.0 * 28.0);
            let fixed = window(top, 300.0, 28.0, 1000, 6);
            assert_eq!(var.slice(), fixed.slice());
            assert_eq!(var.pad_top(), fixed.offset(28.0));
            assert_eq!(var.pad_bottom(), fixed.tail(1000, 28.0));
        }
    }
}
