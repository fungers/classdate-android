import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// 签名口令不写进源码：优先读项目根目录 keystore.properties（已 gitignore），其次读环境变量
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val releaseStoreFilePath = (System.getenv("XZD_KEYSTORE_FILE")
    ?: keystoreProps.getProperty("storeFile")
    ?: "D:/KEDF/APK签名密钥/xfen.jks").trim()
val releaseStorePassword = (keystoreProps.getProperty("storePassword")
    ?: System.getenv("XZD_STORE_PASSWORD")
    ?: "").trim()
val releaseKeyAlias = (keystoreProps.getProperty("keyAlias")
    ?: System.getenv("XZD_KEY_ALIAS")
    ?: "").trim().ifEmpty { "xfen" }
val releaseKeyPassword = (keystoreProps.getProperty("keyPassword")
    ?: System.getenv("XZD_KEY_PASSWORD")
    ?: "").trim()
val hasReleaseSigning = releaseStorePassword.isNotBlank() &&
    releaseKeyPassword.isNotBlank() &&
    file(releaseStoreFilePath).exists()

android {
    namespace = "com.zhixing.timetable"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zhixing.timetable"
        minSdk = 26
        targetSdk = 34
        versionCode = 123
        versionName = "1.2.5"
        // 只保留中文资源，去掉依赖库自带的几十种外语翻译
        resourceConfigurations += listOf("zh", "zh-rCN")
        vectorDrawables {
            useSupportLibrary = true
        }
        // 远程更新清单地址（构建时可用 -PupdateUrl=... 覆盖，便于本地测试）
        val updateUrl = (project.findProperty("updateUrl") as String?)
            ?: "https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/%E6%9B%B4%E6%96%B0.txt"
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateUrl\"")
    }

    buildFeatures {
        buildConfig = true
    }

    // 正式签名（优先本地 keystore.properties / xfen.jks，云构建由环境变量提供）
    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            // 轻微瘦身：仅裁剪第三方库未用到的代码与资源，规则中关闭混淆并完整保留本应用全部业务类
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // 项目路径含中文时，避免测试进程因编码问题找不到测试类
    testOptions {
        unitTests.all {
            it.jvmArgs("-Dfile.encoding=UTF-8", "-Dsun.jnu.encoding=UTF-8")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // 基础与生命周期
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("androidx.activity:activity-compose:1.8.2")

    // Compose 界面
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // 网络：OkHttp（自行维护 Cookie 会话）
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // HTML 解析（教务返回 HTML 课表时的兜底解析）
    implementation("org.jsoup:jsoup:1.17.2")

    // 本地数据库 Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // 协程
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // 单元测试（验证周次解析与课表 JSON 解析）
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
