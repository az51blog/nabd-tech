plugins {
    id("com.android.application")
}

android {
    namespace = "com.mrmaba.technews"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mrmaba.technews"
        minSdk = 24
        targetSdk = 35
        versionCode = 11
        versionName = "1.4.0 build 7"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.work:work-runtime:2.9.1")
}
