use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::Mutex;

use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jint, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use once_cell::sync::Lazy;

static SPECTRUM: Lazy<Mutex<dauxanh_core::dsp::SpectrumAnalyzer>> =
    Lazy::new(|| Mutex::new(dauxanh_core::dsp::SpectrumAnalyzer::new(24)));

fn read_jstring(env: &mut JNIEnv, s: &JString) -> String {
    if s.is_null() {
        return String::new();
    }
    env.get_string(s).map(|v| v.into()).unwrap_or_default()
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        env.new_string(dauxanh_core::CORE_VERSION)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeIsUnwantedText(
    mut env: JNIEnv,
    _class: JClass,
    title: JString,
    subtitle: JString,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(|| {
        let t = read_jstring(&mut env, &title);
        let sub = read_jstring(&mut env, &subtitle);
        if dauxanh_core::bolero::is_unwanted_text(&t, &sub) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }))
    .unwrap_or(JNI_FALSE)
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeSignZingPath(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    ctime: JString,
    id: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let p = read_jstring(&mut env, &path);
        let c = read_jstring(&mut env, &ctime);
        let i = read_jstring(&mut env, &id);
        let sig = dauxanh_core::zing::sign_path(&p, &c, if i.is_empty() { None } else { Some(&i) });
        env.new_string(sig)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeTiktokPunch(
    env: JNIEnv,
    _class: JClass,
    samples: JFloatArray,
    drive: jfloat,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if samples.is_null() {
            return;
        }
        let Ok(len) = env.get_array_length(&samples) else { return };
        if len <= 0 || len > 1_048_576 {
            return;
        }
        let mut buf = vec![0.0_f32; len as usize];
        if env.get_float_array_region(&samples, 0, &mut buf).is_ok() {
            dauxanh_core::dsp::tiktok_punch_process_inplace(&mut buf, drive);
            let _ = env.set_float_array_region(&samples, 0, &buf);
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeAnalyzeSpectrum24(
    env: JNIEnv,
    _class: JClass,
    samples: JFloatArray,
    sample_rate: jint,
    out_bands: JFloatArray,
) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if samples.is_null() || out_bands.is_null() {
            return;
        }
        let Ok(len) = env.get_array_length(&samples) else { return };
        let Ok(out_len) = env.get_array_length(&out_bands) else { return };
        if len <= 0 || len > 1_048_576 || out_len <= 0 || out_len > 128 {
            return;
        }
        let mut buf = vec![0.0_f32; len as usize];
        if env.get_float_array_region(&samples, 0, &mut buf).is_ok() {
            if let Ok(mut analyzer) = SPECTRUM.lock() {
                if analyzer.levels_db.len() != out_len as usize {
                    *analyzer = dauxanh_core::dsp::SpectrumAnalyzer::new(out_len as usize);
                }
                let levels = analyzer.analyze_mono(&buf, sample_rate.max(8000) as u32);
                let _ = env.set_float_array_region(&out_bands, 0, levels);
            }
        }
    }));
}
