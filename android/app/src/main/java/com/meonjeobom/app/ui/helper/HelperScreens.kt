package com.meonjeobom.app.ui.helper

import androidx.compose.runtime.Composable
import com.meonjeobom.app.ui.components.AppScaffold
import com.meonjeobom.app.ui.components.PlaceholderBody
import com.meonjeobom.app.ui.components.PrimaryButton
import com.meonjeobom.app.ui.components.SecondaryButton

@Composable
fun HelperLoginScreen(onBack: () -> Unit, onNext: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody(
            "당번으로 시작",
            listOf(
                "휴대폰 번호와 문자 인증",
                "맡은 동네(통·반) 선택",
                "통장·이웃 구분, 주민센터 확인 안내",
                "주소와 확인 요청만 받는다는 안내 (실시간 위치 없음)",
            ),
            m,
        ) { PrimaryButton("시작하기 (임시)", onNext) }
    }
}

/** 당번 홈. 들어온 확인 요청 목록. */
@Composable
fun HelperHomeScreen(onBack: () -> Unit, onSettings: () -> Unit, onRequest: () -> Unit) {
    AppScaffold(onBack = onBack, action = "설정" to onSettings) { m ->
        PlaceholderBody("확인 요청", listOf("오늘 당번 여부와 맡은 동네", "들어온 확인 요청 목록", "지난 방문 기록"), m) {
            SecondaryButton("확인 요청 화면 보기 (임시)", onRequest)
        }
    }
}

/** 푸시 알림으로 열리는 확인 요청. 수락하면 출동. */
@Composable
fun HelperRequestScreen(onBack: () -> Unit, onAccept: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody("들러 주실 수 있나요?", listOf("어르신 주소와 무응답 시각", "가족이 연락을 시도한 결과", "수락 / 지금 못 가요"), m) {
            PrimaryButton("수락하기 (임시)", onAccept)
            SecondaryButton("지금 못 가요 (임시)", onBack)
        }
    }
}

/** 출동 중 → 도착 → 확인. */
@Composable
fun HelperVisitScreen(onBack: () -> Unit, onDone: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody(
            "가는 중",
            listOf("주소 (지도 앱으로 열기)", "도착했어요 버튼", "확인 결과: 괜찮으세요 / 안 계세요 / 도움 필요 (119)"),
            m,
        ) { PrimaryButton("확인 마치기 (임시)", onDone) }
    }
}

@Composable
fun HelperReportScreen(onBack: () -> Unit, onSend: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody("가족에게 알려 주세요", listOf("음성으로 짧게 보고 (녹음)", "받아 적은 글 확인", "가족에게 보내기"), m) {
            PrimaryButton("보내기 (임시)", onSend)
        }
    }
}

@Composable
fun HelperSettingsScreen(onBack: () -> Unit, onLogout: () -> Unit) {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody("설정", listOf("당번 요일·시간", "맡은 동네", "알림 받기"), m) {
            SecondaryButton("로그아웃 (임시)", onLogout)
        }
    }
}
