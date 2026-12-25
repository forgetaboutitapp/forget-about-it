import com.google.protobuf.gradle.proto
import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("com.google.protobuf") version "0.10.1"
}

val schedulerProtoDirectory = layout.buildDirectory.dir("downloaded-protos/v0.1.6")
val downloadSchedulerProtos by tasks.registering {
    outputs.dir(schedulerProtoDirectory)
    doLast {
        val outputDirectory = schedulerProtoDirectory.get().asFile
        outputDirectory.mkdirs()
        val archive = temporaryDir.resolve("protobufs-v0.1.6.zip")
        URI("https://buf.build/forgetaboutitapp/protobufs/archive/v0.1.6.zip").toURL()
            .openStream()
            .use { input -> archive.outputStream().use(input::copyTo) }
        copy {
            from(zipTree(archive))
            into(outputDirectory)
        }
    }
}

android {
    namespace = "com.github.forgetaboutitapp.forgetaboutit"
    val ciBuild = providers.gradleProperty("ciBuild").orNull == "true"
    val signingStorePath = providers.gradleProperty("releaseStoreFile").orNull
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = if (ciBuild) "com.github.forgetaboutitapp.forgetaboutit" else "com.github.forgetaboutitapp.forgetaboutit_local"
        minSdk = 28
        targetSdk = 36
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("versionName").orNull ?: "local"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            if (signingStorePath != null) {
                signingConfig = signingConfigs.create("ciRelease") {
                    storeFile = file(signingStorePath)
                    storePassword = providers.gradleProperty("releaseStorePassword").orNull
                    keyAlias = providers.gradleProperty("releaseKeyAlias").orNull
                    keyPassword = providers.gradleProperty("releaseKeyPassword").orNull
                }
            }
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            pickFirsts += "THIRD-PARTY.txt"
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    sourceSets {
        getByName("main").proto {
            srcDir(schedulerProtoDirectory)
        }
    }
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:4.36.2"
    }
    generateProtoTasks {
        all().configureEach {
            dependsOn(downloadSchedulerProtos)
            builtins {
                create("java") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("run.endive:runtime:1.2.0")
    implementation("run.endive:wasm:1.2.0")
    implementation("com.google.protobuf:protobuf-javalite:4.36.2")
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
