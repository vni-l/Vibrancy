plugins {
    id("com.android.application") version "9.1.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

android {
    namespace = "com.local.notedesk.android"
    compileSdk { version = release(37) }
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.local.notedesk.android"
        minSdk = 26
        targetSdk = 37
        versionCode = 38
        versionName = "0.13.9.b.1"
        resValue("string", "app_version", requireNotNull(versionName))
    }

    buildFeatures {
        compose = true
        resValues = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
}

val updateVersion = requireNotNull(android.defaultConfig.versionName)
val officialVersion = Regex("""[0-9]+\.[0-9]+\.[0-9]+""")
val betaVersion = Regex("""[0-9]+\.[0-9]+\.[0-9]+\.b\.[1-9][0-9]*""")
val distributionFolder = when {
    updateVersion.matches(betaVersion) -> "Beta-teste"
    updateVersion.matches(officialVersion) -> "Oficial-release"
    else -> error("Use major.minor.patch para versões oficiais ou major.minor.patch.b.N para betas.")
}

tasks.register<Copy>("packageUpdate") {
    dependsOn("assembleDebug")
    from(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
    into(layout.projectDirectory.dir("../$distributionFolder"))
    rename { "Vibrancy-$updateVersion.apk" }
}
