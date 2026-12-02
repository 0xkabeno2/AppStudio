package com.cue.pocketappbuilder.core.noncoder

import com.cue.pocketappbuilder.core.model.ProjectTemplate
import com.cue.pocketappbuilder.core.templates.ProjectTemplateFactory

data class AppRecipe(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: String,
    val defaultPackageSuffix: String,
    val template: ProjectTemplate = ProjectTemplate.EMPTY_JAVA_XML,
)

object AppRecipeCatalog {

    val recipes: List<AppRecipe> = listOf(
        AppRecipe("notes", "Quick Notes", "Create, persist & clear personal notes", "Productivity", "quicknotes"),
        AppRecipe("habits", "Habit Tracker", "Daily streak counter with completion toggles", "Health", "habittracker"),
        AppRecipe("expense_split", "Expense Split", "Split restaurant bills & tips per person", "Finance", "expensesplit"),
        AppRecipe("pomodoro", "Focus Timer", "25-minute Pomodoro timer with start/reset", "Productivity", "focustimer"),
        AppRecipe("flashcards", "Flashcards", "Tap-to-flip study deck with progress counter", "Learning", "flashcards"),
        AppRecipe("shopping_list", "Shopping List", "Quick-add grocery items with checkoff", "Lifestyle", "shoppinglist"),
        AppRecipe("quiz_game", "Trivia Quiz", "Interactive multiple-choice score challenge", "Games", "triviaquiz"),
        AppRecipe("fitness_timer", "HIIT Interval Timer", "30s work / 15s rest workout timer", "Fitness", "hiittimer"),
        AppRecipe("countdown", "Event Countdown", "Track days remaining to upcoming milestones", "Lifestyle", "eventcountdown"),
        AppRecipe("unit_converter", "Unit Converter", "Live km/mi, C/F & kg/lb instant converter", "Utilities", "unitconverter"),
    )

    fun byId(id: String): AppRecipe = recipes.firstOrNull { it.id == id } ?: recipes.first()

    fun buildRecipeFiles(
        recipeId: String,
        appName: String,
        packageName: String,
        uiStyle: String = "material_you",
    ): Map<String, String> {
        val recipe = byId(recipeId)
        val base = ProjectTemplateFactory.buildFiles(
            template = ProjectTemplate.EMPTY_JAVA_XML,
            appName = appName,
            packageName = packageName,
            javaLevel = "1.8",
            uiStyle = uiStyle,
        ).toMutableMap()

        val pkgDir = packageName.replace('.', '/')
        val isMiuix = uiStyle == "miuix"
        val bgHex = if (isMiuix) "#F7F7F7" else "#F4F7FC"
        val cardHex = "#FFFFFF"
        val accentHex = if (isMiuix) "#0D84FF" else "#0284C7"
        val titleHex = "#0F172A"
        val subHex = "#475569"

        base["app/src/main/res/layout/activity_main.xml"] = buildRecipeLayoutXml(recipe, appName, bgHex, cardHex, accentHex, titleHex, subHex)
        base["app/src/main/java/$pkgDir/MainActivity.java"] = buildRecipeJavaActivity(recipe, packageName, appName)
        return ProjectTemplateFactory.withPreviewEntry(base, packageName)
    }

