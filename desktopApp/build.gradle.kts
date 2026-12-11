import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
    sourceSets {
        named("main") {
            kotlin.srcDir("../shared-ui/src/main/kotlin")
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.foundation)
    implementation(compose.ui)
    implementation(compose.runtime)
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
}

compose.desktop {
    application {
        mainClass = "com.hghubx.studio.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "HGhubX Studio"
            packageVersion = "2.0.1"
            description = "HGhubX Studio v2.0.1 — Source Checker, Auto-Healer & AI Builder"
            vendor = "HGhubX"

            // Include full JDK modules so HTTPS/TLS (OkHttp), BouncyCastle, AWT FileDialog, and Zip work out of the box.
            includeAllModules = true

            windows {
                menuGroup = "HGhubX Studio"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "8d9c4b1e-5a3f-4c2e-9b7a-1e6d2f8a3c50"
            }
        }

        buildTypes.release.proguard {
            isEnabled.set(false)
        }
    }
}
