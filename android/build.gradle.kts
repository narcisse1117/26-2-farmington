plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    // 푸시(FCM): app/google-services.json 이 있을 때만 app 에서 켠다
    id("com.google.gms.google-services") version "4.6.0" apply false
}
