package com.meonjeobom.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import com.meonjeobom.app.ui.AppNav
import com.meonjeobom.app.ui.theme.MeonjeobomTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 밝은 바탕이라 상태바·내비게이션바 아이콘을 어둡게 한다.
        val light = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = light, navigationBarStyle = light)
        com.meonjeobom.app.data.Session.init(applicationContext)
        setContent {
            MeonjeobomTheme { AppNav() }
        }
    }
}
