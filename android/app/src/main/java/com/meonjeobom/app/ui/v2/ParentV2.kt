package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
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
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** 06 이 폰은 누가 쓰나요 */
@Composable
fun RoleScreen(onGuardian: () -> Unit, onParent: () -> Unit) {
    // 처음엔 아무것도 고르지 않은 상태 (어르신이 '다음'만 눌러 자녀 화면으로 가는 일을 막음)
    var guardian by remember { mutableStateOf<Boolean?>(null) }
    Page(bottom = { Btn("다음", { if (guardian == true) onGuardian() else if (guardian == false) onParent() }, enabled = guardian != null) }) {
        Spacer(Modifier.height(40.dp))
        Text("이 폰은\n누가 쓰나요?", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 38.sp)
        P("고른 쪽에 맞춰 화면이 달라져요.", 15)
        RoleChoice("자녀예요", "부모님을 챙기고 형제와 할 일을 나눠요", guardian == true) { guardian = true }
        RoleChoice("부모님이에요", "글씨가 큰 화면으로 보여 드려요", guardian == false) { guardian = false }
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
            Box(Modifier.size(30.dp).clip(CircleShape).background(if (selected) C.Blue else C.Bg).border(1.5.dp, if (selected) C.Blue else C.Dim, CircleShape), contentAlignment = Alignment.Center) {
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
    var notice by remember { mutableStateOf("보험 정보로 자녀들이 병원비·간병비를 계산하고 나눠요. 그 이야기는 내 화면에는 나오지 않아요.") }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.consent(Session.seniorId) }.onSuccess { c: Consent ->
            health = c.health; insurance = c.insurance; callSummary = c.callSummary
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
        Text("언제든 다시 바꿀 수 있어요", fontSize = 16.sp, color = C.Gray, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }) {
        Spacer(Modifier.height(16.dp))
        P("연결됐어요 · 이제 고를 차례예요", 15)
        Text("자녀에게 무엇을\n알려 줄까요?", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 38.sp)
        ConsentRow("주소·연락처·자녀 연결", "꼭 필요해요", null, always = true) {}
        ConsentRow("약·지병·알레르기", "119와 병원에 바로 전해요", health) { health = !health }
        ConsentRow("보험", "병원비·간병비를 계산해요", insurance) { insurance = !insurance }
        ConsentRow("안부전화 내용 요약", "통화 내용을 자녀가 봐요", callSummary) { callSummary = !callSummary }
        LocationShareCard()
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
                null -> Chip(if (always) "항상 켜짐" else "확인 중", size = 17)
                // 글자 딱지는 눌리는 걸로 안 보임 → 스위치
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (on) "켜짐" else "꺼짐", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (on) C.GreenInk else C.Gray)
                    androidx.compose.material3.Switch(checked = on, onCheckedChange = { onToggle() },
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp).scale(1.2f),
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = C.Green))
                }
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
fun ParentHomeScreen(onSos: () -> Unit, onMedical: () -> Unit, onStatus: () -> Unit, onToday: () -> Unit = {}, onSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val inc = seniorIncident()
    var okSaid by remember { mutableStateOf<Boolean?>(null) } // null: 아직 · true: 서버에 남김 · false: 실패
    val okScope = rememberCoroutineScope()
    val okHaptic = rememberHaptic()
    Column(Modifier.fillMaxSize().background(C.Bg).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                P(today(), 18)
                Text("김순자 님, 안녕하세요", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 36.sp)
            }
            // 설정은 아래 메뉴에서 빼고 여기로 (어르신 메뉴는 3개만)
            Text("설정", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Sub,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(C.ChipBg).press(onClick = onSettings).padding(horizontal = 14.dp, vertical = 10.dp))
        }
        val searching = inc != null && "실종" in inc.typeLabel && !inc.recovering && inc.sub?.startsWith("입원") != true && "찾았" !in inc.headline && "곁에" !in inc.headline
        if (searching) {
            Card(color = C.BlueBg2, border = C.BlueLine) {
                H("자녀가 곧 전화드려요", 22)
                P("계신 곳에서 잠깐 기다려 주세요", 18, C.Sub)
            }
        } else if (inc != null) {
            Card(color = C.BlueBg2, border = C.BlueLine, onClick = if (inc.recovering) onToday else onStatus) {
                H(inc.headline, 17, C.Blue)
                P((if (inc.recovering) "오늘 할 일 보기" else "지금 상황 보기") + " ›", 17, C.Blue)
            }
        } else {
            Card {
                P("다음 안부전화", 18)
                H("자녀가 정한 시각에 전화가 와요", 21)
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 150.dp).clip(RoundedCornerShape(24.dp)).press { onSos() },
            shape = RoundedCornerShape(24.dp), color = C.Red,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("도와주세요", fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(6.dp))
                Text("누르면 5초 뒤 자녀 셋에게 알려요", fontSize = 18.sp, color = Color.White)
            }
        }
        Btn(when (okSaid) { true -> "✓ 자녀에게 전했어요"; false -> "전하지 못했어요 · 다시 누르기"; null -> "✓ 괜찮아요" }, {
            okScope.launch { okSaid = runCatching { com.meonjeobom.app.data.Api.service.ok(Session.seniorId) }.isSuccess; okHaptic(okSaid == true) }
        }, bg = if (okSaid == false) C.Red else C.Green, height = 72.dp, fontSize = 24)
        if (okSaid == null) Text("누르면 자녀들에게 ‘괜찮다’고 전해요", fontSize = 17.sp, color = C.Sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        RowGap {
            GrayBtn("내 의료 정보", onMedical, Modifier.weight(1f), height = 60.dp)
            Btn("민지에게 전화", { dial(context, "01000000000") }, Modifier.weight(1f), bg = if (searching) C.Blue else C.Bg, fg = if (searching) Color.White else C.Blue, border = if (searching) null else C.Blue, height = 60.dp, fontSize = 19)
        }
    }
}

