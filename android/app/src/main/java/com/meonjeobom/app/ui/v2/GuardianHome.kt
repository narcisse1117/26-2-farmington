package com.meonjeobom.app.ui.v2

import androidx.compose.material.icons.outlined.Notifications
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.ui.guardian.CallHistoryTab
import com.meonjeobom.app.ui.guardian.CallTimesCard
import com.meonjeobom.app.ui.theme.C

/** 사고 화면에서 갈 수 있는 곳 */
class IncidentNav(
    val roles: () -> Unit, val decision: () -> Unit, val money: () -> Unit, val split: () -> Unit,
    val deadlines: () -> Unit, val prevent: () -> Unit, val timeline: () -> Unit, val report: () -> Unit,
    /** 그 밖의 화면: calls · parentInfo · alerts · fall · rehab · homeCheck · costTable · claim · close · prevent */
    val open: (String) -> Unit = {},
)

private val tabLabels = listOf("홈", "사고", "회복", "가족", "설정")
private val tabIcons = listOf(Icons.Outlined.Home, Icons.Outlined.Warning, Icons.Outlined.FavoriteBorder, Icons.Outlined.Person, Icons.Outlined.Settings)

/** 자녀 앱 뼈대: 하단 탭 5개 (홈 · 사고 · 회복 · 가족 · 설정) */
@Composable
fun GuardianShell(startTab: Int, nav: IncidentNav, onAlarm: () -> Unit, onLogout: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    val inc by IncidentStore.incident.collectAsState()
    LaunchedEffect(Unit) { IncidentStore.start() }
    AskNotificationPermission()
    val context = LocalContext.current
    // 부모님이 '도와주세요'를 누르거나, AI 안부전화·봄이가 급성 위험 신호를 들으면 긴급 알림 화면을 한 번 띄운다
    LaunchedEffect(inc?.incidentId) {
        val i = inc
        if (i != null) notifyIncidentOnce(context, i) // 앱을 내려 둔 자녀에게도 휴대폰 알림
        val urgent = i != null && i.type == "ACUTE" && (i.openedBy == "부모님 앱" || (i.openedBy == "안부전화 에이전트" && i.warning != null))
        if (i != null && urgent && Session.alarmShownFor != i.incidentId) {
            Session.alarmShownFor = i.incidentId
            onAlarm()
        }
    }
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // 탭을 바꾸면 짧게 겹쳐 사라지고 나타남 (Apple 탭 전환처럼 0.18초 디졸브)
            androidx.compose.animation.Crossfade(tab, animationSpec = androidx.compose.animation.core.tween(180), label = "tab") { t ->
                when (t) {
                    0 -> HomeTab(inc, onReport = nav.report, onIncident = { tab = 1 }, open = nav.open)
                    1 -> IncidentTab(inc, nav)
                    2 -> RecoveryTab(inc, nav.open)
                    3 -> FeedTab(inc) { nav.open("calls") }
                    else -> SettingsTab(nav.open, onLogout)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp)) {
            tabLabels.forEachIndexed { i, label ->
                // 사고가 열려 있으면 '사고' 탭을 빨갛게 (다른 탭에 있어도 보이게)
                val color = if (tab == i) C.Blue else if (i == 1 && inc != null) C.Red else C.Gray
                Column(Modifier.weight(1f).press { tab = i }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(tabIcons[i], contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
                    Text(label, fontSize = 12.sp, color = color, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun TabColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        content()
        Spacer(Modifier.height(16.dp))
    }
}

/** 20 평소 홈 */
@Composable
private fun HomeTab(inc: Incident?, onReport: () -> Unit, onIncident: () -> Unit, open: (String) -> Unit) {
    // 심리고립 예방: 안부 주의 (사고가 없을 때만 본다)
    var watch by remember { mutableStateOf<com.meonjeobom.app.data.WatchCheck?>(null) }
    LaunchedEffect(inc?.incidentId) { if (inc == null) runCatching { IncidentStore.api.watch(com.meonjeobom.app.data.Session.seniorId) }.onSuccess { watch = it } }
    TabColumn {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("어머니 (김순자 님) ›", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f).press { open("parentInfo") })
            Box(Modifier.size(44.dp).press { open("alerts") }, contentAlignment = Alignment.Center) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Notifications, "알림", tint = C.Sub, modifier = Modifier.size(26.dp))
            }
        }
        if (inc != null) {
            Card(color = C.Red, onClick = onIncident) {
                Text("${inc.typeLabel} · ${hhmm(inc.openedAt)} 신고", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Bold)
                Text("사고 대응이 진행 중이에요", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("눌러서 사고 화면 보기 ›", fontSize = 14.sp, color = Color.White)
            }
        } else if (watch?.watch == true) {
            WatchCard(watch!!)
        } else {
            Card(color = C.Blue) {
                Text("오늘 · 아래 값은 예시예요", fontSize = 13.sp, color = Color.White)
                Text("평소와 같아요", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(4.dp))
                RowGap {
                    Stat("걸음 수", "워치 연결 후", Modifier.weight(1f))
                    Stat("위치", "집", Modifier.weight(1f))
                    Stat("안부 응답", "아침 받음", Modifier.weight(1f))
                }
            }
        }
        ParentLocationCard { open("location") }
        // (워치 연결 전 빈 '위험 요약' 카드는 뺌: 회색 칩 4개뿐이라 고장 난 화면처럼 보였음)
        BuddyNotesCard()
        if (inc == null) Card {
            H("어머니께 일이 생겼나요?")
            P("연락을 받았다면 알려 주세요. 다음 일을 함께 정해 드려요.")
            Spacer(Modifier.height(4.dp))
            Btn("상황 알리기", onReport, bg = C.Bg, fg = C.Red, border = Color(0xFFFFC9CE), height = 52.dp, fontSize = 16)
        }
        var times by remember { mutableStateOf<List<String>?>(null) }
        LaunchedEffect(Unit) { runCatching { com.meonjeobom.app.data.Api.service.callTimes(com.meonjeobom.app.data.Session.seniorId).times }.onSuccess { times = it } }
        Card(onClick = { open("calls") }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    P("다음 AI 안부전화", 13)
                    H(times?.firstOrNull()?.let { "매일 $it" } ?: "아직 시간을 안 정했어요")
                }
                Text(if (times?.firstOrNull() == null) "통화 기록 ›" else "통화 요약 보기 ›", fontSize = 14.sp, color = C.Blue, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** 심리고립 예방: 생활 신호가 기준보다 오래 끊기면 사고를 열기 전에 먼저 알린다 (동네 위험도가 높으면 기준이 앞당겨짐) */
@Composable
private fun WatchCard(c: com.meonjeobom.app.data.WatchCheck) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Card(color = C.OrangeBg) {
        Text("안부 주의 · 사고는 아직 열지 않았어요", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.OrangeInk)
        H("어머니 소식이 ${(c.quietHours ?: 0) / 24}일째 없어요", 19)
        c.reasons.forEach { P("· $it", 14, C.Ink) }
        P("봄이 대화 · 안부전화 · '괜찮아요'가 ${c.limitHours / 24}일 넘게 없으면 먼저 알려 드려요", 13)
        Btn("어머니께 전화", { dial(context, "01000000000") }, height = 50.dp, fontSize = 16)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF1B64DA)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, fontSize = 12.sp, color = Color.White)
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

/** 29 긴급 알림: 부모님이 '도와주세요'를 누름 · AI 안부전화(봄이)가 급성 위험 신호를 들음 */
@Composable
fun AlarmScreen(onStart: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val inc by IncidentStore.incident.collectAsState()
    val me by Session.guardianId.collectAsState()
    val w = inc?.warning
    val heard = inc?.openedBy == "안부전화 에이전트" && w != null
    Page(bottom = {
        Btn("어머니께 전화", { dial(context, "01000000000") })
        Btn("119 전화", { dial(context, "119") }, bg = C.Bg, fg = C.Red, border = Color(0xFFFFC9CE))
        GrayBtn("사고 화면 보기", onStart)
        Text("나중에 볼게요", fontSize = 16.sp, color = C.Sub, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().press(onClick = onBack).padding(vertical = 12.dp))
    }) {
        Card(color = C.Red, pad = 22.dp) {
            Text("긴급 · ${hhmm(inc?.openedAt)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            if (heard && w != null) {
                Text(if (w.via?.contains("봄이") == true) "봄이가 대화에서\n위험 신호를 들었어요" else "AI 안부전화에서\n위험 신호를 들었어요",
                    fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 35.sp)
                Text(w.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 24.sp)
            } else {
                Text("어머니가 '도와주세요'를\n누르셨어요", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 35.sp)
                Text("집 · 서울 중구", fontSize = 15.sp, color = Color.White)
            }
        }
        if (heard && w != null) Card(color = C.RedBg) {
            w.signs.orEmpty().takeIf { it.isNotEmpty() }?.let { P("들은 말 · " + it.joinToString(" · "), 16, C.Ink) }
            w.quotes.orEmpty().takeIf { it.isNotEmpty() }?.let { P(it.joinToString("  ") { q -> "“$q”" }, 15) }
            if (w.action != null) P(w.action, 15, C.RedInk)
            if (w.note != null) P(w.note, 13)
        }
        Card {
            val family = inc?.family.orEmpty()
            family.forEachIndexed { i, g ->
                if (i > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(g.id, g.name, 34.dp)
                    Gap(12.dp)
                    Text(g.name + if (g.id == me) " (나)" else "", fontSize = 17.sp, color = C.Ink, modifier = Modifier.weight(1f))
                    if (g.id == me) Chip("확인 중", Tone.ORANGE) else Chip("아직 안 봄")
                }
            }
        }
        P("어머니께 먼저 전화해 보세요. 받지 않으시면 119에 신고하고, 사고 대응을 시작하세요.", 15)
    }
}

/** 31 상황 알리기: 입구 4개 */
@Composable
fun ReportScreen(onBack: () -> Unit, onDetail: (String) -> Unit, onOpened: () -> Unit) {
    val message by IncidentStore.message.collectAsState()
    Page("어머니 상황 알리기", onBack, "어머니께 일이 생긴 것 같다면 골라 주세요. 고른 종류에 맞춰 에이전트가 움직여요.") {
        if (message != null) P(message!!, 14, C.RedInk)
        Entry("+", C.RedBg, C.Red, "다치시거나 넘어지셨어요", "이웃·119·병원에서 연락을 받았다면", "→ 응급실 병상 찾기 · 가족 모두에게 같은 알림", true) { onDetail("FRACTURE") }
        Entry("♥", C.RedBg, C.Red, "갑자기 많이 아프세요", "가슴 통증, 말이 어눌해지심 등", "→ 응급실 병상 · 중증 산정특례 안내", true) { onDetail("ACUTE") }
        Entry("?", C.OrangeBg, C.OrangeInk, "어디 계신지 몰라요", "연락이 안 되고 집에도 안 계세요", "→ 112 신고 · 가까운 지구대 · 형제끼리 나눠 찾기", false) {
            IncidentStore.report("MISSING", "연락이 안 되고 집에도 안 계세요", null, onOpened)
        }
        Entry("?", C.BlueBg, C.Blue, "기억이나 행동이 이상해요", "같은 말을 반복하시는 등", "→ 치매안심센터 검진 예약 · 장기요양 안내", false) {
            IncidentStore.report("COGNITIVE", "같은 말을 반복하세요", null, onOpened)
        }
        Card(color = C.ChipBg) { P("연락이 오래 안 되면(심리고립) 앱이 먼저 알려 드려요.\n자녀 알림 → 주민센터 → 119 순서로 올라가요.", 14, C.Sub) }
    }
}

@Composable
private fun Entry(icon: String, iconBg: Color, iconFg: Color, title: String, sub: String, link: String, admitted: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(iconBg), contentAlignment = Alignment.Center) {
                Text(icon, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = iconFg)
            }
            Gap(14.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                H(title, 17)
                P(sub)
                Text(link, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Blue, lineHeight = 21.sp)
            }
        }
    }
}

