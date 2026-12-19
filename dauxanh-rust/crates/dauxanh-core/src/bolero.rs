use unicode_normalization::UnicodeNormalization;

const BLOCKED_KEYWORDS: &[&str] = &[
    "bolero",
    "nhac vang",
    "nhac tru tinh",
    "tru tinh",
    "lien khuc",
    "lk ",
    "lk.",
    "nhac song",
    "ha tay",
    "organ",
    "cai luong",
    "tan co",
    "vong co",
    "quan ho",
    "cheo ",
    "karaoke",
    "beat karaoke",
    "nhac che",
    "nhac san cuc manh",
    "nonstop viet mix",
    "tuyen tap bolero",
    "nhac que huong",
    "dan ca",
    "song ca tru tinh",
    "nhac linh",
    "nhac hai ngoai",
    "paris by night",
    "thuy nga",
    "tinh ca xua",
];

const BLOCKED_ARTISTS: &[&str] = &[
    "quang le",
    "le quyen",
    "nhu quynh",
    "manh quynh",
    "phi nhung",
    "truong vu",
    "che linh",
    "tuan vu",
    "giao linh",
    "ngoc son",
    "duy khanh",
    "khanh ly",
    "dan nguyen",
    "bang tam",
    "jang mi bolero",
    "to my",
    "luu anh loan",
    "duong hong loan",
    "huynh nguyen cong bang",
    "phuong anh bolero",
    "thien quang",
    "quynh trang",
    "giang hong ngoc",
];

pub fn fold_vi(raw: &str) -> String {
    let lowered = raw.to_lowercase().replace('đ', "d");
    let mut out = String::with_capacity(lowered.len());
    let mut last_space = true;
    for ch in lowered.nfkd() {
        if ('\u{0300}'..='\u{036F}').contains(&ch) {
            continue;
        }
        if ch.is_whitespace() {
            if !last_space {
                out.push(' ');
                last_space = true;
            }
        } else {
            out.push(ch);
            last_space = false;
        }
    }
    out.trim().to_string()
}

pub fn is_unwanted_text(title: &str, subtitle: &str) -> bool {
    let text = format!(" {} {} ", fold_vi(title), fold_vi(subtitle));
    if BLOCKED_KEYWORDS.iter().any(|kw| text.contains(kw)) {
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
