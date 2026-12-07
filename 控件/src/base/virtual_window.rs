//! 虚拟窗口：只回答两个问题 —— 「该渲染哪几行」「上下要留多高」。
//!
//! 算法与数据结构统一托管在 [`glass_core::virtual_window`]，此处仅补充 DOM 测量入口。

pub use glass_core::virtual_window::{clamp, window, Heights, VarWindow, Window, OVERSCAN};

/// 直接从滚动容器上量。三个组件都是「元素 + 固定行高」，没必要各自写一遍。
pub fn window_of(el: &web_sys::Element, row_h: f64, total: usize, overscan: usize) -> Window {
    window(
        el.scroll_top() as f64,
        el.client_height() as f64,
        row_h,
        total,
        overscan,
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_total_is_empty() {
        let w = window(0.0, 300.0, 28.0, 0, 6);
        assert!(w.is_empty());
        assert_eq!(w.offset(28.0), 0.0);
    }

    #[test]
    fn unmeasured_viewport_renders_all() {
        let w = window(0.0, 0.0, 28.0, 100, 6);
        assert_eq!(w.slice(), 0..100);
    }

    #[test]
    fn window_follows_scroll() {
        let w = window(0.0, 300.0, 28.0, 1000, 6);
        assert_eq!(w.start(), 0);
        assert_eq!(w.end(), 6 + 12);

        let w = window(280.0, 300.0, 28.0, 1000, 6);
        assert_eq!(w.start(), 10 - 6);
        assert_eq!(w.offset(28.0), 4.0 * 28.0);
    }

    #[test]
    fn window_never_exceeds_total() {
        let w = window(10_000.0, 300.0, 28.0, 50, 6);
        assert_eq!(w.end(), 50);
        assert_eq!(w.tail(50, 28.0), 0.0);
    }

    #[test]
    fn clamp_after_shrink() {
        let w = Window::new(40, 60);
        assert_eq!(clamp(w, 10).slice(), 9..10);
        assert!(clamp(w, 0).is_empty());
    }

    #[test]
    fn heights_empty_is_empty() {
        let h = Heights::uniform(0, 32.0);
        assert!(h.is_empty());
        assert_eq!(h.len(), 0);
        assert_eq!(h.total(), 0.0);
        assert_eq!(h.offset(0), 0.0);
        assert_eq!(h.height(0), 0.0);
        assert_eq!(h.index_at(100.0), 0);
        let w = h.window(0.0, 300.0, 100.0);
        assert!(w.is_empty());
        assert_eq!((w.pad_top(), w.pad_bottom()), (0.0, 0.0));
    }

    #[test]
    fn heights_single_row() {
        let h = Heights::from_heights(vec![50.0]);
        assert_eq!(h.len(), 1);
        assert_eq!(h.total(), 50.0);
        assert_eq!(h.offset(0), 0.0);
        assert_eq!(h.offset(1), 50.0);
        assert_eq!(h.height(0), 50.0);
        assert_eq!(h.offset(9), 50.0);
        assert_eq!(h.height(9), 0.0);
        let w = h.window(0.0, 300.0, 100.0);
        assert_eq!(w.slice(), 0..1);
        assert_eq!((w.pad_top(), w.pad_bottom()), (0.0, 0.0));
    }

    #[test]
    fn heights_all_zero_falls_back_to_full() {
        let h = Heights::uniform(5, 0.0);
        assert_eq!(h.total(), 0.0);
        let w = h.window(0.0, 300.0, 120.0);
        assert_eq!(w.slice(), 0..5);
        assert_eq!((w.pad_top(), w.pad_bottom()), (0.0, 0.0));
    }

    #[test]
    fn var_window_unmeasured_viewport_renders_all() {
        let h = Heights::uniform(100, 28.0);
        assert_eq!(h.window(0.0, 0.0, 168.0).slice(), 0..100);
        assert_eq!(h.window(500.0, -1.0, 168.0).slice(), 0..100);
    }

    #[test]
    fn var_window_matches_fixed_for_uniform_heights() {
        let h = Heights::uniform(1000, 28.0);
        for top in [0.0, 280.0, 560.0, 9800.0] {
            let var = h.window(top, 300.0, 6.0 * 28.0);
            let fixed = window(top, 300.0, 28.0, 1000, 6);
            assert_eq!(var.slice(), fixed.slice(), "top = {top}");
            assert_eq!(var.pad_top(), fixed.offset(28.0), "top = {top}");
            assert_eq!(var.pad_bottom(), fixed.tail(1000, 28.0), "top = {top}");
        }
    }

    #[test]
    fn var_window_clamps_when_scroll_is_past_the_end() {
        let h = Heights::from_heights(vec![10.0; 50]);
        let w = h.window(10_000.0, 300.0, 60.0);
        assert!(!w.is_empty());
        assert_eq!(w.slice(), 49..50);
        assert_eq!(w.pad_bottom(), 0.0);
        assert_eq!(w.pad_top(), 490.0);
    }

    #[test]
    fn index_at_hits_boundaries_and_inside() {
        let h = Heights::from_heights(vec![10.0, 20.0, 30.0]);
        assert_eq!(h.index_at(-1.0), 0);
        assert_eq!(h.index_at(0.0), 0);
        assert_eq!(h.index_at(9.9), 0);
        assert_eq!(h.index_at(10.0), 1);
        assert_eq!(h.index_at(29.9), 1);
        assert_eq!(h.index_at(30.0), 2);
        assert_eq!(h.index_at(59.9), 2);
        assert_eq!(h.index_at(60.0), 2);
        assert_eq!(h.index_at(999.0), 2);
    }

    #[test]
    fn set_keeps_total_and_offsets_consistent() {
        let mut h = Heights::from_heights(vec![10.0, 20.0, 30.0]);
        h.set(1, 25.0);
        assert_eq!(h.total(), 65.0);
        assert_eq!(h.offset(0), 0.0);
        assert_eq!(h.offset(1), 10.0);
        assert_eq!(h.offset(2), 35.0);
        assert_eq!(h.offset(3), 65.0);
        assert_eq!(h.height(1), 25.0);
        assert_eq!((h.height(0), h.height(2)), (10.0, 30.0));
        h.set(0, -5.0);
        h.set(2, f64::NAN);
        h.set(9, 40.0);
        assert_eq!(h.total(), 25.0);
        assert_eq!((h.height(0), h.height(2)), (0.0, 0.0));
        assert_eq!(h.offset(1), 0.0);
        assert!(h.offset(3).is_finite());
    }

    #[test]
    fn pads_always_fill_the_gap_to_total() {
        let h = Heights::from_heights((0..200).map(|i| 18.0 + (i % 7) as f64 * 9.0).collect());
        for top in [0.0, 37.0, 500.0, 2_000.0, 99_999.0] {
            let w = h.window(top, 420.0, 120.0);
            let content = h.offset(w.end()) - h.offset(w.start());
            let sum = w.pad_top() + content + w.pad_bottom();
            assert!((sum - h.total()).abs() < 1e-6, "top = {top}: {sum} != {}", h.total());
            assert!(w.pad_top() >= 0.0 && w.pad_bottom() >= 0.0);
        }
    }

    #[test]
    fn overscan_is_pixels_not_rows() {
        let mut hs = vec![300.0, 300.0, 300.0];
        hs.extend(std::iter::repeat(20.0).take(100));
        let h = Heights::from_heights(hs);
        let w = h.window(900.0, 100.0, 20.0);
        assert_eq!(w.start(), 2);
        assert_eq!(w.pad_top(), 600.0);
        assert_eq!(window(900.0, 100.0, 300.0, 103, 6).start(), 0);
    }

    #[test]
    fn truncate_drops_stale_tail() {
        let mut h = Heights::uniform(10, 30.0);
        h.set(0, 80.0);
        assert_eq!(h.total(), 80.0 + 9.0 * 30.0);
        h.truncate(3);
        assert_eq!(h.len(), 3);
        assert_eq!(h.total(), 80.0 + 2.0 * 30.0);
        let w = h.window(0.0, 300.0, 90.0);
        assert_eq!(w.slice(), 0..3);
    }
}
