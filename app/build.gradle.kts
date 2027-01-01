import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.androidx.navigation.safeargs)
    id("org.jetbrains.kotlin.plugin.parcelize")
    alias(libs.plugins.google.devtools.ksp)
}

android {
    compileSdk = 36
    namespace = "code.name.monkey.retromusic"

    defaultConfig {
        minSdk = 24
        targetSdk = 36

        // C1: fpcalc-android trae .so de Chromaprint+FFmpeg para 4 ABI; limitamos para no inflar el APK.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        vectorDrawables {
            useSupportLibrary = true
        }

        applicationId = namespace
        versionCode = 10703
        versionName = "7.0.3"

        buildConfigField("String", "GOOGLE_PLAY_LICENSING_KEY", "\"${getProperty(getProperties("../public.properties"), "GOOGLE_PLAY_LICENSE_KEY")}\"")

        // Claves de APIs opcionales inyectadas por CI desde GitHub Actions Secrets.
        // Nunca se versionan en el repo: sin secretos quedan vacías y la app usa la UI
        // de configuración del usuario (Preferencias / editor de etiquetas).
        buildConfigField("String", "AUDD_API_TOKEN_DEFAULT", "\"${envSecret("RETRO_AUDD_TOKEN")}\"")
        buildConfigField("String", "ACOUSTID_APP_KEY_DEFAULT", "\"${envSecret("RETRO_ACOUSTID_APP_KEY")}\"")
        buildConfigField("String", "ACOUSTID_USER_KEY_DEFAULT", "\"${envSecret("RETRO_ACOUSTID_USER_KEY")}\"")
        buildConfigField("String", "FANART_TV_API_KEY_DEFAULT", "\"${envSecret("RETRO_FANART_TV_API_KEY")}\"")
        buildConfigField("String", "NVIDIA_API_KEY_DEFAULT", "\"${envSecret("RETRO_NVIDIA_API_KEY")}\"")
        buildConfigField("String", "SPOTIFY_CLIENT_ID_DEFAULT", "\"${envSecret("RETRO_SPOTIFY_CLIENT_ID")}\"")
        buildConfigField("String", "GOOGLE_OAUTH_CLIENT_ID_DEFAULT", "\"${envSecret("RETRO_GOOGLE_CLIENT_ID")}\"")
        buildConfigField("String", "DRIVE_OAUTH_CLIENT_ID_DEFAULT", "\"${envSecret("RETRO_DRIVE_CLIENT_ID")}\"")
        buildConfigField("String", "DEEZER_APP_ID_DEFAULT", "\"${envSecret("RETRO_DEEZER_APP_ID")}\"")
        buildConfigField("String", "TIDAL_CLIENT_ID_DEFAULT", "\"${envSecret("RETRO_TIDAL_CLIENT_ID")}\"")
    }
    val signingProperties = getProperties("retro.properties")
    val theSigningConfig = if (signingProperties != null) {
        signingConfigs.create("release") {
            storeFile = file(getProperty(signingProperties, "storeFile"))
            keyAlias = getProperty(signingProperties, "keyAlias")
            storePassword = getProperty(signingProperties, "storePassword")
            keyPassword = getProperty(signingProperties, "keyPassword")
        }
    } else {
        signingConfigs.getByName("debug")
    }
    // Firma de depuración fija para CI (no es secreta; es una clave debug de Android).
    // Sin esto, cada runner genera un ~/.android/debug.keystore nuevo y los APK de CI no
    // pueden actualizarse con `adb install -r` sobre la instalación anterior (habría que
    // desinstalar y borrar datos/modelos en cada prueba). La release sigue usando
    // retro.properties cuando exista.
    val ciDebugKeystore = rootProject.file("ci-debug.keystore")
    val debugSigningConfig = if (ciDebugKeystore.exists()) {
        signingConfigs.create("ciDebug") {
            storeFile = ciDebugKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    } else {
        signingConfigs.getByName("debug")
    }

    buildTypes {
        getByName("release") {
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = theSigningConfig
        }
        getByName("debug") {
            signingConfig = debugSigningConfig
            applicationIdSuffix = ".debug"
            versionNameSuffix = " DEBUG"
        }
    }

    flavorDimensions += "version"
    productFlavors {
        create("normal") {
            dimension = "version"
        }
        create("fdroid") {
            dimension = "version"
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    packaging {
        excludes += listOf(
            "META-INF/LICENSE",
            "META-INF/NOTICE",
            "META-INF/java.properties",
            "com/google/ai/edge/litert/**"
        )
    }
    // C2 — AGP 8.x reemplaza aaptOptions por androidResources. Si el modelo .task/.tflite
    // llega a empaquetarse como asset, debe quedar sin comprimir para MediaPipe.
    androidResources {
        noCompress += listOf("task", "tflite")
    }
    lint {
        abortOnError = true
        warning.addAll(listOf("ImpliedQuantity", "Instantiatable", "MissingQuantity", "MissingTranslation", "StringFormatInvalid"))
    }
    testOptions {
        unitTests {
            // I3: Robolectric necesita recursos/manifest del merge para Context, SharedPreferences y Room.
            isIncludeAndroidResources = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "21"
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    configurations.configureEach {
        resolutionStrategy.force("com.google.code.findbugs:jsr305:1.3.9")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // I3: tests JVM con Android realista (Context, SharedPreferences, Room en memoria, SAF/migraciones).
    testImplementation("org.robolectric:robolectric:4.16.1")
    implementation(project(":appthemehelper"))
    implementation(libs.gridLayout)

    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.constraintLayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.preference.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.palette.ktx)

    implementation(libs.androidx.mediarouter)
    //Cast Dependencies
    "normalImplementation"(libs.google.play.services.cast.framework)
    //WebServer by NanoHttpd
    "normalImplementation"(libs.nanohttpd)

    implementation(libs.androidx.navigation.runtime.ktx)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // C5 — reintento periódico de candidatos pendientes, sin escritura automática de tags.
    implementation("androidx.work:work-runtime:2.9.1")

    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.common.java8)

    implementation(libs.androidx.core.splashscreen)

    "normalImplementation"(libs.google.feature.delivery)
    "normalImplementation"(libs.google.play.review)

    implementation(libs.android.material)

    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp3.logging.interceptor)

    implementation(libs.afollestad.material.dialogs.core)
    implementation(libs.afollestad.material.dialogs.input)
    implementation(libs.afollestad.material.dialogs.color)
    implementation(libs.afollestad.material.cab)

    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.koin.core)
    implementation(libs.koin.android)

    implementation(libs.glide)
    ksp(libs.glide.ksp)
    implementation(libs.glide.okhttp3.integration)

    implementation(libs.advrecyclerview)

    implementation(libs.fadingedgelayout)

    implementation(libs.keyboardvisibilityevent)
    implementation(libs.jetradarmobile.android.snowfall)

    implementation(libs.chrisbanes.insetter)


    implementation(libs.org.eclipse.egit.github.core)
    implementation(libs.jaudiotagger)
    // C1 — huella acústica: Chromaprint/fpcalc precompilado (arm64/armeabi), sin compilar NDK.
    implementation("com.github.QuickLyric:fpcalc-android:1.0.2b")
    // C2 — clasificación local de audio (YAMNet). Versión 1.5.0 verificada en el metadata de
    // Google Maven: https://maven.google.com/com/google/mediapipe/tasks-audio/maven-metadata.xml
    implementation("com.google.mediapipe:tasks-audio:1.5.0")
    // DJ IA (Plan A/B): llama.cpp precompilado (AAR con .so arm64-v8a, minSdk 24).
    // Verificado: https://repo1.maven.org/maven2/dev/ffmpegkit-maintained/llama-android/0.1.1/
    // El AAR ya trae jni/arm64-v8a/, no hace falta sourceSets ni NDK local.
    implementation("dev.ffmpegkit-maintained:llama-android:0.1.1")
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))
    implementation(libs.slidableactivity)
    implementation(libs.material.intro)
    implementation(libs.fastscroll.library)
    implementation(libs.customactivityoncrash)
    implementation(libs.tankery.circularSeekBar)

    implementation(libs.androidx.exoplayer)

    // B6/N4 — YouTube downloader (solo flavor `normal`; `fdroid` no incluye la dependencia).
    // NewPipe Extractor para búsqueda/extracción sin API key (GPLv3, vía JitPack).
    // Coordenada verificada: com.github.teamnewpipe:NewPipeExtractor:v0.27.1 (JitPack)
    // o net.newpipe:extractor:0.27.1 (Maven Central). Requiere coreLibraryDesugaring para minSdk 24.
    // Si se actualiza la versión, actualizar también YouTubeExtractorInfo.VERSION.
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
    "normalImplementation"("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
}

fun getProperties(fileName: String): Properties? {
    val properties = Properties()
    val file = rootProject.file(fileName)
    if (file.exists()) {
        file.inputStream().use { properties.load(it) }
    } else {
        return null
    }
    return properties
}

fun getProperty(properties: Properties?, name: String): String =
    properties?.getProperty(name) ?: "$name missing"

/** Lee un secreto de entorno para BuildConfig, vacío si no está configurado, escapando comillas. */
fun envSecret(name: String): String =
    System.getenv(name)
        ?.trim()
        .orEmpty()
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")