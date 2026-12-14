package com.meonjeobom.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** 화면 시안과 같은 색. */
object AppColors {
    val Primary = Color(0xFF0F5F5A)    // 청록
    val PrimarySoft = Color(0xFFD6E9E6)
    val Background = Color(0xFFF6F5F2) // 따뜻한 회백색
    val Ink = Color(0xFF1B1F24)
    val Sub = Color(0xFF5B636B)
    val Line = Color(0xFFE3E0D8)
    val Ok = Color(0xFF17643A)         // 평소와 같음
    val Caution = Color(0xFF8A5A12)    // 이상 신호
    val Alert = Color(0xFFA2390E)      // 확인 필요
    val Danger = Color(0xFFB42318)     // 도와주세요
}

@Composable
fun MeonjeobomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = AppColors.Primary,
            onPrimary = Color.White,
            background = AppColors.Background,
            surface = AppColors.Background,
            onBackground = AppColors.Ink,
            onSurface = AppColors.Ink,
            error = AppColors.Danger,
            secondaryContainer = AppColors.PrimarySoft, // 하단 탭 선택 표시
            onSecondaryContainer = AppColors.Primary,
        ),
        content = content,
    )
}

/** 부모님 화면은 글씨를 1.3배 키운다. 설정에서 '아주 크게'를 고르면 값만 바꾸면 된다. */
@Composable
fun ParentScale(scale: Float = 1.3f, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * scale), content = content)
}
