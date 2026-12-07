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
        versionCode = 5
        versionName = "2.4.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.tukaani:xz:1.10")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    testImplementation("junit:junit:4.13.2")
}
