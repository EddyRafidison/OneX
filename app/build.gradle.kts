import org.gradle.api.tasks.compile.JavaCompile

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.onex.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.onex.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Use your public OneXServer HTTPS origin (no trailing slash).
        buildConfigField(
            "String",
            "ONEX_API_BASE_URL",
            "\"https://VOTRE-DOMAINE-ONEXSERVER\""
        )
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Android Lint: fail the build for lint errors and warnings.
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

// Report deprecated Java APIs and fail compilation if this source uses any.
tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Werror"))
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.vectordrawable)
    implementation(libs.androidx.lifecycle.livedata)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation.fragment)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.navigation.ui)
}

// Explicit verification entry point: run ./gradlew :app:checkDeprecatedApiUsage
tasks.register("checkDeprecatedApiUsage") {
    group = "verification"
    description = "Compiles Java sources with deprecation warnings treated as errors."
    dependsOn("compileDebugJavaWithJavac")
}