/** 부모님 설정 (아래 메뉴 '설정'): 자녀에게 무엇을 알려 줄지 바로 바꾼다 */
@Composable
fun ParentSettingsTab(onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    var c by remember { mutableStateOf<Consent?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var askOut by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.consent(Session.seniorId) }.onSuccess { c = it } }
    fun save(health: Boolean? = null, insurance: Boolean? = null, callSummary: Boolean? = null) {
        scope.launch {
            runCatching { IncidentStore.api.saveConsent(Session.seniorId, body("health" to health, "insurance" to insurance, "callSummary" to callSummary)) }
                .onSuccess { c = it; message = null }.onFailure { message = "바꾸지 못했어요. 다시 눌러 주세요" }
        }
    }
    Page {
        Spacer(Modifier.height(8.dp))
        Text("설정", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        H("자녀에게 알려 줄 것", 20)
        P("오른쪽 단추로 켜고 끌 수 있어요.\n끄면 자녀 화면에서 지워져요.", 16)
        val now = c
        ConsentRow("주소·연락처·자녀 연결", "꼭 필요해요", null, always = true) {}
        ConsentRow("약·지병·알레르기", "119와 병원에 바로 전해요", now?.health) { if (now != null) save(health = !now.health) }
        ConsentRow("보험", "병원비·간병비를 계산해요", now?.insurance) { if (now != null) save(insurance = !now.insurance) }
        ConsentRow("안부전화 내용 요약", "통화 내용을 자녀가 봐요", now?.callSummary) { if (now != null) save(callSummary = !now.callSummary) }
        LocationShareCard()
        if (message != null) P(message!!, 16, C.Sub)
        Spacer(Modifier.height(8.dp))
        // 한 번에 로그아웃되지 않게 (다시 들어오려면 자녀가 보낸 숫자가 필요)
        if (!askOut) Text("이 휴대폰에서 나가기", fontSize = 16.sp, color = C.Gray, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().press { askOut = true }.padding(16.dp))
        else {
            P("나가면 자녀가 보낸 숫자를 다시 넣어야 해요", 17, C.RedInk)
            RowGap { GrayBtn("그대로 둘게요", { askOut = false }, Modifier.weight(1f)); Btn("나가기", onLogout, Modifier.weight(1f), bg = C.Red) }
        }
    }
}

