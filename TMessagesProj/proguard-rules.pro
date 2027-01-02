-keep public class com.google.android.gms.* { public *; }
-keepnames @com.google.android.gms.common.annotation.KeepName class *
-keepclassmembernames class * {
    @com.google.android.gms.common.annotation.KeepName *;
}

-keep @interface androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclasseswithmembers class * { @androidx.annotation.Keep *; }

# R8 removes the constructor call of an unused library object but keeps its new-instance.
# ART registers the finalizer at allocation, so such a Path is finalized with mNativePath == 0,
# and on Android 6-7.1 the native Path finalizer dereferences it (SIGSEGV in FinalizerDaemon).
# Calls to kept constructors are never dropped, and kept Path fields keep their constructed values.
-keepclassmembers class * extends android.graphics.Path {
    <init>(...);
}
-keepclassmembers,allowobfuscation class * {
    android.graphics.Path *;
    android.graphics.Path[] *;
}

# org.webrtc and org.jni_zero: TMessagesProj_Modules/webrtc/consumer-rules.pro
# org.telegram.messenger: only the names that native code and reflection resolve at runtime.
# Before changing these rules see TMessagesProj/proguard-checklist.md and run Tools/r8_keep_check.py.
# Static JNI exports Java_org_telegram_messenger_<Class>_<method> (Utilities, Intro, MediaController, MrzRecognizer).
-keepclasseswithmembers,includedescriptorclasses class org.telegram.messenger.* {
    native <methods>;
}
# gifvideo.cpp: FindClass + GetMethodID, called from the native reader.
-keep class org.telegram.messenger.AnimatedFileDrawableStream {
    int read(int, int);
    void cancel();
    boolean isFinishedLoadingFile();
    boolean isCanceled();
    java.lang.String getFinishedFilePath();
}
# NotificationBadge.BADGERS holds class literals, instances are made with Class.newInstance().
-keep class org.telegram.messenger.NotificationBadge$* implements org.telegram.messenger.NotificationBadge$Badger {
    <init>();
}
-keep class org.telegram.messenger.camera.* { *; }
-keep class org.telegram.messenger.secretmedia.* { *; }
-keep class org.telegram.messenger.support.* { *; }
-keep class org.telegram.messenger.support.* { *; }
-keep class org.telegram.messenger.time.* { *; }
-keep class org.telegram.messenger.video.* { *; }
-keep class org.telegram.messenger.voip.* { *; }
-keep class org.telegram.SQLite.** { *; }
-keep class org.telegram.tgnet.ConnectionsManager { *; }
-keep class org.telegram.tgnet.NativeByteBuffer { *; }
-keep class org.telegram.tgnet.RequestTimeDelegate { *; }
-keep class org.telegram.tgnet.RequestDelegate { *; }
-keep class org.telegram.ui.Stories.recorder.FfmpegAudioWaveformLoader { *; }
-keep class androidx.mediarouter.app.MediaRouteButton { *; }
-keepclassmembers class ** {
    @android.webkit.JavascriptInterface <methods>;
}

-keep class org.telegram.utils.code.highlight.PrismaHighlighter {
    private static native <methods>;
}

# https://developers.google.com/ml-kit/known-issues#android_issues
-keep class com.google.mlkit.nl.languageid.internal.LanguageIdentificationJni { *; }

# WidgetSandbox: JNI_OnLoad uses RegisterNatives; backend methods are called by native workers.
-keep class org.telegram.utils.twidget.WidgetSandboxNative { *; }
# The client's share (filters, gesture arbiter) in the client library: static Java_* exports, resolved by name.
-keepclasseswithmembers,includedescriptorclasses class org.telegram.utils.twidget.WidgetClientNative {
    native <methods>;
}
-keep class org.telegram.utils.twidget.WidgetSandboxBackend { *; }
# The isolated engine process's backend (WidgetEngineService): the same JNI callbacks.
-keep class org.telegram.utils.twidget.WidgetEngineBackend { *; }
# The app zygote instantiates it by the name in the manifest (android:zygotePreloadName).
-keep class org.telegram.utils.twidget.WidgetEnginePreload { *; }

# Huawei Services
-keep class com.huawei.hianalytics.**{ *; }
-keep class com.huawei.updatesdk.**{ *; }
-keep class com.huawei.hms.**{ *; }

# Don't warn about checkerframework and Kotlin annotations
-dontwarn org.checkerframework.**
-dontwarn javax.annotation.**

-keep class io.nano.tex.** {*;}

-keep class org.telegram.tgnet.** { *; }

# JLatexMath: macro/atom classes are loaded reflectively by Class.forName
-keep class org.scilab.forge.jlatexmath.** { *; }
-keep class ru.noties.jlatexmath.** { *; }
-dontwarn org.scilab.forge.jlatexmath.**

# Preserve stacktrace readability and generic/reflection metadata for BalgramCrashHandler & JSON models.
-keepattributes SourceFile,LineNumberTable,Signature,InnerClasses,EnclosingMethod

# balGram Pure: config, JSON models (backup, badges, analytics, player, wallet, pillstack, relay,
# seasonal, smarttext, ai, speech), background proxy service, icon pack resources, NoOp providers,
# PDF/HTML viewers, and reflection-invoked hooks.
-keepnames class com.balgram.pure.**
-keep class com.balgram.pure.NoOp* { *; }
-keep class com.balgram.pure.config.** { *; }
-keep class com.balgram.pure.about.** { *; }
-keep class com.balgram.pure.badges.** { *; }
-keep class com.balgram.pure.analytics.** { *; }
-keep class com.balgram.pure.crash.** { *; }
-keep class com.balgram.pure.player.** { *; }
-keep class com.balgram.pure.wallet.** { *; }
-keep class com.balgram.pure.pillstack.** { *; }
-keep class com.balgram.pure.data.** { *; }
-keep class com.balgram.pure.network.** { *; }
-keep class com.balgram.pure.relay.** { *; }
-keep class com.balgram.pure.seasonal.** { *; }
-keep class com.balgram.pure.smarttext.** { *; }
-keep class com.balgram.pure.media.** { *; }
-keep class com.balgram.pure.profile.** { *; }
-keep class com.balgram.pure.noref.** { *; }
-keep class com.balgram.pure.ui.fonts.** { *; }
-keep class com.balgram.pure.premium.** { *; }
-keep class com.balgram.pure.ai.** { *; }
-keep class com.balgram.pure.speech.** { *; }
-keep class com.balgram.pure.deeplink.** { *; }
-keep class com.balgram.pure.i18n.** { *; }
-keep class com.balgram.pure.icons.** { *; }
-keep class com.balgram.pure.core.** { *; }
-keep class com.balgram.pure.security.** { *; }
-keep class com.balgram.pure.tier.** { *; }
-keep class com.balgram.pure.utils.** { *; }
-keep class com.balgram.pure.ui.** { *; }
-keepclassmembers class com.balgram.pure.** {
    public static <methods>;
    public static <fields>;
    <init>(...);
    *** fromJson(...);
    *** toJson(...);
    *** fromCacheJson(...);
    *** toCacheJson(...);
}
-keepclassmembers enum com.balgram.pure.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Use -keep to explicitly keep any other classes shrinking would remove
#-dontoptimize
#-dontobfuscate