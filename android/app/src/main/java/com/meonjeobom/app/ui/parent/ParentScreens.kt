package com.meonjeobom.app.ui.parent

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Api
import com.meonjeobom.app.ui.components.AppScaffold
import com.meonjeobom.app.ui.components.PlaceholderBody
import com.meonjeobom.app.ui.components.PrimaryButton
import com.meonjeobom.app.ui.components.SecondaryButton
import com.meonjeobom.app.ui.theme.AppColors
import com.meonjeobom.app.ui.theme.ParentScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ParentCodeScreen(onBack: () -> Unit, onNext: () -> Unit) = ParentScale {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody("자녀가 보낸 번호 네 자리", listOf("큰 숫자 칸 4개", "큰 숫자 키패드"), m) {
            PrimaryButton("연결하기", onNext)
        }
    }
}

@Composable
fun ParentConsentScreen(onBack: () -> Unit, onAgree: () -> Unit) = ParentScale {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody(
            "자녀와 연결할까요?",
            listOf(
                "안부전화 시간 안내",
                "통화 요약은 자녀만 봐요",
                "전화를 안 받으시면 당번이 들러요 (주소와 확인 요청만 공유)",
                "언제든 그만둘 수 있어요",
            ),
            m,
        ) { PrimaryButton("네, 좋아요", onAgree) }
    }
}

/** 부모님 홈. 탭 없이 큰 버튼만 둔다. */
@Composable
fun ParentHomeScreen(onBack: () -> Unit, onSettings: () -> Unit, onSos: () -> Unit, onCallPreview: () -> Unit) = ParentScale {
    AppScaffold(onBack = onBack, action = "설정" to onSettings) { m ->
        Column(
            modifier = m.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("안녕하세요", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Ink)
            Slot("오늘 안부전화 시각 · 날씨 안내")
            Slot("자녀들이 남긴 말")
            Spacer(Modifier.height(6.dp))
            BigButton("저 괜찮아요", AppColors.Ok) {}
            BigButton("오늘 외출해요", AppColors.Sub) {}
            BigButton("자녀에게 전화", AppColors.Primary) {}
            BigButton("도와주세요", AppColors.Danger, onSos)
            TextButton(onClick = onCallPreview, modifier = Modifier.fillMaxWidth()) { Text("안부전화 받기 화면 보기 (임시)") }
        }
    }
}

@Composable
private fun Slot(label: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, AppColors.Line),
    ) { Text(label, color = AppColors.Sub, modifier = Modifier.padding(18.dp)) }
}

@Composable
private fun BigButton(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color),
    ) { Text(label, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold) }
}

@Composable
fun ParentCallScreen(onBack: () -> Unit) = ParentScale {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody("먼저봄 AI 안부전화", listOf("전화 왔어요: 받기 / 나중에", "통화 중 대화 말풍선", "끊기"), m)
    }
}

/**
 * '도와주세요' 확인. 들어오면 5초를 센 뒤 서버에 신고를 보내고 전화 앱에 119를 띄운다
 * (ACTION_DIAL: 번호만 띄우고 자동으로 걸지 않음). 그 전에 '잘못 눌렀어요'로 취소할 수 있다.
 */
@Composable
fun ParentSosScreen(onBack: () -> Unit, seniorId: Long = 1L) = ParentScale {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // rememberSaveable: 전화 앱이 떠 있는 동안 앱이 내려졌다 살아나도 다시 세지 않는다(신고 중복 방지).
    var countdown by rememberSaveable { mutableIntStateOf(5) }
    var message by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        } else if (countdown == 0) {
            countdown = -1
            scope.launch {
                message = runCatching { Api.service.sos(seniorId); "신고를 보냈어요" }
                    .getOrElse { "서버 연결 실패 (TODO: 재전송)" }
            }
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:119")))
        }
    }

    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody(
            if (countdown > 0) "${countdown}초 뒤 119에 연락해요" else "119에 연락했어요",
            listOf("자녀·당번에게 동시 알림", "연락 후 안내 화면") + listOfNotNull(message.ifEmpty { null }),
            m,
        ) {
            if (countdown > 0) SecondaryButton("아니요, 잘못 눌렀어요", onBack)
        }
    }
}

@Composable
fun ParentSettingsScreen(onBack: () -> Unit, onLeave: () -> Unit) = ParentScale {
    AppScaffold(onBack = onBack) { m ->
        PlaceholderBody("설정", listOf("글자 크기: 크게 / 아주 크게", "안부전화 시간 (바꾸려면 자녀에게)", "연결 그만두기"), m) {
            SecondaryButton("처음 화면으로 (임시)", onLeave)
        }
    }
}
