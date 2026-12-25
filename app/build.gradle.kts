plugins { id("com.android.application") }

android {
    namespace = "dev.lynkcohud"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.lynkcohud"
        minSdk = 28
        targetSdk = 34
        versionCode = 6
        versionName = "1.4.0"
    }
    buildFeatures { aidl = true; buildConfig = true }
    buildTypes {
        debug {
            // 仅测试用：-PmapPackage=com.autonavi.amapauto 可改连高德官方车机版
            val map = providers.gradleProperty("mapPackage").getOrElse("com.geely.map")
            buildConfigField("String", "MAP_PACKAGE", "\"$map\"")
        }
        release {
            buildConfigField("String", "MAP_PACKAGE", "\"com.geely.map\"")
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
