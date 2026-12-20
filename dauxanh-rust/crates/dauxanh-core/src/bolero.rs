use unicode_normalization::UnicodeNormalization;

const BLOCKED_KEYWORDS: &[&str] = &[
    "bolero",
    "nhac vang",
    "nhac tru tinh",
    "tru tinh",
    "lien khuc",
    "nhac song",
    "ha tay",
    "cai luong",
    "tan co",
    "vong co",
    "quan ho",
    "karaoke",
    "beat karaoke",
    "nhac che",
    "nhac dam cuoi",
    "nhac que huong",
    "dan ca",
    "tinh khuc xua",
    "tinh ca xua",
    "hai ngoai",
    "paris by night",
    "thuy nga",
    "asia entertainment",
    "tuyen tap bolero",
    "tuyen tap nhac",
    "lien khuc nhac",
    "nhac linh",
    "nhac xua",
    "nhac hai ngoai",
    "song ca tru tinh",
];

// Standalone word/phrase tokens (punctuation-safe so "lk," matches while "organic" does not)
const BLOCKED_TOKEN_PHRASES: &[&str] = &[
    "lk",
    "cheo",
    "organ",
];

const BLOCKED_ARTISTS: &[&str] = &[
    "quang le",
    "le quyen",
    "nhu quynh",
    "truong vu",
    "che linh",
    "manh quynh",
    "phi nhung",
    "duy khanh",
    "giao linh",
    "tuan vu",
    "ngoc son",
    "dan nguyen",
    "quang dung",
    "cam ly",
    "duong hong loan",
    "jang mi bolero",
    "quynh trang",
    "thien quang",
    "luu anh loan",
    "huong lan",
    "thanh tuyen",
    "phuong anh bolero",
    "to my",
    "khanh ly",
    "bang tam",
];

pub fn fold_vi(raw: &str) -> String {
    let lowered = raw.to_lowercase().replace('đ', "d");
    let mut out = String::with_capacity(lowered.len());
    let mut last_space = true;
    for ch in lowered.nfkd() {
        if ('\u{0300}'..='\u{036F}').contains(&ch) {
            continue;
        }
        if ch.is_alphanumeric() {
            out.push(ch);
            last_space = false;
        } else if !last_space {
            out.push(' ');
            last_space = true;
        }
    }
    out.trim().to_string()
}

pub fn is_unwanted_text(title: &str, subtitle: &str) -> bool {
    let text = format!(" {} {} ", fold_vi(title), fold_vi(subtitle));
    if BLOCKED_KEYWORDS.iter().any(|kw| text.contains(&format!(" {kw} "))) {
        return true;
    }
    if BLOCKED_TOKEN_PHRASES.iter().any(|tok| text.contains(&format!(" {tok} "))) {
        return true;
    }
    if BLOCKED_ARTISTS
        .iter()
        .any(|a| text.contains(&format!(" {a} ")))
    {
        return true;
    }
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn matches_punctuation_without_false_positive() {
        assert!(is_unwanted_text("LK, Nhạc Vàng Bất Hủ", "Various"));
        assert!(is_unwanted_text("Chèo cổ", "Nghệ nhân"));
        assert!(is_unwanted_text("Lệ Quyên - Đêm đông", ""));
        assert!(!is_unwanted_text("Organic Chemistry", "Billie"));
        assert!(!is_unwanted_text("Sơn Tùng M-TP - Chúng Ta Của Hiện Tại", ""));
    }
}
