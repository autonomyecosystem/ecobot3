import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val signingFile = rootProject.file("signing.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use { load(it) } }
android {
    namespace = "it.ecobot.controller"
    compileSdk = 36
    defaultConfig {
        applicationId = "it.ecobot.controller"
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    if (signingFile.exists()) signingConfigs.create("upload") {
        storeFile = rootProject.file(signing.getProperty("storeFile"))
        storePassword = signing.getProperty("storePassword")
        keyAlias = signing.getProperty("keyAlias")
        keyPassword = signing.getProperty("keyPassword")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signingFile.exists()) signingConfig = signingConfigs.getByName("upload")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/firmwareAssets"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/privacyAssets"))
    lint { abortOnError = true }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.github.mik3y:usb-serial-for-android:3.10.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.09.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
val packageFirmware by tasks.registering(Exec::class) {
    val repo = rootProject.projectDir.parentFile
    inputs.file(repo.resolve("tools/package-firmware.py"))
    inputs.files(listOf("d1mini_mx1919", "esp12e_l293d", "d1mini_dual_pwm").map { repo.resolve("build/$it") })
    outputs.dir(layout.buildDirectory.dir("generated/firmwareAssets"))
    commandLine("python3", repo.resolve("tools/package-firmware.py"), "--out", layout.buildDirectory.dir("generated/firmwareAssets").get().asFile)
}
tasks.named("preBuild").configure { dependsOn(packageFirmware) }
val packagePrivacy by tasks.registering(Sync::class) {
    from(rootProject.projectDir.parentFile.resolve("store/privacy-it.html"))
    into(layout.buildDirectory.dir("generated/privacyAssets"))
}
tasks.named("preBuild").configure { dependsOn(packagePrivacy) }
