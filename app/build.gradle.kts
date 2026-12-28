import java.util.Properties

plugins { id("com.android.application") }

android {
    namespace = "dev.fitcall.airbuzz"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.fitcall.airbuzz"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    // The key stays outside the repository: airbuzz.signing names a properties file that describes it.
    val signing = providers.gradleProperty("airbuzz.signing").orNull?.let { path ->
        Properties().apply { file(path).inputStream().use(::load) }
    }
    if (signing != null) signingConfigs.create("release") {
        storeFile = file(signing.getProperty("storeFile"))
        storePassword = signing.getProperty("storePassword")
        keyAlias = signing.getProperty("keyAlias")
        keyPassword = signing.getProperty("keyPassword")
        enableV3Signing = true
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":fitbit_air_core"))
    testImplementation("junit:junit:4.13.2")
}
