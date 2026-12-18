plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

repositories {
    exclusiveContent {
        forRepository {
            maven { url = uri("https://artifact.bytedance.com/repository/Volcengine/") }
        }
        filter { includeGroupByRegex("com[.]pico([.].*)?") }
    }
    google()
    mavenCentral()
}

android {
    namespace = "com.marchdave.fitpath"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.marchdave.fitpath"
        minSdk = 34
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters.add("arm64-v8a") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    androidResources { noCompress += "glb" }
}

dependencies {
    implementation(project(":geometry"))
    implementation(platform("com.pico.spatial:bom:6.3.4"))
    implementation("com.pico.spatial.core:core")
    implementation("com.pico.spatial.ui:platform")
    implementation("com.pico.spatial.ui:foundation")
    implementation("com.pico.spatial.ui:design")
    implementation("com.pico.spatial.sense:sense")
    implementation("com.pico.spatial.tracking:tracking")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    testImplementation("junit:junit:4.13.2")
}

// PICO provides spatial variants of these Compose modules.
configurations.configureEach {
    exclude(group = "androidx.compose.ui", module = "ui")
    exclude(group = "androidx.compose.ui", module = "ui-graphics")
    exclude(group = "androidx.compose.ui", module = "ui-text")
    exclude(group = "androidx.compose.foundation", module = "foundation")
}
