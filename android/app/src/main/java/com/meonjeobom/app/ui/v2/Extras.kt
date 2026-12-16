package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Consent
import com.meonjeobom.app.data.Health
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Policy
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.body
import com.meonjeobom.app.ui.guardian.CallHistoryTab
import com.meonjeobom.app.ui.guardian.CallTimesCard
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch

@Composable
private fun TabBody(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) =
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp))

@Composable
private fun SettingRow(title: String, value: String, onClick: (() -> Unit)? = null) {
    var m = Modifier.fillMaxWidth()
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f))
        // 누를 수 있는 줄에만 화살표
        Text(if (onClick != null) "$value ›" else value, fontSize = 14.sp, color = C.Gray)
    }
}

/** 21 가족 피드 (탭 '가족'). 사고가 열려 있으면 남긴 말이 서버 진행 기록에 들어가 형제 폰에도 보인다 */
@Composable
fun FeedTab(inc: Incident?, onCalls: () -> Unit) {
    val local = remember { mutableStateListOf<String>() }
    var text by remember { mutableStateOf("") }
    val me by Session.guardianId.collectAsState()
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { H("가족 피드", 20); P("가족 3명이 같은 내용을 봐요") }
                demoFamily.forEach { (id, name, _) -> Avatar(id, name); Gap(4.dp) }
            }
            Card(color = C.Blue) {
                Text(if (inc != null) "지금 · ${inc.typeLabel} 사고 대응 중" else "오늘의 브리핑 · AI 정리", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    if (inc != null) inc.timeline.lastOrNull()?.text ?: "사고 대응을 시작했어요" else "어머니는 평소와 같아요. 아침 안부전화를 받으셨고, 오늘 저녁 9시에 다시 전화드려요. (예시)",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 24.sp,
                )
            }
            local.reversed().forEach { t -> FeedItem(me, demoFamily.first { it.first == me }.second, "방금", t) }
            if (inc != null) {
                inc.timeline.reversed().take(12).forEach { t ->
                    val g = inc.family.firstOrNull { it.name == t.who }
                    if (g != null) FeedItem(g.id, g.name, hhmm(t.at), t.text) else FeedItem(null, laneLabel(t.who), hhmm(t.at), t.text)
                }
            } else {
                FeedItem(null, "AI 안부전화", "07:04", "아침 안부전화를 받으셨어요. 평소와 같아요. (예시)")
                FeedItem(null, "혜택 알림", "어제", "받을 수 있는 지원이 생기면 여기에서 알려 드려요.")
            }
            TextLink("AI 통화 기록 보기 ›", onCalls)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("가족에게 남기기", color = C.Dim) }, singleLine = true, shape = RoundedCornerShape(24.dp))
            Gap(10.dp)
            Box(Modifier.size(48.dp).clip(CircleShape).background(C.Blue).clickable {
                val t = text.trim()
                if (t.isNotEmpty()) {
                    if (inc != null) IncidentStore.act { api, who -> api.message(inc.incidentId, body("guardianId" to who, "text" to t)) } else local.add(t)
                    text = ""
                }
            }, contentAlignment = Alignment.Center) { Text("➤", color = Color.White, fontSize = 18.sp) }
        }
    }
}

private fun laneLabel(who: String) = when (who) {
    "CARE" -> "치료·회복 에이전트"; "COST" -> "비용 에이전트"; "ADMIN" -> "행정 에이전트"; "MEDIATOR" -> "중재 에이전트"; "PREVENT" -> "예방 에이전트"; else -> who
}

@Composable
private fun FeedItem(id: Long?, who: String, time: String, text: String) {
    Card(pad = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (id != null) { Avatar(id, who); Gap(10.dp) } else { Chip("정리"); Gap(10.dp) }
            Text(who, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            Text(time, fontSize = 13.sp, color = C.Gray)
        }
        P(text, 15, C.Sub)
    }
}

