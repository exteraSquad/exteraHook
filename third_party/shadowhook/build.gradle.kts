plugins {
    id("com.android.library")
    id("maven-publish")
}

group = "com.bytedance.android"
version = "2.0.1"

android {
    namespace = "com.bytedance.shadowhook"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    ndkVersion = "29.0.14206865"

    buildFeatures {
        prefabPublishing = true
        buildConfig = false
    }

    defaultConfig {
        minSdk = 21
        consumerProguardFiles("consumer-rules.pro")

        externalNativeBuild {
            cmake {
                abiFilters += listOf("armeabi-v7a", "arm64-v8a")
                arguments += "-DANDROID_STL=none"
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
            isMinifyEnabled = false
        }
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    prefab {
        create("shadowhook") {
            headers = "src/main/cpp/include"
        }
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

afterEvaluate {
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
            register<MavenPublication>("shadowhook") {
                groupId = "com.bytedance.android"
                artifactId = "shadowhook"
                version = "2.0.1"

                from(components["release"])

                pom {
                    name = "ShadowHook"
                    description = "ShadowHook 2.0.1 built from source by exteraHook"
                    url = "https://github.com/bytedance/android-inline-hook"
                    licenses {
                        license {
                            name = "MIT License"
                            url = "https://github.com/exteraSquad/exteraHook/blob/main/third_party/shadowhook/LICENSE"
                        }
                    }
                    scm {
                        connection = "scm:git:https://github.com/exteraSquad/exteraHook.git"
                        url = "https://github.com/exteraSquad/exteraHook/tree/main/third_party/shadowhook"
                    }
                }
            }
        }
    }
}
