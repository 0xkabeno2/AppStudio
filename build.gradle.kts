// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

// Guava's module metadata hands Android projects the -android flavor, whose
// com.google.common.base.Supplier does not extend java.util.function.Supplier.
// manifest-merger (com.android.tools) is built against the JRE flavor and crashes
// with IncompatibleClassChangeError on the -android one. Ask for the JRE flavor
// everywhere (ART has java.util.function since API 24; minSdk is 26).
subprojects {
  // Only resolvable classpaths: dependency-scope configurations reject attribute changes.
  configurations.configureEach {
    if (isCanBeResolved && !isCanBeConsumed) {
      attributes {
        attribute(
          TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE,
          objects.named(TargetJvmEnvironment::class.java, TargetJvmEnvironment.STANDARD_JVM),
        )
      }
    }
  }
}
