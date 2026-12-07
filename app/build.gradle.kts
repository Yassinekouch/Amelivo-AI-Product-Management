plugins { id("com.android.application") }
android {
    namespace = "org.milo.prototype"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.milo.prototype"
        minSdk = 28
        targetSdk = 35
        versionCode = 4
        versionName = "0.4-amelivo"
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
