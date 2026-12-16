import org.gradle.api.tasks.compile.JavaCompile
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

plugins {
    alias(libs.plugins.android.application)
}


// Generate a new version for each Gradle invocation (including assembleDebug/assembleRelease).
// VERSION_NAME is the requested UTC timestamp: yyyyMMddHHmm.
// Android versionCode is limited to 2,100,000,000, so it uses epoch seconds since 2020-01-01.
// This keeps it numeric, monotonic and within the Android/Play limit for the foreseeable future.
val buildInstant = Instant.now()
val generatedVersionName = DateTimeFormatter.ofPattern("yyyyMMddHHmm")
    .withZone(ZoneOffset.UTC)
    .format(buildInstant)
val generatedVersionCodeLong = ChronoUnit.SECONDS.between(
    Instant.parse("2020-01-01T00:00:00Z"),
    buildInstant
)
check(generatedVersionCodeLong in 1L..2_100_000_000L) {
    "Generated Android versionCode is outside the supported range: $generatedVersionCodeLong"
}
val generatedVersionCode = generatedVersionCodeLong.toInt()

android {
    namespace = "com.onex.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.onex.app"
        minSdk = 24
        targetSdk = 34
        versionCode = generatedVersionCode
        versionName = generatedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Public OneX HTTPS origin (no trailing slash).
        buildConfigField(
            "String",
            "ONEX_API_BASE_URL",
            "\"https://onex-app.com\""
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
    implementation(libs.androidx.drawerlayout)
    implementation(libs.play.app.update)
    implementation(libs.zxing.core)
    implementation(libs.androidx.room.runtime)
    annotationProcessor(libs.androidx.room.compiler)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.google.mlkit.barcode.scanning)
}

// Explicit verification entry point: run ./gradlew :app:checkDeprecatedApiUsage
tasks.register("checkDeprecatedApiUsage") {
    group = "verification"
    description = "Compiles Java sources with deprecation warnings treated as errors."
    dependsOn("compileDebugJavaWithJavac")
}
