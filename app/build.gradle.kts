import java.util.Properties

plugins { id("com.android.application") }

android {
    namespace = "io.github.somyo08.callnudge"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.somyo08.callnudge"
        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    // The key stays outside the repository: callnudge.signing names a properties file that describes it.
    val signing = providers.gradleProperty("callnudge.signing").orNull?.let { path ->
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
