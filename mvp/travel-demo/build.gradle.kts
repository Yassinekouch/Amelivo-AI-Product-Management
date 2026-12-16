plugins { id("com.android.application") }
android {
    namespace="org.amelivo.travel"
    compileSdk=37
    defaultConfig { applicationId="org.amelivo.travel"; minSdk=28; targetSdk=35; versionCode=1; versionName="1.0-demo" }
    compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
}