/** 32 다치시거나 아프세요: 메모와 병원을 적고 사고를 연다 */
@Composable
fun ReportDetailScreen(type: String, onBack: () -> Unit, onOpened: () -> Unit) {
    var hospital by remember { mutableStateOf("") }
    var note by remember { mutableStateOf(if (type == "FRACTURE") "집에서 미끄러져 넘어지셨어요. 119로 병원에 가셨고 왼쪽 다리를 못 움직이세요." else "가슴이 아프다고 하시고 말이 어눌하세요.") }
    var cardSent by remember { mutableStateOf(false) }
    val message by IncidentStore.message.collectAsState()
    val busy by IncidentStore.busy.collectAsState()
    Page(if (type == "FRACTURE") "다치시거나 넘어지셨어요" else "갑자기 많이 아프세요", onBack) {
        Card {
            H("어느 병원으로 가세요? 모르면 비워 두세요", 14, C.Sub)
            OutlinedTextField(hospital, { hospital = it }, Modifier.fillMaxWidth(), placeholder = { Text("[예시] 시립병원 응급실", color = C.Dim) }, singleLine = true, shape = RoundedCornerShape(12.dp))
            Spacer(Modifier.height(4.dp))
            H("무슨 일인가요? 짧게 써도 돼요", 14, C.Sub)
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), minLines = 3, shape = RoundedCornerShape(12.dp))
        }
        Card(color = C.BlueBg2) {
            Text("먼저 할 일", fontSize = 13.sp, color = C.Blue)
            Text("응급 정보 카드를 이웃·병원에 보내 주세요", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            Text("복용약, 알레르기, 평소 상태가 들어 있어요. 골절 수술 전에 아스피린을 꼭 말해야 해요.", fontSize = 14.sp, color = C.Sub, lineHeight = 21.sp)
            Spacer(Modifier.height(4.dp))
            GrayBtn(if (cardSent) "보냈어요 · 시연이라 문자는 안 나가요" else "응급 정보 카드 보내기", { cardSent = true })
        }
        Checklist("오늘", listOf("어느 병원인지 확인하기 · 응급실 병상 정보 보내 드려요", "누가 병원에 갈지 정하기 · 가족 3명에게 같은 소식", "입원하면 간병 정하기 · 간호간병통합 병동인지 확인"))
        Checklist("이번 주", listOf("긴급복지 의료지원 신청 · 신청서 초안 만들어 둬요", "보험 확인 → 내가 낼 돈 계산", "가족 분담 정하기"))
        Checklist("퇴원 후", listOf("재활·방문간호 일정 잡기 · 가까운 재활의료기관 연결", "퇴원환자 단기집중서비스 신청 (주민센터, 14일 이내)"))
        if (message != null) P(message!!, 14, C.RedInk)
        Btn(if (busy) "보내는 중…" else "지금 상황 보내기", { IncidentStore.report(type, note, hospital.ifBlank { null }, onOpened) }, enabled = !busy)
        P("보내면 가족 모두에게 같은 내용이 가요.", 13)
    }
}

