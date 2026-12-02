package com.cue.pocketappbuilder.buildtools

import com.android.tools.r8.CompilationMode
import com.android.tools.r8.OutputMode
import com.android.tools.r8.R8
import com.android.tools.r8.R8Command
import java.io.File

object R8Shrinker {

    fun shrinkAndDex(
        appClassFiles: List<File>,
        libraryJars: List<File>,
        extraClasspathJars: List<File>,
        androidJar: File,
        proguardFiles: List<File>,
        outputDexDir: File,
        workDir: File,
        minApi: Int = 26,
    ): List<File> {
        outputDexDir.deleteRecursively()
        outputDexDir.mkdirs()
        workDir.mkdirs()

        val defaultRulesFile = File(workDir, "pab-default-shrink.pro")
        defaultRulesFile.writeText(
            """
            -dontwarn **
            -ignorewarnings
            -keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
            -keep class * extends android.app.Activity { public *; }
            -keep class * extends android.app.Service { public *; }
            -keep class * extends android.content.BroadcastReceiver { public *; }
            -keep class * extends android.content.ContentProvider { public *; }
            -keep class * extends android.app.Application { public *; }
            -keep class * extends android.view.View {
                public <init>(android.content.Context);
                public <init>(android.content.Context, android.util.AttributeSet);
                public <init>(android.content.Context, android.util.AttributeSet, int);
                void set*(***);
                *** get*();
            }
            -keepclassmembers class * extends android.app.Activity {
                public void *(android.view.View);
            }
            -keepclassmembers class * implements java.io.Serializable {
                static final long serialVersionUID;
                private static final java.io.ObjectStreamField[] serialPersistentFields;
                private void writeObject(java.io.ObjectOutputStream);
                private void readObject(java.io.ObjectInputStream);
            }
            """.trimIndent(),
            Charsets.UTF_8,
        )

        val rulePaths = buildList {
            add(defaultRulesFile.toPath())
            proguardFiles.filter { it.exists() && it.length() > 0L }.forEach { add(it.toPath()) }
        }

        val programPaths = buildList {
            appClassFiles.filter { it.exists() }.forEach { add(it.toPath()) }
            libraryJars.filter { it.exists() && it.length() > 0L }.forEach { add(it.toPath()) }
            extraClasspathJars.filter { it.exists() && it.length() > 0L }.forEach { add(it.toPath()) }
        }

        val cmd = R8Command.builder()
            .setMinApiLevel(minApi)
            .setMode(CompilationMode.RELEASE)
            .addLibraryFiles(androidJar.toPath())
            .addProgramFiles(programPaths)
            .addProguardConfigurationFiles(rulePaths)
            .setDisableTreeShaking(false)
            .setDisableMinification(false)
            .setOutput(outputDexDir.toPath(), OutputMode.DexIndexed)
            .build()

        R8.run(cmd)

        return outputDexDir.listFiles { f -> f.isFile && f.name.endsWith(".dex") }
            ?.sortedBy { it.name }
            ?: emptyList()
    }
}
