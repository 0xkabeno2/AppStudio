package com.cue.pocketappbuilder.core.noncoder

import java.io.File

data class FeatureBlockDef(
    val id: String,
    val title: String,
    val description: String,
    val helperClassName: String,
    val requiredPermission: String? = null,
)

object FeatureBlocksCatalog {

    val blocks: List<FeatureBlockDef> = listOf(
        FeatureBlockDef(
            id = "dark_mode_toggle",
            title = "Dark Mode Helper",
            description = "Adds NightModeHelper to toggle system/app dark appearance.",
            helperClassName = "NightModeHelper",
        ),
        FeatureBlockDef(
            id = "local_storage",
            title = "Local Data Helper",
            description = "Adds LocalStorageHelper using SharedPreferences JSON persistence.",
            helperClassName = "LocalStorageHelper",
        ),
        FeatureBlockDef(
            id = "share_sheet",
            title = "Share Sheet Intent",
            description = "Adds ShareSheetHelper to share text/results with other apps.",
            helperClassName = "ShareSheetHelper",
        ),
        FeatureBlockDef(
            id = "notifications",
            title = "Reminder Notification",
            description = "Adds ReminderNotificationHelper + POST_NOTIFICATIONS permission.",
            helperClassName = "ReminderNotificationHelper",
            requiredPermission = "android.permission.POST_NOTIFICATIONS",
        ),
        FeatureBlockDef(
            id = "search_filter",
            title = "List Search Filter",
            description = "Adds ListFilterHelper for fast case-insensitive list filtering.",
            helperClassName = "ListFilterHelper",
        ),
        FeatureBlockDef(
            id = "haptics",
            title = "Haptic Feedback",
            description = "Adds HapticHelper + VIBRATE permission for tactile button taps.",
            helperClassName = "HapticHelper",
            requiredPermission = "android.permission.VIBRATE",
        ),
    )

    fun applyFeatureBlock(
        projectRoot: File,
        packageName: String,
        language: String,
        blockId: String,
    ): String {
        val block = blocks.firstOrNull { it.id == blockId }
            ?: error("Unknown feature block: $blockId")
        val pkgDir = packageName.replace('.', '/')
        val isKotlin = language.equals("kotlin", ignoreCase = true)
        val ext = if (isKotlin) "kt" else "java"
        val outFile = File(projectRoot, "app/src/main/java/$pkgDir/${block.helperClassName}.$ext")
        outFile.parentFile?.mkdirs()
        outFile.writeText(generateHelperSource(block.id, packageName, isKotlin))

        if (block.requiredPermission != null) {
            addPermissionIfMissing(File(projectRoot, "app/src/main/AndroidManifest.xml"), block.requiredPermission)
        }
        return "app/src/main/java/$pkgDir/${block.helperClassName}.$ext"
    }

    private fun addPermissionIfMissing(manifestFile: File, permission: String) {
        if (!manifestFile.exists()) return
        val xml = manifestFile.readText()
        if (xml.contains(permission)) return
        val updated = xml.replaceFirst(
            "<application",
            "    <uses-permission android:name=\"$permission\" />\n\n    <application",
        )
        manifestFile.writeText(updated)
    }