@Composable
private fun Checklist(title: String, items: List<String>) {
    Card {
        H(title)
        items.forEach { item ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 9.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(C.Gray))
                Gap(12.dp)
                Text(item, fontSize = 15.sp, color = C.Sub, lineHeight = 22.sp)
            }
        }
    }
}

/** 말벗 봄이가 전한 말: 어머니가 '전해 줘'라고 하신 말 · 긴급 · 7일 추세 관찰 (최근 3개) */
@Composable
private fun BuddyNotesCard() {
    var notes by remember { mutableStateOf<List<com.meonjeobom.app.data.BuddyRelay>>(emptyList()) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { IncidentStore.api.buddyNotes(com.meonjeobom.app.data.Session.seniorId) }.onSuccess { notes = it }
            kotlinx.coroutines.delay(5000)
        }
    }
    if (notes.isEmpty()) return
    Card(color = C.BlueBg) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("말벗 봄이가 전해요", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            Text("어머니가 전해 달라고 하신 말", fontSize = 12.sp, color = C.Gray)
        }
        notes.take(3).forEach { n ->
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Chip(n.kind, when (n.kind) { "긴급" -> Tone.RED; "관찰" -> Tone.ORANGE; else -> Tone.BLUE })
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.text, fontSize = 15.sp, color = C.Ink, lineHeight = 22.sp)
                    Text(hhmm(n.at), fontSize = 12.sp, color = C.Gray)
                }
            }
        }
    }
}
