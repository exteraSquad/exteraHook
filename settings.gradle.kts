@file:Suppress("UnstableApiUsage")

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
    plugins {
        id("com.android.application") version "8.12.0"
        id("com.android.library") version "8.12.0"
        id("org.jetbrains.kotlin.android") version "2.1.21"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "exteraHook"

includeBuild("third_party/LSPlant-master") {
    dependencySubstitution {
        substitute(module("com.exteragram.hook.thirdparty:lsplant"))
            .using(project(":lsplant"))
    }
}

include(":exterahook")
project(":exterahook").projectDir = file("hook-core")
include(":shadowhook")
project(":shadowhook").projectDir = file("third_party/shadowhook")
include(":test-host")
