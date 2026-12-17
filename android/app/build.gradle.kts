import java.util.Properties

// 기본 서버: GCP VM (누가 설치해도 같은 서버에 붙음)
// 노트북 서버로 개발할 때만 local.properties(커밋 안 됨)에 api.baseUrl 을 넣어 덮어쓴다
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val apiBaseUrl: String = localProps.getProperty("api.baseUrl") ?: "https://34-64-206-181.sslip.io/"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// 푸시(FCM): Firebase 콘솔에서 받은 google-services.json 을 app/ 에 둔 사람만 켠다 (커밋 안 됨).
// 파일이 없으면 푸시 없이 그대로 빌드되고, 앱은 지금처럼 2초 폴링으로 사고를 알린다.
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "com.meonjeobom.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.meonjeobom.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        // 서버 주소. 기본은 GCP 서버. 노트북 서버는 local.properties 의 api.baseUrl (에뮬레이터면 http://10.0.2.2:8080/)
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    // 약 봉투 글자 읽기 (한국어 OCR, 모델이 앱에 들어 있어 폰 안에서만 읽는다)
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    // 자녀 앱 부모님 위치 지도 (OpenStreetMap 기반, 키 필요 없음)
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // 푸시 알림 (앱을 꺼 둬도 사고 알림이 오게)
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-messaging")
    debugImplementation(libs.androidx.ui.tooling)
}
