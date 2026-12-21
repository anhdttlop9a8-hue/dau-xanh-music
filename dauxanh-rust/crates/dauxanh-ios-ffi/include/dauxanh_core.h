#ifndef DAUXANH_CORE_H
#define DAUXANH_CORE_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/// Starts the embedded localhost Rust audio/API/UI server once.
/// Returns the bound loopback port (> 0), or 0 on error.
uint16_t dauxanh_ios_start_server(void);

/// Returns a static null-terminated engine version string (do NOT free).
const char *dauxanh_ios_version(void);

/// Applies TikTok Punch soft-limiter DSP in-place on interleaved f32 samples.
void dauxanh_ios_tiktok_punch(float *samples, int32_t len, float drive);

/// Returns 1 if text matches the unwanted/bolero filter, 0 otherwise.
int32_t dauxanh_ios_is_unwanted_text(const char *title, const char *subtitle);

#ifdef __cplusplus
}
#endif

#endif