/** 22 AI 통화 기록: 서버의 실제 통화 기록. 통화 요약 동의가 없으면 받았는지만 보인다 */
@Composable
fun CallLogScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Box(Modifier.weight(1f)) {
            Page("AI 통화 기록", onBack, "어머니가 통화 요약 공유를 켜 두셨을 때만 내용이 보여요. 끄시면 받았는지만 보여요.") {
                Box(Modifier.fillMaxWidth().height(560.dp)) { CallHistoryTab(Modifier.fillMaxSize()) }
            }
        }
    }
}

/** 23 어머니 정보: 동의한 항목만 보인다 */
@Composable
fun ParentInfoScreen(onBack: () -> Unit, open: (String) -> Unit = {}) {
    var consent by remember { mutableStateOf<Consent?>(null) }
    var health by remember { mutableStateOf<Health?>(null) }
    var policies by remember { mutableStateOf<List<Policy>>(emptyList()) }
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.consent(Session.seniorId) }.onSuccess { consent = it }
        runCatching { IncidentStore.api.health(Session.seniorId) }.onSuccess { health = it }
        runCatching { IncidentStore.api.insurance(Session.seniorId) }.onSuccess { policies = it }
    }
    @Composable fun Share(on: Boolean?) { if (on == true) Chip("공유 켜짐", Tone.GREEN) else Chip("꺼짐") }
    Page("어머니 정보", onBack) {
        Card {
            Row { Text("기본", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Chip("항상 켜짐") }
            Divider(); KeyValue("집 주소", "서울 중구", C.Gray); Divider(); KeyValue("전화번호", "010-0000-0000", C.Gray)
        }
        Card {
            Row { Text("약·지병", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Share(consent?.health) }
            val h = health
            if (h != null) {
                Divider(); KeyValue("약", h.medicines.orEmpty().joinToString(" · ") { it.substringBefore(" ") }, C.Gray)
                Divider(); KeyValue("지병", h.conditions.orEmpty().joinToString(", "), C.Gray)
                Divider(); KeyValue("알레르기", h.allergies.orEmpty().joinToString(", "), C.Red)
                Divider(); KeyValue("혈액형", h.bloodType ?: "모름", C.Gray)
                Divider(); KeyValue("다니는 병원", h.hospital ?: "-", C.Gray)
                Divider(); KeyValue("장기요양 등급", h.careGrade ?: "모름", C.Gray)
                SmallBtn("건강 정보 고치기", { open("healthEdit") }, Modifier.fillMaxWidth(), primary = false)
            } else P("어머니가 공유를 꺼 두셨어요")
        }
        Card {
            Row { Text("보험", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Share(consent?.insurance) }
            if (policies.isEmpty()) P(if (consent?.insurance == true) "아직 등록된 보험이 없어요." else "어머니가 공유를 꺼 두셨어요")
            policies.forEach { p ->
                Divider()
                KeyValue(if (p.kind == "SILSON") "실손 ${p.silsonGeneration ?: ""}세대 (${p.version ?: ""})" else "건강보험 (${p.version ?: ""})", "담보 ${p.coverageCount}개", C.Gray)
            }
            if (consent?.insurance == true) SmallBtn(if (policies.isEmpty()) "보험 올리기" else "보험 다시 올리기", { open("insuranceEdit") }, Modifier.fillMaxWidth(), primary = false)
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { H("안부전화 요약"); if (consent?.callSummary != true) P("어머니가 끄셨어요") }
                Share(consent?.callSummary)
            }
        }
        P("공유 항목은 어머니 폰에서만 바꿀 수 있어요.")
    }
}

/** 24 알림 */
@Composable
fun AlertsScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    Page("알림", onBack) {
        Card {
            val i = inc
            if (i != null) { AlertRow(C.Red, "${i.typeLabel} 사고 대응이 열렸어요", i.openedBy ?: "", hhmm(i.openedAt)); Divider() }
            AlertRow(C.Green, "어제 저녁 안부전화를 받으셨어요", null, "어제 21:03"); Divider()
            AlertRow(C.Green, "아침에 '괜찮아요'를 누르셨어요", null, "어제 07:10"); Divider()
            AlertRow(C.OrangeInk, "안부전화를 안 받으셨어요", "10분 뒤 다시 걸어 받으셨어요", "그제 21:00"); Divider()
            AlertRow(C.Blue, "김민서님이 가족에 들어왔어요", null, "3일 전")
        }
        P("사고 알림 말고는 예시예요.", 12, C.Dim)
    }
}