/**
 * 부모님 '오늘 할 일' (아래 메뉴): 약 드실 시간 · 오늘 일정 · 재활 운동 · 몸 상태 · 퇴원 안내문.
 * 누른 것은 서버에 남아(오늘 날짜) 자녀의 회복 경과 리포트가 된다. 다른 탭에 갔다 와도 그대로.
 */
@Composable
fun ParentTodayTab(onSos: () -> Unit) {
    val scope = rememberCoroutineScope()
    var t by remember { mutableStateOf<com.meonjeobom.app.data.TodayView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var follow by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.today(Session.seniorId) }.onSuccess { t = it }.onFailure { error = "기록을 불러오지 못했어요" } }
    /** 여러 개를 차례로 남긴다 (한 때의 약을 한 번에 '먹었어요') */
    fun mark(items: List<Triple<String, String?, Boolean>>) {
        scope.launch {
            runCatching {
                var last: com.meonjeobom.app.data.TodayView? = null
                for ((kind, value, done) in items) last = IncidentStore.api.markToday(Session.seniorId, body("kind" to kind, "value" to value, "done" to done))
                last
            }.onSuccess { if (it != null) t = it; error = null }.onFailure { error = "전하지 못했어요. 다시 눌러 주세요" }
        }
    }
    val now = t
    // 입원·회복 중일 때만 재활·외래·퇴원 안내 (실종·고립·인지장애 때 무릎 재활이 뜨면 이상함)
    val sInc = seniorIncident()
    val rehab = sInc?.recovering == true || sInc?.sub?.startsWith("입원") == true
    Page {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                P(if (rehab) "회복 중 · " + today() else today(), 18)
                Text("오늘 할 일", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            }
        }
        if (error != null) P(error!!, 18, C.RedInk)

        // 약 드실 시간: 지금 시각에 맞는 때(아침·점심·저녁·자기 전)의 약만
        val slot = medSlot(now?.medicines.orEmpty())
        Card(color = C.Bg, border = C.Blue) {
            Row {
                Text("약 드실 시간", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.weight(1f))
                if (slot != null) Text(slot.clock, fontSize = 19.sp, color = C.Gray)
            }
            if (slot == null) P(if (now == null) "불러오는 중…" else "자녀가 약을 넣어 두면 여기에 나와요.", 18)
            else {
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(84.dp).clip(RoundedCornerShape(16.dp)).background(C.BlueBg), contentAlignment = Alignment.Center) {
                        Text("💊", fontSize = 34.sp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        H("${slot.name} 약 ${slot.meds.size}가지", 23)
                        P(slot.meds.joinToString(", ") { it.substringBefore(" ") }, 18, C.Sub)
                        P(if (slot.name == "자기 전") "주무시기 전에" else "식사하고 30분 뒤", 18, C.Sub)
                    }
                }
                val done = slot.meds.all { it in now?.medsTaken.orEmpty() }
                Btn(if (done) "✓ 먹었어요" else "먹었어요", { mark(slot.meds.map { Triple("MED", it, !done) }) },
                    bg = if (done) C.Green else C.Blue, height = 64.dp, fontSize = 22)
            }
        }

        // 몸 상태 (서버 값: 좋아요·보통·아파요)
        val feel = now?.feel
        Card(color = C.Bg, border = C.Line) {
            Text("오늘 몸은 어떠세요?", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.Sub)
            RowGap {
                listOf(Triple("좋아요", "좋아요", C.GreenBg to C.GreenInk), Triple("보통", "보통", C.OrangeBg to C.OrangeInk),
                    Triple("아파요", "아파요", C.RedBg to C.RedInk)).forEach { (label, value, colors) ->
                    val (bg, fg) = colors
                    val on = feel == value
                    Btn(label, { mark(listOf(Triple("FEEL", value, true))) }, Modifier.weight(1f), bg = if (on) bg else C.Card, fg = fg,
                        border = if (on) fg else C.Line, height = 72.dp, fontSize = 18)
                }
            }
            if (feel == "아파요") {
                P("자녀들에게 알렸어요. 많이 아프시면 눌러 주세요.", 18, C.RedInk)
                Btn("도와주세요", { onSos() }, bg = C.Red, height = 72.dp, fontSize = 22)
            } else if (feel != null) P("알려 주셔서 고마워요. 자녀들도 볼 수 있어요.", 18)
        }

        if (rehab) {
        // 오늘 일정 (시연용 예시 일정)
        Card(color = C.Bg, border = C.Line) {
            Text("오늘 일정", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.Sub)
            ScheduleRow("오후", "2:00", "방문간호사가 와요", "상처 소독, 혈압 확인", C.Blue)
            Divider()
            ScheduleRow("내일", "10:00", "정형외과 외래", "민지가 9시에 모시러 와요", C.Gray)
        }

        // 재활 운동
        val moved = now?.exercise == true
        Card(color = C.Bg, border = C.Line) {
            Row {
                Text("재활 운동", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.Sub, modifier = Modifier.weight(1f))
                Text(if (moved) "오늘 했어요" else "하루 한 번", fontSize = 18.sp, color = C.Gray)
            }
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                H("앉아서 무릎 펴기\n10번 × 2세트", 20)
            }
            if (follow) P("의자에 앉아 한쪽 다리를 천천히 쭉 펴고, 5초 세고 내려요. 아프면 멈추세요.", 18, C.Sub)
            RowGap {
                Btn(if (follow) "방법 접기" else "방법 보기", { follow = !follow }, Modifier.weight(1f), bg = C.Bg, fg = C.Blue, border = C.Blue, height = 58.dp, fontSize = 18)
                Btn(if (moved) "✓ 했어요" else "했어요", { mark(listOf(Triple("EXERCISE", null, !moved))) }, Modifier.weight(1f),
                    bg = if (moved) C.Green else C.Blue, fg = Color.White, height = 58.dp, fontSize = 18)
            }
        }

        }

        BrainCard()

        // 퇴원 안내문 (회복 중일 때만)
        if (rehab) {
            GrayBtn(if (notice) "퇴원 안내문 접기" else "퇴원 안내문 보기", { notice = !notice }, height = 60.dp)
            if (notice) Card {
                P("• 수술 부위는 물에 닿지 않게 해 주세요", 18, C.Sub)
                P("• 다음 외래: 내일 오전 10시 정형외과", 18, C.Sub)
                P("• 열이 나거나 많이 부으면 병원에 바로 연락하세요", 18, C.Sub)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private class MedSlot(val name: String, val clock: String, val meds: List<String>)

/** 지금 시각 다음으로 올 복용 때(아침 → 점심 → 저녁 → 자기 전)와 그때 드실 약. 때가 안 적힌 약은 아침으로 */
private fun medSlot(meds: List<String>): MedSlot? {
    if (meds.isEmpty()) return null
    val slots = listOf("아침" to "아침 8:00", "점심" to "점심 12:30", "저녁" to "저녁 6:00", "자기 전" to "밤 9:00")
    fun of(name: String) = meds.filter { m -> name in m || (name == "아침" && slots.none { it.first in m }) }
    val h = LocalTime.now().hour
    val from = when { h < 11 -> 0; h < 15 -> 1; h < 20 -> 2; else -> 3 }
    for (i in 0 until 4) {
        val (name, clock) = slots[(from + i) % 4]
        val list = of(name)
        if (list.isNotEmpty()) return MedSlot(name, clock, list)
    }
    return null
}

@Composable
private fun ScheduleRow(day: String, time: String, title: String, sub: String, tint: Color) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(80.dp)) {
            Text(day, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = tint)
            Text(time, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = tint)
        }
        Column(Modifier.weight(1f)) {
            H(title, 20)
            P(sub, 18, C.Gray)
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
    // 잘못 누름 방지: 5초 세는 동안 크게 '취소'. 다 세면 그때 보낸다 (서버 /sos 는 취소 시간이 지난 뒤 호출)
    var left by remember { mutableStateOf(if (sent) 5 else 0) }
    var fired by remember { mutableStateOf(!sent) }
    val sosHaptic = rememberHaptic()
    LaunchedEffect(sent) {
        if (!sent) return@LaunchedEffect
        while (left > 0) { kotlinx.coroutines.delay(1000); left-- }
        SosSender.send(Session.seniorId); fired = true; sosHaptic(true)
    }
    if (sent && !fired) {
        Page(bottom = {
            Btn("취소 · 잘못 눌렀어요", onBack, bg = C.Bg, fg = C.Ink, border = C.Ink, height = 96.dp, fontSize = 26)
        }) {
            Spacer(Modifier.height(24.dp))
            Card(color = C.Red, pad = 28.dp) {
                Text("${left}초 뒤", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Text("자녀 셋에게 알려요", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            GrayBtn("기다리지 않고 바로 알리기", { left = 0 }, height = 60.dp)
            Text("잘못 눌렀으면 ‘취소’를 누르세요", fontSize = 20.sp, color = C.Ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        return
    }
    val ok = result == "신고를 보냈어요"
    val failed = result?.startsWith("보내지 못했어요") == true
    Page(bottom = {
        if (sent) {
            Btn("119 전화", { dial(context, "119") }, bg = if (failed) C.Red else C.Bg, fg = if (failed) Color.White else C.Red, border = C.Red, height = 72.dp, fontSize = 24)
            GrayBtn("지금 상황 보기", onStatus, height = 64.dp)
            GrayBtn("홈으로", onBack, height = 64.dp)
        } else {
            // 평소에 열어 본 '내 의료 정보': 119·구급대원 문구로 겁주지 않는다
            Btn("돌아가기", onBack, height = 64.dp, fontSize = 22)
            Text("잠금화면에 띄워 보기 ›", fontSize = 17.sp, color = C.Blue, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().press(onClick = onLockCard).padding(12.dp))
        }
    }) {
        Spacer(Modifier.height(8.dp))
        if (sent) {
            Card(color = if (failed) C.Red else if (ok) C.Green else C.Blue, pad = 24.dp) {
                Text(if (failed) "보내지 못했어요" else if (ok) "✓ 자녀 셋에게 알렸어요" else "알리는 중…", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                    color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (failed) Text("아래 '119 전화'를 누르거나 다시 보내 주세요", fontSize = 19.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                else if (ok) Text("자녀들 휴대폰에 알림이 갔어요", fontSize = 19.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            if (failed) Btn("다시 보내기", { SosSender.send(Session.seniorId) }, bg = C.Red, height = 72.dp, fontSize = 22)
        }
        H(if (sent) "구급대원에게 이 화면을 보여 주세요" else "내 의료 정보", if (sent) 20 else 27)
        Card(color = C.Bg, border = C.Red, pad = 0.dp) {
            Text("응급 의료 정보", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.fillMaxWidth().background(C.Red).padding(horizontal = 18.dp, vertical = 12.dp))
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("김순자 (79세, 여)", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Text("A형 Rh+", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Red) }
                KeyValue("집 주소", "서울 중구")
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
        if (noConsent) P("'약·지병' 알리기를 꺼 두셔서 약과 지병은 안 보여요.", 16)
    }
}

/** 42 사고 중 지금 상황. 자녀끼리 나누는 금액과 투표는 이 화면에 없다 */
@Composable
fun ParentStatusScreen(onBack: (() -> Unit)?) {
    val context = LocalContext.current
    val inc = seniorIncident()
    Page(bottom = {
        Btn("민지에게 전화", { dial(context, "01000000000") }, height = 64.dp, fontSize = 22)
        if (onBack != null) GrayBtn("홈으로", onBack, height = 60.dp)
    }) {
        Spacer(Modifier.height(16.dp))
        if (inc == null) {
            Text("사고 현황", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            Card { H("지금은 진행 중인 일이 없어요", 20); P("일이 생기면 자녀들이 무엇을 하고 있는지, 보험으로 얼마를 받는지 여기에 보여 드려요.", 16) }
        } else {
            if (inc.sub?.startsWith("입원") == true) P(inc.sub, 18, C.Sub)
            Text(inc.headline, fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 39.sp)
            // 입원·회복 중에는 '지금 119' 경고를 다시 띄우지 않는다 (겁만 줌)
            if (!inc.recovering && inc.sub?.startsWith("입원") != true) inc.alert?.let { alert ->
                if (alert.contains("119")) Card(color = C.RedBg, border = C.Red) {
                    P(alert, 19, C.RedInk)
                    Btn("119 전화", { dial(context, "119") }, bg = C.Red, height = 60.dp, fontSize = 21)
                } else Card(color = C.BlueBg2, border = C.BlueLine) {
                    // 'AI가 듣고 알렸다'는 감시처럼 들림. 어르신께는 다음에 일어날 일만
                    val lost = "실종" in inc.typeLabel
                    H(if (lost) "계신 곳에서 잠깐 기다려 주세요" else "자녀들이 오늘 전화드릴 거예요", 21)
                    if (lost) P("자녀가 곧 전화드려요", 18, C.Sub)
                    if (alert.contains("109")) {
                        P("누구와 이야기하고 싶으시면 109에 전화하셔도 돼요", 18, C.Sub)
                        GrayBtn("109에 전화하기", { dial(context, "109") }, height = 60.dp)
                    }
                }
            }
            if (inc.who.isEmpty() && inc.alert == null && inc.insurance.isEmpty())
                Card { H("자녀들이 나눠서 챙기고 있어요", 21); P("궁금하시면 아래 ‘민지에게 전화’를 눌러 주세요", 18, C.Sub) }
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
                }
            }
            if (inc.moneyLine != null) Card(color = C.ChipBg) {
                Text(inc.moneyLine, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.BtnInk, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** 부모님 '두뇌 체조': 하루 3문제, 세 가지 중 고르기. 맞았는지는 서버 코드가 알려 준다 */
@Composable
private fun BrainCard() {
    val scope = rememberCoroutineScope()
    var t by remember { mutableStateOf<com.meonjeobom.app.data.BrainToday?>(null) }
    var say by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.brainToday(Session.seniorId) }.onSuccess { t = it } }
    val today = t ?: return
    Card(color = C.Bg, border = C.Line) {
        Row {
            Text("두뇌 체조", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.Sub, modifier = Modifier.weight(1f))
            Text(if (today.done) "오늘 마침" else "하루 3문제", fontSize = 18.sp, color = C.Gray)
        }
        val q = today.questions.firstOrNull { it.id !in today.answered.keys }
        if (q == null) {
            H("오늘 체조를 마쳤어요", 20)
            P("내일 새 문제가 나와요", 16, C.Sub)
        } else {
            H(q.text, 21)
            q.options.forEach { o ->
                Btn(o, {
                    scope.launch {
                        runCatching { IncidentStore.api.brainAnswer(Session.seniorId, body("questionId" to q.id, "choice" to o)) }
                            .onSuccess { t = it.today; say = it.say }
                    }
                }, bg = C.Card, fg = C.Ink, border = C.Line, height = 56.dp, fontSize = 19)
            }
        }
        say?.let { P(it, 19, C.GreenInk) }
    }
}

