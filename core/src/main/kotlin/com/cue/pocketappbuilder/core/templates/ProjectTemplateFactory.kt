package com.cue.pocketappbuilder.core.templates

import com.cue.pocketappbuilder.core.model.PabConfig
import com.cue.pocketappbuilder.core.model.ProjectTemplate

object ProjectTemplateFactory {

    fun buildFiles(
        template: ProjectTemplate,
        appName: String,
        packageName: String,
        javaLevel: String,
        uiStyle: String = "material_you",
    ): Map<String, String> {
        val pkgPath = packageName.replace('.', '/')
        val gradleJava = when (javaLevel) {
            "11" -> "JavaVersion.VERSION_11"
            "10" -> "JavaVersion.VERSION_1_10"
            "9" -> "JavaVersion.VERSION_1_9"
            else -> "JavaVersion.VERSION_1_8"
        }

        val composeDeps = if (template == ProjectTemplate.COMPOSE_KOTLIN) {
            listOf(
                "androidx.activity:activity-compose:1.9.3",
                "androidx.compose.runtime:runtime:1.7.6",
                "androidx.compose.ui:ui:1.7.6",
                "androidx.compose.foundation:foundation:1.7.6",
                "androidx.compose.material3:material3:1.3.1",
            )
        } else {
            emptyList()
        }

        val isCompose = template == ProjectTemplate.COMPOSE_KOTLIN
        val isMiuixStyle = uiStyle.equals("miuix", ignoreCase = true)

        val pab = PabConfig(
            appName = appName,
            packageName = packageName,
            minSdk = 26,
            targetSdk = 35,
            versionCode = 1,
            versionName = "1.0",
            javaLevel = javaLevel,
            language = template.language.id,
            deps = composeDeps,
            enableCompose = isCompose,
            uiStyle = if (isMiuixStyle) "miuix" else "material_you",
        )

        val primaryColor = if (isMiuixStyle) "#0D84FF" else "#6D28D9"
        val primaryDark = if (isMiuixStyle) "#0062CC" else "#4C1D95"
        val accentColor = if (isMiuixStyle) "#3B9BFF" else "#8B5CF6"
        val surfaceBg = if (isMiuixStyle) "#F7F7F7" else "#FAF8FF"
        val titleInk = if (isMiuixStyle) "#111827" else "#1E1B4B"

        val base = linkedMapOf(
            "pab.json" to pab.toJson(),
            "settings.gradle.kts" to """
                rootProject.name = "${appName.replace("\"", "")}"
                include(":app")
            """.trimIndent(),
            "build.gradle.kts" to """
                plugins {
                    id("com.android.application") version "8.7.3" apply false
                }
            """.trimIndent(),
            "app/build.gradle.kts" to buildString {
                appendLine("plugins {")
                appendLine("""    id("com.android.application")""")
                if (isCompose) {
                    appendLine("""    id("org.jetbrains.kotlin.plugin.compose") version "2.4.0"""")
                }
                appendLine("}")
                appendLine()
                appendLine("android {")
                appendLine("""    namespace = "$packageName"""")
                appendLine("    compileSdk = 36")
                appendLine()
                appendLine("    defaultConfig {")
                appendLine("""        applicationId = "$packageName"""")
                appendLine("        minSdk = 26")
                appendLine("        targetSdk = 35")
                appendLine("        versionCode = 1")
                appendLine("""        versionName = "1.0"""")
                appendLine("    }")
                appendLine()
                appendLine("    compileOptions {")
                appendLine("        sourceCompatibility = $gradleJava")
                appendLine("        targetCompatibility = $gradleJava")
                appendLine("    }")
                if (isCompose) {
                    appendLine("    buildFeatures {")
                    appendLine("        compose = true")
                    appendLine("    }")
                }
                appendLine("}")
                appendLine()
                appendLine("dependencies {")
                composeDeps.forEach { dep ->
                    appendLine("""    implementation("$dep")""")
                }
                append("}")
            },
            "gradle/libs.versions.toml" to buildString {
                appendLine("[versions]")
                appendLine("""agp = "8.7.3"""")
                appendLine("""kotlin = "2.4.0"""")
                appendLine()
                appendLine("[libraries]")
                composeDeps.forEachIndexed { i, d ->
                    val (g, a, v) = d.split(':')
                    appendLine("""dep-$i = { group = "$g", name = "$a", version = "$v" }""")
                }
            },
            "app/proguard-rules.pro" to """
                # Add project-specific R8/ProGuard rules here.
                -keepclassmembers class * extends android.app.Activity {
                    public void *(android.view.View);
                }
            """.trimIndent(),
            "app/src/main/AndroidManifest.xml" to """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    package="$packageName">

                    <application
                        android:allowBackup="false"
                        android:icon="@drawable/ic_launcher"
                        android:label="@string/app_name"
                        android:theme="@style/AppTheme">
                        <activity
                            android:name=".MainActivity"
                            android:exported="true">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
            """.trimIndent(),
            "app/src/main/res/values/strings.xml" to """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <string name="app_name">${escapeXml(appName)}</string>
                    <string name="welcome_subtitle">Built on-device with Pocket App Studio</string>
                </resources>
            """.trimIndent(),
            "app/src/main/res/values/themes.xml" to """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <style name="AppTheme" parent="android:Theme.Material.Light.NoActionBar">
                        <item name="android:colorPrimary">$primaryColor</item>
                        <item name="android:colorPrimaryDark">$primaryDark</item>
                        <item name="android:colorAccent">$accentColor</item>
                        <item name="android:windowBackground">$surfaceBg</item>
                    </style>
                </resources>
            """.trimIndent(),
            "app/src/main/res/values-v31/themes.xml" to if (isMiuixStyle) {
                """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <style name="AppTheme" parent="android:Theme.DeviceDefault.Light.NoActionBar">
                        <item name="android:colorPrimary">#0D84FF</item>
                        <item name="android:colorAccent">#3B9BFF</item>
                        <item name="android:windowBackground">#F7F7F7</item>
                        <item name="android:windowSplashScreenBackground">#F7F7F7</item>
                    </style>
                </resources>
                """.trimIndent()
            } else {
                """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <style name="AppTheme" parent="android:Theme.Material.Light.NoActionBar">
                        <item name="android:colorPrimary">@android:color/system_accent1_600</item>
                        <item name="android:colorPrimaryDark">@android:color/system_accent1_800</item>
                        <item name="android:colorAccent">@android:color/system_accent2_500</item>
                        <item name="android:windowBackground">@android:color/system_neutral1_10</item>
                        <item name="android:windowSplashScreenBackground">@android:color/system_neutral1_10</item>
                    </style>
                </resources>
                """.trimIndent()
            },
            "app/src/main/res/drawable/ic_launcher.xml" to """
                <?xml version="1.0" encoding="utf-8"?>
                <vector xmlns:android="http://schemas.android.com/apk/res/android"
                    android:width="108dp"
                    android:height="108dp"
                    android:viewportWidth="108"
                    android:viewportHeight="108">
                    <path
                        android:fillColor="$primaryDark"
                        android:pathData="M0,0h108v108h-108z" />
                    <path
                        android:fillColor="$accentColor"
                        android:pathData="M54,14A40,40 0 1,0 54,94A40,40 0 1,0 54,14Z" />
                    <path
                        android:fillColor="$primaryColor"
                        android:pathData="M54,22A32,32 0 1,0 54,86A32,32 0 1,0 54,22Z" />
                    <path
                        android:fillColor="#FFFFFF"
                        android:pathData="M43,42L31,54L43,66L46,63L37,54L46,45ZM65,42L62,45L71,54L62,63L65,66L77,54ZM56,39L49,69L53,69L60,39Z" />
                </vector>
            """.trimIndent(),
        )

        when (template) {
            ProjectTemplate.EMPTY_JAVA_XML -> {
                base["app/src/main/res/layout/activity_main.xml"] = """
                    <?xml version="1.0" encoding="utf-8"?>
                    <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                        android:layout_width="match_parent"
                        android:layout_height="match_parent"
                        android:gravity="center"
                        android:orientation="vertical"
                        android:padding="24dp"
                        android:background="$surfaceBg">

                        <TextView
                            android:id="@+id/titleText"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:text="@string/app_name"
                            android:textColor="$titleInk"
                            android:textSize="26sp"
                            android:textStyle="bold" />

                        <TextView
                            android:id="@+id/statusText"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginTop="12dp"
                            android:text="@string/welcome_subtitle"
                            android:textColor="$primaryDark"
                            android:textSize="15sp" />

                        <Button
                            android:id="@+id/actionButton"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginTop="24dp"
                            android:text="Tap Counter: 0" />
                    </LinearLayout>
                """.trimIndent()
                base["app/src/main/java/$pkgPath/MainActivity.java"] = """
                    package $packageName;

                    import android.app.Activity;
                    import android.os.Bundle;
                    import android.widget.Button;
                    import android.widget.TextView;

                    public class MainActivity extends Activity {
                        private int count = 0;

                        @Override
                        protected void onCreate(Bundle savedInstanceState) {
                            super.onCreate(savedInstanceState);
                            setContentView(R.layout.activity_main);

                            final TextView statusText = findViewById(R.id.statusText);
                            final Button actionButton = findViewById(R.id.actionButton);
                            actionButton.setOnClickListener(v -> {
                                count++;
                                actionButton.setText("Tap Counter: " + count);
                                statusText.setText("Running natively on Android (" + count + ")");
                            });
                        }
                    }
                """.trimIndent()
            }

            ProjectTemplate.WEBVIEW_JAVA -> {
                base["app/src/main/assets/index.html"] = """
                    <!DOCTYPE html>
                    <html lang="en">
                    <head>
                        <meta charset="utf-8" />
                        <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                        <title>${escapeXml(appName)}</title>
                        <style>
                            body {
                                font-family: sans-serif;
                                margin: 0;
                                padding: 32px 20px;
                                background: $surfaceBg;
                                color: $titleInk;
                            }
                            .card {
                                background: #FFFFFF;
                                border-radius: ${if (isMiuixStyle) "18px" else "24px"};
                                padding: 24px;
                                box-shadow: 0 6px 20px rgba(15, 23, 42, 0.08);
                            }
                            h1 { margin-top: 0; color: $primaryColor; }
                            .badge {
                                display: inline-block;
                                background: ${if (isMiuixStyle) "#E8F3FF" else "#EDE9FE"};
                                color: $primaryDark;
                                padding: 6px 12px;
                                border-radius: 999px;
                                font-size: 12px;
                                font-weight: bold;
                            }
                        </style>
                    </head>
                    <body>
                        <div class="card">
                            <span class="badge">Local Asset • JS Off by Default</span>
                            <h1>${escapeXml(appName)}</h1>
                            <p>Edit <code>app/src/main/assets/index.html</code> to customize this local WebView app.</p>
                        </div>
                    </body>
                    </html>
                """.trimIndent()
                base["app/src/main/java/$pkgPath/MainActivity.java"] = """
                    package $packageName;

                    import android.app.Activity;
                    import android.os.Bundle;
                    import android.webkit.WebSettings;
                    import android.webkit.WebView;
                    import android.webkit.WebViewClient;

                    public class MainActivity extends Activity {
                        @Override
                        protected void onCreate(Bundle savedInstanceState) {
                            super.onCreate(savedInstanceState);
                            WebView webView = new WebView(this);
                            WebSettings settings = webView.getSettings();
                            settings.setJavaScriptEnabled(false);
                            settings.setAllowFileAccess(true);
                            webView.setWebViewClient(new WebViewClient());
                            webView.loadUrl("file:///android_asset/index.html");
                            setContentView(webView);
                        }
                    }
                """.trimIndent()
            }

            ProjectTemplate.CANVAS_GAME_JAVA -> {
                base["app/src/main/java/$pkgPath/GameView.java"] = """
                    package $packageName;

                    import android.content.Context;
                    import android.graphics.Canvas;
                    import android.graphics.Color;
                    import android.graphics.Paint;
                    import android.view.MotionEvent;
                    import android.view.View;

                    public class GameView extends View {
                        private final Paint bgPaint = new Paint();
                        private final Paint ballPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        private final Paint paddlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

                        private float ballX = 240f;
                        private float ballY = 240f;
                        private float vx = 9f;
                        private float vy = 11f;
                        private float paddleX = 320f;
                        private int score = 0;

                        public GameView(Context context) {
                            super(context);
                            bgPaint.setColor(Color.parseColor("#18122B"));
                            ballPaint.setColor(Color.parseColor("$accentColor"));
                            paddlePaint.setColor(Color.parseColor("$primaryColor"));
                            textPaint.setColor(Color.WHITE);
                            textPaint.setTextSize(48f);
                        }

                        @Override
                        protected void onDraw(Canvas canvas) {
                            super.onDraw(canvas);
                            int w = getWidth();
                            int h = getHeight();
                            canvas.drawRect(0, 0, w, h, bgPaint);

                            ballX += vx;
                            ballY += vy;
                            float r = 26f;
                            if (ballX < r || ballX > w - r) vx = -vx;
                            if (ballY < r) vy = Math.abs(vy);

                            float paddleW = Math.min(260f, w * 0.35f);
                            float paddleTop = h - 140f;
                            if (ballY + r >= paddleTop && ballY - r <= paddleTop + 28f
                                    && ballX >= paddleX - paddleW / 2f
                                    && ballX <= paddleX + paddleW / 2f
                                    && vy > 0) {
                                vy = -Math.abs(vy);
                                score++;
                            } else if (ballY > h + r) {
                                ballX = w / 2f;
                                ballY = h / 3f;
                                score = 0;
                            }

                            canvas.drawCircle(ballX, ballY, r, ballPaint);
                            canvas.drawRoundRect(
                                    paddleX - paddleW / 2f,
                                    paddleTop,
                                    paddleX + paddleW / 2f,
                                    paddleTop + 28f,
                                    14f, 14f,
                                    paddlePaint
                            );
                            canvas.drawText("Score: " + score, 40f, 96f, textPaint);
                            postInvalidateOnAnimation();
                        }

                        @Override
                        public boolean onTouchEvent(MotionEvent event) {
                            paddleX = event.getX();
                            return true;
                        }
                    }
                """.trimIndent()
                base["app/src/main/java/$pkgPath/MainActivity.java"] = """
                    package $packageName;

                    import android.app.Activity;
                    import android.os.Bundle;

                    public class MainActivity extends Activity {
                        @Override
                        protected void onCreate(Bundle savedInstanceState) {
                            super.onCreate(savedInstanceState);
                            setContentView(new GameView(this));
                        }
                    }
                """.trimIndent()
            }

            ProjectTemplate.KOTLIN_EXPERIMENTAL -> {
                base["app/src/main/res/layout/activity_main.xml"] = """
                    <?xml version="1.0" encoding="utf-8"?>
                    <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                        android:layout_width="match_parent"
                        android:layout_height="match_parent"
                        android:gravity="center"
                        android:orientation="vertical"
                        android:padding="24dp"
                        android:background="$surfaceBg">

                        <TextView
                            android:id="@+id/kotlinTitle"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:text="@string/app_name"
                            android:textColor="$titleInk"
                            android:textSize="24sp"
                            android:textStyle="bold" />

                        <TextView
                            android:id="@+id/kotlinInfo"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginTop="10dp"
                            android:text="Kotlin Activity (XML views)"
                            android:textColor="$primaryDark"
                            android:textSize="15sp" />

                        <Button
                            android:id="@+id/kotlinButton"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginTop="20dp"
                            android:text="Tap Counter: 0" />
                    </LinearLayout>
                """.trimIndent()
                base["app/src/main/java/$pkgPath/MainActivity.kt"] = """
                    package $packageName

                    import android.app.Activity
                    import android.os.Bundle
                    import android.widget.Button
                    import android.widget.TextView

                    class MainActivity : Activity() {
                        private var count = 0

                        override fun onCreate(savedInstanceState: Bundle?) {
                            super.onCreate(savedInstanceState)
                            setContentView(R.layout.activity_main)
                            val info = findViewById<TextView>(R.id.kotlinInfo)
                            val btn = findViewById<Button>(R.id.kotlinButton)
                            info.text = "Compiled with Kotlin 2.4.0 on device!"
                            btn.setOnClickListener {
                                count++
                                btn.text = "Tap Counter: ${'$'}count"
                            }
                        }
                    }
                """.trimIndent()
            }

            ProjectTemplate.COMPOSE_KOTLIN -> {
                base["app/src/main/java/$pkgPath/MainActivity.kt"] = """
                    package $packageName

                    import android.os.Bundle
                    import androidx.activity.ComponentActivity
                    import androidx.activity.compose.setContent
                    import androidx.compose.foundation.layout.Arrangement
                    import androidx.compose.foundation.layout.Column
                    import androidx.compose.foundation.layout.fillMaxSize
                    import androidx.compose.foundation.layout.padding
                    import androidx.compose.material3.Button
                    import androidx.compose.material3.MaterialTheme
                    import androidx.compose.material3.Surface
                    import androidx.compose.material3.Text
                    import androidx.compose.runtime.Composable
                    import androidx.compose.runtime.getValue
                    import androidx.compose.runtime.mutableIntStateOf
                    import androidx.compose.runtime.remember
                    import androidx.compose.runtime.setValue
                    import androidx.compose.ui.Alignment
                    import androidx.compose.ui.Modifier
                    import androidx.compose.ui.unit.dp

                    class MainActivity : ComponentActivity() {
                        override fun onCreate(savedInstanceState: Bundle?) {
                            super.onCreate(savedInstanceState)
                            setContent {
                                MaterialTheme {
                                    Surface(modifier = Modifier.fillMaxSize()) {
                                        CounterScreen(appTitle = "${appName.replace("\"", "")}")
                                    }
                                }
                            }
                        }
                    }

                    @Composable
                    fun CounterScreen(appTitle: String) {
                        var count by remember { mutableIntStateOf(0) }
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        ) {
                            Text(text = appTitle, style = MaterialTheme.typography.headlineMedium)
                            Text(text = "Jetpack Compose compiled on device", style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = { count++ }) {
                                Text("Count: ${'$'}count")
                            }
                        }
                    }
                """.trimIndent()
                base["app/src/main/java/$pkgPath/PocketPreviewEntry.kt"] = """
                    package $packageName

                    import android.content.Context
                    import android.view.View
                    import androidx.compose.foundation.layout.fillMaxSize
                    import androidx.compose.material3.MaterialTheme
                    import androidx.compose.material3.Surface
                    import androidx.compose.ui.Modifier
                    import androidx.compose.ui.platform.ComposeView

                    /** Used by Pocket App Studio's live preview only. */
                    class PocketPreviewEntry {
                        fun createView(context: Context): View = ComposeView(context).apply {
                            setContent {
                                MaterialTheme {
                                    Surface(modifier = Modifier.fillMaxSize()) {
                                        CounterScreen(appTitle = "${appName.replace("\"", "")}")
                                    }
                                }
                            }
                        }
                    }
                """.trimIndent()
            }
        }
        return withPreviewEntry(base, packageName)
    }

    /** Theme resources for [uiStyle]; written into an existing project when its style is switched (pab.json uiStyle). */
    fun styleResources(appName: String, packageName: String, uiStyle: String): Map<String, String> =
        buildFiles(ProjectTemplate.EMPTY_JAVA_XML, appName, packageName, "1.8", uiStyle)
            .filterKeys { it.startsWith("app/src/main/res/values") && (it.endsWith("themes.xml") || it.endsWith("colors.xml")) }

    /**
     * Adds `<pkg>.PocketPreviewEntry` for Java + XML projects so the live Starter preview can inflate
     * activity_main without launching the app (handoff task 3).
     */
    fun withPreviewEntry(files: Map<String, String>, packageName: String): Map<String, String> {
        val pkgPath = packageName.replace('.', '/')
        val entryPath = "app/src/main/java/$pkgPath/PocketPreviewEntry.java"
        if (entryPath in files) return files
        if ("app/src/main/java/$pkgPath/MainActivity.java" !in files) return files
        if ("app/src/main/res/layout/activity_main.xml" !in files) return files
        val out = LinkedHashMap(files)
        out[entryPath] = """
            package $packageName;

            import android.content.Context;
            import android.view.LayoutInflater;
            import android.view.View;

            /** Used by Pocket App Studio's live preview only. */
            public class PocketPreviewEntry {
                public View createView(Context context) {
                    return LayoutInflater.from(context).inflate(R.layout.activity_main, null, false);
                }
            }
        """.trimIndent()
        return out
    }

    private fun escapeXml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
}
