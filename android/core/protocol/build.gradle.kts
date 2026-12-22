plugins {
    id("com.android.library")
}

android {
    namespace = "com.example.carwithin.core.protocol"
    compileSdk { version = release(37) }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(project(":core:model"))
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
}
