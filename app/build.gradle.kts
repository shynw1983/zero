import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.zero.todo"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.zero.todo"
        minSdk = 26
        targetSdk = 35
        versionCode = 101
        versionName = "2.31.1"

        if (providers.gradleProperty("zeroArm64Only").orNull == "true") {
            ndk.abiFilters.add("arm64-v8a")
        }

        val localProps = Properties().apply {
            val file = rootProject.file("local.properties")
            if (file.exists()) {
                file.inputStream().use(::load)
            }
        }
        val cloud = Properties().apply {
            rootProject.file("cloud/supabase.properties").inputStream().use(::load)
        }
        fun cloudValue(name: String) = System.getenv(name)?.ifBlank { null } ?: cloud.getProperty(name, "")
        val cloudUrl = cloudValue("SUPABASE_URL")
        val cloudKey = cloudValue("SUPABASE_PUBLISHABLE_KEY")
        require((cloudUrl.isEmpty() && cloudKey.isEmpty()) ||
            (cloudUrl.matches(Regex("https://[a-z0-9-]+[.]supabase[.]co")) && cloudKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+"))))
        buildConfigField("String", "SUPABASE_URL", "\"$cloudUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$cloudKey\"")
        val mapsApiKey = localProps.getProperty("MAPS_API_KEY")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: System.getenv("MAPS_API_KEY")
            ?: ""
        manifestPlaceholders["MAPS_API_KEY"] = mapsApiKey
        val amapApiKey = (localProps.getProperty("AMAP_API_KEY") ?: System.getenv("AMAP_API_KEY"))
            ?.trim()?.takeIf { it.matches(Regex("[a-fA-F0-9]{32}")) }.orEmpty()
        buildConfigField("String", "AMAP_API_KEY", "\"$amapApiKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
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

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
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
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose + Material 3 + Material 3 Adaptive
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    implementation(libs.androidx.compose.material.icons.extended)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Hilt DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // Room + KSP
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // Jetpack Glance (Home Screen Widgets)
    implementation(libs.androidx.glance.appwidget)
    implementation("androidx.core:core-remoteviews:1.1.0")
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.glance.material3)

    // Location & Geofencing (with LocationManager fallback on non-GMS devices)
    implementation(libs.play.services.location)
    implementation(libs.play.services.maps)
    implementation(libs.mapbox.maps)
    implementation(libs.amap.maps)
    // AMap's Maven JAR references FastMath without declaring it as a dependency.
    implementation(libs.jafama)

    // Unit Tests (JVM + Robolectric for in-memory Room DB verification)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)

    // Instrumentation / Compose Debug
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Every Android release has a reviewed browser/iOS counterpart in the same checkout.
val reviewedWebBaseline = rootProject.layout.projectDirectory.file("web/android-baseline")
val androidReleaseName = android.defaultConfig.versionName
val verifyWebReleaseBaseline by tasks.registering {
    inputs.file(reviewedWebBaseline)
    inputs.property("androidVersion", androidReleaseName.orEmpty())
    doLast {
        check(reviewedWebBaseline.asFile.readText().trim() == androidReleaseName) {
            "Port the shared release changes and update web/android-baseline before packaging ZERO."
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(verifyWebReleaseBaseline)
}
