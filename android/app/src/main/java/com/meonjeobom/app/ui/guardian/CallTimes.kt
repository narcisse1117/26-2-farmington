package com.meonjeobom.app.ui.guardian

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Api
import com.meonjeobom.app.data.CallTimes
import com.meonjeobom.app.ui.components.SecondaryButton
import com.meonjeobom.app.ui.theme.AppColors
import kotlinx.coroutines.launch

private const val MAX_TIMES = 4

/**
 * 설정 탭 '안부전화 시간'. 정한 시각(서울 시간)에 서버가 부모님께 AI 안부전화를 건다.
 * 바꿀 때마다 바로 서버에 저장한다. 시간을 모두 지우면 자동 안부전화가 꺼진다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallTimesCard(seniorId: Long = 1L) {
    var times by remember { mutableStateOf<List<String>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(seniorId) {
        runCatching { Api.service.callTimes(seniorId).times }
            .onSuccess { times = it }
            .onFailure { message = "서버 연결 실패" }
    }

    fun save(next: List<String>) {
        scope.launch {
            runCatching { Api.service.setCallTimes(seniorId, CallTimes(next)).times }
                .onSuccess {
                    times = it
                    message = if (it.isEmpty()) "자동 안부전화를 껐어요." else "저장했어요. ${it.joinToString(", ")}에 전화드려요."
                }
                .onFailure { message = errorText(it) }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, AppColors.Line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("안부전화 시간", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppColors.Ink)
            Text("정한 시각에 AI가 부모님께 전화를 드려요. 하루 ${MAX_TIMES}번까지.", fontSize = 14.sp, color = AppColors.Sub)

            val list = times
            when {
                list == null -> Text(message ?: "불러오는 중…", fontSize = 15.sp, color = AppColors.Sub)
                list.isEmpty() -> Text("아직 정한 시간이 없어요.", fontSize = 15.sp, color = AppColors.Sub)
                else -> list.forEachIndexed { i, t ->
                    if (i > 0) HorizontalDivider(color = AppColors.Line)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(label(t), fontSize = 18.sp, color = AppColors.Ink)
                        TextButton(onClick = { save(list - t) }) { Text("빼기", color = AppColors.Alert) }
                    }
                }
            }

            if (list != null && list.size < MAX_TIMES) {
                SecondaryButton("시간 추가") { picking = true }
            }
            if (list != null) message?.let { Text(it, fontSize = 14.sp, color = AppColors.Sub) }
        }
    }

    if (picking) {
        val state = rememberTimePickerState(initialHour = 21, initialMinute = 0, is24Hour = false)
        AlertDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    picking = false
                    val t = "%02d:%02d".format(state.hour, state.minute)
                    val cur = times.orEmpty()
                    if (t in cur) message = "이미 있는 시간이에요." else save(cur + t)
                }) { Text("추가") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("취소") } },
            title = { Text("전화드릴 시간") },
            text = { TimePicker(state = state) },
        )
    }
}

/** "21:00" → "오후 9:00" */
private fun label(hhmm: String): String {
    val (h, m) = hhmm.split(":").map { it.toInt() }
    val ampm = if (h < 12) "오전" else "오후"
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$ampm $h12:%02d".format(m)
}