@Composable
private fun AlertRow(dot: Color, title: String, sub: String?, time: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(9.dp).clip(CircleShape).background(dot))
        Gap(12.dp)
        Column(Modifier.weight(1f)) { H(title, 15); if (!sub.isNullOrBlank()) P(sub, 13) }
        Text(time, fontSize = 13.sp, color = C.Gray)
    }
}

/** 25 설정 (탭 '설정'). 다시 걸기·연락 순서·넘기기는 서버에 저장돼 가족이 같이 쓴다 */
@Composable
fun SettingsTab(open: (String) -> Unit, onLogout: () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var consent by remember { mutableStateOf<Consent?>(null) }
    var settings by remember { mutableStateOf<com.meonjeobom.app.data.FamilySettings?>(null) }
    var notify by remember { mutableStateOf(Session.notify) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.consent(Session.seniorId) }.onSuccess { consent = it }
        runCatching { IncidentStore.api.settings(Session.seniorId) }.onSuccess { settings = it }
    }
    fun save(vararg pairs: Pair<String, Any?>) {
        scope.launch {
            runCatching { IncidentStore.api.saveSettings(Session.seniorId, body(*pairs)) }
                .onSuccess { settings = it; message = null }.onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
        }
    }
    TabBody {
        H("설정", 20)
        if (message != null) P(message!!, 14, C.RedInk)
        SectionLabel("AI 안부전화")
        CallTimesCard()
        Card {
            Text("안 받으시면 다시 걸기", fontSize = 15.sp, color = C.Ink)
            Options(listOf(0 to "안 함", 5 to "5분 뒤", 10 to "10분 뒤", 30 to "30분 뒤"), settings?.retryMinutes) { save("retryMinutes" to it) }
            Divider()
            SettingRow("통화 기록", "보기") { open("calls") }
        }
        SectionLabel("알림")
        Card {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("알림 받기", fontSize = 15.sp, color = C.Ink); P(if (notify) "사고·긴급 알림을 휴대폰으로 받아요" else "꺼 두면 앱을 열어야 알 수 있어요", 13) }
                Switch(notify) { notify = it; Session.notify = it }
            }
            Divider()
            Text("긴급 연락 받는 순서", fontSize = 15.sp, color = C.Ink, modifier = Modifier.padding(top = 8.dp))
            val st = settings
            if (st == null) P("불러오는 중…", 13) else st.contactNames.forEachIndexed { i, name ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.padding(end = 12.dp))
                    Text(name, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f))
                    Arrow("▲", i > 0) { save("contactOrder" to st.contactOrder.toMutableList().apply { add(i - 1, removeAt(i)) }) }
                    Arrow("▼", i < st.contactNames.size - 1) { save("contactOrder" to st.contactOrder.toMutableList().apply { add(i + 1, removeAt(i)) }) }
                }
            }
            Divider()
            Text("앞사람이 응답 없으면 다음 사람에게", fontSize = 15.sp, color = C.Ink, modifier = Modifier.padding(top = 8.dp))
            Options(listOf(3 to "3분", 5 to "5분", 10 to "10분", 15 to "15분"), settings?.handoffMinutes) { save("handoffMinutes" to it) }
            Divider()
            SettingRow("긴급 감지 알림 (시연 화면)", "보기") { open("fall") }
        }
        SectionLabel("어머니 정보")
        Card {
            SettingRow("약 · 질환 · 보험", "보기") { open("parentInfo") }; Divider()
            val c = consent
            SettingRow("어머니 동의 현황", if (c == null) "확인 중" else "건강 ${mark(c.health)} 보험 ${mark(c.insurance)} 통화 요약 ${mark(c.callSummary)}")
        }
        SectionLabel("가족과 동의")
        Card {
            SettingRow("가족", "${settings?.contactNames?.size ?: 3}명"); Divider()
            SettingRow("승인 없이 해도 되는 일", "없음")
        }
        P("신청·서류 제출·가족 돈 정하기는 항상 가족 승인 뒤에 해요. 어머니 동의 항목은 어머니 폰에서만 바뀌어요.", 13)
        GrayBtn("로그아웃", onLogout)
    }
}

