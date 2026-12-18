package com.meonjeobom.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** 디자인 토큰 v2 (docs/screens.md). 흰 바탕 · 파랑 #3182F6 */
object C {
    val Bg = Color.White
    val Card = Color(0xFFF9FAFB)
    val Line = Color(0xFFEEF0F3)
    val Ink = Color(0xFF191F28)
    val Sub = Color(0xFF4E5968)
    val Gray = Color(0xFF6B7684)
    val Dim = Color(0xFF6B7684) // 흰 바탕 대비 4.5:1 이상 (이전 8B95A1은 3:1)
    val Blue = Color(0xFF3182F6)
    val BlueBg = Color(0xFFE8F3FF)
    val BlueBg2 = Color(0xFFF2F8FF)
    val BlueLine = Color(0xFF90C2FF)
    val Green = Color(0xFF16A34A)
    val GreenBg = Color(0xFFE8F7EE)
    val GreenInk = Color(0xFF0E7A43)
    val OrangeBg = Color(0xFFFFF4E5)
    val OrangeInk = Color(0xFFA35400)
    val Red = Color(0xFFE42939)
    val RedBg = Color(0xFFFFEEEE)
    val RedInk = Color(0xFFD22030)
    val ChipBg = Color(0xFFF2F4F6)
    val ChipInk = Color(0xFF5B6573)
    val BtnInk = Color(0xFF333D4B)
}

/** 이전 화면(통화 기록·통화 시각)이 쓰는 이름. 값은 v2 색으로 맞췄다 */
object AppColors {
    val Primary = C.Blue
    val PrimarySoft = C.BlueBg
    val Background = C.Bg
    val Ink = C.Ink
    val Sub = C.Gray
    val Line = C.Line
    val Ok = C.GreenInk
    val Caution = C.OrangeInk
    val Alert = C.RedInk
    val Danger = C.Red
}

/** Material 기본 본문은 자간 +0.5sp(영문용)라 한글이 벌어져 보인다 → 한글용으로 살짝 좁힘 */
private val Body = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = (-0.01).em)

@Composable
fun MeonjeobomTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = C.Blue,
            onPrimary = Color.White,
            background = C.Bg,
            surface = C.Bg,
            onBackground = C.Ink,
            onSurface = C.Ink,
            error = C.Red,
            secondaryContainer = C.BlueBg,
            onSecondaryContainer = C.Blue,
            outline = Color(0xFFD1D6DB),      // 입력칸 테두리 (기본 79747E 는 너무 진함)
            outlineVariant = C.Line,
        ),
        typography = Typography(bodyLarge = Body, bodyMedium = Body.copy(fontSize = 14.sp, lineHeight = 21.sp)),
        content = content,
    )
}
