import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// CI passes the build number so every published APK installs over the previous one.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val releaseKeystore: String? = System.getenv("KEYSTORE_PATH")

// Tests that need Android (Robolectric) always run. Rendering the screens to PNG files is opt-in:
// ./gradlew testDebugUnitTest -Pscreenshots=true --tests '*ScreenshotTest'
val renderScreenshots = project.findProperty("screenshots")?.toString() == "true"

android {
    namespace = "app.hourglass"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.hourglass"
        minSdk = 29
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("KEYSTORE_STORE_PASSWORD")
                keyAlias = System.getenv("KEYSTORE_KEY_ALIAS")
                keyPassword = System.getenv("KEYSTORE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Local builds fall back to the debug key; CI signs with the real key.
            signingConfig = if (releaseKeystore != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The tests run on a copy of Android 15 (sdk=35 in robolectric.properties), a 200 MB file. Left
// alone, Robolectric downloads it by itself while the tests run, in a single try: a dropped
// connection on the build server failed a whole build. Gradle fetches it instead, like every other
// dependency (it retries, and the build server keeps it in its Gradle cache), and Robolectric is
// told to look only there. A Robolectric upgrade can need a newer copy: the tests then stop with
// the file name it wants, which goes in the dependency below.
val robolectricAndroid: Configuration by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    robolectricAndroid("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    // Debug builds only (the published APK is a release build): an empty screen for UI tests.
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

tasks.withType<Test>().configureEach {
    systemProperty("screenshots", renderScreenshots.toString())
    systemProperty("screenshotDir", layout.buildDirectory.dir("screenshots").get().asFile.absolutePath)

    val androidJars: FileCollection = robolectricAndroid
    inputs.files(androidJars).withPropertyName("robolectricAndroid").withPathSensitivity(PathSensitivity.NAME_ONLY)
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOf(
            "-Drobolectric.offline=true",
            "-Drobolectric.dependency.dir=${androidJars.singleFile.parentFile.absolutePath}",
        )
    }
}
