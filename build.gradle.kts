// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

// Guava's module metadata hands Android consumers its -android variants, whose
// com.google.common.base.Supplier does not extend java.util.function.Supplier.
// manifest-merger (com.android.tools) is built against the JRE flavor and fails
// with IncompatibleClassChangeError on the -android one. AGP forces the consumer
// attribute to "android", so swap Guava's variant labels instead: Android
// classpaths then pick the JRE jars (ART has java.util.function since API 24;
// minSdk is 26).
subprojects {
  dependencies {
    components {
      withModule("com.google.guava:guava") {
        listOf("jreApiElements", "jreRuntimeElements").forEach { v ->
          withVariant(v) {
            attributes {
              attribute(
                TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
                objects.named(TargetJvmEnvironment::class.java, TargetJvmEnvironment.ANDROID),
              )
            }
          }
        }
        listOf("androidApiElements", "androidRuntimeElements").forEach { v ->
          withVariant(v) {
            attributes {
              attribute(
                TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
                objects.named(TargetJvmEnvironment::class.java, TargetJvmEnvironment.STANDARD_JVM),
              )
            }
          }
        }
      }
    }
  }
}
