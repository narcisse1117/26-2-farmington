package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.SupportGuide
import com.meonjeobom.app.data.body
import com.meonjeobom.app.data.errorMessage
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch

/**
 * 심리고립 비용 (계획서 표 8 ⑤ 정부 바우처·사회활동 지원 안내). 질문 하나로 어머님이 받을 수 있는지 가른다.
 * 겁주는 말(고독사·고립)은 쓰지 않고 하는 일로 부른다. 자격 최종 확인은 주민센터.
 */
@Composable
fun SupportCard(inc: Incident) {
    val scope = rememberCoroutineScope()
    var g by remember(inc.incidentId) { mutableStateOf<SupportGuide?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    val me = Session.guardianId.value

    LaunchedEffect(inc.incidentId, inc.timeline.size) {
        runCatching { IncidentStore.api.support(inc.incidentId) }.onSuccess { g = it; error = null }.onFailure { error = errorMessage(it) }
    }
    val s = g ?: return
    if (inc.agents.firstOrNull { it.agent == "COST" }?.state != "DONE") return

    Card {
        Text("받을 수 있는 지원", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        if (s.income == null || asking) {
            P(s.question, 15, C.Ink)
            P("답하면 제도마다 받을 수 있는지 가려 드려요", 13)
            s.options.forEach { o ->
                SmallBtn(o, {
                    scope.launch {
                        runCatching { IncidentStore.api.supportAnswer(inc.incidentId, body("guardianId" to me, "answer" to o)) }
                            .onSuccess { g = it; error = null; asking = false; IncidentStore.refresh() }.onFailure { error = errorMessage(it) }
                    }
                }, Modifier.fillMaxWidth(), primary = false)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                P("답: " + answerLabel(s.income), 13, C.Sub)
                Text("  바꾸기", fontSize = 13.sp, color = C.Blue, modifier = Modifier.clickable { asking = true })
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            s.programs.forEach { p ->
                Divider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (p.verdict == "NO" && s.income != null) C.Gray else C.Ink, modifier = Modifier.weight(1f))
                    if (s.income != null) Chip(
                        when (p.verdict) { "CAN" -> "받을 수 있어요"; "NO" -> "대상 아님"; else -> "확인 필요" },
                        when (p.verdict) { "CAN" -> Tone.GREEN; "NO" -> Tone.GRAY; else -> Tone.ORANGE })
                }
                P(p.what, 13, C.Sub)
                if (s.income != null && p.verdict == "CHECK") P(p.verdictText, 13, C.Sub)
                p.amount?.let { P(it, 12, C.Dim) }
                P("신청 · ${p.where}", 12, C.Dim)
            }
        }
        if (s.local.isNotEmpty()) {
            Divider()
            Text("동네에서 안부를 챙겨 주는 서비스", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            s.local.forEach { l -> P("· ${l.name} · ${l.org}" + (l.tel?.let { " ☎ $it" } ?: ""), 13, C.Sub) }
        }
        error?.let { P(it, 13, C.RedInk) }
        P(s.note, 12, C.Dim)
    }
}

private fun answerLabel(income: String?) = when (income) {
    "BASIC" -> "기초생활수급"
    "PENSION" -> "기초연금만"
    "NONE" -> "둘 다 아니에요"
    else -> "잘 몰라요"
}