    private fun generateHelperSource(id: String, pkg: String, kotlin: Boolean): String = when (id) {
        "dark_mode_toggle" -> if (kotlin) {
            """
            package $pkg

            import android.app.Activity
            import android.content.Context
            import android.content.res.Configuration

            object NightModeHelper {
                fun isDarkMode(context: Context): Boolean {
                    val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    return uiMode == Configuration.UI_MODE_NIGHT_YES
                }
                fun savePreference(activity: Activity, enabled: Boolean) {
                    activity.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("dark_mode", enabled).apply()
                }
            }
            """.trimIndent()
        } else {
            """
            package $pkg;

            import android.app.Activity;
            import android.content.Context;
            import android.content.res.Configuration;

            public final class NightModeHelper {
                private NightModeHelper() {}
                public static boolean isDarkMode(Context context) {
                    int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                    return mode == Configuration.UI_MODE_NIGHT_YES;
                }
                public static void savePreference(Activity activity, boolean enabled) {
                    activity.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("dark_mode", enabled).apply();
                }
            }
            """.trimIndent()
        }

        "local_storage" -> if (kotlin) {
            """
            package $pkg

            import android.content.Context

            object LocalStorageHelper {
                fun putString(context: Context, key: String, value: String) {
                    context.getSharedPreferences("app_storage", Context.MODE_PRIVATE).edit().putString(key, value).apply()
                }
                fun getString(context: Context, key: String, fallback: String = ""): String =
                    context.getSharedPreferences("app_storage", Context.MODE_PRIVATE).getString(key, fallback) ?: fallback
            }
            """.trimIndent()
        } else {
            """
            package $pkg;

            import android.content.Context;

            public final class LocalStorageHelper {
                private LocalStorageHelper() {}
                public static void putString(Context context, String key, String value) {
                    context.getSharedPreferences("app_storage", Context.MODE_PRIVATE).edit().putString(key, value).apply();
                }
                public static String getString(Context context, String key, String fallback) {
                    return context.getSharedPreferences("app_storage", Context.MODE_PRIVATE).getString(key, fallback);
                }
            }
            """.trimIndent()
        }

        "share_sheet" -> if (kotlin) {
            """
            package $pkg

            import android.content.Context
            import android.content.Intent

            object ShareSheetHelper {
                fun shareText(context: Context, title: String, text: String) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, title))
                }
            }
            """.trimIndent()
        } else {
            """
            package $pkg;

            import android.content.Context;
            import android.content.Intent;

            public final class ShareSheetHelper {
                private ShareSheetHelper() {}
                public static void shareText(Context context, String title, String text) {
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("text/plain");
                    intent.putExtra(Intent.EXTRA_TEXT, text);
                    context.startActivity(Intent.createChooser(intent, title));
                }
            }
            """.trimIndent()
        }

        "notifications" -> if (kotlin) {
            """
            package $pkg

            import android.app.NotificationChannel
            import android.app.NotificationManager
            import android.content.Context
            import android.os.Build

            object ReminderNotificationHelper {
                fun ensureChannel(context: Context, channelId: String = "reminders", name: String = "Reminders") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val nm = context.getSystemService(NotificationManager::class.java) ?: return
                        nm.createNotificationChannel(NotificationChannel(channelId, name, NotificationManager.IMPORTANCE_DEFAULT))
                    }
                }
            }
            """.trimIndent()
        } else {
            """
            package $pkg;

            import android.app.NotificationChannel;
            import android.app.NotificationManager;
            import android.content.Context;
            import android.os.Build;

            public final class ReminderNotificationHelper {
                private ReminderNotificationHelper() {}
                public static void ensureChannel(Context context, String channelId, String name) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        NotificationManager nm = context.getSystemService(NotificationManager.class);
                        if (nm != null) {
                            nm.createNotificationChannel(new NotificationChannel(channelId, name, NotificationManager.IMPORTANCE_DEFAULT));
                        }
                    }
                }
            }
            """.trimIndent()
        }

        "search_filter" -> if (kotlin) {
            """
            package $pkg

            object ListFilterHelper {
                fun filter(items: List<String>, query: String): List<String> {
                    val q = query.trim().lowercase()
                    return if (q.isEmpty()) items else items.filter { it.lowercase().contains(q) }
                }
            }
            """.trimIndent()
        } else {
            """
            package $pkg;

            import java.util.ArrayList;
            import java.util.List;
            import java.util.Locale;

            public final class ListFilterHelper {
                private ListFilterHelper() {}
                public static List<String> filter(List<String> items, String query) {
                    String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
                    if (q.isEmpty()) return items;
                    List<String> out = new ArrayList<>();
                    for (String item : items) {
                        if (item != null && item.toLowerCase(Locale.ROOT).contains(q)) out.add(item);
                    }
                    return out;
                }
            }
            """.trimIndent()
        }

        else -> if (kotlin) {
            """
            package $pkg

            import android.view.HapticFeedbackConstants
            import android.view.View

            object HapticHelper {
                fun click(view: View) {
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
            }
            """.trimIndent()
        } else {
            """
            package $pkg;

            import android.view.HapticFeedbackConstants;
            import android.view.View;

            public final class HapticHelper {
                private HapticHelper() {}
                public static void click(View view) {
                    if (view != null) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    }
                }
            }
            """.trimIndent()
        }
    }
}
