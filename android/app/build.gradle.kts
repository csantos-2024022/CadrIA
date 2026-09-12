import java.io.File
import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

abstract class ValidateCadriaReleaseConfig : DefaultTask() {
    @get:Internal abstract val backendUrl: Property<String>
    @get:Internal abstract val appToken: Property<String>
    @get:Internal abstract val keystorePath: Property<String>
    @get:Internal abstract val keystorePassword: Property<String>
    @get:Internal abstract val signingKeyAlias: Property<String>
    @get:Internal abstract val signingKeyPassword: Property<String>

    @TaskAction
    fun validate() {
        val productionUrl = backendUrl.orNull?.trim().orEmpty()
        require(productionUrl.startsWith("https://") && productionUrl.removePrefix("https://").isNotBlank()) {
            "CADRIA_BACKEND_URL must be a non-empty HTTPS URL for release builds."
        }
        require(appToken.orNull?.isNotBlank() == true) {
            "CADRIA_APP_TOKEN is required for release builds."
        }
        val signingStore = keystorePath.orNull?.trim().orEmpty()
        require(signingStore.isNotBlank() && File(signingStore).isFile) {
            "CADRIA_KEYSTORE_FILE must point to an existing keystore outside Git."
        }
        require(keystorePassword.orNull?.isNotBlank() == true) {
            "CADRIA_KEYSTORE_PASSWORD is required for release builds."
        }
        require(signingKeyAlias.orNull?.isNotBlank() == true) {
            "CADRIA_KEY_ALIAS is required for release builds."
        }
        require(signingKeyPassword.orNull?.isNotBlank() == true) {
            "CADRIA_KEY_PASSWORD is required for release builds."
        }
    }
}

fun quotedBuildConfig(value: String): String = "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val localReleaseProperties = Properties().apply {
    val propertiesFile = rootProject.file("cadria-release.properties")
    if (propertiesFile.isFile) propertiesFile.inputStream().use(::load)
}

fun cadriaSetting(name: String) = providers.gradleProperty(name)
    .orElse(providers.environmentVariable(name))
    .orElse(providers.provider { localReleaseProperties.getProperty(name).orEmpty() })

val configuredBackendUrl = cadriaSetting("CADRIA_BACKEND_URL")
val configuredAppToken = cadriaSetting("CADRIA_APP_TOKEN")
val configuredKeystoreFile = cadriaSetting("CADRIA_KEYSTORE_FILE")
val configuredKeystorePassword = cadriaSetting("CADRIA_KEYSTORE_PASSWORD")
val configuredKeyAlias = cadriaSetting("CADRIA_KEY_ALIAS")
val configuredKeyPassword = cadriaSetting("CADRIA_KEY_PASSWORD")

android {
    namespace = "com.cadria.app"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.cadria.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "1.1.2-rc1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file(configuredKeystoreFile.getOrElse("__missing_cadria_release_keystore__"))
            storePassword = configuredKeystorePassword.getOrElse("")
            keyAlias = configuredKeyAlias.getOrElse("")
            keyPassword = configuredKeyPassword.getOrElse("")
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "BACKEND_URL", quotedBuildConfig(configuredBackendUrl.getOrElse("http://192.168.0.7:3000")))
            buildConfigField("String", "APP_TOKEN", quotedBuildConfig(configuredAppToken.getOrElse("")))
            manifestPlaceholders["usesCleartextTraffic"] = "true"
        }
        release {
            buildConfigField("String", "BACKEND_URL", quotedBuildConfig(configuredBackendUrl.getOrElse("")))
            buildConfigField("String", "APP_TOKEN", quotedBuildConfig(configuredAppToken.getOrElse("")))
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

val validateCadriaReleaseConfig = tasks.register<ValidateCadriaReleaseConfig>("validateCadriaReleaseConfig") {
    group = "verification"
    description = "Validates CadrIA production URL, token, and release signing configuration."
    backendUrl.set(configuredBackendUrl)
    appToken.set(configuredAppToken)
    keystorePath.set(configuredKeystoreFile)
    keystorePassword.set(configuredKeystorePassword)
    signingKeyAlias.set(configuredKeyAlias)
    signingKeyPassword.set(configuredKeyPassword)
}

tasks.configureEach {
    if (name.contains("Release", ignoreCase = true) && name != validateCadriaReleaseConfig.name) {
        dependsOn(validateCadriaReleaseConfig)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("xyz.rementia:openwakeword:0.1.5")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
    implementation("dev.chrisbanes.haze:haze:1.4.0")
    implementation("dev.chrisbanes.haze:haze-materials:1.4.0")
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
