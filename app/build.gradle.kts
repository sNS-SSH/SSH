plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("dev.detekt")
}

android {
    namespace = "com.surnameservers.ssh"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.surnameservers.ssh"
        minSdk = 29
        // Keep targetSdk at 36 until Android 17 behavior changes are reviewed and tested.
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { test ->
            test.useJUnitPlatform()
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.13.0")
    // Bouncy Castle supplies Ed25519 consistently on Android API 29–32 as well as newer releases.
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")
    // The three selectable SSH engines share the app-owned connection, identity, and host-trust boundaries.
    implementation("org.connectbot.sshlib:sshlib:0.7.0")
    implementation("org.connectbot:termlib:0.5.2")
    implementation("com.hierynomus:sshj:0.50.0")
    implementation("com.github.mwiede:jsch:2.28.10")
    // YubiKit provides foreground USB/NFC discovery and the raw CTAP2 FIDO2 protocol API.
    implementation("com.yubico.yubikit:android:3.4.0")
    implementation("com.yubico.yubikit:fido:3.4.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("io.ktor:ktor-io:3.6.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation(platform("org.junit:junit-bom:5.14.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    // Compile-time JUnit 4 API is still required by the two RobolectricTestRunner tests.
    testImplementation("junit:junit:4.13.2")
    // Vintage executes those legacy Robolectric tests on the JUnit Platform.
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.apache.sshd:sshd-core:2.21.0")
    testImplementation("org.robolectric:robolectric:4.18.1")
}

detekt {
    toolVersion = "2.0.0-alpha.7"
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    buildUponDefaultConfig = true
    allRules = false
    ignoreFailures = false
    basePath.set(projectDir)
}
