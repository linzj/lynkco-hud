plugins { id("com.android.application") }

android {
    namespace = "dev.lynkcohud"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.lynkcohud"
        minSdk = 28
        targetSdk = 34
        versionCode = 5
        versionName = "1.3.0"
    }
    buildFeatures { aidl = true; buildConfig = true }
    buildTypes {
        release {
            isMinifyEnabled = false // 不混淆，方便任何人反编译核对
            signingConfig = signingConfigs.getByName("debug") // 本机 debug 密钥
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// 运行时依赖必须保持为空，tools/audit.py 会检查
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
