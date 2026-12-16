plugins { id("com.android.application"); id("com.chaquo.python") }
android {
    namespace = "org.milo.prototype"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.milo.prototype"
        minSdk = 28
        targetSdk = 35
        versionCode = 4
        versionName = "0.4-amelivo"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        val zeroRetentionEndpoint = providers.gradleProperty("miloZeroRetentionEndpoint").orElse("").get()
        require(zeroRetentionEndpoint.isEmpty() || zeroRetentionEndpoint.startsWith("https://")) {
            "miloZeroRetentionEndpoint must be the HTTPS address of the confirmed zero-retention deployment"
        }
        buildConfigField("String", "ZERO_RETENTION_ENDPOINT", "\"" + zeroRetentionEndpoint.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
        testInstrumentationRunner = providers.gradleProperty("miloTestRunner").orElse("org.milo.prototype.BookingInstrumentation").get()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes { release { isMinifyEnabled = false } }
    buildFeatures { buildConfig = true }
}
dependencies { testImplementation("junit:junit:4.13.2") }

// Bundle the very same agent and validators used by the desktop gateway.
// Only the listed source files are included: never server keys, logs or tests.
val mobileCore by tasks.registering(Sync::class) {
    from(rootProject.file("server")) { include("agent.py", "generation.py", "milo_server.py", "step_trace.py") }
    into(layout.buildDirectory.dir("generated/mobileCore"))
}
chaquopy {
    defaultConfig { version = "3.13" }
    sourceSets.getByName("main") { srcDir(layout.buildDirectory.dir("generated/mobileCore")) }
}
tasks.configureEach { if (name.startsWith("merge") && name.endsWith("PythonSources")) dependsOn(mobileCore) }
