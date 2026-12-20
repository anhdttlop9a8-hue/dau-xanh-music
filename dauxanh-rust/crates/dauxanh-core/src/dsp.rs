use std::f32::consts::PI;

const FFT_SIZE: usize = 1024;

/// 24-band log-frequency FFT spectrum analyzer (45 Hz -> 14 kHz) in pure Rust.
/// Uses precomputed f32 trig tables & scratch buffers for zero per-frame heap allocation
/// on Android ARM64 / Desktop hot audio paths.
pub struct SpectrumAnalyzer {
    size: usize,
    bands: Vec<f32>,
    window: Vec<f32>,
    cos_table: Vec<f32>,
    sin_table: Vec<f32>,
    bit_rev: Vec<usize>,
    re: Vec<f32>,
    im: Vec<f32>,
    pub levels_db: Vec<f32>,
}

impl SpectrumAnalyzer {
    pub fn new(band_count: usize) -> Self {
        let size = FFT_SIZE;
        let count = band_count.max(1);
        let bands: Vec<f32> = (0..count)
            .map(|i| {
                55.0 * (12_000.0_f32 / 55.0)
                    .powf(i as f32 / (count.saturating_sub(1).max(1)) as f32)
            })
            .collect();
        let window: Vec<f32> = (0..size)
            .map(|i| 0.5 - 0.5 * (2.0 * PI * i as f32 / (size - 1) as f32).cos())
            .collect();
        let half = size / 2;
        let cos_table: Vec<f32> = (0..half)
            .map(|i| (2.0 * PI * i as f32 / size as f32).cos())
            .collect();
        let sin_table: Vec<f32> = (0..half)
            .map(|i| (2.0 * PI * i as f32 / size as f32).sin())
            .collect();
        let bits = size.trailing_zeros();
        let bit_rev: Vec<usize> = (0..size)
            .map(|i| i.reverse_bits() >> (usize::BITS - bits))
            .collect();
        Self {
            size,
            bands,
            window,
            cos_table,
            sin_table,
            bit_rev,
            re: vec![0.0_f32; size],
            im: vec![0.0_f32; size],
            levels_db: vec![-90.0; count],
        }
    }

    pub fn analyze_mono(&mut self, samples: &[f32], sample_rate: u32) -> &[f32] {
        if samples.len() < self.size || sample_rate == 0 {
            for lvl in &mut self.levels_db {
                *lvl = (*lvl - 2.5).max(-90.0);
            }
            return &self.levels_db;
        }
        let offset = samples.len() - self.size;
        for i in 0..self.size {
            let j = self.bit_rev[i];
            let s = samples[offset + i];
            self.re[j] = if s.is_finite() { s * self.window[i] } else { 0.0 };
            self.im[j] = 0.0;
        }
        fft_in_place_f32(&mut self.re, &mut self.im, &self.cos_table, &self.sin_table);

        let bin_hz = sample_rate as f32 / self.size as f32;
        let norm = 2.0 / (self.size as f32 * 0.5);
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
            let mut peak = 0.0_f32;
            for k in from..=to {
                let mag = (self.re[k] * self.re[k] + self.im[k] * self.im[k]).sqrt() * norm;
                if mag > peak {
                    peak = mag;
                }
            }
            let db = 20.0 * peak.max(1e-6).log10();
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

/// TikTok Punch soft-clipping saturator + presence limiter (pure Rust DSP kernel).
pub fn tiktok_punch_process_inplace(interleaved: &mut [f32], drive: f32) {
    let g = if drive.is_finite() {
        drive.clamp(1.0, 2.2)
    } else {
        1.28
    };
    for s in interleaved.iter_mut() {
        let x = if s.is_finite() { *s * g } else { 0.0 };
        *s = x.tanh() * 0.96;
    }
}

fn fft_in_place_f32(re: &mut [f32], im: &mut [f32], cos_table: &[f32], sin_table: &[f32]) {
    let n = re.len();
    let mut len = 2;
    while len <= n {
        let half = len / 2;
        let step = n / len;
        let mut start = 0;
        while start < n {
            let mut k = 0;
            for j in start..(start + half) {
                let cr = cos_table[k];
                let ci = -sin_table[k];
                let l = j + half;
                let tr = re[l] * cr - im[l] * ci;
                let ti = re[l] * ci + im[l] * cr;
                re[l] = re[j] - tr;
                im[l] = im[j] - ti;
                re[j] += tr;
                im[j] += ti;
                k += step;
            }
            start += len;
        }
        len <<= 1;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn spectrum_detects_1khz_tone() {
        let sr = 48_000u32;
        let mut samples = vec![0.0f32; FFT_SIZE];
        for (i, s) in samples.iter_mut().enumerate() {
            *s = (2.0 * PI * 1000.0 * i as f32 / sr as f32).sin() * 0.8;
        }
        let mut analyzer = SpectrumAnalyzer::new(24);
        let mut peak = -100.0f32;
        for _ in 0..6 {
            let levels = analyzer.analyze_mono(&samples, sr);
            assert_eq!(levels.len(), 24);
            peak = levels.iter().copied().fold(-100.0f32, f32::max);
        }
        assert!(peak > -10.0, "expected strong settled 1kHz peak, got {peak}");
        assert!(analyzer.levels_db[0] < -40.0, "expected quiet bass bin, got {}", analyzer.levels_db[0]);
    }

    #[test]
    fn tiktok_punch_handles_nan_and_bounds() {
        let mut buf = [0.0f32, 10.0, -10.0, f32::NAN, f32::INFINITY];
        tiktok_punch_process_inplace(&mut buf, 1.5);
        for s in buf {
            assert!(s.is_finite() && s.abs() <= 0.961);
        }
    }
}
