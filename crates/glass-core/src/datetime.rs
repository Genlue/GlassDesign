//! Civil calendar & time arithmetic (Howard Hinnant epoch algorithm, zero external dependencies).

pub fn is_leap(y: i32) -> bool {
    (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
}

pub fn days_in_month(y: i32, m: u32) -> u32 {
    match m {
        1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
        4 | 6 | 9 | 11 => 30,
        2 if is_leap(y) => 29,
        2 => 28,
        _ => 30,
    }
}

pub fn days_from_civil(y: i32, m: u32, d: u32) -> i64 {
    let y = y as i64 - if m <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = (m as i64 + 9) % 12;
    let doy = (153 * mp + 2) / 5 + d as i64 - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

pub fn civil_from_days(z: i64) -> (i32, u32, u32) {
    let z = z + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
    (if m <= 2 { y + 1 } else { y } as i32, m, d)
}

pub fn add_days(y: i32, m: u32, d: u32, delta: i64) -> (i32, u32, u32) {
    civil_from_days(days_from_civil(y, m, d) + delta)
}

pub fn add_months(y: i32, m: u32, d: u32, delta: i32) -> (i32, u32, u32) {
    let total = y * 12 + (m as i32 - 1) + delta;
    let ny = total.div_euclid(12);
    let nm = total.rem_euclid(12) as u32 + 1;
    (ny, nm, d.min(days_in_month(ny, nm)))
}

/// Monday = 0 .. Sunday = 6
pub fn weekday_monday(y: i32, m: u32, d: u32) -> u32 {
    let days = days_from_civil(y, m, d);
    ((days + 3).rem_euclid(7)) as u32
}

pub fn date_key(y: i32, m: u32, d: u32) -> String {
    format!("{y:04}-{m:02}-{d:02}")
}

pub fn parse_date(raw: &str) -> Option<(i32, u32, u32)> {
    let raw = raw.trim();
    let mut parts = raw.split('-');
    let y: i32 = parts.next()?.parse().ok()?;
    let m: u32 = parts.next()?.parse().ok()?;
    let d: u32 = parts.next()?.parse().ok()?;
    if parts.next().is_some() || !(1..=12).contains(&m) || d < 1 || d > days_in_month(y, m) {
        return None;
    }
    (date_key(y, m, d) == raw).then_some((y, m, d))
}

#[derive(Clone, PartialEq, Eq, Debug)]
pub struct CalendarCell {
    pub year: i32,
    pub month: u32,
    pub day: u32,
    pub key: String,
    pub in_month: bool,
}

/// Builds a 42-cell (6×7, Monday-first) calendar grid for `(year, month)`.
pub fn calendar_grid_42(year: i32, month: u32) -> Vec<CalendarCell> {
    let m = month.clamp(1, 12);
    let lead = weekday_monday(year, m, 1) as i64;
    let start_days = days_from_civil(year, m, 1) - lead;
    (0..42)
        .map(|i| {
            let (cy, cm, cd) = civil_from_days(start_days + i);
            CalendarCell {
                year: cy,
                month: cm,
                day: cd,
                key: date_key(cy, cm, cd),
                in_month: cy == year && cm == m,
            }
        })
        .collect()
}

pub fn order_pair(a: (i32, u32, u32), b: (i32, u32, u32)) -> ((i32, u32, u32), (i32, u32, u32)) {
    if days_from_civil(a.0, a.1, a.2) <= days_from_civil(b.0, b.1, b.2) {
        (a, b)
    } else {
        (b, a)
    }
}

pub fn parse_time(raw: &str) -> Option<u32> {
    let raw = raw.trim();
    let mut parts = raw.split(':');
    let h: u32 = parts.next()?.parse().ok()?;
    let m: u32 = parts.next()?.parse().ok()?;
    let s: u32 = match parts.next() {
        Some(seg) => seg.parse().ok()?,
        None => 0,
    };
    if parts.next().is_some() || h >= 24 || m >= 60 || s >= 60 {
        return None;
    }
    Some(h * 3600 + m * 60 + s)
}

pub fn format_time(t: u32, show_seconds: bool) -> String {
    let (h, m, s) = (t / 3600, (t / 60) % 60, t % 60);
    if show_seconds {
        format!("{h:02}:{m:02}:{s:02}")
    } else {
        format!("{h:02}:{m:02}")
    }
}

pub fn norm_step(step: u32) -> u32 {
    if step == 0 || step > 60 {
        60
    } else {
        step
    }
}

pub fn snap_seconds(t: u32, step: u32) -> u32 {
    let step = norm_step(step);
    let s = t % 60;
    (t - s) + (s / step) * step
}

pub fn crosses_midnight(a: &str, b: &str) -> bool {
    match (parse_time(a), parse_time(b)) {
        (Some(x), Some(y)) => x > y,
        _ => false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn leap_day_and_month_clamping() {
        assert_eq!(parse_date("2024-02-29"), Some((2024, 2, 29)));
        assert_eq!(parse_date("2025-02-29"), None);
        assert_eq!(add_months(2026, 1, 31, 1), (2026, 2, 28));
        assert_eq!(calendar_grid_42(2026, 11).len(), 42);
    }

    #[test]
    fn time_snapping_and_overnight_range() {
        assert_eq!(snap_seconds(9 * 3600 + 30 * 60 + 47, 15), 9 * 3600 + 30 * 60 + 45);
        assert!(crosses_midnight("23:30", "01:00"));
        assert!(!crosses_midnight("09:00", "17:30"));
    }
}
