plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
val appId = providers.gradleProperty("biandan.applicationId").get()
// 正式签名：密钥默认在 ~/.biandan-android/release.jks，密码由 scripts/build_release.sh 从钥匙串读出后放进环境变量。
// 没有密码时 release 版不签名（输出 app-release-unsigned.apk），不会退回调试密钥。
val releaseStoreFile = providers.environmentVariable("BIANDAN_KS_FILE")
    .orElse("${System.getProperty("user.home")}/.biandan-android/release.jks")
val releaseStorePassword = providers.environmentVariable("BIANDAN_KS_PW")
android {
    namespace = "ai.racore.biandan"
    compileSdk = 35
    defaultConfig {
        applicationId = appId
        minSdk = 26
        targetSdk = 35
        // 和 Mac 版同一个版本号；versionCode = 主版本×10000 + 次版本×100 + 修订号
        versionCode = 10500
        versionName = "1.5.0"
    }
    signingConfigs {
        create("release") {
            storeFile = file(releaseStoreFile.get())
            storePassword = releaseStorePassword.orNull
            keyAlias = "biandan"
            keyPassword = releaseStorePassword.orNull
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        debug { buildConfigField("boolean", "SEED_DEMO", "true") }
        release {
            buildConfigField("boolean", "SEED_DEMO", "false")
            if (releaseStorePassword.isPresent) signingConfig = signingConfigs.getByName("release")
        }
    }
}
kotlin { jvmToolchain(21) }
dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":network"))
    implementation(project(":ui-theme"))
    implementation(libs.activity.compose)
    implementation(libs.work.runtime.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.glance.appwidget)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.mockwebserver)
}