/** 하나 고르기 (가로 칸) */
@Composable
private fun Options(options: List<Pair<Int, String>>, selected: Int?, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) C.BlueBg else C.ChipBg).clickable { if (!on) onPick(v) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center) {
                Text(label, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) C.Blue else C.Sub)
            }
        }
    }
}

@Composable
private fun Arrow(text: String, enabled: Boolean, onClick: () -> Unit) {
    Text(text, fontSize = 14.sp, color = if (enabled) C.Blue else C.Line,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))
}

/** 켜기·끄기 */
@Composable
private fun Switch(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(Modifier.size(width = 52.dp, height = 30.dp).clip(RoundedCornerShape(15.dp)).background(if (on) C.Blue else C.Line).clickable { onChange(!on) }.padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White))
    }
}

private fun mark(on: Boolean) = if (on) "✓" else "✕"

/** 28 낙상 감지 알림 (워치 연동은 로드맵: 시연 화면) */
@Composable
fun FallScreen(onBack: () -> Unit, onConfirmed: () -> Unit) {
    val context = LocalContext.current
    Page(bottom = {
        Btn("119 연결", { dial(context, "119") }, bg = C.Red)
        RowGap {
            Btn("확인됨 (사고)", { IncidentStore.report("FRACTURE", "워치가 넘어지신 것을 감지했고 응답이 없어요", null, onConfirmed) }, Modifier.weight(1f), bg = C.Ink)
            GrayBtn("오경보", onBack, Modifier.weight(1f))
        }
        Text("어머니께 먼저 전화해 볼게요", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, textDecoration = TextDecoration.Underline, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clickable { dial(context, "") }.padding(6.dp))
        P("'확인됨'을 누르면 외상골절 대응이 시작돼요. 워치 연동은 로드맵이라 이 화면의 값은 예시예요.", 12, C.Dim)
    }) {
        Spacer(Modifier.height(16.dp))
        Row { Text("긴급 · 낙상 감지", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(C.Red).padding(horizontal = 12.dp, vertical = 6.dp)) }
        Text("어머니가 넘어지신 것\n같아요", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 38.sp)
        P("오후 3:12 워치가 낙상을 감지했고, \"괜찮으세요?\"에 1분 동안 응답이 없었어요.", 15)
        Card {
            KeyValue("위치", "집 (거실)"); Divider()
            KeyValue("마지막 움직임", "3:12 이후 없음"); Divider()
            KeyValue("다른 가족", "김민수 알림 받음")
        }
        Row { SourceChip("워치 낙상 감지 · 입력 신호") }
    }
}

/** 38 비용 비교표: 서버가 계산한 항목별 숫자 */
@Composable
fun CostTableScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val f = inc?.money?.facts
    Page("비용 비교표", onBack, "단위 만원 · 예시 금액") {
        if (f == null) { P("아직 비용 계산이 없어요", 15); return@Page }
        RowGap {
            Tile("총 진료비", "${f.estimate / 10000}", false, Modifier.weight(1f))
            Tile("보험·지원", "${(f.insuranceTotal + f.supportTotal) / 10000}", false, Modifier.weight(1f))
            Tile("내가 낼 돈", "${f.net / 10000}", true, Modifier.weight(1f))
        }
        Card {
            H("항목별 비교")
            TableRow("항목", "총액", "보험", "지원금", "본인", header = true)
            f.items.forEach { c -> Divider(); TableRow(c.item, w(c.total), w(c.insurance), w(c.support), w(c.self)) }
            Divider()
            TableRow("합계", w(f.estimate), w(f.insuranceTotal), w(f.supportTotal), w(f.net), bold = true)
            P("보험: " + f.insurance.joinToString(" + ") { it.coverage.take(14) } + "\n지원금: " + f.support.joinToString(", ") { it.name }, 12)
        }
        Card {
            H("제도별 비교")
            f.support.forEach { s ->
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { H(s.name, 15); P(listOfNotNull(man(s.amount), s.timing).joinToString(" · "), 13) }
                    Chip(s.status ?: "해당 가능", Tone.GREEN)
                }
            }
            inc?.lane("ADMIN")?.findings.orEmpty().forEach { fd -> Divider(); P(fd.text, 14, C.Sub); if (fd.source != null) SourceChip(fd.source.label) }
        }
        P("금액은 서버 코드가 계산하고, AI는 이유만 설명해요.", 13)
    }
}

