buildscript {
    dependencies {
        // AGP 9 include Kotlin: qui se ne fissa la versione, uguale al plugin di Compose.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.compose.compiler) apply false
}
