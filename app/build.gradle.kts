/* Versions come from pluginManagement in settings.gradle.kts. This module is
   only included when an SDK is present and -PcoreOnly was not asked for. */
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "art.plume.anvil"
    compileSdk = 36

    defaultConfig {
        /* PERMANENT once published: on the Play Store an applicationId can
           never be changed — a new one is a new listing, with no upgrade path
           for anyone who installed the old one. Worth being sure of before the
           first release. */
        applicationId = "art.plume.anvil"
        minSdk = 26            // GL ES 3.1 is universal from here, and 26 is >99% of devices
        targetSdk = 36
        /* EVERY UPLOAD NEEDS A HIGHER versionCode, whether or not the last one
           was ever let out: Play refuses a number it has seen. versionName is
           only for people. */
        versionCode = 10
        versionName = "1.0.0"
        /* the instrumented tests that run on an emulator and photograph it */
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    /*
     * ONE KEY, SO THAT AN UPDATE IS AN UPDATE.
     *
     * Android installs a new build over an old one only if the same key signed
     * both. With no key named here Gradle signs with one it makes up on the
     * spot, and every CI runner is a new machine, so every build came from a
     * stranger: the only way to install it was to uninstall the last one, and
     * uninstalling deletes the drawings.
     *
     * The key is NOT in this repository, which is public. CI is given it as two
     * repository secrets; see "Signing" in docs/HANDOFF.md. Without it a build
     * still works, signed with a throwaway key like before.
     */
    val keyFile = System.getenv("ANVIL_KEYSTORE").orEmpty()
    if (keyFile.isNotEmpty()) signingConfigs {
        create("anvil") {
            storeFile = file(keyFile)
            storeType = "pkcs12"
            storePassword = System.getenv("ANVIL_KEYSTORE_PASSWORD")
            keyAlias = "anvil"
            keyPassword = System.getenv("ANVIL_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("anvil")?.let { signingConfig = it }
        }
        release {
            /* unsigned without the key, rather than signed with a throwaway:
               a release that nobody can update is worse than none */
            signingConfigs.findByName("anvil")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        /* what lint calls an error stops a release; the rest is in the report */
        checkReleaseBuilds = true
        abortOnError = true
    }

    /*
     * ROBOLECTRIC RUNS THE ANDROID HALF ON THE JVM.
     *
     * "CI proves the code compiles. It never launches the app." That was true
     * of every check this project had, and it is how a null field and a
     * staging bar that never appeared both shipped. Robolectric puts the real
     * framework and the real merged resources behind a plain JVM test, so the
     * activity can actually be constructed and its view tree asked questions.
     * It cannot render OpenGL — nothing here can — but the whole of Chrome is
     * ordinary views, and that is where the crashes have been.
     */
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity:1.11.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
