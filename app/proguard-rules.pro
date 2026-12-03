# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Keep rules for kotlinc-android and :kotlinc compiler service
-dontwarn org.jetbrains.kotlin.**
-dontwarn com.intellij.**
-dontwarn gnu.trove.**
-dontwarn com.sun.**
-dontwarn javax.**
-dontwarn java.lang.management.**
-dontwarn java.awt.**
-dontwarn sun.misc.**

-keep class org.jetbrains.kotlin.** { *; }
-keep class com.intellij.** { *; }
-keep class gnu.trove.** { *; }
-keep class com.sun.** { *; }
-keep class javax.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-keep class com.cue.pocketappbuilder.kotlinc.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod


# ---- v0.5.0 release shrinking (D21) ----
# Shrink only: names stay readable so reflection, ServiceLoader and the on-phone toolchain keep working.
-dontobfuscate
-dontoptimize
-ignorewarnings
-dontwarn **
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable,RuntimeVisible*Annotations,AnnotationDefault,MethodParameters
# Our own code (Moshi reflection models, Retrofit interfaces, preview entry points, :kotlinc process).
-keep class com.cue.pocketappbuilder.** { *; }
-keep class pocket.app.studio.** { *; }
# On-phone toolchain: compilers, dexer, signer, resolver, merger (loaded by name / reflection / ServiceLoader).
-keep class org.eclipse.jdt.** { *; }
-keep class com.android.tools.** { *; }
-keep class com.android.apksig.** { *; }
-keep class com.android.manifmerger.** { *; }
-keep class com.android.utils.** { *; }
-keep class com.android.ide.** { *; }
-keep class com.android.resources.** { *; }
-keep class com.android.sdklib.** { *; }
-keep class com.android.prefs.** { *; }
-keep class com.android.xml.** { *; }
-keep class com.android.io.** { *; }
-keep class com.android.builder.** { *; }
-keep class com.google.common.** { *; }
-keep class kotlin.** { *; }
-keep class kotlinx.** { *; }
-keep class org.jetbrains.** { *; }
-keep class org.intellij.** { *; }
-keep class it.unimi.dsi.fastutil.** { *; }
-keep class org.picocontainer.** { *; }
-keep class net.rubygrapefruit.** { *; }
-keep class one.util.streamex.** { *; }
-keep class org.lsposed.** { *; }
# Git, editor, TextMate grammars, diff, json, QR.
-keep class org.eclipse.jgit.** { *; }
-keep class org.slf4j.** { *; }
-keep class com.googlecode.javaewah.** { *; }
-keep class io.github.rosemoe.** { *; }
-keep class org.eclipse.tm4e.** { *; }
-keep class org.joni.** { *; }
-keep class org.jcodings.** { *; }
-keep class com.github.difflib.** { *; }
-keep class org.json.** { *; }
-keep class com.google.zxing.** { *; }
# Networking + JSON reflection.
-keep class com.squareup.moshi.** { *; }
-keep class retrofit2.** { *; }
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-keepclassmembers,allowobfuscation interface * { @retrofit2.http.* <methods>; }
-keep class * extends java.lang.Exception
-keepclassmembers enum * { *; }
-keep class * implements java.io.Serializable { *; }
# Anything named in META-INF/services must survive.
-keepnames class * implements javax.annotation.processing.Processor
