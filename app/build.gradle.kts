// Archivo: app/build.gradle.kts

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.example.fisuras" // O tu nombre de paquete
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.fisuras"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        // Usa la versión 11, ya que es la requerida por las librerías modernas
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {

    // Dependencias base (asumo que libs.xxx están definidas)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)

    // 🚨 DEPENDENCIAS DE IA: SOLO EL INTÉRPRETE BÁSICO (Más estable) 🚨
    implementation("org.tensorflow:tensorflow-lite:2.17.0") {
        // Excluir la API porque está duplicada por la otra dependencia (litert-api)
        exclude(group = "org.tensorflow", module = "tensorflow-lite-api")

        // DEPENDENCIAS DE CAMERAX (Estables)
        val camerax_version = "1.3.1"
        implementation("androidx.camera:camera-core:$camerax_version")
        implementation("androidx.camera:camera-camera2:$camerax_version")
        implementation("androidx.camera:camera-lifecycle:$camerax_version")
        implementation("androidx.camera:camera-view:$camerax_version")

        // Dependencias de testing
        testImplementation(libs.junit)
        androidTestImplementation(libs.androidx.junit)
        androidTestImplementation(libs.androidx.espresso.core)
    }
}