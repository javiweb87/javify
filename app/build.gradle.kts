import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

fun loadProps(file: File): Properties =
    Properties().apply { if (file.exists()) file.inputStream().use { load(it) } }

// Versión: la sube publicar.ps1 en cada publicación.
val versionProps = loadProps(rootProject.file("version.properties"))

// Firma de release: vive fuera del proyecto (nunca se sube a ningún sitio).
val signingFile = File(
    System.getenv("JAVIFY_SIGNING")
        ?: "${System.getProperty("user.home")}/.javify-firma/keystore.properties"
)
val signingProps = loadProps(signingFile)

// Repo de GitHub donde se publican las versiones ("usuario/repo"). Vacío = sin actualizador.
val updateRepo = (project.findProperty("javify.updateRepo") as String?).orEmpty()

android {
    namespace = "com.javi.javify"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.javi.javify"
        minSdk = 26
        targetSdk = 35
        versionCode = versionProps.getProperty("versionCode", "1").toInt()
        versionName = versionProps.getProperty("versionName", "0.1")
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
        // Las librerías traen textos en decenas de idiomas: solo hacen falta español e inglés.
        resourceConfigurations += listOf("es", "en")
    }

    signingConfigs {
        if (signingFile.exists()) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 quita el código y los recursos que no se usan (sobre todo de los iconos
            // de Material y de Cast): el APK pasa a ocupar bastante menos.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // NewPipeExtractor usa funciones de Java que los Android antiguos no traen.
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.cast) // Chromecast / altavoces Google (trae MediaRouter)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)

    // Listas de YouTube. Licencia GPLv3: al publicar hay que ofrecer el código de Javify.
    implementation(libs.newpipe.extractor)
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)
}
