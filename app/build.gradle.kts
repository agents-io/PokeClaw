import jdk.internal.net.http.common.Log.channel
import org.jetbrains.kotlin.konan.properties.hasProperty
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
}

fun readLocalOrEnvString(key: String, defaultValue: String = ""): String {
    val props = Properties().apply {
        File("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
    }
    return System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: props.getProperty(key, defaultValue).trim()
}

fun readLocalOrEnvInt(key: String, defaultValue: Int): Int {
    return readLocalOrEnvString(key).toIntOrNull() ?: defaultValue
}

/**
 * Read one value from local.properties, keeping it exactly as written in the
 * file instead of applying java.util.Properties escape processing.
 *
 * The key/value split follows the .properties rules ("key=value",
 * "key: value" and "key value" are all accepted, the last definition wins),
 * but the value itself is not unescaped.
 */
fun readRawLocalProperty(key: String, file: File): String? {
    if (!file.exists()) return null
    var found: String? = null
    file.bufferedReader().forEachLine { line ->
        val trimmed = line.trimStart()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return@forEachLine
        // Properties ends the key at the first '=', ':' or whitespace.
        var end = 0
        while (end < trimmed.length &&
            trimmed[end] != '=' && trimmed[end] != ':' && !trimmed[end].isWhitespace()
        ) end++
        if (end == 0 || trimmed.substring(0, end) != key) return@forEachLine
        // Skip the separator and the whitespace around it.
        var start = end
        while (start < trimmed.length && trimmed[start].isWhitespace()) start++
        if (start < trimmed.length && (trimmed[start] == '=' || trimmed[start] == ':')) start++
        while (start < trimmed.length && trimmed[start].isWhitespace()) start++
        found = trimmed.substring(start).trim()
    }
    return found
}

/**
 * Normalize a keystore path that may be written in either spelling.
 *
 * Properties.load() treats "\" as an escape character, so a Windows path
 * written the natural way
 *
 *   KEYSTORE_FILE=C:\Users\me\app.keystore
 *
 * is read back as "C:Usersmeapp.keystore" -- the backslashes are consumed as
 * unknown escapes. The release build then fails with a confusing
 * "Keystore file 'C:\...\app\C:Usersmeapp.keystore' not found for signing
 * config 'release'"; the keystore is sitting right there on disk.
 *
 * A path may also be written in Properties' escaped spelling
 *
 *   KEYSTORE_FILE=C\:\\Users\\me\\app.keystore
 *
 * which Properties.load() decodes correctly. Both spellings are accepted
 * here: "\\" is collapsed to "\" and "\:" to ":", while a "\" that is not
 * part of an escape sequence is kept as it is.
 */
fun normalizeKeystorePath(value: String): String {
    val result = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val c = value[index]
        if (c == '\\' && index + 1 < value.length) {
            val next = value[index + 1]
            if (next == '\\' || next == ':') {
                result.append(next)
                index += 2
                continue
            }
        }
        result.append(c)
        index++
    }
    return result.toString()
}

/**
 * The keystore path from local.properties.
 *
 * Only this one value is read without Properties escape processing; every
 * other value keeps java.util.Properties semantics, so that a password
 * containing "\" or "\uXXXX" and the "key: value" / "key value" forms keep
 * working.
 */
fun readKeystorePath(file: File = rootProject.file("local.properties")): String {
    val raw = readRawLocalProperty("KEYSTORE_FILE", file) ?: return ""
    return normalizeKeystorePath(raw)
}

