package com.cue.pocketappbuilder.core.cloud

/**
 * Public Apache-2.0 sample apps that need desktop Gradle (Compose, Hilt/KSP, multi-module) and so are built
 * on the user's own GitHub Actions instead of on the phone (handoff task 7, decided 2026-12-02).
 * The user's repo gets one workflow; its first run imports the upstream sample, later pushes rebuild it.
 */
data class CloudTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val upstream: String,
    val path: String,
    val gradleTask: String,
    val jdk: String = "17",
    val license: String = "Apache-2.0",
)

object CloudTemplateCatalog {
    private const val CS = "android/compose-samples"

    val all: List<CloudTemplate> = listOf(
        CloudTemplate("jetnews", "JetNews", "News reader, Material 3, adaptive layouts", CS, "JetNews", ":app:assembleDebug"),
        CloudTemplate("jetchat", "Jetchat", "Chat UI with Material 3", CS, "Jetchat", ":app:assembleDebug"),
        CloudTemplate("jetsnack", "Jetsnack", "Snack ordering app, custom design system", CS, "Jetsnack", ":app:assembleDebug"),
        CloudTemplate("jetcaster", "Jetcaster", "Podcast player (phone module)", CS, "Jetcaster", ":mobile:assembleDebug"),
        CloudTemplate("reply", "Reply", "Email client, adaptive Material 3", CS, "Reply", ":app:assembleDebug"),
        CloudTemplate("jetlagged", "JetLagged", "Sleep tracker with custom charts", CS, "JetLagged", ":app:assembleDebug"),
        CloudTemplate("nowinandroid", "Now in Android", "Full modular app: Hilt, Room, KSP", "android/nowinandroid", "", ":app:assembleDemoDebug"),
        CloudTemplate("architecture", "Architecture To-Do", "To-do app, recommended architecture", "android/architecture-samples", "", ":app:assembleDebug"),
        CloudTemplate("m3catalog", "Material Components Catalog", "Every Material component (Views)", "material-components/material-components-android", "", ":catalog:assembleDebug"),
        CloudTemplate("miuix", "MIUIX Example", "HyperOS-style Compose UI (miuix)", "compose-miuix-ui/miuix", "", ":example:android:assembleDebug", jdk = "21"),
    )

    fun byId(id: String): CloudTemplate? = all.firstOrNull { it.id == id }

    fun workflowYaml(t: CloudTemplate): String {
        val src = if (t.path.isBlank()) "/tmp/upstream/" else "/tmp/upstream/${t.path}/"
        return """
name: Pocket Build
on:
  push:
  workflow_dispatch:
permissions:
  contents: write
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Import ${t.title} (first run only)
        if: hashFiles('settings.gradle.kts', 'settings.gradle') == ''
        run: |
          git clone --depth 1 https://github.com/${t.upstream}.git /tmp/upstream
          rsync -a --exclude .git --exclude .github $src ./
          cp /tmp/upstream/LICENSE ./LICENSE.upstream 2>/dev/null || true
          git config user.name "Pocket App Studio"
          git config user.email "pocket-app-studio@users.noreply.github.com"
          git add -A
          git commit -m "Import ${t.title} from github.com/${t.upstream} (${t.license})"
          git push
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '${t.jdk}'
      - uses: gradle/actions/setup-gradle@v4
      - name: Build APK
        run: chmod +x gradlew && ./gradlew ${t.gradleTask} --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: apk
          path: '**/build/outputs/apk/**/*.apk'
          if-no-files-found: error
""".trimStart()
    }
}
