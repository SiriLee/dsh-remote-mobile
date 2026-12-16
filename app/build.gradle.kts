import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val webViewEngineVersion = "146.0.7680.164"
val webViewEngineAsset = "dsh-webview-$webViewEngineVersion.apk"
val webViewEngineUrl =
    "https://github.com/JonaNorman/WebViewPackage/releases/download/google/" +
        "146.0.7680.164_min29_arm32%2B64.apk"
val webViewEngineSha256 = "8c6fad2d59553f5cd8b00065321bfbf912fb2e90b07076326b57a8449afed221"
val webViewEngineSize = 229131407L
val generatedWebViewAssets = layout.buildDirectory.dir("generated/webviewEngine/assets")

fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 20)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

val fetchWebViewEngine = tasks.register("fetchWebViewEngine") {
    group = "webview"
    description = "Downloads and verifies the bundled WebView engine."
    val target = generatedWebViewAssets.map { it.file(webViewEngineAsset) }
    inputs.property("url", webViewEngineUrl)
    inputs.property("sha256", webViewEngineSha256)
    inputs.property("size", webViewEngineSize)
    outputs.file(target)
    doLast {
        val output = target.get().asFile
        if (output.isFile &&
            output.length() == webViewEngineSize &&
            sha256(output) == webViewEngineSha256
        ) {
            logger.lifecycle("WebView engine already verified: ${output.name}")
            return@doLast
        }
        output.parentFile.mkdirs()
        val temporary = File(temporaryDir, "$webViewEngineAsset.part")
        try {
            val connection = URI(webViewEngineUrl).toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = true
                connection.connectTimeout = 30_000
                connection.readTimeout = 300_000
                connection.setRequestProperty("User-Agent", "dsh-remote-build")
                connection.inputStream.use { input ->
                    temporary.outputStream().use { outputStream ->
                        input.copyTo(outputStream, 1 shl 20)
                    }
                }
            } finally {
                connection.disconnect()
            }
            val actual = sha256(temporary)
            if (actual != webViewEngineSha256) {
                throw GradleException(
                    "WebView engine checksum mismatch: expected $webViewEngineSha256, got $actual",
                )
            }
            if (temporary.length() != webViewEngineSize) {
                throw GradleException(
                    "WebView engine size mismatch: expected $webViewEngineSize, got ${temporary.length()}",
                )
            }
            temporary.copyTo(output, overwrite = true)
        } finally {
            temporary.delete()
        }
    }
}

val releaseKeystorePath = System.getenv("DSH_REMOTE_KEYSTORE_PATH")

android {
    namespace = "dev.slev.dshremote"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "dev.slev.dshremote"
        minSdk = 29
        targetSdk = 36
        versionCode = 4
        versionName = "1.1.2"
        buildConfigField("String", "WEBVIEW_ENGINE_ASSET", "\"$webViewEngineAsset\"")
        buildConfigField("String", "WEBVIEW_ENGINE_SHA256", "\"$webViewEngineSha256\"")
        buildConfigField("long", "WEBVIEW_ENGINE_SIZE", "${webViewEngineSize}L")
    }

    signingConfigs {
        if (!releaseKeystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = System.getenv("DSH_REMOTE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DSH_REMOTE_KEY_ALIAS")
                keyPassword = System.getenv("DSH_REMOTE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    sourceSets {
        getByName("main") {
            assets.srcDir(generatedWebViewAssets)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.webkit)
    // 0.1.0 keeps WebView in single-process mode. Newer builds enable
    // multi-process WebView, which fails to render on Huawei HarmonyOS 4.2.
    implementation(libs.webviewup.core)
    implementation(libs.material)

    implementation(libs.zxing.embedded)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.json)
}

tasks.matching {
    it.name != "fetchWebViewEngine" &&
        (it.name.contains("Assets", ignoreCase = true) ||
            it.name.contains("Lint", ignoreCase = true))
}.configureEach {
    dependsOn(fetchWebViewEngine)
}
