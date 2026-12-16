package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Consent
import com.meonjeobom.app.data.Health
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.SeniorIncident
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.SosSender
import com.meonjeobom.app.data.body
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** 06 이 폰은 누가 쓰나요 */
@Composable
fun RoleScreen(onGuardian: () -> Unit, onParent: () -> Unit) {
    var guardian by remember { mutableStateOf(true) }
    Page(bottom = { Btn("다음", { if (guardian) onGuardian() else onParent() }) }) {
        Spacer(Modifier.height(40.dp))
        Text("이 폰은\n누가 쓰나요?", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 38.sp)
        P("고른 쪽에 맞춰 화면이 달라져요.", 15)
        RoleChoice("자녀예요", "부모님을 챙기고 형제와 할 일을 나눠요", guardian) { guardian = true }
        RoleChoice("부모님이에요", "글씨가 큰 화면으로 보여 드려요", !guardian) { guardian = false }
    }
}

@Composable
private fun RoleChoice(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Card(color = if (selected) C.BlueBg2 else C.Bg, border = if (selected) C.Blue else C.Line, pad = 22.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                H(title, 19)
                P(sub, 15)
            }
            Box(Modifier.size(30.dp).clip(CircleShape).background(if (selected) C.Blue else C.Line), contentAlignment = Alignment.Center) {
                if (selected) Text("✓", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** 16 항목별 동의. 켜고 끄는 건 부모님만 한다 */
@Composable
fun ParentConsentScreen(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var health by remember { mutableStateOf(true) }
    var insurance by remember { mutableStateOf(true) }
    var callSummary by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("보험 정보로 자녀들이 병원비·간병비를 계산하고 나눕니다. 그 의논은 어머님 화면에는 나오지 않습니다.") }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.consent(Session.seniorId) }.onSuccess { c: Consent ->
            health = c.health; insurance = c.insurance; callSummary = c.callSummary
            if (c.notice != null) notice = c.notice
        }
    }
    Page(bottom = {
        if (error != null) P(error!!, 14, C.RedInk)
        Btn("이대로 할게요", {
            scope.launch {
                runCatching {
                    IncidentStore.api.saveConsent(Session.seniorId, body("health" to health, "insurance" to insurance, "callSummary" to callSummary))
                }.onSuccess { onDone() }.onFailure { error = "저장하지 못했어요. 다시 눌러 주세요" }
            }
        }, height = 62.dp)
        Text("언제든 다시 바꿀 수 있어요", fontSize = 14.sp, color = C.Gray, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }) {
        Spacer(Modifier.height(16.dp))
        P("연결됐어요 · 이제 고를 차례예요", 15)
        Text("자녀에게 무엇을\n알려 줄까요?", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 38.sp)
        ConsentRow("주소·연락처·자녀 연결", "꼭 필요해요", null, always = true) {}
        ConsentRow("약·지병·알레르기", "119와 병원에 바로 전해요", health) { health = !health }
        ConsentRow("보험", "병원비·간병비를 계산해요", insurance) { insurance = !insurance }
        ConsentRow("안부전화 내용 요약", "통화 내용을 자녀가 봐요", callSummary) { callSummary = !callSummary }
        Card(color = C.ChipBg) { P(notice, 16, C.Sub) }
    }
}

@Composable
private fun ConsentRow(title: String, sub: String, on: Boolean?, always: Boolean = false, onToggle: () -> Unit) {
    Card(onClick = if (on == null) null else onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                H(title, 19)
                P(sub, 16)
            }
            when (on) {
                null -> Chip(if (always) "항상 켜짐" else "확인 중")
                true -> Chip("켜짐", Tone.GREEN)
                false -> Chip("꺼짐")
            }
        }
    }
}

private fun today(): String {
    val d = LocalDate.now()
    return "${d.monthValue}월 ${d.dayOfMonth}일 ${d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.KOREAN)}"
}

