//! Pure geometric collision, flip, viewport clamping, and in-place morph calculations.

use crate::types::{ExpandOrigin, PopoverPlacement, TooltipPlacement};

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rect {
    pub left: f64,
    pub top: f64,
    pub width: f64,
    pub height: f64,
}

impl Rect {
    pub const fn new(left: f64, top: f64, width: f64, height: f64) -> Self {
        Self { left, top, width, height }
    }

    pub fn right(self) -> f64 {
        self.left + self.width
    }

    pub fn bottom(self) -> f64 {
        self.top + self.height
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Viewport {
    pub width: f64,
    pub height: f64,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Side {
    Below,
    Above,
}

#[derive(Clone, Copy, PartialEq, Debug)]
pub struct Placement {
    pub side: Side,
    pub left: f64,
    pub top: f64,
    pub width: f64,
    pub max_height: f64,
}

#[derive(Clone, Copy, Debug)]
pub struct AnchorSpec {
    pub gap: f64,
    pub match_width: bool,
    pub margin: f64,
    pub max_height: f64,
    pub min_width: f64,
    pub scroll: bool,
    pub flip: bool,
}

impl Default for AnchorSpec {
    fn default() -> Self {
        Self {
            gap: 6.0,
            match_width: false,
            margin: 8.0,
            max_height: 420.0,
            min_width: 0.0,
            scroll: true,
            flip: true,
        }
    }
}

impl AnchorSpec {
    pub fn dropdown() -> Self {
        Self {
            match_width: true,
            ..Self::default()
        }
    }

    pub fn bubble() -> Self {
        Self {
            scroll: false,
            max_height: f64::INFINITY,
            ..Self::default()
        }
    }
}

pub fn clamp_axis(value: f64, size: f64, view: f64, margin: f64) -> f64 {
    let max = (view - size - margin).max(margin);
    value.clamp(margin, max)
}

pub fn place_rect(
    anchor: Rect,
    panel_natural_w: f64,
    panel_content_h: f64,
    viewport: Viewport,
    spec: AnchorSpec,
) -> Placement {
    let width = if spec.match_width {
        anchor.width
    } else {
        panel_natural_w.max(spec.min_width)
    };
    let max_left = (viewport.width - width - spec.margin).max(spec.margin);
    let left = anchor.left.clamp(spec.margin, max_left);

    let below = viewport.height - (anchor.bottom() + spec.gap) - spec.margin;
    let above = anchor.top - spec.gap - spec.margin;
    let side = if spec.flip && panel_content_h > below && above > below {
        Side::Above
    } else {
        Side::Below
    };
    let avail = if side == Side::Below { below } else { above };
    let max_height = avail.min(spec.max_height).max(0.0);
    let height = panel_content_h.min(max_height);
    let top = match side {
        Side::Below => anchor.bottom() + spec.gap,
        Side::Above => anchor.top - spec.gap - height,
    };

    Placement {
        side,
        left,
        top,
        width,
        max_height,
    }
}

pub fn place_popover(
    anchor: Rect,
    panel_natural_w: f64,
    panel_content_h: f64,
    viewport: Viewport,
    spec: AnchorSpec,
    placement: PopoverPlacement,
) -> Placement {
    let base = place_rect(anchor, panel_natural_w, panel_content_h, viewport, spec);
    let margin = spec.margin;
    let width = base.width;

    match placement {
        PopoverPlacement::BottomStart => base,
        PopoverPlacement::BottomEnd => Placement {
            left: clamp_axis(anchor.right() - width, width, viewport.width, margin),
            ..base
        },
        PopoverPlacement::TopStart | PopoverPlacement::TopEnd => {
            let below = viewport.height - (anchor.bottom() + spec.gap) - margin;
            let above = anchor.top - spec.gap - margin;
            let side = if spec.flip && panel_content_h > above && below > above {
                Side::Below
            } else {
                Side::Above
            };
            let avail = if side == Side::Below { below } else { above };
            let max_height = avail.min(spec.max_height).max(0.0);
            let height = panel_content_h.min(max_height);
            let top = match side {
                Side::Below => anchor.bottom() + spec.gap,
                Side::Above => anchor.top - spec.gap - height,
            };
            let raw_left = match placement {
                PopoverPlacement::TopEnd => anchor.right() - width,
                _ => anchor.left,
            };
            Placement {
                side,
                left: clamp_axis(raw_left, width, viewport.width, margin),
                top,
                width,
                max_height,
            }
        }
        PopoverPlacement::RightStart | PopoverPlacement::LeftStart => {
            let right_avail = viewport.width - (anchor.right() + spec.gap) - margin;
            let left_avail = anchor.left - spec.gap - margin;
            let on_right = match placement {
                PopoverPlacement::RightStart => !(spec.flip && width > right_avail && left_avail > right_avail),
                PopoverPlacement::LeftStart => spec.flip && width > left_avail && right_avail > left_avail,
                _ => true,
            };
            let raw_left = if on_right {
                anchor.right() + spec.gap
            } else {
                anchor.left - width - spec.gap
            };
            let max_height = (viewport.height - margin * 2.0).min(spec.max_height).max(0.0);
            let height = panel_content_h.min(max_height);
            Placement {
                side: Side::Below,
                left: clamp_axis(raw_left, width, viewport.width, margin),
                top: clamp_axis(anchor.top, height, viewport.height, margin),
                width,
                max_height,
            }
        }
    }
}

pub fn place_tooltip(
    anchor: Rect,
    panel_w: f64,
    panel_h: f64,
    viewport: Viewport,
    spec: AnchorSpec,
    placement: TooltipPlacement,
) -> Placement {
    let margin = spec.margin;
    let (raw_left, mut top, mut side) = match placement {
        TooltipPlacement::Bottom => (
            anchor.left + anchor.width * 0.5 - panel_w * 0.5,
            anchor.bottom() + spec.gap,
            Side::Below,
        ),
        TooltipPlacement::Top => (
            anchor.left + anchor.width * 0.5 - panel_w * 0.5,
            anchor.top - panel_h - spec.gap,
            Side::Above,
        ),
        TooltipPlacement::Left => (
            anchor.left - panel_w - spec.gap,
            anchor.top + anchor.height * 0.5 - panel_h * 0.5,
            Side::Below,
        ),
        TooltipPlacement::Right => (
            anchor.right() + spec.gap,
            anchor.top + anchor.height * 0.5 - panel_h * 0.5,
            Side::Below,
        ),
    };

    let left = match placement {
        TooltipPlacement::Left if spec.flip && raw_left < margin => anchor.right() + spec.gap,
        TooltipPlacement::Right if spec.flip && raw_left + panel_w > viewport.width - margin => {
            anchor.left - panel_w - spec.gap
        }
        _ => raw_left,
    };

    if spec.flip {
        if matches!(placement, TooltipPlacement::Bottom)
            && top + panel_h > viewport.height - margin
            && anchor.top - panel_h - spec.gap >= margin
        {
            top = anchor.top - panel_h - spec.gap;
            side = Side::Above;
        } else if matches!(placement, TooltipPlacement::Top)
            && top < margin
            && anchor.bottom() + panel_h + spec.gap <= viewport.height - margin
        {
            top = anchor.bottom() + spec.gap;
            side = Side::Below;
        }
    }

    Placement {
        side,
        left: clamp_axis(left, panel_w, viewport.width, margin),
        top: clamp_axis(top, panel_h, viewport.height, margin),
        width: panel_w,
        max_height: viewport.height - margin * 2.0,
    }
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct InPlaceLayout {
    pub left: f64,
    pub top: f64,
    pub width: f64,
    pub max_height: f64,
    pub panel_h: f64,
    pub sx: f64,
    pub sy: f64,
    pub ox: f64,
    pub oy: f64,
}

#[allow(clippy::too_many_arguments)]
pub fn compute_in_place_layout(
    trigger: Rect,
    panel_w: f64,
    content_h: f64,
    max_h_cap: f64,
    vw: f64,
    vh: f64,
    margin: f64,
    origin: ExpandOrigin,
) -> InPlaceLayout {
    let usable_vw = (vw - 2.0 * margin).max(120.0);
    let usable_vh = (vh - 2.0 * margin).max(120.0);

    let width = panel_w.max(trigger.width).min(usable_vw);
    let max_height = max_h_cap.min(usable_vh).max(1.0);
    let panel_h = content_h.max(trigger.height).min(max_height).max(1.0);

    let start_left = trigger.left;
    let end_left = trigger.right() - width;
    let center_left = trigger.left + (trigger.width - width) * 0.5;

    let raw_left = match origin {
        ExpandOrigin::TopStart | ExpandOrigin::BottomStart => {
            if start_left + width > vw - margin && end_left >= margin {
                end_left
            } else {
                start_left
            }
        }
        ExpandOrigin::TopEnd | ExpandOrigin::BottomEnd => {
            if end_left < margin && start_left + width <= vw - margin {
                start_left
            } else {
                end_left
            }
        }
        ExpandOrigin::Center => center_left,
    };
    let left = raw_left.clamp(margin, (vw - width - margin).max(margin));

    let start_top = trigger.top;
    let end_top = trigger.bottom() - panel_h;
    let center_top = trigger.top + (trigger.height - panel_h) * 0.5;

    let raw_top = match origin {
        ExpandOrigin::TopStart | ExpandOrigin::TopEnd => {
            if start_top + panel_h > vh - margin && end_top >= margin {
                end_top
            } else {
                start_top
            }
        }
        ExpandOrigin::BottomStart | ExpandOrigin::BottomEnd => {
            if end_top < margin && start_top + panel_h <= vh - margin {
                start_top
            } else {
                end_top
            }
        }
        ExpandOrigin::Center => center_top,
    };
    let top = raw_top.clamp(margin, (vh - panel_h - margin).max(margin));

    let sx = (trigger.width / width.max(1.0)).clamp(0.06, 1.0);
    let sy = (trigger.height / panel_h.max(1.0)).clamp(0.06, 1.0);
    let ox = if (1.0 - sx).abs() > 0.001 {
        ((trigger.left - left) / (1.0 - sx)).clamp(0.0, width)
    } else {
        width * 0.5
    };
    let oy = if (1.0 - sy).abs() > 0.001 {
        ((trigger.top - top) / (1.0 - sy)).clamp(0.0, panel_h)
    } else {
        panel_h * 0.5
    };

    InPlaceLayout {
        left,
        top,
        width,
        max_height,
        panel_h,
        sx,
        sy,
        ox,
        oy,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dropdown_flips_above_when_bottom_crowded() {
        let p = place_rect(
            Rect::new(20.0, 720.0, 180.0, 28.0),
            180.0,
            240.0,
            Viewport { width: 1024.0, height: 768.0 },
            AnchorSpec::dropdown(),
        );
        assert_eq!(p.side, Side::Above);
        assert!(p.top < 720.0);
    }

    #[test]
    fn in_place_layout_preserves_center_origin() {
        let l = compute_in_place_layout(
            Rect::new(400.0, 300.0, 80.0, 32.0),
            320.0,
            220.0,
            420.0,
            1280.0,
            800.0,
            8.0,
            ExpandOrigin::Center,
        );
        assert!((l.left - 280.0).abs() < 0.01);
        assert!((l.top - 206.0).abs() < 0.01);
    }
}
