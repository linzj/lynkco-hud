plugins { id("com.android.application") }

// 仅供模拟器测试的假“吉利地图”，不要装到车上
android {
    namespace = "com.geely.map"
    compileSdk = 36
    defaultConfig { applicationId = "com.geely.map"; minSdk = 28; targetSdk = 34; versionCode = 1; versionName = "mock" }
    buildFeatures { aidl = true }
    sourceSets.getByName("main").aidl.directories.add("../app/src/main/aidl")
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
