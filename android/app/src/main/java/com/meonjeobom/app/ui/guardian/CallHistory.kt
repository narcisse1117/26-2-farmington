package com.meonjeobom.app.ui.guardian

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import com.meonjeobom.app.ui.v2.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Api
import com.meonjeobom.app.data.CallRecord
import com.meonjeobom.app.ui.components.PrimaryButton
import com.meonjeobom.app.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 자녀 앱 '통화 기록' 탭: 서버가 건 AI 안부전화의 결과와 요약.
 * 끝나지 않은 통화가 있으면 5초마다 다시 불러온다.
 */
@Composable
fun CallHistoryTab(modifier: Modifier = Modifier, seniorId: Long = 1L, showHeader: Boolean = true) {
    var calls by remember { mutableStateOf<List<CallRecord>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var calling by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(seniorId, reload) {
        while (true) {
            runCatching { Api.service.calls(seniorId) }
                .onSuccess { calls = it; if (message == "서버 연결 실패") message = null }
                .onFailure { message = "서버 연결 실패" }
            if (calls.all { it.done }) break
            delay(5_000)
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(start = if (showHeader) 20.dp else 0.dp, end = if (showHeader) 20.dp else 0.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showHeader) {
            Text("통화 기록", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = AppColors.Ink)
            Text("AI가 부모님께 건 안부전화의 결과예요.", fontSize = 14.sp, color = AppColors.Sub)
        }

        PrimaryButton(if (calling) "거는 중…" else "지금 안부전화 걸기", onClick = {
            if (calling) return@PrimaryButton
            calling = true
            scope.launch {
                runCatching { Api.service.callNow(seniorId) }
                    .onSuccess { message = "부모님께 전화를 걸고 있어요."; reload++ }
                    .onFailure { message = errorText(it) }
                calling = false
            }
        })
        message?.let { Text(it, fontSize = 14.sp, color = AppColors.Sub) }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (calls.isEmpty()) {
                item { Text("아직 통화 기록이 없어요.", color = AppColors.Sub, modifier = Modifier.padding(top = 8.dp)) }
            }
            items(calls, key = { it.callId }) { CallCard(it) }
        }
    }
}

@Composable
private fun CallCard(call: CallRecord) {
    var open by remember { mutableStateOf(false) }
    val items = call.items.orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 제목: "12월 18일 오후 9:03 통화" + 결과
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${timeText(call.startedAt)} 통화", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppColors.Ink)
            Text(
                call.statusLabel + (call.durationSec?.let { " · ${it}초" } ?: ""),
                fontSize = 13.sp, color = statusColor(call), fontWeight = FontWeight.Bold,
            )
        }
        // 특보 날 대본, 다시 건 전화 표시
        listOfNotNull(call.script, if (call.retry) "안 받으셔서 다시 건 전화" else null)
            .takeIf { it.isNotEmpty() }
            ?.let { Text(it.joinToString(" · "), fontSize = 13.sp, color = AppColors.Caution, fontWeight = FontWeight.Bold) }

        if (call.emergency) {
            Surface(shape = RoundedCornerShape(12.dp), color = AppColors.Danger.copy(alpha = 0.08f), border = BorderStroke(1.dp, AppColors.Danger)) {
                Text(
                    "위급 표현: " + call.emergencyWords.orEmpty().joinToString(", "),
                    color = AppColors.Danger, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth().clickable { open = !open },
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, AppColors.Line),
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                when {
                    items.isNotEmpty() -> items.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(color = AppColors.Line)
                        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.label, fontSize = 16.sp, color = AppColors.Sub)
                            Text(
                                item.value, fontSize = 16.sp,
                                color = if (item.value == "확인 안 함") AppColors.Sub else AppColors.Ink,
                                modifier = Modifier.padding(start = 16.dp),
                            )
                        }
                    }
                    call.summary != null -> Text(call.summary, fontSize = 16.sp, color = AppColors.Ink, lineHeight = 23.sp, modifier = Modifier.padding(vertical = 10.dp))
                    call.status == "completed" -> Text("요약을 만드는 중이에요…", fontSize = 15.sp, color = AppColors.Sub, modifier = Modifier.padding(vertical = 10.dp))
                    !call.done -> Text("통화가 끝나면 요약이 여기에 보여요.", fontSize = 15.sp, color = AppColors.Sub, modifier = Modifier.padding(vertical = 10.dp))
                    else -> Text("부모님이 전화를 받지 않으셨어요.", fontSize = 15.sp, color = AppColors.Alert, modifier = Modifier.padding(vertical = 10.dp))
                }

                val lines = call.transcript.orEmpty()
                if (lines.isNotEmpty()) {
                    HorizontalDivider(color = AppColors.Line)
                    Text(
                        if (open) "대화 접기" else "대화 전체 보기",
                        fontSize = 14.sp, color = AppColors.Primary, modifier = Modifier.padding(vertical = 12.dp),
                    )
                    if (open) {
                        lines.forEach { l ->
                            Text(
                                "${l.who}: ${l.text}", fontSize = 14.sp, lineHeight = 20.sp,
                                color = if (l.who == "AI") AppColors.Sub else AppColors.Ink,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        // 표가 있을 때 한 줄 요약과 살펴볼 점
        if (items.isNotEmpty() && call.summary != null) {
            Text(call.summary, fontSize = 15.sp, color = AppColors.Ink, lineHeight = 22.sp)
        }
        call.followUps.orEmpty().takeIf { it.isNotEmpty() }?.let { list ->
            Text("살펴볼 점", fontSize = 13.sp, color = AppColors.Sub, fontWeight = FontWeight.Bold)
            list.forEach { Text("• $it", fontSize = 14.sp, color = AppColors.Ink, lineHeight = 20.sp) }
        }
        if (call.summary != null || items.isNotEmpty()) {
            Text("AI가 통화에서 뽑은 요약이에요.", fontSize = 12.sp, color = AppColors.Sub)
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun statusColor(c: CallRecord): Color = when {
    c.emergency -> AppColors.Danger
    c.status == "completed" -> AppColors.Ok
    c.done -> AppColors.Alert
    else -> AppColors.Caution
}

private val timeFormat = DateTimeFormatter.ofPattern("M월 d일 HH:mm").withZone(ZoneId.systemDefault())

private fun timeText(iso: String): String = runCatching { timeFormat.format(Instant.parse(iso)) }.getOrDefault(iso)

/** 서버가 보낸 안내 문구(429 연달아 걸기, 503 설정 없음 등)를 그대로 보여 준다 */
internal fun errorText(e: Throwable): String {
    if (e is HttpException) {
        val body = e.response()?.errorBody()?.string().orEmpty()
        Regex("\"message\"\\s*:\\s*\"([^\"]*)\"").find(body)?.let { return it.groupValues[1] }
        return "전화를 걸지 못했어요 (${e.code()})"
    }
    return "서버 연결 실패"
}