    private fun buildRecipeLayoutXml(
        recipe: AppRecipe,
        appName: String,
        bgHex: String,
        cardHex: String,
        accentHex: String,
        titleHex: String,
        subHex: String,
    ): String {
        val safeTitle = xmlEsc(appName)
        val safeSub = xmlEsc(recipe.subtitle)
        return when (recipe.id) {
            "notes", "shopping_list" -> """
                <?xml version="1.0" encoding="utf-8"?>
                <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                    android:layout_width="match_parent"
                    android:layout_height="match_parent"
                    android:orientation="vertical"
                    android:background="$bgHex"
                    android:padding="20dp">
                    <TextView
                        android:id="@+id/header_title"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:text="$safeTitle"
                        android:textSize="26sp"
                        android:textStyle="bold"
                        android:textColor="$titleHex" />
                    <TextView
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="4dp"
                        android:text="$safeSub"
                        android:textSize="14sp"
                        android:textColor="$subHex" />
                    <EditText
                        android:id="@+id/item_input"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="16dp"
                        android:background="$cardHex"
                        android:hint="Type a new entry..."
                        android:padding="14dp"
                        android:textColor="$titleHex" />
                    <LinearLayout
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="10dp"
                        android:orientation="horizontal">
                        <Button
                            android:id="@+id/add_item_btn"
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:backgroundTint="$accentHex"
                            android:text="Add Entry"
                            android:textColor="#FFFFFF" />
                        <Button
                            android:id="@+id/clear_items_btn"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:layout_marginStart="8dp"
                            android:text="Clear" />
                    </LinearLayout>
                    <ScrollView
                        android:layout_width="match_parent"
                        android:layout_height="0dp"
                        android:layout_weight="1"
                        android:layout_marginTop="14dp">
                        <TextView
                            android:id="@+id/items_list_text"
                            android:layout_width="match_parent"
                            android:layout_height="wrap_content"
                            android:background="$cardHex"
                            android:padding="16dp"
                            android:text="No entries yet."
                            android:textColor="$titleHex"
                            android:textSize="16sp" />
                    </ScrollView>
                </LinearLayout>
            """.trimIndent()

            "expense_split", "unit_converter" -> {
                val hint1 = if (recipe.id == "expense_split") "Total Bill Amount (e.g. 84.50)" else "Value in Kilometers / Celsius"
                val hint2 = if (recipe.id == "expense_split") "Number of People (e.g. 4)" else "Multiplier or Keep Blank"
                val btnText = if (recipe.id == "expense_split") "Calculate Share" else "Convert Units"
                """
                <?xml version="1.0" encoding="utf-8"?>
                <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                    android:layout_width="match_parent"
                    android:layout_height="match_parent"
                    android:orientation="vertical"
                    android:background="$bgHex"
                    android:padding="20dp">
                    <TextView
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:text="$safeTitle"
                        android:textSize="26sp"
                        android:textStyle="bold"
                        android:textColor="$titleHex" />
                    <TextView
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="4dp"
                        android:text="$safeSub"
                        android:textColor="$subHex" />
                    <EditText
                        android:id="@+id/input_primary"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="16dp"
                        android:background="$cardHex"
                        android:hint="$hint1"
                        android:inputType="numberDecimal"
                        android:padding="14dp"
                        android:textColor="$titleHex" />
                    <EditText
                        android:id="@+id/input_secondary"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="10dp"
                        android:background="$cardHex"
                        android:hint="$hint2"
                        android:inputType="numberDecimal"
                        android:padding="14dp"
                        android:textColor="$titleHex" />
                    <Button
                        android:id="@+id/action_btn"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="14dp"
                        android:backgroundTint="$accentHex"
                        android:text="$btnText"
                        android:textColor="#FFFFFF" />
                    <TextView
                        android:id="@+id/result_text"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="16dp"
                        android:background="$cardHex"
                        android:padding="18dp"
                        android:text="Enter numbers above and tap $btnText."
                        android:textColor="$titleHex"
                        android:textSize="18sp"
                        android:textStyle="bold" />
                </LinearLayout>
                """.trimIndent()
            }

            else -> """
                <?xml version="1.0" encoding="utf-8"?>
                <LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
                    android:layout_width="match_parent"
                    android:layout_height="match_parent"
                    android:orientation="vertical"
                    android:gravity="center_horizontal"
                    android:background="$bgHex"
                    android:padding="24dp">
                    <TextView
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:text="$safeTitle"
                        android:textSize="26sp"
                        android:textStyle="bold"
                        android:textColor="$titleHex" />
                    <TextView
                        android:id="@+id/status_subtitle"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="6dp"
                        android:text="$safeSub"
                        android:textColor="$subHex" />
                    <TextView
                        android:id="@+id/display_text"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="24dp"
                        android:background="$cardHex"
                        android:gravity="center"
                        android:padding="28dp"
                        android:text="Ready"
                        android:textColor="$titleHex"
                        android:textSize="28sp"
                        android:textStyle="bold" />
                    <Button
                        android:id="@+id/primary_btn"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="18dp"
                        android:backgroundTint="$accentHex"
                        android:text="Start / Next"
                        android:textColor="#FFFFFF" />
                    <Button
                        android:id="@+id/secondary_btn"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:layout_marginTop="8dp"
                        android:text="Reset" />
                </LinearLayout>
            """.trimIndent()
        }
    }

