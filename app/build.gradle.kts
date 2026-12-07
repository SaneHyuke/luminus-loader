plugins {
    id("com.android.application")
}

android {
    namespace = "com.luminus.dsuloader"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.luminus.dsuloader"
        minSdk = 29
        targetSdk = 33
        versionCode = 4
        versionName = "2.3.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
