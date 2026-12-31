import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.watchvoice.assistant"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig { applicationId = "dev.watchvoice.assistant"; minSdk = 31; targetSdk = 36; versionCode = 3; versionName = "0.2.1-alpha"; ndk { abiFilters += "arm64-v8a" } }
    // The key of the releases is not in the repository. WATCH_ASSISTANT_SIGNING names a file with storeFile, storePassword and keyAlias.
    // Without it the release is signed with the debug key of this computer. A release is not debuggable, so the keys in it cannot be read over USB.
    val signing = providers.environmentVariable("WATCH_ASSISTANT_SIGNING").orNull?.let(::File)
    if (signing != null) {
        val own = Properties().apply { signing.inputStream().use(::load) }
        signingConfigs.create("release") {
            storeFile = signing.resolveSibling(own.getProperty("storeFile"))
            storePassword = own.getProperty("storePassword")
            keyAlias = own.getProperty("keyAlias")
            keyPassword = own.getProperty("storePassword")
        }
    }
    buildTypes.getByName("release") { signingConfig = signingConfigs.getByName(if (signing != null) "release" else "debug") }
    buildFeatures { compose = true }
    testOptions.unitTests.isIncludeAndroidResources = true
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    systemProperty("voice.lib", rootDir.resolve("native/build/host/libvoice.so").path)
    systemProperty("voice.models", projectDir.resolve("src/main/assets").path)
    systemProperty("voice.recording", rootDir.resolve("../recordings/015615.opus80").path)
    systemProperty("voice.shots", layout.buildDirectory.dir("shots").get().asFile.path)
    testLogging { showStandardStreams = true; events("failed", "skipped"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(platform("androidx.compose:compose-bom:2025.10.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
