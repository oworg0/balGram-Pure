package com.balgram.pure.about

import android.content.Context
import android.os.Build
import com.balgram.pure.i18n.BalgramLocale

/**
 * Single source of truth for balGram Pure display branding & version info.
 * Internal BuildVars.BUILD_VERSION and Gradle versionCode remain untouched for MTProto compatibility.
 */
object BalgramBuildInfo {

    const val APP_NAME = "balGram Pure"
    const val VERSION_NAME = "1.0.0-beta.1"
    const val BASE_VERSION = "13.4.6"

    @JvmStatic
    fun getPrimaryAbi(): String {
        return try {
            val supported = Build.SUPPORTED_ABIS
            if (supported != null && supported.isNotEmpty() && !supported[0].isNullOrBlank()) {
                supported[0]
            } else {
                @Suppress("DEPRECATION")
                Build.CPU_ABI?.takeIf { it.isNotBlank() } ?: "unknown"
            }
        } catch (_: Throwable) {
            "unknown"
        }
    }

    @JvmStatic
    @JvmOverloads
    fun formatFooterText(@Suppress("UNUSED_PARAMETER") context: Context?, multiline: Boolean = true): String {
        val abi = getPrimaryAbi()
        val header = BalgramLocale.trFmt(
            "%s для Android v%s (база %s)",
            "%s for Android v%s (base %s)",
            APP_NAME,
            VERSION_NAME,
            BASE_VERSION
        )
        val sep = if (multiline) "\n" else " "
        return "$header$sep$abi"
    }
}
