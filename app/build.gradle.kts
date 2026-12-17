plugins {
    id("com.android.application") version "9.1.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
}

val betaKeyStorePath = providers.environmentVariable("VIBRANCY_BETA_KEYSTORE").orNull
val officialInputs = listOf(
    "VIBRANCY_OFFICIAL_KEYSTORE",
    "VIBRANCY_OFFICIAL_STORE_PASSWORD",
    "VIBRANCY_OFFICIAL_KEY_ALIAS",
    "VIBRANCY_OFFICIAL_KEY_PASSWORD",
).associateWith { providers.environmentVariable(it).orNull?.takeIf(String::isNotBlank) }
val officialKeyStore = officialInputs.getValue("VIBRANCY_OFFICIAL_KEYSTORE")?.let { file(it) }
val officialSigningAvailable = officialKeyStore?.isFile == true && officialInputs.values.none { it == null }

val labNumber = providers.gradleProperty("vibrancyLab").orElse("1").get()
require(labNumber.matches(Regex("[1-9][0-9]*"))) { "Número Lab inválido." }
val labSuffix = "-lab.$labNumber"

android {
    namespace = "com.vibrancy.android"
    compileSdk { version = release(37) }
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.local.notedesk.android"
        minSdk = 26
        targetSdk = 37
        versionCode = providers.gradleProperty("vibrancyVersionCode").map(String::toInt).orElse(48).get()
        versionName = providers.gradleProperty("vibrancyVersion").orElse("0.13.9-b.4").get()
        resValue("string", "app_version", requireNotNull(versionName))
    }

    signingConfigs {
        val debug = getByName("debug")
        val betaKeyStore = if (betaKeyStorePath != null) file(betaKeyStorePath) else debug.storeFile
        if (betaKeyStore?.isFile == true) {
            create("localBeta") {
                initWith(debug)
                storeFile = betaKeyStore
            }
        }
        if (officialSigningAvailable) {
            create("official") {
                storeFile = officialKeyStore
                storePassword = officialInputs.getValue("VIBRANCY_OFFICIAL_STORE_PASSWORD")
                keyAlias = officialInputs.getValue("VIBRANCY_OFFICIAL_KEY_ALIAS")
                keyPassword = officialInputs.getValue("VIBRANCY_OFFICIAL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        val release = getByName("release") {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("official")
        }

        create("beta") {
            initWith(release)
            signingConfig = signingConfigs.findByName("localBeta")
            matchingFallbacks += "release"
        }

        create("rc") {
            initWith(release)
            signingConfig = signingConfigs.findByName("localBeta")
            matchingFallbacks += "release"
        }

        create("lab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab"
            versionNameSuffix = labSuffix
            resValue("string", "app_version", requireNotNull(defaultConfig.versionName) + labSuffix)
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "debug"
        }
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

androidComponents {
    onVariants(selector().all()) { variant ->
        if (variant.buildType in setOf("beta", "rc", "release")) {
            requireNotNull(variant.sources.baselineProfiles).addStaticSourceDirectory("src/productionProfiles")
        }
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
val betaVersion = Regex("""[0-9]+\.[0-9]+\.[0-9]+-b\.[1-9][0-9]*""")
val rcVersion = Regex("""[0-9]+\.[0-9]+\.[0-9]+-rc\.[1-9][0-9]*""")
val channelVariant = when {
    updateVersion.matches(betaVersion) -> "beta"
    updateVersion.matches(rcVersion) -> "rc"
    updateVersion.matches(officialVersion) -> "release"
    else -> null
}
val channelTaskSuffix = channelVariant?.replaceFirstChar { it.uppercase() }
val missingOfficialSigning = "Assinatura Oficial indisponível. Configure VIBRANCY_OFFICIAL_KEYSTORE, " +
    "VIBRANCY_OFFICIAL_STORE_PASSWORD, VIBRANCY_OFFICIAL_KEY_ALIAS e VIBRANCY_OFFICIAL_KEY_PASSWORD."
val signingProblem = when {
    channelVariant in setOf("beta", "rc") && android.signingConfigs.findByName("localBeta") == null ->
        "Keystore da Beta ausente. Aponte VIBRANCY_BETA_KEYSTORE para a chave usada na Beta anterior."
    channelVariant == "release" && !officialSigningAvailable -> missingOfficialSigning
    channelVariant == null -> "Use x.y.z-b.N, x.y.z-rc.N ou x.y.z para novas distribuições."
    else -> null
}

tasks.register<Exec>("packageUpdate") {
    group = "distribution"
    description = "Valida e arquiva o APK assinado da variante correspondente ao canal."
    if (signingProblem == null) {
        dependsOn("assemble$channelTaskSuffix", "testDebugUnitTest", "lint$channelTaskSuffix")
    }
    val sdk = androidComponents.sdkComponents.sdkDirectory.get().asFile
    val buildTools = sdk.resolve("build-tools/${android.buildToolsVersion}")
    val python = providers.environmentVariable("VIBRANCY_PYTHON").orElse(
        if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3",
    )
    val root = rootProject.layout.projectDirectory
    commandLine(
        python.get(), root.file("scripts/package-update.py").asFile, channelVariant.orEmpty(), updateVersion,
        requireNotNull(android.defaultConfig.versionCode).toString(), layout.buildDirectory.get().asFile,
        root.asFile, buildTools,
    )
    doFirst {
        signingProblem?.let { error(it) }
        val buildType = android.buildTypes.getByName(requireNotNull(channelVariant))
        check(!buildType.isDebuggable && buildType.isMinifyEnabled && buildType.isShrinkResources) {
            "A variante de distribuição precisa estar otimizada e com depuração desativada."
        }
    }
}

tasks.register("bundleOfficial") {
    group = "distribution"
    description = "Gera o AAB assinado para uma versão Oficial."
    if (officialSigningAvailable && channelVariant == "release") {
        dependsOn("bundleRelease")
    }
    doLast {
        check(officialSigningAvailable) { missingOfficialSigning }
        check(channelVariant == "release") { "Defina uma versão Oficial antes de gerar um AAB distribuível." }
    }
}

// Arquiva cada Lab pelo hash para preservar rodadas distintas da mesma versão.
val archiveLab = tasks.register<Exec>("archiveLab") {
    group = "distribution"
    description = "Verifica e arquiva o APK Lab depurável em Lab/."
    dependsOn("assembleLab")
    val sdk = androidComponents.sdkComponents.sdkDirectory.get().asFile
    val python = providers.environmentVariable("VIBRANCY_PYTHON").orElse(
        if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3",
    )
    val root = rootProject.layout.projectDirectory
    commandLine(python.get(), root.file("scripts/package-lab.py").asFile,
        updateVersion + labSuffix, requireNotNull(android.defaultConfig.versionCode).toString(),
        layout.buildDirectory.get().asFile, root.asFile, sdk.resolve("build-tools/${android.buildToolsVersion}"))
}
