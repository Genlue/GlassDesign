//! Input quantization, slider range clamping, token splitting, initials, and file validation.

pub fn round_6(v: f64) -> f64 {
    (v * 1_000_000.0).round() / 1_000_000.0
}

pub fn quantize(value: f64, min: f64, max: f64, step: f64) -> f64 {
    let max = if max <= min { min + 100.0 } else { max };
    let step = if step <= 0.0 { 1.0 } else { step };
    let v = if value.is_finite() { value } else { min };
    let q = min + ((v - min) / step).round() * step;
    round_6(q.clamp(min, max))
}

pub fn normalize_range_pair(a: f64, b: f64, min: f64, max: f64, step: f64) -> (f64, f64) {
    let max = if max <= min { min + 100.0 } else { max };
    let (qa, qb) = if a.is_finite() && b.is_finite() {
        (quantize(a, min, max, step), quantize(b, min, max, step))
    } else {
        (min, max)
    };
    if qa <= qb { (qa, qb) } else { (qb, qa) }
}

pub fn slider_edge_refraction_factor(progress: f64) -> f64 {
    let p = progress.clamp(0.0, 1.0);
    (p * 12.0).min((1.0 - p) * 12.0).min(1.0)
}

/// Splits text on English/CJK token delimiters (`, ; ， ； \n \r`).
pub fn split_tokens(raw: &str) -> Vec<String> {
    raw.split(|c: char| matches!(c, ',' | ';' | '，' | '；' | '\n' | '\r'))
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_string)
        .collect()
}

pub fn merge_unique_tokens(existing: &[String], raw: &str, max: usize) -> Vec<String> {
    let mut out = existing.to_vec();
    for part in split_tokens(raw) {
        if max > 0 && out.len() >= max {
            break;
        }
        if !out.iter().any(|t| t == &part) {
            out.push(part);
        }
    }
    out
}

/// Computes avatar initials: first CJK character if `>= U+3400`, else up to 2 uppercase word initials.
pub fn initials(name: &str) -> String {
    let trimmed = name.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    if trimmed.chars().any(|c| c as u32 >= 0x3400) {
        return trimmed
            .chars()
            .next()
            .map(|c| c.to_string())
            .unwrap_or_default();
    }
    let parts: Vec<&str> = trimmed.split_whitespace().collect();
    if parts.len() >= 2 {
        let a = parts[0].chars().next().unwrap_or('?');
        let b = parts[parts.len() - 1].chars().next().unwrap_or('?');
        format!("{a}{b}").to_uppercase()
    } else {
        trimmed.chars().take(2).collect::<String>().to_uppercase()
    }
}

/// Formats byte sizes using 1024-base (`B / KB / MB / GB`).
pub fn format_size(bytes: f64) -> String {
    let b = bytes.max(0.0);
    const KB: f64 = 1024.0;
    const MB: f64 = KB * 1024.0;
    const GB: f64 = MB * 1024.0;
    if b < KB {
        format!("{b:.0} B")
    } else if b < MB {
        format!("{:.1} KB", b / KB)
    } else if b < GB {
        format!("{:.1} MB", b / MB)
    } else {
        format!("{:.1} GB", b / GB)
    }
}

pub fn matches_accept(name: &str, mime: &str, tokens: &[String]) -> bool {
    if tokens.is_empty() {
        return true;
    }
    let name = name.to_lowercase();
    let mime = mime.to_lowercase();
    tokens.iter().any(|t| {
        let t = t.trim().to_lowercase();
        if let Some(ext) = t.strip_prefix('.') {
            name.ends_with(&format!(".{ext}"))
        } else if let Some(prefix) = t.strip_suffix("/*") {
            mime.starts_with(&format!("{prefix}/"))
        } else if t == "*" || t == "*/*" {
            true
        } else {
            mime == t
        }
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn initials_handles_cjk_and_latin() {
        assert_eq!(initials("张三丰"), "张");
        assert_eq!(initials("Ada Lovelace"), "AL");
        assert_eq!(initials("alice"), "AL");
    }

    #[test]
    fn token_splitting_and_quantize() {
        assert_eq!(split_tokens("rust, swift；kotlin，compose"), vec!["rust", "swift", "kotlin", "compose"]);
        assert_eq!(quantize(0.30000000000004, 0.0, 1.0, 0.1), 0.3);
    }
}