private fun w(won: Long) = if (won == 0L) "·" else "${won / 10000}"

@Composable
private fun Tile(label: String, value: String, strong: Boolean, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (strong) C.Blue else C.Card).padding(14.dp)) {
        Text(label, fontSize = 12.sp, color = if (strong) Color.White else C.Gray)
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = if (strong) Color.White else C.Ink)
    }
}

@Composable
private fun TableRow(a: String, b: String, c: String, d: String, e: String, header: Boolean = false, bold: Boolean = false) {
    val color = if (header) C.Gray else C.Ink
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(a, fontSize = 14.sp, color = color, fontWeight = weight, modifier = Modifier.weight(2.2f))
        listOf(b, c, d).forEach { Text(it, fontSize = 14.sp, color = color, fontWeight = weight, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
        Text(e, fontSize = 14.sp, color = if (header) C.Gray else C.Blue, fontWeight = weight, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** 40 보험과 영수증 */
@Composable
fun ClaimScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val f = inc?.money?.facts
    var ready by remember { mutableStateOf(false) }
    Page("보험과 영수증", onBack, "영수증이 오면 금액을 다시 계산해요", bottom = {
        Btn(if (ready) "준비 목록을 가족에게 보냈어요 (시연)" else "실손24 청구 준비", { ready = true })
    }) {
        Card {
            H("올린 서류")
            listOf("진료비 영수증" to ("퇴원 때 받기" to Tone.ORANGE), "진료비 세부내역서" to ("병원에 요청 필요" to Tone.ORANGE), "간병인 사용 확인서" to ("퇴원 때 받기" to Tone.ORANGE)).forEach { (t, c) ->
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f)); Chip(c.first, c.second)
                }
            }
        }
        Card {
            H("청구할 수 있는 것")
            if (f == null || f.insurance.isEmpty()) P("보험 공유가 꺼져 있거나 아직 계산 전이에요")
            f?.insurance.orEmpty().forEach { c ->
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { H(c.coverage, 15); P(c.note ?: "영수증 + 세부내역서 · 어머니 이름으로 청구", 13) }
                    Gap(8.dp)
                    Chip("약 ${man(c.amount)}", Tone.GREEN)
                }
            }
        }
        Card(color = C.OrangeBg) {
            H("자녀가 대신 청구하려면", 16, C.OrangeInk)
            P("실손24에서 어머니 본인 인증이 한 번 필요해요. 실제 청구는 앱이 대신 하지 않아요.", 14, C.OrangeInk)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { SourceChip("실손24 · 보험금 청구"); SourceChip("상법 · 청구 3년") }
    }
}

