package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.SocialMatch
import com.meonjeobom.app.data.SocialPlace
import com.meonjeobom.app.data.body
import com.meonjeobom.app.data.errorMessage
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch

/**
 * 심리고립 치료·회복 (계획서 표 8 ⑤ 지역 노인복지관 사회적 관계망 프로그램 맞춤 매칭).
 * 말벗 봄이가 어머님께 좋아하시는 걸 여쭤보고 가까운 복지관을 권한다. 어머님이 "좋아요" 하시면 여기에 카드가 뜬다:
 * 한 명이 복지관에 물어보고(전화할 때 쓸 말) → 프로그램을 적으면 첫 방문 같이 가기 마감 → 봄이가 어머님께 알려 드림.
 */
@Composable
fun SocialCard(inc: Incident) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var sm by remember(inc.incidentId) { mutableStateOf<SocialMatch?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var program by remember { mutableStateOf("") }
    val me = Session.guardianId.value

    LaunchedEffect(inc.incidentId, inc.timeline.size) {
        runCatching { IncidentStore.api.social(inc.incidentId) }.onSuccess { sm = it; error = null }.onFailure { error = errorMessage(it) }
    }
    val s = sm ?: return
    if (s.steps.isEmpty()) return
    if (s.stage == null && s.nearby.isEmpty()) return

    fun run(call: suspend () -> SocialMatch) {
        scope.launch {
            runCatching { call() }.onSuccess { sm = it; error = null; IncidentStore.refresh() }.onFailure { error = errorMessage(it) }
        }
    }

    Card(color = C.GreenBg) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("동네 복지관 연결", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            Chip(stageLabel(s.stage), if (s.stage == "JOINED" || s.stage == "FOUND") Tone.GREEN else Tone.BLUE)
        }
        if (s.like != null) P("어머님이 봄이에게 '${s.like}'를 좋아하신다고 하시고, 알아봐 달라고 하셨어요.", 14, C.Ink)
        else P("봄이가 다음 대화에서 어머님께 좋아하시는 걸 여쭤보고, 맞는 곳을 권해 드려요. 어머님이 좋다고 하시면 여기에 알려 드려요.", 14)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
            s.steps.forEach { st ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(when (st.state) { "DONE" -> "✓"; "NOW" -> "●"; else -> "○" }, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = when (st.state) { "DONE" -> C.GreenInk; "NOW" -> C.Blue; else -> C.Gray }, modifier = Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(st.title, fontSize = 15.sp, fontWeight = if (st.state == "NOW") FontWeight.Bold else FontWeight.Normal,
                            color = if (st.state == "NEXT") C.Gray else C.Ink)
                        if (st.state != "NEXT") st.detail?.let { Text(it, fontSize = 13.sp, color = C.Sub, lineHeight = 19.sp) }
                    }
                }
            }
        }
        Divider()
        val place = s.place
        if (place == null) {
            Text("집에서 가까운 곳", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Sub)
            s.nearby.forEach { PlaceLine(it) }
        } else {
            PlaceLine(place)
            when (s.stage) {
                "WANTS" -> {
                    val o = s.owner
                    val take = { run { IncidentStore.api.socialTake(inc.incidentId, body("guardianId" to me)) } }
                    if (o == null || o.id == me) Btn("제가 물어볼게요", take, height = 50.dp, fontSize = 15)
                    else SmallBtn("제가 대신 물어볼게요", take, Modifier.fillMaxWidth(), primary = false)   // 담당은 위 단계에 이미 나옴
                }
                "ASKING" -> {
                    s.callScript?.let {
                        Text("전화할 때 이렇게 말해요", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Sub)
                        P("“$it”", 14, C.Ink)
                    }
                    if (s.assignee == me) {
                        place.tel?.takeIf { it.isNotBlank() }?.let { tel -> SmallBtn("☎ ${place.name}에 전화", { dial(context, tel) }, Modifier.fillMaxWidth(), primary = false) }
                        OutlinedTextField(program, { program = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("[예시] 목요일 10시 노래교실 (무료)", color = C.Dim) })
                        Btn("확인했어요 · 처음엔 제가 같이 갈게요", {
                            run { IncidentStore.api.socialFound(inc.incidentId, body("guardianId" to me, "program" to program)) }
                        }, height = 50.dp, fontSize = 15)
                    }
                }
                "FOUND" -> {
                    P("${s.program ?: ""} · 처음엔 ${s.assigneeName ?: "가족"} 님이 같이 가요 · 봄이가 어머님께도 알려 드려요", 14, C.GreenInk)
                    if (s.assignee == me) SmallBtn("어머님이랑 다녀왔어요", {
                        run { IncidentStore.api.socialJoined(inc.incidentId, body("guardianId" to me)) }
                    }, Modifier.fillMaxWidth())
                }
                "JOINED" -> P("첫 방문을 마쳤어요 · ${s.program ?: ""}", 14, C.GreenInk)
            }
        }
        error?.let { P(it, 13, C.RedInk) }
        P(s.note, 12, C.Dim)
    }
}

@Composable
private fun PlaceLine(p: SocialPlace) {
    Column {
        Text("${p.name} · ${p.km}km", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        val extra = if (p.programs.isEmpty()) (if (p.kind == "경로당") "가까운 경로당" else "프로그램은 전화로 확인") else p.programs.take(2).joinToString(", ")
        Text(extra + (p.tel?.takeIf { it.isNotBlank() }?.let { " · ☎ $it" } ?: ""), fontSize = 13.sp, color = C.Sub, lineHeight = 19.sp)
    }
}

private fun stageLabel(s: String?) = when (s) {
    null, "ASKED", "OFFERED" -> "봄이가 여쭤봐요"
    "LATER" -> "어머님 '다음에요'"
    "WANTS" -> "물어볼 가족 정하기"
    "ASKING" -> "물어보는 중"
    "FOUND" -> "첫 방문 준비"
    "JOINED" -> "다녀왔어요"
    else -> ""
}