android {
    namespace = "io.agents.pokeclaw"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    signingConfigs {
        create("release") {
            val props = Properties().apply {
                rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
            }
            fun readSigningValue(key: String): String {
                return System.getenv(key)?.takeIf { it.isNotBlank() }
                    ?: props.getProperty(key, "").trim()
            }
            // The keystore path is the one value Properties cannot read
            // correctly on Windows -- see readKeystorePath(). Every other
            // signing value keeps Properties semantics, so a password
            // containing "\" or "\uXXXX" still decodes as before.
            val keystorePath = System.getenv("KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
                ?: readKeystorePath(rootProject.file("local.properties"))
            if (keystorePath.isNotEmpty()) {
                storeFile = file(keystorePath)
                storePassword = readSigningValue("KEYSTORE_PASSWORD")
                keyAlias = readSigningValue("KEY_ALIAS")
                keyPassword = readSigningValue("KEY_PASSWORD")
            }
        }
    }

    defaultConfig {
        applicationId = "io.agents.pokeclaw"
        minSdk = 28
        targetSdk = 36
        versionCode = readLocalOrEnvInt("POKECLAW_VERSION_CODE", 29)
        versionName = readLocalOrEnvString("POKECLAW_VERSION_NAME", "0.7.1")
        buildConfigField("String", "VERSION_INFO", getVersionGit())
        buildConfigField("String", "APP_ORIGIN", "\"PokeClaw by agents.io | github.com/agents-io/PokeClaw\"")
        buildConfigField("String", "BUILD_FINGERPRINT", "\"${getBuildFingerprint()}\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }


    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.constraintlayout)
    implementation(libs.gson)


    implementation(libs.oapi.sdk)
    implementation(libs.dingtalk)


    // LangChain4j (exclude JDK http-client, use OkHttp adapter for Android)
    implementation(libs.langchain4j.core)
    implementation(libs.langchain4j.openai) {
        exclude(group = "dev.langchain4j", module = "langchain4j-http-client-jdk")
    }
    implementation(libs.langchain4j.anthropic) {
        exclude(group = "dev.langchain4j", module = "langchain4j-http-client-jdk")
    }
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.utilcode)
    implementation(libs.ok2curl)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.mmkv)
    implementation(libs.adapter)
    implementation(libs.glide)
    implementation(libs.glide.transformations)
    implementation(libs.easyfloat)


    // Jetpack Compose
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // LiteRT-LM on-device LLM inference (Google AI Edge)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.10.0")

    // ZXing 二维码/条形码扫描
    implementation(libs.zxing)

    // NanoHTTPD 嵌入式 HTTP 服务器（局域网配置服务）
    implementation(libs.nanohttpd)


    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

tasks.register("injectBuildFingerprint") {
    doLast {
        val gitHash = try {
            val p = Runtime.getRuntime().exec("git rev-parse HEAD")
            val r = BufferedReader(InputStreamReader(p.inputStream))
            r.readLine()?.trim() ?: "unknown"
        } catch (_: Exception) { "unknown" }
        val ts = System.currentTimeMillis()
        val builder = System.getenv("BUILDER_ID") ?: System.getProperty("user.name") ?: "local"
        val fp = "t=$ts\nc=$gitHash\nb=$builder\nv=${android.defaultConfig.versionName}"
        val hexEncoded = fp.toByteArray().joinToString("") { "%02x".format(it) }
        file("src/main/assets/.pcfp").apply {
            parentFile.mkdirs()
            writeText(hexEncoded)
        }
    }
}
tasks.named("preBuild") { dependsOn("injectBuildFingerprint") }

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            if (output is com.android.build.api.variant.impl.VariantOutputImpl) {
                val versionName = android.defaultConfig.versionName ?: "0.0.0"
                val fileName = "PokeClaw_v${versionName}_${getDateTime()}.apk"
                println("output file name: $fileName")
                output.outputFileName.set(fileName)
            }
        }
    }
}

fun getVersionGit(): String {
    val process1 = Runtime.getRuntime().exec("git rev-parse --abbrev-ref HEAD")
    val reader1 = BufferedReader(InputStreamReader(process1.inputStream))
    val branch = reader1.readLine()?.trim()
    reader1.close()

    val process2 = Runtime.getRuntime().exec("git rev-parse HEAD")
    val reader2 = BufferedReader(InputStreamReader(process2.inputStream))
    val sha1 = reader2.readLine()?.trim()
    reader2.close()
    // 将数据拼接起来，如果只需要SHA-1 那么就可以不执行process1命令
    return "\"" + branch + "_" + sha1 + "\""
}

fun getBuildFingerprint(): String {
    val gitHash = try {
        val p = Runtime.getRuntime().exec("git rev-parse --short HEAD")
        val r = BufferedReader(InputStreamReader(p.inputStream))
        r.readLine()?.trim() ?: "unknown"
    } catch (_: Exception) { "unknown" }
    val ts = SimpleDateFormat("yyyyMMdd_HHmmss").format(Date())
    val builder = System.getenv("BUILDER_ID") ?: System.getProperty("user.name") ?: "local"
    return "$gitHash|$ts|$builder"
}

fun getDateTime(): String {
    val df = SimpleDateFormat("yyyyMMdd_HHmmss");
    return df.format(Date());
}

fun getParameter(key: String, defaultValue: String): String {
    var value = defaultValue
    val hasProperty = project.hasProperty(key)
    if (hasProperty) {
        val property = project.properties[key] as String?
        if (!property.isNullOrEmpty()) {
            value = property
            println("get property[$key]from project:$value")
            return value
        }
    }
    val localPropertiesFile = project.rootProject.file("local.properties")
    val localProperties = Properties()
    if (localPropertiesFile.exists()) {
        localProperties.load(localPropertiesFile.inputStream())
        val hasLocalProperty = localProperties.hasProperty(key)
        if (hasLocalProperty) {
            val property = localProperties[key] as String?
            if (!property.isNullOrEmpty()) {
                value = property
                println("get property[$key]from local:$value")
                return value
            }
        }
    }
    println("get property[$key] from default:$value")
    return value
}
