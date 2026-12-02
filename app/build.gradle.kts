import java.io.InputStreamReader
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val releaseKeystoreProps: Properties? = run {
    val envPath = System.getenv("READMC_KEYSTORE_PATH")
    val envStorePw = System.getenv("READMC_KEYSTORE_PASSWORD")
    val envAlias = System.getenv("READMC_KEY_ALIAS")
    val envKeyPw = System.getenv("READMC_KEY_PASSWORD")
    if (!envPath.isNullOrBlank() && !envStorePw.isNullOrBlank() && !envAlias.isNullOrBlank() && !envKeyPw.isNullOrBlank()) {
        Properties().apply {
            setProperty("storeFile", envPath)
            setProperty("storePassword", envStorePw)
            setProperty("keyAlias", envAlias)
            setProperty("keyPassword", envKeyPw)
        }
    } else {
        val homeDir = System.getenv("USERPROFILE") ?: System.getProperty("user.home")
        val propsFile = file("$homeDir/.readmc-keystore/keystore.properties")
        if (propsFile.exists()) {
            Properties().apply {
                InputStreamReader(propsFile.inputStream(), Charsets.UTF_8).use { load(it) }
            }
        } else {
            null
        }
    }
}

android {
    namespace = "io.github.qwertyklave.readmc"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.qwertyklave.readmc"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.0.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystoreProps != null) {
            create("release") {
                storeFile = file(releaseKeystoreProps.getProperty("storeFile"))
                storePassword = releaseKeystoreProps.getProperty("storePassword")
                keyAlias = releaseKeystoreProps.getProperty("keyAlias")
                keyPassword = releaseKeystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isDebuggable = true
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    gradle.taskGraph.whenReady {
        val buildingReleasePackage = allTasks.any {
            it.name.equals("packageRelease", ignoreCase = true) ||
                it.name.equals("bundleRelease", ignoreCase = true)
        }
        if (buildingReleasePackage && releaseKeystoreProps == null) {
            throw GradleException("Release signing configuration missing! Check ~/.readmc-keystore/keystore.properties or READMC_KEYSTORE_* env vars.")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("debug").assets.srcDir("$projectDir/schemas")
        getByName("test").assets.srcDir("$projectDir/schemas")
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.jvmArgs("-Duser.language=en", "-Duser.country=US")
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}

// ============================================================================
// SECURITY & DATA PERSISTENCE VERIFICATION GATES
// ============================================================================

val allowedStandardPermissions = setOf(
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.WAKE_LOCK"
)

fun verifyMergedManifestFile(manifestFile: File, expectedPackage: String, isRelease: Boolean) {
    if (!manifestFile.exists()) {
        throw GradleException("Merged manifest not found at: ${manifestFile.absolutePath}")
    }
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }
    val doc = factory.newDocumentBuilder().parse(manifestFile)
    val androidNs = "http://schemas.android.com/apk/res/android"
    val mergedPkg = doc.documentElement.getAttribute("package")
    if (mergedPkg != expectedPackage) {
        throw GradleException("SECURITY GATE FAILED: expected package '$expectedPackage', found '$mergedPkg'")
    }

    val dynamicReceiverPerm = "$expectedPackage.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    val declaredPerms = doc.getElementsByTagName("permission")
    var hasSignatureDynamicPerm = false
    for (i in 0 until declaredPerms.length) {
        val el = declaredPerms.item(i) as Element
        val permName = el.getAttributeNS(androidNs, "name")
        val protLevel = el.getAttributeNS(androidNs, "protectionLevel")
        if (permName == dynamicReceiverPerm && protLevel == "signature") {
            hasSignatureDynamicPerm = true
        } else {
            throw GradleException("SECURITY GATE FAILED: Unexpected <permission> declared: $permName (protectionLevel=$protLevel)")
        }
    }

    val usesPerms = doc.getElementsByTagName("uses-permission")
    val foundPerms = mutableListOf<String>()
    for (i in 0 until usesPerms.length) {
        val el = usesPerms.item(i) as Element
        val name = el.getAttributeNS(androidNs, "name")
        foundPerms.add(name)
    }

    val usesPermsSdk23 = doc.getElementsByTagName("uses-permission-sdk-23")
    if (usesPermsSdk23.length > 0) {
        throw GradleException("Unexpected <uses-permission-sdk-23> found in merged manifest.")
    }

    val unexpected = foundPerms.filter { perm ->
        perm !in allowedStandardPermissions && !(perm == dynamicReceiverPerm && hasSignatureDynamicPerm)
    }
    if (unexpected.isNotEmpty()) {
        throw GradleException(
            "SECURITY GATE FAILED: Unauthorized permission(s) in merged manifest: $unexpected. " +
                "Allowed closed set: $allowedStandardPermissions (+ app-private signature $dynamicReceiverPerm)"
        )
    }

    val appNodes = doc.getElementsByTagName("application")
    if (appNodes.length != 1) {
        throw GradleException("Expected exactly 1 <application> tag in merged manifest.")
    }
    val appEl = appNodes.item(0) as Element
    val allowBackup = appEl.getAttributeNS(androidNs, "allowBackup")
    if (allowBackup != "false") {
        throw GradleException("SECURITY GATE FAILED: android:allowBackup must be 'false', found '$allowBackup'")
    }
    val cleartext = appEl.getAttributeNS(androidNs, "usesCleartextTraffic")
    if (cleartext != "false") {
        throw GradleException("SECURITY GATE FAILED: android:usesCleartextTraffic must be 'false', found '$cleartext'")
    }
    if (isRelease) {
        val debuggable = appEl.getAttributeNS(androidNs, "debuggable")
        if (debuggable == "true") {
            throw GradleException("SECURITY GATE FAILED: release manifest must not have android:debuggable='true'")
        }
    }

    val providers = doc.getElementsByTagName("provider")
    for (i in 0 until providers.length) {
        val p = providers.item(i) as Element
        val name = p.getAttributeNS(androidNs, "name")
        val exported = p.getAttributeNS(androidNs, "exported")
        if (exported == "true") {
            throw GradleException("SECURITY GATE FAILED: Exported ContentProvider not allowed: $name")
        }
        if (name.contains("FileProvider", ignoreCase = true)) {
            throw GradleException("SECURITY GATE FAILED: FileProvider is prohibited: $name")
        }
    }

    val activities = doc.getElementsByTagName("activity")
    for (i in 0 until activities.length) {
        val act = activities.item(i) as Element
        val name = act.getAttributeNS(androidNs, "name")
        val exported = act.getAttributeNS(androidNs, "exported")
        val isDebugPreview = !isRelease && name == "androidx.compose.ui.tooling.PreviewActivity"
        if (exported == "true" && !name.endsWith("MainActivity") && !isDebugPreview) {
            throw GradleException("SECURITY GATE FAILED: Unexpected exported activity: $name")
        }
    }

    val services = doc.getElementsByTagName("service")
    for (i in 0 until services.length) {
        val svc = services.item(i) as Element
        val name = svc.getAttributeNS(androidNs, "name")
        val exported = svc.getAttributeNS(androidNs, "exported")
        if (exported == "true" && !name.endsWith("PlaybackService")) {
            throw GradleException("SECURITY GATE FAILED: Unexpected exported service: $name")
        }
    }

    val receivers = doc.getElementsByTagName("receiver")
    for (i in 0 until receivers.length) {
        val rec = receivers.item(i) as Element
        val name = rec.getAttributeNS(androidNs, "name")
        val exported = rec.getAttributeNS(androidNs, "exported")
        if (exported == "true") {
            throw GradleException("SECURITY GATE FAILED: Unexpected exported receiver: $name")
        }
    }
}

val verifyMergedManifestDebug by tasks.registering {
    dependsOn("processDebugMainManifest")
    doLast {
        val manifest = fileTree(layout.buildDirectory.dir("intermediates/merged_manifest/debug")) {
            include("**/AndroidManifest.xml")
        }.singleFile
        verifyMergedManifestFile(manifest, "io.github.qwertyklave.readmc.debug", isRelease = false)
        logger.lifecycle("SECURITY GATE PASSED (debug): ${manifest.name} permissions verified.")
    }
}

val verifyMergedManifestRelease by tasks.registering {
    dependsOn("processReleaseMainManifest")
    doLast {
        val manifest = fileTree(layout.buildDirectory.dir("intermediates/merged_manifest/release")) {
            include("**/AndroidManifest.xml")
        }.singleFile
        verifyMergedManifestFile(manifest, "io.github.qwertyklave.readmc", isRelease = true)
        logger.lifecycle("SECURITY GATE PASSED (release): ${manifest.name} permissions verified.")
    }
}

val verifyNoDestructiveMigration by tasks.registering {
    doLast {
        val srcDir = file("src/main")
        val offending = fileTree(srcDir) {
            include("**/*.kt", "**/*.java")
        }.files.filter { f ->
            f.readText(Charsets.UTF_8).contains("fallbackToDestructiveMigration")
        }
        if (offending.isNotEmpty()) {
            throw GradleException(
                "DATA PERSISTENCE GATE FAILED: fallbackToDestructiveMigration found in: " +
                    offending.joinToString { it.relativeTo(projectDir).path }
            )
        }
        logger.lifecycle("DATA PERSISTENCE GATE PASSED: no destructive migration calls found.")
    }
}

val verifyNoNetworkLibraries by tasks.registering {
    doLast {
        val forbiddenTokens = listOf(
            "okhttp",
            "retrofit",
            "firebase",
            "crashlytics",
            "analytics",
            "admob",
            "play-services-ads",
            "coil-network",
            "media3-datasource-okhttp",
            "media3-datasource-cronet",
            "ktor-client",
            "volley",
            "sentry",
            "bugsnag"
        )
        val runtimeConfig = configurations.getByName("releaseRuntimeClasspath")
        val resolvedIds = runtimeConfig.incoming.resolutionResult.allComponents.map {
            it.moduleVersion?.toString()?.lowercase() ?: ""
        }
        val violations = resolvedIds.filter { id ->
            forbiddenTokens.any { token -> id.contains(token) }
        }
        if (violations.isNotEmpty()) {
            throw GradleException("NETWORK GATE FAILED: forbidden dependencies resolved: $violations")
        }
        logger.lifecycle("NETWORK GATE PASSED: 0 forbidden network/telemetry dependencies in releaseRuntimeClasspath (${resolvedIds.size} components checked).")
    }
}

val verifyNoWebViewUsage by tasks.registering {
    doLast {
        val srcDir = file("src/main")
        val offending = fileTree(srcDir) {
            include("**/*.kt", "**/*.java", "**/*.xml")
        }.files.filter { f ->
            val content = f.readText(Charsets.UTF_8)
            content.contains("android.webkit") || content.contains("WebView")
        }
        if (offending.isNotEmpty()) {
            throw GradleException(
                "WEBVIEW GATE FAILED: WebView / android.webkit reference found in: " +
                    offending.joinToString { it.relativeTo(projectDir).path }
            )
        }
        logger.lifecycle("WEBVIEW GATE PASSED: zero WebView / android.webkit usage in src/main.")
    }
}

tasks.named("check") {
    dependsOn(verifyMergedManifestDebug, verifyNoDestructiveMigration, verifyNoNetworkLibraries, verifyNoWebViewUsage)
}

afterEvaluate {
    tasks.findByName("assembleRelease")?.dependsOn(
        verifyMergedManifestRelease,
        verifyNoDestructiveMigration,
        verifyNoNetworkLibraries,
        verifyNoWebViewUsage
    )
}
