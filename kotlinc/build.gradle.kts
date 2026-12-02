plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.cue.pocketappbuilder.kotlinc"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":buildtools"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinc.android)
    implementation(libs.kotlin.compose.compiler.plugin) {
        isTransitive = false
    }
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.androidx.core)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}

// KotlincCompilerTest needs the stdlib jar + pre-dexed zip that :app generates.
tasks.withType<Test>().configureEach {
    dependsOn(":app:prepareBundledKotlincStdlib")
}
