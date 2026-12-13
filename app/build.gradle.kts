import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.secrets)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "nz.volunteer.mowroute"

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "nz.volunteer.mowroute"
        minSdk = 26
        targetSdk {
            version = release(37)
        }
        versionCode = 1
        versionName = "1.0.0"

        // Optional local-contacts.properties (git-ignored) keeps coordinator emails and phone numbers out of git.
        val contactsFile = rootProject.file("local-contacts.properties")
        val contactProps = Properties().apply {
            if (contactsFile.exists()) contactsFile.inputStream().use { load(it) }
        }
        fun propLiteral(key: String): String =
            "\"" + (contactProps.getProperty(key) ?: "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        buildConfigField("String", "DEFAULT_RECIPIENT_NAME", propLiteral("DEFAULT_RECIPIENT_NAME"))
        buildConfigField("String", "DEFAULT_RECIPIENT_ROLE", propLiteral("DEFAULT_RECIPIENT_ROLE"))
        buildConfigField("String", "DEFAULT_RECIPIENT_EMAIL", propLiteral("DEFAULT_RECIPIENT_EMAIL"))
        buildConfigField("String", "DEFAULT_COORDINATOR_NUMBER", propLiteral("DEFAULT_COORDINATOR_NUMBER"))
    }

    // Release signing is optional in the repo. keystore.properties (git-ignored) holds the keystore path and
    // passwords. Without it, assembleRelease produces an unsigned APK, which cannot be installed.
    val keystoreProps = rootProject.file("keystore.properties")
    signingConfigs {
        if (keystoreProps.exists()) {
            create("release") {
                val props = Properties().apply { keystoreProps.inputStream().use { load(it) } }
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystoreProps.exists()) signingConfig = signingConfigs.getByName("release")
            // Release SHA-1 is added in milestone 7, once the release key exists. Empty until then.
            buildConfigField("String", "ANDROID_CERT_SHA1", "\"\"")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Debug keystore SHA-1, sent with REST calls so an Android-restricted key accepts them.
            buildConfigField("String", "ANDROID_CERT_SHA1", "\"36:97:46:A0:00:2A:4C:07:5B:89:DD:71:E6:DC:00:09:7E:21:C5:A1\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Maps key comes from secrets.properties (git-ignored); falls back to the committed placeholder.
secrets {
    propertiesFileName = "secrets.properties"
    defaultPropertiesFileName = "local.defaults.properties"
}

dependencies {
    implementation(project(":parser"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.room.runtime)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.maps.compose)
    implementation(libs.play.services.maps)
    ksp(libs.androidx.room.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
}
