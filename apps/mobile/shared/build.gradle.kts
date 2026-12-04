import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    kotlin("multiplatform") version "2.4.21"
    kotlin("plugin.serialization") version "2.4.21"
    id("com.android.kotlin.multiplatform.library") version "9.5.3"
}

kotlin {
    android {
        namespace = "com.knowledgehub.shared"
        compileSdk = 37
        minSdk = 23
        withHostTest {}
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            val smokeOrigin = providers.gradleProperty("mobileSmokeOrigin")
            val smokeCertificate = providers.gradleProperty("mobileSmokeCertificate")
            if (smokeOrigin.isPresent && smokeCertificate.isPresent) {
                instrumentationRunnerArguments["mobileSmokeOrigin"] = smokeOrigin.get()
                instrumentationRunnerArguments["mobileSmokeCertificate"] = smokeCertificate.get()
            }
        }
    }

    val xcframework = XCFramework("KnowledgeHubShared")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KnowledgeHubShared"
            isStatic = true
            xcframework.add(this)
        }
    }

    sourceSets {
        val ktorVersion = "3.6.2"
        commonMain.dependencies {
            implementation("io.ktor:ktor-client-core:$ktorVersion")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
        }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:$ktorVersion")
        }
        named("androidDeviceTest") {
            dependencies {
                implementation("androidx.test.ext:junit:1.3.0")
                implementation("androidx.test:runner:1.7.0")
            }
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:$ktorVersion")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("io.ktor:ktor-client-mock:$ktorVersion")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
        }
    }
}

tasks.withType<Test>().configureEach {
    val spec = rootProject.layout.projectDirectory.file("../../docs/api/v1.openapi.json")
    inputs.file(spec).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("knowledgeHub.openApiSpec", spec.asFile.absolutePath)
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    filter.excludeTestsMatching("*IosLiveApiTest*")
}
