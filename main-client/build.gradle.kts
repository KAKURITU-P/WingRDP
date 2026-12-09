plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val freerdpInstallRoot = providers.gradleProperty("FREERDP_INSTALL_ROOT")
    .orElse(providers.environmentVariable("FREERDP_INSTALL_ROOT"))
    .orElse("freerdp-media-install")

@Suppress("UNCHECKED_CAST")
val releaseSigning = rootProject.extra["wingrdpReleaseSigning"] as Map<String, String>
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !releaseSigning.getValue(it).isBlank() }
val useDebugSigning = releaseSigning["useDebugSigning"]?.toBoolean() == true

android {
    namespace = "com.wingrdp.main"
    compileSdk = 34
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.wingrdp.main"
        minSdk = 28
        targetSdk = 34
        versionCode = 33
        versionName = "1.4.0-pre4"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        aidl = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = rootProject.file(releaseSigning.getValue("storeFile"))
                storePassword = releaseSigning.getValue("storePassword")
                keyAlias = releaseSigning.getValue("keyAlias")
                keyPassword = releaseSigning.getValue("keyPassword")
            }
        }
    }

    defaultConfig {
        ndk {
            abiFilters += "arm64-v8a"  // LG Wing は arm64 のみ
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DFREERDP_INSTALL_ROOT=${rootProject.file(freerdpInstallRoot).absolutePath}"
                )
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName(
                if (useDebugSigning || !hasReleaseSigning) "debug" else "release"
            )
        }
    }

    // Obtainium tracks a stable asset name instead of version-stamped filenames.
    applicationVariants.all {
        outputs.all {
            if (buildType.name == "release") {
                (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl)
                    .outputFileName = "WingRDP-Display.apk"
            }
        }
    }
}

tasks.matching {
    it.name.startsWith("assembleRelease") || it.name.startsWith("bundleRelease")
}.configureEach {
    doFirst {
        if (!useDebugSigning && !hasReleaseSigning) {
            throw GradleException(
                "Release signing is not configured. Set WINGRDP_RELEASE_* in local.properties."
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.0")
    implementation("androidx.security:security-crypto:1.1.0")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:5.1")
}