/** 부모님 화면이 읽는 사고 요약. 3초마다 다시 읽는다. 형제 분담·투표는 서버가 보내지 않는다 */
@Composable
private fun seniorIncident(): SeniorIncident? {
    var inc by remember { mutableStateOf<SeniorIncident?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { IncidentStore.api.seniorIncident(Session.seniorId) }.onSuccess { if (it.isSuccessful) inc = it.body() }
            delay(3000)
        }
    }
    return inc
}

/** 19 평소 홈 (부모님 아래 메뉴 '홈'): 스크롤 없이 한 화면에 다 들어간다. 말벗·사고 현황·오늘 할 일·설정은 아래 메뉴 */
@Composable
fun ParentHomeScreen(onSos: () -> Unit, onMedical: () -> Unit, onStatus: () -> Unit, onToday: () -> Unit = {}) {
    val context = LocalContext.current
    val inc = seniorIncident()
    var okSaid by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(C.Bg).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            P(today(), 15)
            Text("김순자 님, 안녕하세요", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 36.sp)
        }
        if (inc != null) {
            Card(color = C.BlueBg2, border = C.BlueLine, onClick = if (inc.recovering) onToday else onStatus) {
                H(inc.headline, 18, C.Blue)
                P(if (inc.recovering) "눌러서 오늘 할 일 보기" else "눌러서 지금 상황 보기", 16, C.Sub)
            }
        } else {
            Card {
                P("다음 안부전화", 14)
                H("오늘 저녁 9시", 19)
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 150.dp).clip(RoundedCornerShape(24.dp)).clickable { SosSender.send(Session.seniorId); onSos() },
            shape = RoundedCornerShape(24.dp), color = C.Red,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("⚠", fontSize = 40.sp, color = Color.White)
                Text("도와주세요", fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text("누르면 자녀 셋에게 바로 알려요", fontSize = 17.sp, color = Color.White)
            }
        }
        Btn(if (okSaid) "✓ 자녀에게 전했어요" else "✓ 괜찮아요", { okSaid = true }, bg = C.Green, height = 66.dp, fontSize = 23)
        RowGap {
            GrayBtn("내 의료 정보", onMedical, Modifier.weight(1f), height = 60.dp)
            GrayBtn("자녀에게 전화", { dial(context, "") }, Modifier.weight(1f), height = 60.dp)
        }
    }
}

/** 부모님 설정 (아래 메뉴 '설정'): 자녀에게 무엇을 알려 줄지 바로 바꾼다 */
@Composable
fun ParentSettingsTab(onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    var c by remember { mutableStateOf<Consent?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.consent(Session.seniorId) }.onSuccess { c = it } }
    fun save(health: Boolean? = null, insurance: Boolean? = null, callSummary: Boolean? = null) {
        scope.launch {
            runCatching { IncidentStore.api.saveConsent(Session.seniorId, body("health" to health, "insurance" to insurance, "callSummary" to callSummary)) }
                .onSuccess { c = it; message = "바꿨어요" }.onFailure { message = "바꾸지 못했어요. 다시 눌러 주세요" }
        }
    }
    Page {
        Spacer(Modifier.height(8.dp))
        Text("설정", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        H("자녀에게 알려 줄 것", 20)
        P("누르면 켜고 끌 수 있어요. 끄면 그 정보는 지워져요.", 16)
        val now = c
        ConsentRow("주소·연락처·자녀 연결", "꼭 필요해요", null, always = true) {}
        ConsentRow("약·지병·알레르기", "119와 병원에 바로 전해요", now?.health) { if (now != null) save(health = !now.health) }
        ConsentRow("보험", "병원비·간병비를 계산해요", now?.insurance) { if (now != null) save(insurance = !now.insurance) }
        ConsentRow("안부전화 내용 요약", "통화 내용을 자녀가 봐요", now?.callSummary) { if (now != null) save(callSummary = !now.callSummary) }
        if (message != null) P(message!!, 16, C.Sub)
        Spacer(Modifier.height(8.dp))
        GrayBtn("처음 화면으로 (로그아웃)", onLogout, height = 58.dp)
    }
}

