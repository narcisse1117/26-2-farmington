package com.meonjeobom.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.meonjeobom.app.ui.AppNav
import com.meonjeobom.app.ui.theme.MeonjeobomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 밝은 바탕이라 상태바·내비게이션바 아이콘을 어둡게 한다.
        val light = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = light, navigationBarStyle = light)
        com.meonjeobom.app.data.Session.init(applicationContext)
        com.meonjeobom.app.data.Push.register(applicationContext) // 푸시 기기 등록 (Firebase 설정이 있을 때만)
        setContent {
            // 폰마다 '화면 확대'·'글자 크기'가 달라도 같은 모양으로 보이게 한다.
            // 앱 글씨는 이미 크게 잡혀 있어서 글자 크기는 1배까지만 따르고,
            // 화면 폭이 392dp(보통 폰)보다 좁으면 그만큼 줄여 392dp로 맞춘다.
            val d = LocalDensity.current
            val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
            val scale = if (widthDp in 1f..392f) widthDp / 392f else 1f
            CompositionLocalProvider(LocalDensity provides Density(d.density * scale, minOf(d.fontScale, 1f))) {
                MeonjeobomTheme { AppNav() }
            }
        }
    }
}