/** 43 회복 관리 (탭 '회복') */
@Composable
fun RecoveryTab(inc: Incident?, open: (String) -> Unit) {
    var report by remember { mutableStateOf<com.meonjeobom.app.data.RecoveryReport?>(null) }
    var off by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { IncidentStore.api.recovery(Session.seniorId) }.onSuccess { report = it; off = null }
                .onFailure { off = com.meonjeobom.app.data.errorMessage(it) }
            kotlinx.coroutines.delay(10_000)
        }
    }
    TabBody {
        H("회복 관리", 20)
        P(if (inc?.dischargeDate != null) "퇴원 예정 ${monthDay(inc.dischargeDate)}" else if (inc != null) "${inc.typeLabel} · 대응 중" else "어머님 '오늘 할 일' 기록이 여기에 모여요")
        MedicationCard()
        Card {
            H("회복 경과 리포트 · 최근 7일")
            val r = report
            if (r == null) P(off ?: "불러오는 중…", 13)
            else {
                Text(r.headline, fontSize = 15.sp, color = C.Ink, lineHeight = 22.sp)
                RowGap {
                    Tile("복약", "${r.adherence}%", r.adherence < 80, Modifier.weight(1f))
                    Tile("아파요", "${r.feel["아파요"] ?: 0}일", (r.feel["아파요"] ?: 0) > 0, Modifier.weight(1f))
                    Tile("재활 운동", "${r.exerciseDays}일", false, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    r.days.forEach { d ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(java.time.LocalDate.parse(d.date).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.KOREAN), fontSize = 11.sp, color = C.Gray)
                            val ratio = if (d.medsTotal == 0) 0f else d.medsTaken.toFloat() / d.medsTotal
                            Box(Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(6.dp)).background(
                                when { !d.recorded -> C.Line; ratio >= 1f -> C.Blue; ratio > 0f -> C.BlueLine; else -> C.OrangeBg }))
                            Text(when (d.feel) { "좋아요" -> "😊"; "보통" -> "😐"; "아파요" -> "😣"; else -> "·" }, fontSize = 13.sp)
                        }
                    }
                }
                r.flags.forEach { P("· $it", 13, C.OrangeInk) }
                P(r.source, 12, C.Dim)
            }
        }
        Card {
            H("일정")
            val list = inc?.deadlines.orEmpty().filter { !it.done }.take(3)
            if (list.isEmpty()) P("사고 대응 중 정한 마감이 여기에 보여요", 13)
            list.forEach { d -> KeyValue(d.dueLabel ?: "", "${d.title.take(16)} · ${d.ownerName ?: ""}", C.Gray) }
            RowGap {
                SmallBtn("회복과 예방", { open("prevent") }, Modifier.weight(1f))
                SmallBtn("재활 기관 추천", { open("rehab") }, Modifier.weight(1f), primary = false)
            }
        }
        GrayBtn("집 사진으로 낙상 위험 점검하기", { open("homeCheck") })
    }
}

/** 44 재활 프로그램 추천: 치료·회복 에이전트 결과 */
@Composable
fun RehabScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    Page("재활 프로그램 추천", onBack, "추천이 아니라 고를 수 있는 곳을 보여 드려요") {
        Card {
            H("회복 로드맵")
            listOf("퇴원 ~ 2주" to "방문간호 (상처 관리) · 집에서 하는 기초 운동", "2주 ~ 3개월" to "외래 물리치료 주 2~3회 · 보행 훈련", "3개월 이후" to "복지관 낙상 예방 운동 · 동네 걷기 모임").forEachIndexed { i, (t, d) ->
                Row(Modifier.padding(vertical = 6.dp)) {
                    Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(if (i == 0) C.Blue else C.BlueLine))
                    Gap(12.dp)
                    Column { H(t, 15); P(d, 13) }
                }
            }
        }
        val care = inc?.lane("CARE")?.findings.orEmpty() + inc?.lane("ADMIN")?.findings.orEmpty()
        Card {
            H("가까운 기관")
            if (care.isEmpty()) P("사고가 열리면 어머니 집에서 가까운 기관을 찾아 보여 드려요")
            care.forEach { f -> Divider(); P(f.text, 14, C.Ink); if (f.source != null) SourceChip(f.source.label) }
        }
        P("진단이 아닌 안내예요. 다음 외래 때 의사와 상의해 정해 주세요.", 13)
    }
}

