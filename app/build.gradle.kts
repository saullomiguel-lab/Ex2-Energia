plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Chave de plataforma AOSP (test-keys, pública). O EX2 usa test-keys, então um APK
// assinado com ela pode rodar como app de sistema e ler o VHAL do carro.
// Senhas padrão "android".
val platformKeystore = rootProject.file("keys/platform.jks")

android {
    namespace = "com.energiaex2.app"
    compileSdk = 36

    // android.car (CarPropertyManager) vem do próprio sistema do carro.
    useLibrary("android.car")

    defaultConfig {
        applicationId = "com.energiaex2.app"
        // Central IHU629G: Android 9 (API 28)
        minSdk = 28
        targetSdk = 28
        versionCode = 16
        versionName = "1.0.1"
    }

    signingConfigs {
        create("platform") {
            storeFile = platformKeystore
            storePassword = "android"
            keyAlias = "platform"
            keyPassword = "android"
        }
    }

    flavorDimensions += "target"
    productFlavors {
        // Para instalar no carro: app de sistema, lê o VHAL de verdade.
        create("car") {
            dimension = "target"
            buildConfigField("boolean", "DEMO", "false")
            signingConfig = signingConfigs.getByName("platform")
        }
        // Para o emulador: sem acesso de sistema; usa dados de demonstração marcados na tela.
        create("emu") {
            dimension = "target"
            applicationIdSuffix = ".emu"
            buildConfigField("boolean", "DEMO", "true")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // App instalado direto na central do carro, não vai para a Play Store.
    lint {
        disable += "ExpiredTargetSdkVersion"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
