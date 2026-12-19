use std::f64::consts::PI;

/// 24-band log-frequency FFT spectrum analyzer (45 Hz -> 14 kHz) in pure Rust.
/// Used natively by Android Rust FFI & Desktop DSP analysis.
pub struct SpectrumAnalyzer {
    size: usize,
    bands: Vec<f64>,
    window: Vec<f64>,
    pub levels_db: Vec<f32>,
}

impl SpectrumAnalyzer {
    pub fn new(band_count: usize) -> Self {
        let size = 1024;
        let bands: Vec<f64> = (0..band_count)
            .map(|i| 55.0 * (12_000.0_f64 / 55.0).powf(i as f64 / (band_count.saturating_sub(1).max(1)) as f64))
            .collect();
        let window: Vec<f64> = (0..size)
            .map(|i| 0.5 - 0.5 * (2.0 * PI * i as f64 / (size - 1) as f64).cos())
            .collect();
        Self {
            size,
            bands,
            window,
            levels_db: vec![-90.0; band_count],
        }
    }

    pub fn analyze_mono(&mut self, samples: &[f32], sample_rate: u32) -> &[f32] {
        if samples.len() < self.size {
            for lvl in &mut self.levels_db {
                *lvl = (*lvl - 2.5).max(-90.0);
            }
            return &self.levels_db;
        }
        let offset = samples.len() - self.size;
        let mut re = vec![0.0_f64; self.size];
        let mut im = vec![0.0_f64; self.size];
        for i in 0..self.size {
            re[i] = samples[offset + i] as f64 * self.window[i];
        }
        fft_in_place(&mut re, &mut im);

        let bin_hz = sample_rate as f64 / self.size as f64;
        let norm = 2.0 / (self.size as f64 * 0.5);
        let half = self.size / 2 - 1;
        for b in 0..self.bands.len() {
            let lo = if b == 0 {
                self.bands[0] / 1.12
            } else {
                (self.bands[b - 1] * self.bands[b]).sqrt()
            };
            let hi = if b + 1 == self.bands.len() {
                self.bands[b] * 1.12
            } else {
                (self.bands[b] * self.bands[b + 1]).sqrt()
            };
            let from = ((lo / bin_hz) as usize).clamp(1, half);
            let to = ((hi / bin_hz) as usize).clamp(from, half);
            let mut peak = 0.0_f64;
            for k in from..=to {
                let mag = (re[k] * re[k] + im[k] * im[k]).sqrt() * norm;
                if mag > peak {
                    peak = mag;
                }
            }
            let db = (20.0 * peak.max(1e-6).log10()) as f32;
            let cur = self.levels_db[b];
            self.levels_db[b] = if db > cur {
                cur + (db - cur) * 0.6
            } else {
                db.max(cur - 1.6)
            };
        }
        &self.levels_db
    }
}

/// TikTok Punch soft-clipping saturator + presence boost helper (pure Rust DSP kernel).
pub fn tiktok_punch_process_inplace(interleaved: &mut [f32], drive: f32) {
    let g = drive.clamp(1.0, 2.2);
    for s in interleaved.iter_mut() {
        let x = *s * g;
        // Smooth tanh soft-limiter prevents harsh clipping while maximizing perceived loudness
        *s = x.tanh() * 0.96;
    }
}

fn fft_in_place(re: &mut [f64], im: &mut [f64]) {
    let n = re.len();
    let mut j = 0usize;
    for i in 1..n {
        let mut bit = n >> 1;
        while j & bit != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j ^= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }
    let mut len = 2;
    while len <= n {
        let ang = -2.0 * PI / len as f64;
        let (wr, wi) = (ang.cos(), ang.sin());
        let half = len / 2;
        let mut i = 0;
        while i < n {
            let (mut cr, mut ci) = (1.0, 0.0);
            for k in 0..half {
                let ur = re[i + k];
                let ui = im[i + k];
                let vr = re[i + k + half] * cr - im[i + k + half] * ci;
                let vi = re[i + k + half] * ci + im[i + k + half] * cr;
                re[i + k] = ur + vr;
                im[i + k] = ui + vi;
                re[i + k + half] = ur - vr;
                im[i + k + half] = ui - vi;
                let nr = cr * wr - ci * wi;
                ci = cr * wi + ci * wr;
                cr = nr;
            }
            i += len;
        }
        len <<= 1;
    }
}