/** 45 집 낙상 위험 점검 */
@Composable
fun HomeCheckScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    var asked by remember { mutableStateOf(false) }
    Page("집 낙상 위험 점검", onBack, "방마다 사진 한 장씩 올리면 넘어지기 쉬운 곳을 찾아 드려요", bottom = {
        Btn(if (asked) "안내를 가족 피드에 남겼어요 (시연)" else "주거 개선 신청 안내 보기", { asked = true })
    }) {
        RowGap {
            listOf("욕실 사진", "현관 사진", "거실 사진").forEach { t ->
                Box(Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(14.dp)).background(C.ChipBg), contentAlignment = Alignment.Center) { Text(t, fontSize = 13.sp, color = C.Gray) }
            }
        }
        Card {
            H("찾은 곳 4개 (예시)")
            listOf("욕실 · 미끄럼 방지 매트·손잡이 없음" to ("위험" to Tone.RED), "현관 · 문턱 높이 약 3cm" to ("주의" to Tone.ORANGE),
                "거실 · 바닥에 전선이 지나감" to ("주의" to Tone.ORANGE), "침실 → 화장실 · 밤에 켜지는 등 있음" to ("괜찮음" to Tone.GREEN)).forEach { (t, c) ->
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Chip(c.first, c.second)
                }
            }
        }
        val fix = inc?.lane("PREVENT")?.findings?.firstOrNull { it.text.contains("주거") }
        Card {
            H("고치는 걸 도와주는 곳")
            P(fix?.text ?: "중구 주거환경 개선 기관 · 욕실 손잡이와 문턱 없애기를 지원해요.", 14, C.Sub)
            SourceChip(fix?.source?.label ?: "통합돌봄 서비스 자원 · 주거")
        }
        P("사진 분석은 로드맵이에요. 기관 정보는 실제 통합돌봄 자원 데이터에서 찾았어요.", 13)
    }
}

/** 48 사고 마무리 */
@Composable
fun CloseScreen(onBack: () -> Unit, onClosed: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val i = inc
    Page("사고 마무리", onBack, bottom = {
        if (i != null) Btn("사고 대응 마치기", { IncidentStore.act(onClosed) { api, me -> api.close(i.incidentId, body("guardianId" to me)) } })
    }) {
        if (i == null) { P("진행 중인 사고가 없어요", 15); return@Page }
        Card(color = C.Green) {
            Text("${i.typeLabel} · ${monthDay(i.openedAt)} ~", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("이번 사고를 함께 마칠까요", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("마치면 어머니는 다시 평소 안부전화로 돌아가요", fontSize = 14.sp, color = Color.White)
        }
        Card {
            KeyValue("역할 카드", "${i.roles.size}개 중 ${i.roles.count { it.state == "DONE" }}개 끝남"); Divider()
            val m = i.money
            KeyValue("실제 부담", if (m == null) "해당 없음" else man(m.facts.net) + " · " + when (m.split?.state) { "AGREED" -> "분담 완료"; "PROPOSED" -> "분담 동의 중"; else -> "분담 전" }); Divider()
            KeyValue("결정", i.decisions.firstOrNull()?.let { if (it.decided != null) "${it.decided}안으로 정함" else "아직 투표 중" } ?: "없음"); Divider()
            KeyValue("진행 기록", "${i.timeline.size}건")
        }
        val left = i.deadlines.filter { !it.done }
        if (left.isNotEmpty()) Card(color = C.Bg, border = C.OrangeInk) {
            H("남은 일 ${left.size}개", 17)
            left.forEach { d -> P("${d.title} · ${d.dueLabel ?: ""} · ${d.ownerName ?: ""}", 14) }
        }
        P("사고 기록은 가족만 볼 수 있어요.", 13)
    }
}


/** 행정 에이전트 신청서 초안: 채운 칸·직접 적을 칸·사유·제출처. 제출은 가족이 하고 '냈어요'로 형제에게 알린다 */
@Composable
fun FormsScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val me by Session.guardianId.collectAsState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var forms by remember { mutableStateOf<List<com.meonjeobom.app.data.FormDraft>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val id = inc?.incidentId
    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        runCatching { IncidentStore.api.forms(id) }.onSuccess { forms = it }.onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
    }
    Page("신청서 초안", onBack, "행정 에이전트가 아는 칸을 채워 뒀어요. 주민번호·연락처·계좌는 저장하지 않으니 서류에 직접 적어 주세요.") {
        if (message != null) P(message!!, 14, C.RedInk)
        val list = forms
        if (id == null) P("진행 중인 사고가 없어요")
        else if (list == null) P("만드는 중…")
        else if (list.isEmpty()) P("이 사고에 맞는 신청서가 아직 없어요. 퇴원 날짜가 정해지면 더 생겨요.")
        list.orEmpty().forEach { f ->
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    H(f.title, 16)
                    Spacer(Modifier.weight(1f))
                    if (f.submittedBy != null) Chip("${f.submittedBy} 냄", Tone.GREEN) else Chip(f.deadline, Tone.ORANGE)
                }
                f.fields.forEach { fd ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text(fd.label, fontSize = 13.sp, color = C.Gray, modifier = Modifier.width(110.dp))
                        Text(if (fd.mine) "직접 적기" else fd.value ?: "-", fontSize = 13.sp, color = if (fd.mine) C.OrangeInk else C.Ink, modifier = Modifier.weight(1f))
                    }
                }
                Divider()
                Text("신청 사유" + if (f.aiWritten) " · AI가 다듬음" else "", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Sub)
                Text(f.reason, fontSize = 14.sp, color = C.Ink, lineHeight = 21.sp)
                Text("사유 복사", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue,
                    modifier = Modifier.clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(f.reason)); message = "사유를 복사했어요" }.padding(vertical = 4.dp))
                Divider()
                KeyValue("내는 곳", f.office, C.Gray)
                KeyValue("방법", f.how, C.Gray)
                P("챙길 서류 · " + f.attachments.joinToString(" · "), 13)
                if (f.submittedBy == null) SmallBtn("냈어요 (형제에게 알리기)", {
                    scope.launch {
                        runCatching { IncidentStore.api.formSubmitted(id!!, f.formId, body("guardianId" to me)) }
                            .onSuccess { forms = it; message = null }.onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
                    }
                }, Modifier.fillMaxWidth(), primary = false)
            }
        }
        P("대리 신청은 본인 인증이 필요해 앱이 직접 내지 않아요. 초안으로 시간을 줄이고, 제출은 가족이 해요.", 12, C.Dim)
    }
}