    private fun buildRecipeJavaActivity(recipe: AppRecipe, packageName: String, appName: String): String {
        return when (recipe.id) {
            "notes", "shopping_list" -> """
                package $packageName;

                import android.app.Activity;
                import android.content.SharedPreferences;
                import android.os.Bundle;
                import android.widget.Button;
                import android.widget.EditText;
                import android.widget.TextView;

                public class MainActivity extends Activity {
                    private static final String PREFS = "recipe_items_prefs";
                    private static final String KEY_ITEMS = "saved_items";

                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                        EditText input = findViewById(R.id.item_input);
                        TextView listView = findViewById(R.id.items_list_text);
                        Button addBtn = findViewById(R.id.add_item_btn);
                        Button clearBtn = findViewById(R.id.clear_items_btn);

                        String initial = prefs.getString(KEY_ITEMS, "");
                        listView.setText(initial.isEmpty() ? "No entries yet." : initial);

                        addBtn.setOnClickListener(v -> {
                            String entry = input.getText().toString().trim();
                            if (!entry.isEmpty()) {
                                String cur = prefs.getString(KEY_ITEMS, "");
                                String updated = cur.isEmpty() ? "• " + entry : "• " + entry + "\n" + cur;
                                prefs.edit().putString(KEY_ITEMS, updated).apply();
                                listView.setText(updated);
                                input.setText("");
                            }
                        });

                        clearBtn.setOnClickListener(v -> {
                            prefs.edit().remove(KEY_ITEMS).apply();
                            listView.setText("No entries yet.");
                        });
                    }
                }
            """.trimIndent()

            "expense_split" -> """
                package $packageName;

                import android.app.Activity;
                import android.os.Bundle;
                import android.widget.Button;
                import android.widget.EditText;
                import android.widget.TextView;
                import java.util.Locale;

                public class MainActivity extends Activity {
                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                        EditText totalInput = findViewById(R.id.input_primary);
                        EditText peopleInput = findViewById(R.id.input_secondary);
                        TextView result = findViewById(R.id.result_text);
                        Button calcBtn = findViewById(R.id.action_btn);

                        calcBtn.setOnClickListener(v -> {
                            try {
                                double bill = Double.parseDouble(totalInput.getText().toString().trim());
                                int people = Math.max(1, (int) Math.round(Double.parseDouble(peopleInput.getText().toString().trim())));
                                double share = bill / people;
                                result.setText(String.format(Locale.US, "Each person pays: $%.2f\n(%d people)", share, people));
                            } catch (Exception e) {
                                result.setText("Enter valid bill total & people count.");
                            }
                        });
                    }
                }
            """.trimIndent()

            "unit_converter" -> """
                package $packageName;

                import android.app.Activity;
                import android.os.Bundle;
                import android.widget.Button;
                import android.widget.EditText;
                import android.widget.TextView;
                import java.util.Locale;

                public class MainActivity extends Activity {
                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                        EditText valInput = findViewById(R.id.input_primary);
                        TextView result = findViewById(R.id.result_text);
                        Button btn = findViewById(R.id.action_btn);

                        btn.setOnClickListener(v -> {
                            try {
                                double x = Double.parseDouble(valInput.getText().toString().trim());
                                double miles = x * 0.621371;
                                double fahr = (x * 9.0 / 5.0) + 32.0;
                                double lbs = x * 2.20462;
                                result.setText(String.format(Locale.US,
                                    "%.2f km = %.2f mi\n%.1f °C = %.1f °F\n%.2f kg = %.2f lb",
                                    x, miles, x, fahr, x, lbs));
                            } catch (Exception e) {
                                result.setText("Enter a valid numeric value.");
                            }
                        });
                    }
                }
            """.trimIndent()

            "pomodoro", "fitness_timer" -> {
                val seconds = if (recipe.id == "pomodoro") 1500L else 30L
                """
                package $packageName;

                import android.app.Activity;
                import android.os.Bundle;
                import android.os.CountDownTimer;
                import android.widget.Button;
                import android.widget.TextView;
                import java.util.Locale;

                public class MainActivity extends Activity {
                    private CountDownTimer timer;
                    private long remainingSec = ${seconds}L;

                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                        TextView display = findViewById(R.id.display_text);
                        Button startBtn = findViewById(R.id.primary_btn);
                        Button resetBtn = findViewById(R.id.secondary_btn);
                        updateLabel(display);

                        startBtn.setOnClickListener(v -> {
                            if (timer != null) timer.cancel();
                            timer = new CountDownTimer(remainingSec * 1000L, 1000L) {
                                @Override public void onTick(long ms) {
                                    remainingSec = ms / 1000L;
                                    updateLabel(display);
                                }
                                @Override public void onFinish() {
                                    remainingSec = 0;
                                    display.setText("Done!");
                                }
                            }.start();
                        });

                        resetBtn.setOnClickListener(v -> {
                            if (timer != null) timer.cancel();
                            remainingSec = ${seconds}L;
                            updateLabel(display);
                        });
                    }

                    private void updateLabel(TextView tv) {
                        long m = remainingSec / 60;
                        long s = remainingSec % 60;
                        tv.setText(String.format(Locale.US, "%02d:%02d", m, s));
                    }

                    @Override
                    protected void onDestroy() {
                        if (timer != null) timer.cancel();
                        super.onDestroy();
                    }
                }
                """.trimIndent()
            }

            "flashcards", "quiz_game" -> """
                package $packageName;

                import android.app.Activity;
                import android.os.Bundle;
                import android.widget.Button;
                import android.widget.TextView;

                public class MainActivity extends Activity {
                    private int idx = 0;
                    private boolean revealed = false;
                    private final String[][] cards = {
                        {"Android UI Thread?", "Main Looper updates Views & Compose"},
                        {"APK Archive Signer?", "apksig v2 + v3 scheme"},
                        {"Zero-perm Media Picker?", "ActivityResultContracts.PickVisualMedia"}
                    };

                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                        TextView display = findViewById(R.id.display_text);
                        Button nextBtn = findViewById(R.id.primary_btn);
                        Button flipBtn = findViewById(R.id.secondary_btn);
                        flipBtn.setText("Flip / Answer");
                        nextBtn.setText("Next Card");
                        display.setText(cards[idx][0]);

                        flipBtn.setOnClickListener(v -> {
                            revealed = !revealed;
                            display.setText(cards[idx][revealed ? 1 : 0]);
                        });

                        nextBtn.setOnClickListener(v -> {
                            idx = (idx + 1) % cards.length;
                            revealed = false;
                            display.setText(cards[idx][0]);
                        });
                    }
                }
            """.trimIndent()

            else -> { // habits, countdown
                val prefKey = "streak_count"
                """
                package $packageName;

                import android.app.Activity;
                import android.content.SharedPreferences;
                import android.os.Bundle;
                import android.widget.Button;
                import android.widget.TextView;

                public class MainActivity extends Activity {
                    private int count = 0;

                    @Override
                    protected void onCreate(Bundle savedInstanceState) {
                        super.onCreate(savedInstanceState);
                        setContentView(R.layout.activity_main);
                        SharedPreferences prefs = getSharedPreferences("pab_recipe", MODE_PRIVATE);
                        count = prefs.getInt("$prefKey", 0);
                        TextView display = findViewById(R.id.display_text);
                        Button addBtn = findViewById(R.id.primary_btn);
                        Button resetBtn = findViewById(R.id.secondary_btn);
                        addBtn.setText("${if (recipe.id == "countdown") "+1 Day Milestone" else "Complete Today (+1)"}");
                        display.setText(String.valueOf(count));

                        addBtn.setOnClickListener(v -> {
                            count++;
                            prefs.edit().putInt("$prefKey", count).apply();
                            display.setText(String.valueOf(count));
                        });

                        resetBtn.setOnClickListener(v -> {
                            count = 0;
                            prefs.edit().putInt("$prefKey", 0).apply();
                            display.setText("0");
                        });
                    }
                }
                """.trimIndent()
            }
        }
    }

    private fun xmlEsc(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
