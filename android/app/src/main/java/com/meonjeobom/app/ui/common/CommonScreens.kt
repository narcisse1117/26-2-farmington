package com.meonjeobom.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.ui.components.AppScaffold
import com.meonjeobom.app.ui.components.PrimaryButton
import com.meonjeobom.app.ui.theme.AppColors

@Composable
fun SplashScreen(onStart: () -> Unit, onHasCode: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(AppColors.Background).systemBarsPadding().padding(24.dp),
    ) {
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier.size(64.dp).background(AppColors.Primary, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Home, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("먼저봄", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Ink)
        Spacer(Modifier.height(8.dp))
        Text("오늘 밤도 괜찮으신지,\n먼저 봐 드릴게요.", fontSize = 18.sp, color = AppColors.Sub, lineHeight = 29.sp)
        Spacer(Modifier.weight(1f))
        PrimaryButton("시작하기", onStart)
        TextButton(onClick = onHasCode, modifier = Modifier.fillMaxWidth()) { Text("연결 번호를 받으셨나요?") }
    }
}

@Composable
fun RoleScreen(onBack: () -> Unit, onParent: () -> Unit, onGuardian: () -> Unit, onHelper: () -> Unit) {
    AppScaffold(onBack = onBack) { modifier ->
        Column(
            modifier = modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("누가 쓰시나요?", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = AppColors.Ink)
            Text("한 앱에서 역할에 따라 화면이 달라져요.", color = AppColors.Sub)
            Spacer(Modifier.height(8.dp))
            RoleCard("부모님", "큰 글씨, 버튼 몇 개. 전화만 받으셔도 돼요", onParent)
            RoleCard("자녀·보호자", "안부전화 결과를 받고, 연락이 안 될 때만 답해요", onGuardian)
            RoleCard("당번 (통장·이웃)", "연락이 닿지 않는 어르신 댁에 들러 확인해요", onHelper)
        }
    }
}

@Composable
private fun RoleCard(title: String, body: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFC9C5BB)),
    ) {
        Column(Modifier.padding(22.dp)) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Ink)
            Spacer(Modifier.height(6.dp))
            Text(body, fontSize = 15.sp, color = AppColors.Sub, lineHeight = 22.sp)
        }
    }
}
