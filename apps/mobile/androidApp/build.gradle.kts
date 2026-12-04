plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val apiOrigin = providers.gradleProperty("knowledgeHubApiOrigin").orElse("").get()
val webOrigin = providers.gradleProperty("knowledgeHubWebOrigin").orElse(apiOrigin).get()
listOf(apiOrigin, webOrigin).filter(String::isNotEmpty).forEach {
    require(it.matches(Regex("https://[a-zA-Z0-9.:-]+"))) {
        "Knowledge Hub origins must be HTTPS origins without a path or trailing slash."
    }
}

android {
    namespace = "com.knowledgehub.android"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.knowledgehub.android"
        minSdk = 23
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "API_ORIGIN", "\"$apiOrigin\"")
        buildConfigField("String", "WEB_ORIGIN", "\"$webOrigin\"")
    }
    providers.gradleProperty("knowledgeHubDebugTlsDir").orNull?.let { directory ->
        sourceSets.named("debug") {
            manifest.srcFile(file("$directory/AndroidManifest.xml"))
            res.directories.add("$directory/res")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3:1.4.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.navigation3:navigation3-ui:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    // Espresso 3.7 supports current Android input APIs and shares this dependency with the app.
    constraints {
        implementation("androidx.concurrent:concurrent-futures:1.2.0")
    }
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.9.4")
}
