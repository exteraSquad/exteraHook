@file:Suppress("UnstableApiUsage")

import com.android.build.api.dsl.ManagedVirtualDevice
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val matrixApiLevels = listOf(24, 26, 28, 30, 31, 33, 34, 35, 36)
val selectedTestBuildType = providers.gradleProperty("testBuildType").getOrElse("debug")

android {
    compileSdk = 36
    namespace = "com.exteragram.hooktest"
    ndkVersion = "29.0.14206865"
    testBuildType = selectedTestBuildType

    defaultConfig {
        applicationId = "com.exteragram.hooktest"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    flavorDimensions += "abi"
    productFlavors {
        create("universal") {
            dimension = "abi"
            ndk {
                abiFilters += listOf("armeabi-v7a", "arm64-v8a")
            }
        }
        create("abi32") {
            dimension = "abi"
            applicationIdSuffix = ".abi32"
            ndk {
                abiFilters += "armeabi-v7a"
            }
        }
    }

    buildFeatures {
        prefab = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.28.0+"
        }
    }

    buildTypes {
        getByName("debug") {
            buildConfigField("boolean", "FAULT_INJECTION", "true")
        }
        getByName("release") {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            testProguardFiles("test-proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "FAULT_INJECTION", "false")
        }
    }

    testOptions {
        managedDevices {
            matrixApiLevels.forEach { api ->
                allDevices.create<ManagedVirtualDevice>("api$api") {
                    device = "Pixel 6"
                    apiLevel = api
                    systemImageSource = "google"
                    require64Bit = true
                }
            }
            groups {
                create("matrix") {
                    matrixApiLevels.forEach { api -> targetDevices.add(allDevices.getByName("api$api")) }
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":exterahook"))
    implementation("com.exteragram.hook.thirdparty:lsplant:6.4-extera.9")
    implementation(project(":shadowhook"))
    implementation("com.linkedin.dexmaker:dexmaker:2.28.4")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

tasks.register("matrixCheck") {
    group = "verification"
    description = "Runs every scenario on all managed devices for the selected test build type."
    val buildType = selectedTestBuildType.replaceFirstChar { it.uppercase() }
    dependsOn("matrixGroupUniversal${buildType}AndroidTest")
}
