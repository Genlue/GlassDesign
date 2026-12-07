//! Media formatting, lyric state/depth bucketing, spring solver, and audio spectrum normalization.

pub const SPRING_STIFFNESS: f64 = 105.0;
pub const SPRING_DAMPING: f64 = 20.8;
pub const MIN_BAR_LEVEL: f32 = 0.06;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum LyricLineState {
    Past,
    Active,
    Future,
}

impl LyricLineState {
    pub const fn as_str(self) -> &'static str {
        match self {
            Self::Past => "past",
            Self::Active => "active",
            Self::Future => "future",
        }
    }
}

pub fn lyric_line_state(idx: usize, active: Option<usize>) -> LyricLineState {
    match active {
        Some(a) if idx == a => LyricLineState::Active,
        Some(a) if idx < a => LyricLineState::Past,
        _ => LyricLineState::Future,
    }
}

pub fn lyric_distance_bucket(idx: usize, active: Option<usize>) -> &'static str {
    let dist = match active {
        Some(a) => idx.abs_diff(a),
        None => idx,
    };
    match dist {
        0 => "0",
        1 => "1",
        2 => "2",
        3 => "3",
        4 => "4",
        _ => "far",
    }
}

pub fn format_lyric_timestamp(ms: u64) -> String {
    let total_secs = ms / 1000;
    let mins = total_secs / 60;
    let secs = total_secs % 60;
    format!("{mins:02}:{secs:02}")
}

pub fn format_duration_ms(ms: u64) -> String {
    let total_secs = ms / 1000;
    let hours = total_secs / 3600;
    let mins = (total_secs % 3600) / 60;
    let secs = total_secs % 60;
    if hours > 0 {
        format!("{hours}:{mins:02}:{secs:02}")
    } else {
        format!("{mins:02}:{secs:02}")
    }
}

pub fn normalize_bar_level(value: f32, active: bool) -> f32 {
    if !active || !value.is_finite() {
        return MIN_BAR_LEVEL;
    }
    value.clamp(MIN_BAR_LEVEL, 1.0)
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct SpringStepResult {
    pub pos: f64,
    pub vel: f64,
    pub settled: bool,
}

/// Two-substep semi-implicit Euler critical-damped spring integration.
pub fn spring_step(pos: f64, vel: f64, target: f64, dt_sec: f64) -> SpringStepResult {
    let dt = dt_sec.clamp(0.0, 0.05);
    let sub_dt = dt * 0.5;
    let mut p = pos;
    let mut v = vel;
    for _ in 0..2 {
        let accel = SPRING_STIFFNESS * (target - p) - SPRING_DAMPING * v;
        v += accel * sub_dt;
        p += v * sub_dt;
    }
    let settled = (target - p).abs() < 0.35 && v.abs() < 1.2;
    if settled {
        SpringStepResult {
            pos: target,
            vel: 0.0,
            settled: true,
        }
    } else {
        SpringStepResult {
            pos: p,
            vel: v,
            settled: false,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn duration_and_lyric_state() {
        assert_eq!(format_duration_ms(65_000), "01:05");
        assert_eq!(format_duration_ms(3_665_000), "1:01:05");
        assert_eq!(lyric_line_state(1, Some(2)), LyricLineState::Past);
        assert_eq!(lyric_line_state(2, Some(2)), LyricLineState::Active);
        assert_eq!(lyric_distance_bucket(7, Some(2)), "far");
    }
}
