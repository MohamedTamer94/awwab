pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // GeckoView (Firefox's engine) for the Awwab browser.
        maven("https://maven.mozilla.org/maven2/") {
            content { includeGroup("org.mozilla.geckoview") }
        }
        // SPAKE2 (BoringSSL, LGPL-3.0) for Fortress setup over Wireless debugging; nothing else comes from JitPack.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.MuntashirAkon.spake2-java") }
        }
    }
}

rootProject.name = "Awwab"
include(":app")
