package com.meonjeobom.app.ui.guardian

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Api
import com.meonjeobom.app.data.ParentStatus
import com.meonjeobom.app.ui.components.AppScaffold
import com.meonjeobom.app.ui.components.PlaceholderBody
import com.meonjeobom.app.ui.components.PrimaryButton
import com.meonjeobom.app.ui.components.SecondaryButton
import com.meonjeobom.app.ui.theme.AppColors

@Composable
fun GuardianLoginScreen(onBack: () -> Unit, onNext: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody(
            "휴대폰 번호로 시작",
            listOf("휴대폰 번호 입력", "문자 인증번호 입력과 확인", "이용약관·개인정보 동의 안내"),
            m,
        ) { PrimaryButton("다음 (임시)", onNext) }
    }
}

@Composable
fun GuardianLinkScreen(onBack: () -> Unit, onDone: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody(
            "부모님 연결",
            listOf(
                "부르는 이름, 부모님 휴대폰 번호, 사시는 동네",
                "이용 중인 서비스 확인 (노인맞춤돌봄 / 응급안전안심 장비 / 없음)",
                "연결 문자 보내기와 연결 번호 표시",
                "형제가 이미 등록했으면 초대 번호로 참여",
            ),
            m,
        ) { PrimaryButton("시작하기 (임시)", onDone) }
    }
}

private data class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    Tab("홈", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("통화 기록", Icons.Outlined.Call, Icons.Filled.Call),
    Tab("지원", Icons.Outlined.FavoriteBorder, Icons.Filled.Favorite),
    Tab("설정", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/** 자녀 앱의 뼈대: 하단 탭 4개. */
@Composable
fun GuardianShell(onBack: () -> Unit, onNoAnswer: () -> Unit, onLogout: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    AppScaffold(
        onBack = onBack,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, tab ->
                    NavigationBarItem(
                        selected = index == i,
                        onClick = { index = i },
                        icon = { Icon(if (index == i) tab.selectedIcon else tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { m ->
        when (index) {
            0 -> PlaceholderBody(
                "홈",
                listOf("오늘 상태 카드 (평소와 같음 / 살펴볼 점 / 확인 필요)", "오늘 밤 위험", "다음 AI 안부전화, 오늘 당번", "부모님께 전화 (기본 전화 앱)"),
                m,
            ) {
                ParentStatusCard()
                SecondaryButton("무응답 확인 화면 보기 (임시)", onNoAnswer)
            }
            1 -> PlaceholderBody("통화 기록", listOf("통화별 요약 카드", "이상 신호와 이미 한 조치", "지난 통화 목록"), m)
            2 -> PlaceholderBody("지원", listOf("받을 수 있는 지원 목록", "진행 단계: 신청 → 선정조사 → 계획 → 시군구 결정 → 제공"), m)
            else -> PlaceholderBody(
                "설정",
                listOf("안부전화 시간, 추가 질문, 전할 말", "함께 보는 가족과 초대", "무응답일 때 순서", "어르신 외박·입원 일정", "로그아웃"),
                m,
            ) { SecondaryButton("로그아웃 (임시)", onLogout) }
        }
    }
}

/** 서버의 부모 상태 (GET /api/guardian/parents/{seniorId}/status). 서버가 꺼져 있으면 연결 실패로 보인다. */
@Composable
private fun ParentStatusCard(seniorId: Long = 1L) {
    var status by remember { mutableStateOf<ParentStatus?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(seniorId) {
        runCatching { Api.service.parentStatus(seniorId) }
            .onSuccess { status = it }
            .onFailure { error = "서버 연결 실패" }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, AppColors.Line),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("부모님 상태 (서버)", fontSize = 13.sp, color = AppColors.Sub)
            Spacer(Modifier.height(4.dp))
            val s = status
            when {
                s != null -> {
                    Text(s.name, fontSize = 18.sp)
                    Text("상태: ${s.status} · 갱신: ${s.updatedAt}", fontSize = 14.sp, color = AppColors.Sub)
                }
                error != null -> Text(error!!, fontSize = 16.sp)
                else -> Text("불러오는 중…", fontSize = 16.sp)
            }
        }
    }
}

/** 푸시 알림을 눌러야 열리는 화면. 탭에는 없다. */
@Composable
fun GuardianNoAnswerScreen(onBack: () -> Unit) {
    AppScaffold(onBack = onBack, title = "확인 요청") { m ->
        PlaceholderBody(
            "어머니가 전화를 받지 않으세요",
            listOf(
                "가족 응답 현황 (누가 확인 중인지)",
                "버튼 3개: 직접 걸어 볼게요(전화 앱) / 지금 못 해요 / 외출·외박 중",
                "당번 이동 타임라인",
                "확인 완료 결과",
            ),
            m,
        )
    }
}
