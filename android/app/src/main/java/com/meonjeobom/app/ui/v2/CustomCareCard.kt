package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.meonjeobom.app.data.CustomCare
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.body
import com.meonjeobom.app.data.errorMessage
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * 심리고립 행정 (계획서 표 8 ⑤ 노인맞춤돌봄 · 생활지원사 방문 자동신청).
 * 행정 에이전트가 대상 기준 · 주민센터 · 담당 기관 · 신청서를 준비해 두고, 가족은 누가 갈지만 누른다.
 * 그 뒤 신청 → 방문 조사 → 선정 → 생활지원사 첫 방문을 단계로 보여 준다 (시연: 실제 신청은 안 나감).
 */
@Composable
fun CustomCareCard(inc: Incident, openForms: () -> Unit) {
    val scope = rememberCoroutineScope()
    var cc by remember(inc.incidentId) { mutableStateOf<CustomCare?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val me = Session.guardianId.value

    // 사고가 바뀔 때마다(다른 가족이 눌렀거나 단계가 넘어감) 다시 읽는다
    LaunchedEffect(inc.incidentId, inc.timeline.size) {
        runCatching { IncidentStore.api.customCare(inc.incidentId) }.onSuccess { cc = it; error = null }.onFailure { error = errorMessage(it) }
    }
    val c = cc ?: return
    if (c.stage == null) return

    fun run(call: suspend () -> CustomCare) {
        scope.launch {
            runCatching { call() }.onSuccess { cc = it; error = null; picking = false; IncidentStore.refresh() }.onFailure { error = errorMessage(it) }
        }
    }

    Card(color = C.BlueBg2, border = C.BlueLine) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("노인맞춤돌봄 · 생활지원사", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            Chip(stageLabel(c.stage), if (c.stage == "VISIT" || c.using) Tone.GREEN else Tone.BLUE)
        }
        if (c.using) {
            P("이미 노인맞춤돌봄을 받고 계세요. 담당 생활지원사에게 이번 일을 알리고 방문·전화 안부를 늘려 달라고 요청해요.", 14)
            c.provider?.let { P("담당 · $it" + (c.providerTel?.let { t -> " ☎ $t" } ?: ""), 13, C.Sub) }
            return@Card
        }
        if (c.stage == "PREP") P("행정 에이전트가 신청 준비를 끝냈어요. 가족은 누가 주민센터에 갈지만 정하면 돼요.", 14)

        // 단계
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
            c.steps.forEach { s ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(when (s.state) { "DONE" -> "✓"; "NOW" -> "●"; else -> "○" }, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = when (s.state) { "DONE" -> C.GreenInk; "NOW" -> C.Blue; else -> C.Gray }, modifier = Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontSize = 15.sp, fontWeight = if (s.state == "NOW") FontWeight.Bold else FontWeight.Normal,
                            color = if (s.state == "NEXT") C.Gray else C.Ink)
                        if (s.state != "NEXT") s.detail?.let { Text(it, fontSize = 13.sp, color = C.Sub, lineHeight = 19.sp) }
                    }
                }
            }
        }
        Divider()
        Text("대상", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Sub)
        c.eligibility.forEach { Text("· $it", fontSize = 13.sp, color = C.Sub, lineHeight = 19.sp) }
        c.office?.let { P("신청 · $it" + (c.officeKm?.let { k -> " ${k}km" } ?: "") + " · 가족이 대신 방문 신청 가능", 13, C.Sub) }
        c.provider?.let { P("생활지원사 담당 기관 · $it" + (c.providerTel?.let { t -> " ☎ $t" } ?: ""), 13, C.Sub) }

        when (c.stage) {
            "PREP" -> {
                SmallBtn("신청서 확인", openForms, Modifier.fillMaxWidth(), primary = false)
                if (!picking) Btn("이걸로 신청 · 누가 갈지 정하기", { picking = true }, height = 50.dp, fontSize = 15)
                else {
                    P("누가 ${c.office ?: "주민센터"}에 갈까요? (다음 평일)", 14)
                    c.owner?.let { o -> P(if (o.accepted) "역할 카드 · ${o.name} 님이 주민센터·복지관 담당이에요" else "역할 카드 · 주민센터·복지관 담당으로 ${o.name} 님께 제안했어요", 13, C.Blue) }
                    inc.family.sortedBy { if (it.id == c.owner?.id) 0 else 1 }.forEach { f ->
                        val tag = if (f.id == c.owner?.id) " (담당)" else ""
                        SmallBtn((if (f.id == me) "제가 갈게요" else "${f.name.takeLast(2)}에게 맡기기") + tag, {
                            run { IncidentStore.api.customCareApply(inc.incidentId, body("guardianId" to me, "assignee" to f.id)) }
                        }, Modifier.fillMaxWidth(), primary = f.id == (c.owner?.id ?: me))
                    }
                }
            }
            "APPLYING" -> {
                P("${c.assigneeName ?: ""} · ${day(c.applyDate)} 신청하러 가요 · 신분증을 챙겨요", 14, C.Ink)
                if (c.askAlso.isNotEmpty()) P("간 김에 같이 물어봐요 · ${c.askAlso.joinToString(", ")}", 14, C.Blue)
                if (c.assignee == me) Btn("주민센터에 신청했어요", {
                    run { IncidentStore.api.customCareApplied(inc.incidentId, body("guardianId" to me)) }
                }, height = 50.dp, fontSize = 15)
                SmallBtn("신청서 보기", openForms, Modifier.fillMaxWidth(), primary = false)
            }
            "SELECTED" -> c.visitDate?.let { P("생활지원사 첫 방문 ${day(it)} · 봄이가 어머님께도 미리 알려 드렸어요", 14, C.GreenInk) }
            "VISIT" -> P("생활지원사가 정기적으로 찾아오고 전화로 안부를 여쭤요", 14, C.GreenInk)
        }
        error?.let { P(it, 13, C.RedInk) }
        P(c.note, 12, C.Dim)
    }
}

private fun stageLabel(s: String?) = when (s) {
    "PREP" -> "신청 준비 끝"
    "APPLYING" -> "신청하러 가요"
    "SENT" -> "방문 조사 기다림"
    "SURVEY" -> "결정 기다림"
    "SELECTED" -> "선정됨"
    "VISIT" -> "방문 시작"
    "USING" -> "이용 중"
    else -> ""
}

private fun day(iso: String?): String {
    if (iso == null) return ""
    val d = LocalDate.parse(iso)
    return "${d.monthValue}월 ${d.dayOfMonth}일 (${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)})"
}
