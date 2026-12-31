plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val vulkanPrototype = providers.gradleProperty("vulkanPrototype").orNull == "true"
android {
    if (vulkanPrototype) {
        ndkVersion = "27.1.12297006"
        externalNativeBuild.cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    namespace = "com.cacayue.car"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = if (vulkanPrototype) "0.9-vk-preview" else "0.9-canvas-preview"
        buildConfigField("boolean","VULKAN_PROTOTYPE",vulkanPrototype.toString())
    }
    buildTypes {
        create("profile") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets["main"].assets.srcDir("../content/packs")
}
dependencies {
    implementation(project(":engine"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.foundation:foundation:1.7.8")
    implementation("androidx.compose.material3:material3:1.3.2")
}
tasks.named("preBuild") { dependsOn(":generator:admit") }
