plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val runNo = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "cz.zaoo.uklidy"
    compileSdk = 35

    defaultConfig {
        applicationId = "cz.zaoo.uklidy"
        minSdk = 24
        targetSdk = 35
        versionCode = runNo
        versionName = "1.0.$runNo"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // podepisuje se mimo GitHub (klíč je jen v soukromém repozitáři)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
}
