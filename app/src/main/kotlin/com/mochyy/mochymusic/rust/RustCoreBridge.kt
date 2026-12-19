package com.mochyy.mochymusic.rust

/**
 * Native JNI bridge to the compiled Rust engine (`libdauxanh_core.so`).
 * Active automatically in the `rust` Android build (`dauxanh-*-rust.apk`),
 * and gracefully inactive in standard Kotlin-only `arm64` / `universal` APKs.
 *
 * Performs a one-time JNI handshake (`nativeVersion()`) at initialization so a missing or
 * incompatible library disables the bridge permanently instead of throwing repeated
 * `UnsatisfiedLinkError` exceptions on hot UI/filter paths.
 */
object RustCoreBridge {
    @Volatile
    var isLoaded: Boolean = false
        private set

    @Volatile
    var loadedVersion: String? = null
        private set

    init {
        try {
            System.loadLibrary("dauxanh_core")
            val ver = nativeVersion()
            if (ver.isNotBlank()) {
                loadedVersion = ver
                isLoaded = true
            }
        } catch (_: Throwable) {
            loadedVersion = null
            isLoaded = false
        }
    }

    private inline fun <T> safeCall(block: () -> T): T? {
        if (!isLoaded) return null
        return try {
            block()
        } catch (_: UnsatisfiedLinkError) {
            isLoaded = false
            loadedVersion = null
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun versionOrNull(): String? = loadedVersion

    fun isUnwantedText(title: String, subtitle: String): Boolean? =
        safeCall { nativeIsUnwantedText(title, subtitle) }

    fun signZingPath(path: String, ctime: String, id: String?): String? =
        safeCall { nativeSignZingPath(path, ctime, id.orEmpty()) }?.takeIf { it.length == 128 }

    fun tiktokPunch(samples: FloatArray, drive: Float = 1.28f): Boolean =
        safeCall { nativeTiktokPunch(samples, drive); true } ?: false

    fun analyzeSpectrum24(samples: FloatArray, sampleRate: Int, outBands: FloatArray): Boolean =
        safeCall { nativeAnalyzeSpectrum24(samples, sampleRate, outBands); true } ?: false

    @JvmStatic private external fun nativeVersion(): String
    @JvmStatic private external fun nativeIsUnwantedText(title: String, subtitle: String): Boolean
    @JvmStatic private external fun nativeSignZingPath(path: String, ctime: String, id: String): String
    @JvmStatic private external fun nativeTiktokPunch(samples: FloatArray, drive: Float)
    @JvmStatic private external fun nativeAnalyzeSpectrum24(samples: FloatArray, sampleRate: Int, outBands: FloatArray)
}
