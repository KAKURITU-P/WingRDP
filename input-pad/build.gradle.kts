plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

@Suppress("UNCHECKED_CAST")
val releaseSigning = rootProject.extra["wingrdpReleaseSigning"] as Map<String, String>
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !releaseSigning.getValue(it).isBlank() }
val useDebugSigning = releaseSigning["useDebugSigning"]?.toBoolean() == true

android {
    namespace = "com.wingrdp.pad"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.wingrdp.pad"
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
                    .outputFileName = "WingRDP-Input.apk"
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
}
