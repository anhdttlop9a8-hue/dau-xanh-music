package com.mochyy.mochymusic.rust

/**
 * Native JNI bridge to the compiled Rust engine (`libdauxanh_core.so`).
 * Active automatically in the `rust` Android build (`dauxanh-*-rust.apk`),
 * and gracefully inactive in standard Kotlin-only `arm64` / `universal` APKs.
 */
object RustCoreBridge {
    @Volatile
    var isLoaded: Boolean = false
        private set

    init {
        isLoaded = runCatching {
            System.loadLibrary("dauxanh_core")
            true
        }.getOrDefault(false)
    }

    fun versionOrNull(): String? = if (isLoaded) runCatching { nativeVersion() }.getOrNull() else null

    fun isUnwantedText(title: String, subtitle: String): Boolean? =
        if (isLoaded) runCatching { nativeIsUnwantedText(title, subtitle) }.getOrNull() else null

    fun signZingPath(path: String, ctime: String, id: String?): String? =
        if (isLoaded) runCatching { nativeSignZingPath(path, ctime, id.orEmpty()) }.getOrNull() else null

    fun tiktokPunch(samples: FloatArray, drive: Float = 1.28f): Boolean =
        if (isLoaded) runCatching { nativeTiktokPunch(samples, drive); true }.getOrDefault(false) else false

    fun analyzeSpectrum24(samples: FloatArray, sampleRate: Int, outBands: FloatArray): Boolean =
        if (isLoaded) runCatching { nativeAnalyzeSpectrum24(samples, sampleRate, outBands); true }.getOrDefault(false) else false

    @JvmStatic private external fun nativeVersion(): String
    @JvmStatic private external fun nativeIsUnwantedText(title: String, subtitle: String): Boolean
    @JvmStatic private external fun nativeSignZingPath(path: String, ctime: String, id: String): String
    @JvmStatic private external fun nativeTiktokPunch(samples: FloatArray, drive: Float)
    @JvmStatic private external fun nativeAnalyzeSpectrum24(samples: FloatArray, sampleRate: Int, outBands: FloatArray)
}
