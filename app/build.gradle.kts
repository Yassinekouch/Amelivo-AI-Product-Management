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
