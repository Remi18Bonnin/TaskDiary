plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "fr.taskdiary"
    compileSdk = 34
    defaultConfig {
        applicationId = "fr.taskdiary"
        minSdk = 26
        targetSdk = 34
        versionCode = (project.findProperty("vc") as String?)?.toIntOrNull() ?: 1
        versionName = "2.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    signingConfigs {
        getByName("debug") {
            storeFile = file("taskdiary.keystore")
            storePassword = "taskdiary"
            keyAlias = "taskdiary"
            keyPassword = "taskdiary"
            storeType = "pkcs12"
        }
    }
}