/** 복약표와 식약처 DUR 대조 (치료·회복 에이전트). 주의 문구는 자녀 화면에만 */
@Composable
private fun MedicationCard() {
    var view by remember { mutableStateOf<com.meonjeobom.app.data.MedView?>(null) }
    var off by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.medications(Session.seniorId) }.onSuccess { view = it }.onFailure { off = com.meonjeobom.app.data.errorMessage(it) }
    }
    Card {
        H("복약표 · 약 안전 확인")
        val v = view
        if (v == null) { P(off ?: "불러오는 중…", 13); return@Card }
        v.schedule.filterValues { it.isNotEmpty() }.forEach { (slot, list) -> KeyValue(slot, list.joinToString(" · "), C.Gray) }
        if (v.check.pairs.isEmpty() && v.check.elderly.isEmpty()) P("식약처 DUR 목록에 걸리는 약이 없어요", 13, C.GreenInk)
        v.check.pairs.forEach { p ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.RedBg).padding(10.dp)) {
                Text("함께 드시면 안 되는 조합", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.RedInk)
                Text("${p.a} + ${p.b}", fontSize = 14.sp, color = C.Ink)
                if (p.why.isNotBlank()) Text(p.why, fontSize = 12.sp, color = C.Sub, lineHeight = 18.sp)
            }
        }
        v.check.elderly.forEach { c ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.OrangeBg).padding(10.dp)) {
                Text("노인주의 · ${c.med} (${c.ingredient})", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.OrangeInk)
                Text(c.why.take(120), fontSize = 12.sp, color = C.Sub, lineHeight = 18.sp)
            }
        }
        P("어머니께는 보이지 않아요 · 진단이 아니라 다음 진료 때 의사·약사에게 여쭤볼 것이에요", 12, C.Dim)
        SourceChip(if (v.check.live) "식약처 DUR (병용금기 실시간)" else "식약처 DUR 노인주의 목록")
    }
}
