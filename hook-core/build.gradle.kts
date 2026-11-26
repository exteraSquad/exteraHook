@file:Suppress("UnstableApiUsage")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    id("com.android.library")
    id("maven-publish")
    id("org.jetbrains.kotlin.android")
}

val supportedAbis = setOf("armeabi-v7a", "arm64-v8a")
val knownAbis = setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")

dependencies {
    @Suppress("NewerVersionAvailable")
    implementation("com.exteragram.hook.thirdparty:lsplant:6.4-extera.8")
    implementation(project(":shadowhook"))
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")

    testImplementation("junit:junit:4.13.2")
}

android {
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    ndkVersion = "29.0.14206865" // r28+ compiles for 16-KiB aligned pages by default
    namespace = "com.exteragram.hook.core"

    buildFeatures {
        buildConfig = false
        prefab = true
        prefabPublishing = true
    }

    prefab {
        create("exterahook") {
            headers = "src/main/cpp/include"
        }
    }

    packaging {
        jniLibs {
            excludes += setOf("**/libshadowhook.so", "**/libshadowhook_nothing.so")
        }
    }

    defaultConfig {
        minSdk = 24

        ndk {
            abiFilters += supportedAbis.toList()
        }

        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.28.0+"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildTypes {
        getByName("debug") {
            externalNativeBuild {
                cmake {
                    arguments += "-DEXTERAHOOK_FAULT_INJECTION=ON"
                }
            }
        }
        getByName("release") {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            consumerProguardFiles("proguard-rules.pro")
        }
    }

    testOptions {
        unitTests.all {
            it.systemProperty(
                "compatApi.update",
                providers.gradleProperty("updateApiSnapshot").isPresent.toString()
            )
            it.inputs.files("api/xposed-compat.api")
            it.outputs.upToDateWhen { !providers.gradleProperty("updateApiSnapshot").isPresent }
        }
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

tasks.register("pruneStaleNativeOutputs") {
    doLast {
        val cxxDir = file(".cxx")
        if (!cxxDir.exists()) return@doLast

        cxxDir.walkTopDown()
            .filter { it.isDirectory && it.name in knownAbis && it.name !in supportedAbis }
            .sortedByDescending { it.absolutePath.length }
            .forEach { it.deleteRecursively() }
    }
}

tasks.configureEach {
    if (
        name == "preBuild" ||
        name.startsWith("configureCMake") ||
        name.startsWith("externalNativeBuildClean")
    ) {
        dependsOn("pruneStaleNativeOutputs")
    }
}

afterEvaluate {
    tasks.named<org.gradle.jvm.tasks.Jar>("releaseSourcesJar") {
        from("src/main/cpp") {
            into("cpp")
        }
    }

    publishing {
        repositories {
            maven {
                name = "localExteraRepo"
                url = uri(
                    providers.gradleProperty("localPublishRepo")
                        .orElse(layout.buildDirectory.dir("local-maven").map { it.asFile.absolutePath })
                        .get()
                )
            }
        }

        publications {
            register(project.name, MavenPublication::class.java) {
                group = "com.exteragram.hook"
                artifactId = "hook-core"
                version = "1.0.0"

                from(components["release"])

                pom {
                    name = "exteraHook"
                    description = "Method hooking for Android apps, with an Xposed-compatible API"
                    url = "https://github.com/exteraSquad/exteraHook"
                    licenses {
                        license {
                            name = "GNU Lesser General Public License v3.0 or later, with additional terms"
                            url = "https://github.com/exteraSquad/exteraHook/blob/main/ADDITIONAL_TERMS.md"
                        }
                    }
                    developers {
                        developer {
                            name = "exteraGram"
                            url = "https://github.com/exteraSquad"
                        }
                    }
                    scm {
                        connection = "scm:git:https://github.com/exteraSquad/exteraHook.git"
                        url = "https://github.com/exteraSquad/exteraHook"
                    }
                }
            }
        }
    }
}
