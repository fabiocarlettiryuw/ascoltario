import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// La chiave di firma sta fuori dal progetto: la crea scripts/crea-apk.sh.
val signingFile = file(
    System.getenv("ASCOLTARIO_FIRMA") ?: "${System.getProperty("user.home")}/.config/ascoltario/firma.properties"
)
val signing = Properties().apply {
    if (signingFile.isFile) signingFile.inputStream().use { load(it) }
}

android {
    namespace = "io.github.fabiocarlettiryuw.ascoltario"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "io.github.fabiocarlettiryuw.ascoltario"
        minSdk {
            version = release(23)
        }
        targetSdk {
            version = release(36)
        }
        versionCode = 2
        versionName = "0.2.0"
    }

    signingConfigs {
        if (!signing.isEmpty) {
            create("release") {
                storeFile = file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("storePassword")
            }
        }
    }

    buildTypes {
        debug {
            // Si installa accanto alla versione pubblicata, senza sostituirla.
            applicationIdSuffix = ".prova"
            versionNameSuffix = "-prova"
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/README.md",
                "META-INF/CHANGES",
                "META-INF/COPYRIGHT",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar)

    implementation(libs.activity.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.core)
    implementation(libs.coroutines.android)
    implementation(libs.extractor)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.media3.dash)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.okhttp)

    testImplementation(libs.json)
    testImplementation(libs.junit)
}
