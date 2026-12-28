import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    // Brings its own Kotlin, 2.2. A newer one would shut out apps that use an older compiler.
    id("com.android.library") version "9.5.3"
    `maven-publish`
}

group = "com.fingerprintiq"
version = "0.1.0"

android {
    namespace = "com.fingerprintiq"
    compileSdk = 37

    defaultConfig {
        minSdk = 23
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SDK_VERSION", "\"$version\"")
        // The newest Android API we call. Without it, every app would have to compile against our compileSdk.
        aarMetadata { minCompileSdk = 28 }
    }

    buildFeatures {
        buildConfig = true
    }

    sourceSets {
        named("test") { kotlin.directories += "src/sharedTest/kotlin" }
        named("androidTest") { kotlin.directories += "src/sharedTest/kotlin" }
    }

    testOptions {
        unitTests.all { it.testLogging { exceptionFormat = TestExceptionFormat.FULL } }
    }

    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

kotlin {
    explicitApi()
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
    androidTestImplementation("androidx.test:runner:1.7.0")
}

publishing {
    publications {
        register<MavenPublication>("release") {
            artifactId = "fingerprintiq-android"
            afterEvaluate { from(components["release"]) }
            pom {
                name = "FingerprintIQ for Android"
                description = "Recognises returning visitors and finds bots."
                url = "https://fingerprintiq.com"
                licenses {
                    license {
                        name = "MIT"
                        url = "https://opensource.org/license/mit"
                    }
                }
                developers {
                    developer { name = "FingerprintIQ" }
                }
                scm { url = "https://github.com/fingerprintiq/fingerprintiq-android" }
            }
        }
    }
}
