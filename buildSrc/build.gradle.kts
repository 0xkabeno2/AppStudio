plugins {
    `kotlin-dsl`
}

repositories {
    google()
    mavenCentral()
}

configurations.all {
    resolutionStrategy {
        force("com.google.guava:guava:33.4.0-jre")
    }
}

dependencies {
    implementation("com.android.tools.smali:smali-dexlib2:3.0.9")
    implementation("org.ow2.asm:asm:9.7.1")
}
