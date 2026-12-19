use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jint, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    env.new_string(dauxanh_core::CORE_VERSION)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeIsUnwantedText(
    mut env: JNIEnv,
    _class: JClass,
    title: JString,
    subtitle: JString,
) -> jboolean {
    let t: String = env.get_string(&title).map(|s| s.into()).unwrap_or_default();
    let sub: String = env.get_string(&subtitle).map(|s| s.into()).unwrap_or_default();
    if dauxanh_core::bolero::is_unwanted_text(&t, &sub) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeSignZingPath(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    ctime: JString,
    id: JString,
) -> jstring {
    let p: String = env.get_string(&path).map(|s| s.into()).unwrap_or_default();
    let c: String = env.get_string(&ctime).map(|s| s.into()).unwrap_or_default();
    let i: String = env.get_string(&id).map(|s| s.into()).unwrap_or_default();
    let sig = dauxanh_core::zing::sign_path(&p, &c, if i.is_empty() { None } else { Some(&i) });
    env.new_string(sig)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeTiktokPunch(
    env: JNIEnv,
    _class: JClass,
    samples: JFloatArray,
    drive: jfloat,
) {
    let Ok(len) = env.get_array_length(&samples) else { return };
    if len <= 0 {
        return;
    }
    let mut buf = vec![0.0_f32; len as usize];
    if env.get_float_array_region(&samples, 0, &mut buf).is_ok() {
        dauxanh_core::dsp::tiktok_punch_process_inplace(&mut buf, drive);
        let _ = env.set_float_array_region(&samples, 0, &buf);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_mochyy_mochymusic_rust_RustCoreBridge_nativeAnalyzeSpectrum24(
    env: JNIEnv,
    _class: JClass,
    samples: JFloatArray,
    sample_rate: jint,
    out_bands: JFloatArray,
) {
    let Ok(len) = env.get_array_length(&samples) else { return };
    let Ok(out_len) = env.get_array_length(&out_bands) else { return };
    if len <= 0 || out_len <= 0 {
        return;
    }
    let mut buf = vec![0.0_f32; len as usize];
    if env.get_float_array_region(&samples, 0, &mut buf).is_ok() {
        let mut analyzer = dauxanh_core::dsp::SpectrumAnalyzer::new(out_len as usize);
        let levels = analyzer.analyze_mono(&buf, sample_rate.max(8000) as u32);
        let _ = env.set_float_array_region(&out_bands, 0, levels);
    }
}
