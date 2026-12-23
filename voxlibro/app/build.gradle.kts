import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// La chiave di firma resta fuori dal repository: keystore.properties (vedi docs/AGGIORNARE.md).
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }

android {
    namespace = "it.voxlibro.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    buildToolsVersion = "37.0.0"
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "it.voxlibro.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        externalNativeBuild { cmake { cFlags += "-O3" } }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "4.1.2" } }

    flavorDimensions += "rete"
    productFlavors {
        // Voci principali dentro l'APK, nessun permesso INTERNET: l'assenza di rete è garantita da Android.
        create("offline") { dimension = "rete"; isDefault = true }
        // Come sopra, più la possibilità di scaricare modelli aggiuntivi.
        create("rete") { dimension = "rete"; applicationIdSuffix = ".rete"; versionNameSuffix = "-rete" }
    }
    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = rootProject.file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            // -Pemulatore aggiunge x86_64, solo per provare la build di rilascio su un emulatore.
            ndk { abiFilters += if (providers.gradleProperty("emulatore").isPresent) listOf("arm64-v8a", "x86_64") else listOf("arm64-v8a") }
        }
        debug { ndk { abiFilters += listOf("arm64-v8a", "x86_64") } }
    }
    buildFeatures { compose = true; buildConfig = true }
    androidResources { noCompress += listOf("onnx", "bin", "wav", "mp3") }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "org/bouncycastle/pqc/**", "org/bouncycastle/x509/*.properties") }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "2g"; System.getenv("MAVEN_MIRROR")?.let { m -> it.systemProperty("robolectric.dependency.repo.url", m) }; it.testLogging { events("passed", "failed", "skipped"); showStandardStreams = true } } } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { abortOnError = false }
}

kotlin { compilerOptions { optIn.addAll("androidx.compose.material3.ExperimentalMaterial3Api", "androidx.media3.common.util.UnstableApi") } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-session:1.11.2")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")
    // NON aggiornare oltre la 1.28 senza controllare: dalla 1.30 l'AAR contiene telemetria Microsoft e chiede INTERNET.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    testImplementation("junit:junit:4.13.2")
    // Stesso motore di inferenza sul computer: i test generano voce vera con i modelli veri.
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.23.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core-ktx:1.7.0")
    testImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.work:work-testing:2.12.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit-ktx:1.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// La promessa "senza Internet" si verifica sul manifest finale, dopo l'unione con quelli delle librerie.
androidComponents.onVariants(androidComponents.selector().withFlavor("rete" to "offline")) { v ->
    val name = v.name.replaceFirstChar { it.uppercase() }
    val manifest = v.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
    val check = tasks.register("verificaOffline$name") {
        inputs.file(manifest)
        doLast {
            val t = manifest.get().asFile.readText()
            check(!t.contains("android.permission.INTERNET")) { "La variante offline contiene il permesso INTERNET" }
            check(!t.contains("elemetry")) { "Una libreria ha aggiunto telemetria" }
        }
    }
    tasks.matching { it.name == "assemble$name" }.configureEach { dependsOn(check) }
}
