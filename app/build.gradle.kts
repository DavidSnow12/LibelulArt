import org.gradle.api.tasks.testing.Test
import org.gradle.internal.os.OperatingSystem
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.detekt)
    jacoco
}

detekt {
    config.setFrom("config/detekt.yml")
    buildUponDefaultConfig = true
    parallel = true
    ignoreFailures = true
}

android {
    namespace = "com.animation.libelulart"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.animation.libelulart"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        animationsDisabled = true
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.gifencoder)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestUtil("androidx.test:orchestrator:1.5.1")
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

jacoco {
    toolVersion = "0.8.12"
}

fun filteredClassTree(path: String) = fileTree(path) {
    exclude(
        "**/R.class",
        "**/R$*.class",
        "**/BuildConfig.*",
        "**/Manifest*.*",
        "**/*Test*.*",
        "android/**/*.*",
        "**/*ComposableSingletons*.*"
    )
}

tasks.withType<Test>().configureEach {
    useJUnit()
    finalizedBy("jacocoTestReport")
    extensions.configure(JacocoTaskExtension::class.java) {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}

tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn("testDebugUnitTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }

    classDirectories.setFrom(
        files(
            filteredClassTree("${layout.buildDirectory.get().asFile}/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            filteredClassTree("${layout.buildDirectory.get().asFile}/intermediates/javac/debug/compileDebugJavaWithJavac/classes")
        )
    )
    sourceDirectories.setFrom(files("src/main/java"))
    executionData.setFrom(
        fileTree(layout.buildDirectory.get().asFile) {
            include(
                "jacoco/testDebugUnitTest.exec",
                "outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec"
            )
        }
    )
}

tasks.register<JacocoCoverageVerification>("jacocoCriticalCoverageVerification") {
    dependsOn("testDebugUnitTest")
    classDirectories.setFrom(
        files(
            filteredClassTree("${layout.buildDirectory.get().asFile}/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            filteredClassTree("${layout.buildDirectory.get().asFile}/intermediates/javac/debug/compileDebugJavaWithJavac/classes")
        )
    )
    sourceDirectories.setFrom(files("src/main/java"))
    executionData.setFrom(
        fileTree(layout.buildDirectory.get().asFile) {
            include(
                "jacoco/testDebugUnitTest.exec",
                "outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec"
            )
        }
    )

    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.20".toBigDecimal()
            }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("com.animation.libelulart.data.brush")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.85".toBigDecimal()
            }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("com.animation.libelulart.data.project")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.85".toBigDecimal()
            }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("com.animation.libelulart.model")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.85".toBigDecimal()
            }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("com.animation.libelulart.viewmodel")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.45".toBigDecimal()
            }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("com.animation.libelulart.timeline")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.60".toBigDecimal()
            }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("com.animation.libelulart.export")
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.35".toBigDecimal()
            }
        }
    }
}

tasks.register("qaSmoke") {
    group = "verification"
    description = "Runs the fast JVM regression suite."
    dependsOn("compileDebugKotlin", "testDebugUnitTest", "detekt")
}

tasks.register("qaDeep") {
    group = "verification"
    description = "Runs the deeper regression suite with coverage reporting."
    dependsOn("qaSmoke", "jacocoTestReport", "jacocoCriticalCoverageVerification")
}

tasks.register("qaUi") {
    group = "verification"
    description = "Runs the Android instrumented UI regression suite."
    dependsOn("connectedDebugAndroidTest")
}

tasks.register<Exec>("qaUiExport") {
    group = "verification"
    description = "Runs the Android instrumented export regression suite."
    workingDir = rootDir
    if (OperatingSystem.current().isWindows) {
        commandLine(
            "cmd",
            "/c",
            "gradlew.bat",
            ":app:connectedDebugAndroidTest",
            "-Pandroid.testInstrumentationRunnerArguments.class=com.animation.libelulart.export.ExportAndroidEndToEndTest"
        )
    } else {
        commandLine(
            "./gradlew",
            ":app:connectedDebugAndroidTest",
            "-Pandroid.testInstrumentationRunnerArguments.class=com.animation.libelulart.export.ExportAndroidEndToEndTest"
        )
    }
}

tasks.register<Exec>("qaUiStress") {
    group = "verification"
    description = "Runs the opt-in Android instrumented UI stress suite."
    workingDir = rootDir
    if (OperatingSystem.current().isWindows) {
        commandLine(
            "cmd",
            "/c",
            "gradlew.bat",
            ":app:connectedDebugAndroidTest",
            "-Pandroid.testInstrumentationRunnerArguments.class=com.animation.libelulart.ui.EditorTimelineCanvasFlowsTest#highStressEditorSession_keepsCanvasFramesTimelineAndToolsStable",
            "-Pandroid.testInstrumentationRunnerArguments.libelulart.runStressUi=true"
        )
    } else {
        commandLine(
            "./gradlew",
            ":app:connectedDebugAndroidTest",
            "-Pandroid.testInstrumentationRunnerArguments.class=com.animation.libelulart.ui.EditorTimelineCanvasFlowsTest#highStressEditorSession_keepsCanvasFramesTimelineAndToolsStable",
            "-Pandroid.testInstrumentationRunnerArguments.libelulart.runStressUi=true"
        )
    }
}