/** 부모님 '오늘 할 일' (아래 메뉴): 약 드시기·몸 상태·재활 운동. 누르면 서버에 남아 자녀의 회복 경과 리포트가 된다 */
@Composable
fun ParentTodayTab(onSos: () -> Unit) {
    val scope = rememberCoroutineScope()
    var t by remember { mutableStateOf<com.meonjeobom.app.data.TodayView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.today(Session.seniorId) }.onSuccess { t = it }.onFailure { error = "기록을 불러오지 못했어요" } }
    fun mark(kind: String, value: String?, done: Boolean = true) {
        scope.launch {
            runCatching { IncidentStore.api.markToday(Session.seniorId, body("kind" to kind, "value" to value, "done" to done)) }
                .onSuccess { t = it; error = null }.onFailure { error = "전하지 못했어요. 다시 눌러 주세요" }
        }
    }
    val now = t
    Page {
        Spacer(Modifier.height(8.dp))
        P(if (now?.recovering == true) "회복 중 · " + today() else today(), 15)
        Text("오늘 할 일", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        if (error != null) P(error!!, 16, C.RedInk)
        Card(color = C.Bg, border = C.Blue) {
            Text("약 드시기", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            val meds = now?.medicines.orEmpty()
            if (now != null && meds.isEmpty()) P("자녀가 약을 넣어 두면 여기에 나와요.", 16)
            // 아침·점심·저녁·자기 전으로 나눠 보여 준다 (하루 두 번 드시는 약은 아침·저녁 둘 다에 나오고, 한 번 누르면 오늘 드신 걸로)
            val groups = now?.schedule ?: mapOf("" to meds)
            groups.forEach { (slot, list) ->
                if (slot.isNotBlank()) Text(slot, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.padding(top = 6.dp))
                list.forEach { m ->
                    val done = m in now?.medsTaken.orEmpty()
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(m.substringBefore(" 아침").substringBefore(" 저녁").substringBefore(" 점심").substringBefore(" 자기 전"), fontSize = 18.sp, color = C.Ink, modifier = Modifier.weight(1f))
                        Btn(if (done) "✓ 먹었어요" else "먹었어요", { mark("MED", m, !done) }, Modifier.width(128.dp),
                            bg = if (done) C.Green else C.Blue, height = 50.dp, fontSize = 16)
                    }
                }
            }
        }
        if (now?.recovering == true) Card {
            Row { Text("재활 운동", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Text(if (now.exercise) "오늘 했어요" else "오늘 아직", fontSize = 15.sp, color = C.Gray) }
            H("앉아서 무릎 펴기 · 10번 × 2세트", 19)
            Btn(if (now.exercise) "✓ 했어요" else "했어요", { mark("EXERCISE", null, !now.exercise) }, bg = if (now.exercise) C.Green else C.Blue, height = 58.dp, fontSize = 19)
        }
        Card {
            H("오늘 몸은 어떠세요?", 18)
            val feel = now?.feel
            RowGap {
                listOf(Triple("좋아요", C.GreenBg, C.GreenInk), Triple("보통", C.OrangeBg, C.OrangeInk), Triple("아파요", C.RedBg, C.RedInk)).forEach { (f, bg, fg) ->
                    Btn(f, { mark("FEEL", f) }, Modifier.weight(1f), bg = if (feel == null || feel == f) bg else C.ChipBg, fg = fg, height = 58.dp, fontSize = 16)
                }
            }
            if (feel == "아파요") {
                P("자녀들에게 알렸어요. 많이 아프시면 눌러 주세요.", 16, C.RedInk)
                Btn("도와주세요", { SosSender.send(Session.seniorId); onSos() }, bg = C.Red, height = 56.dp)
            } else if (feel != null) P("알려 주셔서 고마워요. 자녀들도 볼 수 있어요.", 16)
        }
    }
}

/** 30 도와주세요 누른 뒤 (sent=false 면 '내 의료 정보'로만 연다) */
@Composable
fun ParentSosScreen(sent: Boolean, onBack: () -> Unit, onStatus: () -> Unit, onLockCard: () -> Unit = {}) {
    val context = LocalContext.current
    val result by SosSender.result.collectAsState()
    var health by remember { mutableStateOf<Health?>(null) }
    var noConsent by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.health(Session.seniorId) }.onSuccess { health = it }.onFailure { noConsent = true }
    }
    Page(bottom = {
        Btn("119 전화", { dial(context, "119") }, bg = C.Bg, fg = C.Ink, border = C.Line, height = 68.dp, fontSize = 22)
        if (sent) GrayBtn("지금 상황 보기", onStatus, height = 62.dp) else GrayBtn("잠금화면 카드 미리보기", onLockCard, height = 62.dp)
        GrayBtn(if (sent) "잘못 눌렀어요" else "돌아가기", onBack, height = 62.dp)
    }) {
        Spacer(Modifier.height(8.dp))
        if (sent) {
            Card(color = C.Green, pad = 24.dp) {
                Text("자녀 셋에게 알렸어요", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text(result ?: "", fontSize = 17.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
        H("구급대원에게 이 화면을 보여 주세요", 20)
        Card(color = C.Bg, border = C.Red, pad = 0.dp) {
            Text("+ 응급 의료 정보", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.fillMaxWidth().background(C.Red).padding(horizontal = 18.dp, vertical = 12.dp))
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) {
                H("김순자 (79세, 여)", 24)
                val h = health
                if (h != null) {
                    KeyValue("지병", h.conditions.orEmpty().joinToString(", "))
                    Divider()
                    KeyValue("복용약", h.medicines.orEmpty().joinToString(" · ") { it.substringBefore(" ") })
                    Divider()
                    KeyValue("알레르기", h.allergies.orEmpty().joinToString(", "), C.Red)
                    Divider()
                    KeyValue("다니는 병원", h.hospital ?: "")
                    Divider()
                }
                KeyValue("보호자", "딸 김민지 010-0000-0000")
            }
        }
        P(
            if (noConsent) "'약·지병' 공유를 꺼 두셔서 약과 지병은 보이지 않아요."
            else "어머님이 '약·지병' 공유를 켜 두셔서 보여요. 주민번호나 상세 주소는 넣지 않아요.",
            15,
        )
    }
}

/** 42 사고 중 지금 상황. 자녀끼리 나누는 금액과 투표는 이 화면에 없다 */
@Composable
fun ParentStatusScreen(onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val inc = seniorIncident()
    Page(bottom = {
        Btn("자녀에게 전화", { dial(context, "") }, height = 64.dp, fontSize = 22)
        Text("자녀끼리 나누는 금액과 투표는 이 화면에 나오지 않아요", fontSize = 14.sp, color = C.Gray, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (onBack != null) GrayBtn("돌아가기", onBack, height = 56.dp)
    }) {
        Spacer(Modifier.height(16.dp))
        if (inc == null) {
            Text("사고 현황", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            Card { H("지금은 진행 중인 일이 없어요", 20); P("일이 생기면 자녀들이 무엇을 하고 있는지, 보험으로 얼마를 받는지 여기에 보여 드려요.", 16) }
        } else {
            P(inc.sub ?: inc.typeLabel, 15)
            Text(inc.headline, fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 39.sp)
            if (inc.who.isNotEmpty()) {
                Card {
                    inc.who.forEachIndexed { i, w ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(w.name, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                            Text(w.doing, fontSize = 17.sp, color = C.Gray)
                        }
                    }
                }
            }
            inc.insurance.forEach { line ->
                Card(color = C.BlueBg2, border = C.Blue) {
                    H(line.text, 22, C.Blue)
                    P("어머님 보험이라 청구도 어머님 이름으로 해요.", 17, C.Sub)
                    P("필요한 서류 · " + line.docs.joinToString(" · "), 17, C.Ink)
                }
            }
            if (inc.moneyLine != null) Card(color = C.ChipBg) {
                Text(inc.moneyLine, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.BtnInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
