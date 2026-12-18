@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.AgentLane
import com.meonjeobom.app.data.Deadline
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.RoleCard
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.body
import com.meonjeobom.app.ui.theme.C
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun agentName(who: String): String = when (who) {
    "CARE" -> "치료·회복"; "COST" -> "비용"; "ADMIN" -> "행정"; "MEDIATOR" -> "중재"; "PREVENT" -> "예방"; else -> who
}

@Composable
private fun StateChip(state: String) = when (state) {
    "DONE" -> Chip("완료", Tone.GREEN)
    "RUNNING" -> Chip("진행 중", Tone.ORANGE)
    "SKIPPED" -> Chip("건너뜀")
    "FAILED" -> Chip("확인 못 함", Tone.RED)
    else -> Chip("대기")
}

@Composable
private fun Message() {
    val message by IncidentStore.message.collectAsState()
    if (message != null) P(message!!, 14, C.RedInk)
}

@Composable
private fun Empty(text: String) = Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { P(text, 15) }

/** 33 사고 화면 · 49 실종 사고 화면.
 *  위기 화면 원칙: 첫 화면은 상태 · 단계 · 에이전트 한 줄 · 지금 할 일 하나 · 가족 담당만.
 *  나머지(결정 · 돈·서류 · 기록)는 아래 탭 하나로, 대처 카드·약 카드는 '참고'로 접고, 긴급 전화는 아래에 고정 */
@Composable
fun IncidentTab(inc: Incident?, nav: IncidentNav) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        if (inc == null) {
            H("사고 대응", 22)
            Empty("진행 중인 사고가 없어요")
            Btn("상황 알리기", nav.report, bg = C.Bg, fg = C.Red, border = Color(0xFFFFC9CE))
            return@Column
        }
        val missing = inc.type == "MISSING"
        val me = Session.guardianId.value
        val chosen = inc.first?.chosen
        val (names, now) = stepsOf(inc)
        val searching = missing && !foundYet(inc)
        val dischargePast = dischargePast(inc)
        var sel by remember(inc.incidentId, now) { mutableStateOf(now) }

        // 1. 상태 줄: 무슨 사고 · 언제 · 누가 알렸는지
        // 급할 때만 빨강 (찾은 뒤·입원 뒤에도 빨강이면 늘 비상처럼 보임)
        val urgent = urgentNow(inc)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (urgent) C.RedBg else C.ChipBg).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text("${inc.typeLabel} · ${hhmm(inc.openedAt)}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (urgent) C.RedInk else C.Ink)
            Text("${inc.openedBy?.replace("안부전화 에이전트", "AI 안부전화") ?: "가족"} 알림", fontSize = 13.sp, color = if (urgent) C.RedInk else C.Sub)
        }
        H(when {
            searching -> "어머니를 찾고 있어요"
            missing && !inc.admitted -> "어머니를 찾았어요\n다시 길을 잃지 않게 준비해요"
            !missing && names.size == 5 && now == 4 && dischargePast -> "어머니는 퇴원하고\n회복 중이세요"
            inc.admitted && inc.dischargeDate != null && !dischargePast -> "어머니는 ${monthDay(inc.dischargeDate)}에\n퇴원하실 예정이에요"
            inc.admitted && inc.hospital != null -> "어머니는 ${inc.hospital}에\n입원해 계세요"
            chosen == "연락됨" -> "어머니와 연락이 닿았어요\n다음 안부를 준비해요"   // 심리고립: 연락 사다리 1단계에서 확인
            chosen != null -> "${chosen}(으)로 정했어요"
            now <= 1 && inc.type == "COGNITIVE" -> "어머니께 인지 변화 신호가 보여요"
            now <= 1 -> "어머니께 ${inc.typeLabel} 사고가 생겼어요"
            else -> "어머니 ${inc.typeLabel} 대응 중이에요"
        }, 23)
        Message()
        if (now <= 1) inc.warning?.let { WarningCard(it, inc.type, startOpen = true) }   // 첫 단계: 들은 말까지 펼친 채로
        // 2. 단계 + 에이전트 한 줄
        StepBar(names, now, sel) { sel = it }
        AgentStrip(inc) { nav.open("agents") }

        if (sel == now) {
            // 3. 지금 할 일 (하나)
            if (now == 1 && !missing) FirstChoices(inc)
            if (searching) {
                MissingSheetCard(inc)   // 첫 몇 분은 112 신고가 먼저
                inc.first?.items?.firstOrNull { it.name.startsWith("마지막 위치") }?.let { loc ->
                    Card {
                        Text(loc.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                        loc.detail?.let { P(it) }
                        SmallBtn("지도에서 동선 보기", { nav.open("location") }, Modifier.fillMaxWidth(), primary = false)
                        loc.source?.let { SourceChip("출처: ${it.label}") }
                    }
                }
                SearchBoardCard(inc)
                PoliceCard(inc)
                RowGap {
                    Btn("무사히 찾았어요", { IncidentStore.act { api, m -> api.found(inc.incidentId, body("guardianId" to m, "hurt" to false)) } },
                        Modifier.weight(1f), bg = C.GreenBg, fg = C.GreenInk, fontSize = 15)
                    Btn("찾았는데 다치셨어요", { IncidentStore.act { api, m -> api.found(inc.incidentId, body("guardianId" to m, "hurt" to true)) } },
                        Modifier.weight(1f), bg = C.Bg, fg = C.Red, border = Color(0xFFFFC9CE), fontSize = 15)
                }
            }
            // 실종: 수색 역할(집 주변 찾기 등)은 찾는 동안만 · 찾은 뒤 다치셨으면(입원) 그대로
            val roleStage = if (missing) searching || inc.admitted else names.size != 5 || now <= 2
            if (inc.type == "ISOLATION") CustomCareCard(inc) { nav.open("forms") }
            if (inc.type == "ISOLATION") SupportCard(inc)
            if (inc.type == "ISOLATION") SocialCard(inc)
            // 지금 할 일은 하나: 내가 아직 안 한 가족 결정이 먼저
            val myVote = inc.decisions.firstOrNull { it.state != "DECIDED" && !it.votes.containsKey(me.toString()) }
            if (myVote != null) Card(color = C.Blue) {
                Text("지금 할 일 · 가족 결정", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(myVote.question, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 29.sp)
                Spacer(Modifier.height(4.dp))
                Btn("비교하고 투표하기", nav.decision, bg = Color.White, fg = C.Blue, height = 48.dp, fontSize = 16)
            } else if (roleStage && !(now == 1 && !missing)) MyTaskCard(inc, me, offer = true)   // 단계가 지나면 지난 역할을 띄우지 않음
            // 퇴원 뒤 재활 (팀원 기능): 투표한 뒤에 일정·기관으로
            if (now >= names.size - 2 && myVote == null) inc.rehab?.let { RehabCard(it) }
            if (!missing && inc.admitted && inc.dischargeDate == null && !inc.running && chosen != null)
                Btn("퇴원 통보 받았어요", {
                    val date = LocalDate.now().plusDays(4).toString()
                    IncidentStore.act(nav.decision) { api, m -> api.discharge(inc.incidentId, body("guardianId" to m, "date" to date)) }
                }, bg = C.Bg, fg = C.Blue, border = C.BlueLine)
            if (missing && !searching && !inc.admitted) AfterFoundCard(inc)
            // 4. 가족은 누가 무엇을
            FamilyCard(inc, me, nav)
            // 5. 나머지는 탭 하나로
            MoreTabs(inc, me, nav, roleStage)
            // 6. 참고 (접힘)
            Reference(inc)
        } else {
            StepPanel(inc, names, now, sel, nav)
            Btn("지금 단계로 돌아가기", { sel = now }, bg = C.Bg, fg = C.Blue, border = C.BlueLine, height = 50.dp, fontSize = 15)
        }

        Text("자세히 보기 (단계 · 마감 · 신청서 · 에이전트 기록) ›", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Gray,
            modifier = Modifier.fillMaxWidth().press { nav.open("detail") }.padding(vertical = 10.dp))
        Text("사고 종류 바꾸기 ›", fontSize = 14.sp, color = C.Gray, modifier = Modifier.fillMaxWidth().press(onClick = nav.report).padding(vertical = 6.dp))
        P("시연 화면이에요. 이름·금액·병원은 예시이고 실제 신고·문자는 보내지 않아요.", 12, C.Dim)
        Spacer(Modifier.height(8.dp))
    }
    // 7. 긴급 전화: 스크롤과 상관없이 늘 아래에. 전화 앱에 번호만 채워 연다 (앱이 직접 걸지 않음)
    if (inc != null) EmergencyBar(inc)
    }
}

/** 아래 고정 긴급 전화. 실종이면 112가 먼저, 그 밖에는 119가 먼저. 두 번째 칸은 사고에 맞는 번호 */
@Composable
private fun EmergencyBar(inc: Incident) {
    val context = LocalContext.current
    val hospitalTel = inc.first?.items?.firstOrNull { it.name == inc.first?.chosen }?.tel
    val urgent = urgentNow(inc)
    val bg = if (urgent) C.Red else C.Bg; val fg = if (urgent) Color.White else C.Red
    val bd = if (urgent) null else Color(0xFFFFC9CE); val h = if (urgent) 56.dp else 48.dp
    Row(Modifier.fillMaxWidth().background(C.Bg).padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        when (inc.type) {
            "MISSING" -> if (urgent) {
                Btn("112 신고", { dial(context, "112") }, Modifier.weight(1f), bg = C.Red, height = 56.dp, fontSize = 18)
                Btn("119 전화", { dial(context, "119") }, Modifier.weight(1f), bg = C.Bg, fg = C.Red, border = Color(0xFFFFC9CE), height = 56.dp, fontSize = 18)
            } else {
                Btn("119 전화", { dial(context, "119") }, Modifier.weight(1f), bg = bg, fg = fg, border = bd, height = h, fontSize = 16)
                Btn("112 전화", { dial(context, "112") }, Modifier.weight(1f), bg = C.Bg, fg = C.Ink, border = C.Line, height = h, fontSize = 16)
            }
            "COGNITIVE" -> {
                Btn("119 전화", { dial(context, "119") }, Modifier.weight(1f), bg = bg, fg = fg, border = bd, height = h, fontSize = 18)
                Btn("치매상담콜 1899-9988", { dial(context, "18999988") }, Modifier.weight(1.4f), bg = C.Bg, fg = C.Ink, border = C.Line, height = h, fontSize = 15)
            }
            "ISOLATION" -> {
                Btn("119 전화", { dial(context, "119") }, Modifier.weight(1f), bg = bg, fg = fg, border = bd, height = h, fontSize = 18)
                Btn("109 상담 전화", { dial(context, "109") }, Modifier.weight(1f), bg = C.Bg, fg = C.Ink, border = C.Line, height = h, fontSize = 16)
            }
            else -> {
                Btn("119 전화", { dial(context, "119") }, Modifier.weight(1f), bg = bg, fg = fg, border = bd, height = h, fontSize = 18)
                if (hospitalTel != null) Btn("병원 전화", { dial(context, hospitalTel) }, Modifier.weight(1f), bg = C.Bg, fg = C.Ink, border = C.Line, height = h, fontSize = 16)
            }
        }
    }
}

/** 급한 단계인지: 실종은 찾기 전, 그 밖에는 신고·첫 칸 단계 */
private fun urgentNow(inc: Incident) = if (inc.type == "MISSING") !foundYet(inc) else stepsOf(inc).second <= 1

/** 에이전트 한 줄: 다섯 에이전트의 상태(끝 ✓ · 하는 중 ● · 기다림 ○)와 지금 하는 일. 누르면 에이전트 기록 */
@Composable
private fun AgentStrip(inc: Incident, onOpen: () -> Unit) {
    if (inc.agents.isEmpty()) return
    val busy = inc.agents.firstOrNull { it.state == "RUNNING" }
    val line = busy?.let { "${it.label} 에이전트가 ${it.headline ?: "일하는 중"}" }
        ?: inc.timeline.lastOrNull { agentName(it.who) != it.who }?.let { "${agentName(it.who)} · ${it.text}" }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, C.Line, RoundedCornerShape(14.dp)).press(onClick = onOpen)
        .padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            inc.agents.forEach { a ->
                val (mark, tone) = when (a.state) {
                    "DONE" -> "✓" to Tone.GREEN
                    "RUNNING" -> "●" to Tone.ORANGE
                    "FAILED" -> "!" to Tone.RED
                    "SKIPPED" -> "–" to Tone.GRAY
                    else -> "○" to Tone.GRAY
                }
                // 끝난 건 회색 글자, 하는 중·실패만 색 (초록 칩 5개가 덩어리로 보이던 것)
                Text("$mark ${a.label.substringBefore("·")}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (a.state == "DONE") C.GreenInk else tone.fg)
            }
        }
        if (line != null) Text(line, fontSize = 13.sp, color = C.Sub, lineHeight = 19.sp, maxLines = 2)
        Text("에이전트 기록 보기 ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
    }
}

/** 첫 화면 아래 탭 하나: 결정·역할 / 돈·서류 / 기록. 숨기는 건 한 겹까지 */
@Composable
private fun MoreTabs(inc: Incident, me: Long, nav: IncidentNav, roles: Boolean) {
    val open = inc.decisions.count { it.state != "DECIDED" } +
        (if (roles) inc.roles.count { it.state != "DONE" && it.state != "ACCEPTED" && it.suggested != me }.coerceAtMost(2) else 0)
    var tab by remember(inc.incidentId) { mutableStateOf(if (open > 0) 0 else 1) }
    val labels = listOf(if (open > 0) "결정·역할 $open" else "결정·역할", "돈·서류", "기록")
    Segmented(labels, tab, { tab = it }, accent = { if (it == 0 && open > 0) C.OrangeInk else C.Ink })
    when (tab) {
        0 -> {
            if (open == 0) P("지금 답할 것이 없어요. 새 결정이 생기면 여기에 떠요.", 14)
            AnswerCards(inc, me, nav, roles = roles)
            LinkRow("역할 전체 보기", "${inc.roles.size}개", nav.roles)
        }
        1 -> {
            if (inc.money != null) Card(onClick = nav.money) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("예상 실제 부담 (예시 계산)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Sub)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(man(inc.money.facts.net), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = C.Ink)
                            Text("  / 총 ${man(inc.money.facts.estimate)}", fontSize = 14.sp, color = C.Gray, modifier = Modifier.padding(bottom = 3.dp))
                        }
                    }
                    Text("분담 ›", fontSize = 14.sp, color = C.Gray)
                }
            }
            val next = inc.deadlines.filter { !it.done }.minByOrNull { it.due ?: "9999" }
            Card {
                if (next != null) LinkRow("가장 가까운 마감 · ${next.title}", next.dueLabel ?: monthDay(next.due), nav.deadlines)
                else LinkRow("마감", "아직 없어요", nav.deadlines)
                Divider()
                LinkRow("신청서 초안", "열기", { nav.open("forms") })
                Divider()
                LinkRow("완료 보고서", "보기", { nav.open("report") })
            }
        }
        else -> Card {
            TimelineRows(inc, limit = 4)
            LinkRow("진행 기록 전체", "${inc.timeline.size}건", nav.timeline)
        }
    }
}

/** 참고 (접힘): 응급실에 보여 줄 약 카드, 인지장애 돌발 행동 대처 카드 */
@Composable
private fun Reference(inc: Incident) {
    val guides = inc.type == "COGNITIVE" && inc.lane("MEDIATOR")?.findings.orEmpty().any { it.text.startsWith("대처 카드 · ") }
    if (inc.medCard == null && !guides) return
    if (guides) GuideCards(inc)
    if (inc.medCard != null) {
        var open by remember(inc.incidentId) { mutableStateOf(false) }
        Card(color = C.OrangeBg, onClick = { open = !open }) {
            Text((if (open) "▾ " else "▸ ") + "약 카드 · 응급실 의료진에게 보여 주기", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.OrangeInk)
            if (open) P(inc.medCard, 15, C.OrangeInk)
        }
    }
}

/** 진행 단계 이름과 지금 단계: 사고 종류마다 이름이 다르고, 지금은 서버 상태로 정한다 */
fun stepsOf(inc: Incident): Pair<List<String>, Int> {
    val missing = inc.type == "MISSING"
    val names = when {
        missing -> listOf("신고", "찾는 중", "찾음", "회복")
        inc.type == "ISOLATION" -> listOf("신고", "연락", "돌봄 연결", "회복")
        inc.type == "COGNITIVE" -> listOf("신고", "검사 예약", "진단·지원", "회복")
        else -> listOf("신고", "병원 정함", "입원·역할", "퇴원 준비", "회복")
    }
    val chosen = inc.first?.chosen
    val now = when {
        inc.stage == "CLOSED" -> names.lastIndex
        missing -> if (!foundYet(inc)) 1 else 2
        // 퇴원 준비가 끝나면(가족이 퇴원 뒤 회복 장소를 정함) 회복으로. 퇴원 날이 지나도 회복
        names.size == 5 -> when {
            chosen == null -> 1
            inc.dischargeDate == null -> 2
            dischargePast(inc) || inc.decisions.any { it.state == "DECIDED" } || inc.rehab?.chosen != null -> 4
            else -> 3
        }
        else -> if (chosen == null) 1 else 2
    }
    return names to now
}

/** 실종: 가족이 '찾았어요'를 눌렀는지 (예방 줄은 사고가 열리자마자 감지 보고로 끝나서 상태로는 알 수 없다) */
private fun foundYet(inc: Incident) = inc.timeline.any { it.text.startsWith("찾았어요") }

/** 예방 줄의 감지 보고(어디서 무엇을 감지했나)는 '회복·예방' 칸에 섞지 않는다 */
private fun isDetect(text: String) = text.startsWith("감지 경로") || text.startsWith("판정 ·") || text.startsWith("위기정보")

private fun dischargePast(inc: Incident) =
    inc.dischargeDate?.let { runCatching { !LocalDate.parse(it.take(10)).isAfter(LocalDate.now()) }.getOrDefault(false) } == true

/** 자세히: 진행·마감 / 신청서 / 에이전트 기록 세 탭 */
@Composable
fun IncidentDetailScreen(onBack: () -> Unit, open: (String) -> Unit, initialTab: Int = 0) {
    val inc by IncidentStore.incident.collectAsState()
    var tab by remember { mutableStateOf(initialTab) }
    var forms by remember { mutableStateOf<List<com.meonjeobom.app.data.FormDraft>?>(null) }
    val id = inc?.incidentId
    androidx.compose.runtime.LaunchedEffect(id) { if (id != null) runCatching { IncidentStore.api.forms(id) }.onSuccess { forms = it }.onFailure { forms = emptyList() } }
    Page("자세히", onBack) {
        val i = inc
        if (i == null) { Empty("진행 중인 사고가 없어요"); return@Page }
        Segmented(listOf("진행·마감", "신청서", "기록"), tab, { tab = it }, height = 40.dp)
        when (tab) {
            0 -> {
                val (names, now) = stepsOf(i)
                Card {
                    names.forEachIndexed { n, name ->
                        if (n > 0) Divider()
                        val done = n < now; val cur = n == now
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(if (done || cur) C.Blue else C.Line), contentAlignment = Alignment.Center) {
                                Text(if (done) "✓" else if (cur) "•" else "", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            }
                            Gap(12.dp)
                            Column(Modifier.weight(1f)) {
                                Text(name + if (cur) " (지금)" else "", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (done || cur) C.Ink else C.Gray)
                                val sub = stepSub(i, names, n)
                                if (sub.isNotBlank()) Text(sub, fontSize = 13.sp, color = C.Gray, lineHeight = 19.sp)
                            }
                        }
                    }
                }
                Text("마감", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Sub, modifier = Modifier.padding(start = 2.dp, top = 4.dp))
                Card {
                    if (i.deadlines.isEmpty()) P("아직 마감이 없어요")
                    i.deadlines.sortedBy { it.due ?: "9999" }.forEachIndexed { n, d ->
                        if (n > 0) Divider()
                        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                            Text(listOfNotNull(d.dueLabel ?: monthDay(d.due), d.ownerName).joinToString(" · "), fontSize = 13.sp, color = C.Gray)
                            Text(d.title, fontSize = 15.sp, lineHeight = 21.sp,
                                color = if (d.done) C.Gray else C.Ink, textDecoration = if (d.done) TextDecoration.LineThrough else null)
                        }
                    }
                }
            }
            1 -> {
                val list = forms
                if (list == null) Loading()
                else if (list.isEmpty()) P("이 사고에 맞는 신청서가 아직 없어요. 퇴원 날짜가 정해지면 더 생겨요.")
                list.orEmpty().forEach { f ->
                    Card {
                        Text(f.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                        Text("${f.office} · ${f.deadline}" + (f.submittedBy?.let { " · $it 냄" } ?: ""), fontSize = 14.sp, color = C.Gray, lineHeight = 20.sp)
                    }
                }
                if (!list.isNullOrEmpty()) Btn("신청서 초안 ${list.size}개 열기", { open("forms") })
                P("주민번호와 계좌는 앱에 저장하지 않아요. 제출할 때 가족이 직접 채워요.", 13)
            }
            else -> {
                P("줄을 누르면 그 에이전트가 찾은 근거와 출처가 보여요. 금액과 판정은 정해진 계산식으로 내고, AI(Gemini)는 문장을 정리해요.", 13)
                Card {
                    i.agents.forEachIndexed { n, lane ->
                        if (n > 0) Divider()
                        LaneRow(lane)
                    }
                }
                if (i.timeline.isNotEmpty()) GrayBtn("진행 기록 전체 (${i.timeline.size}건)", { open("timeline") })
            }
        }
        Text("사고 대응 마치기 ›", fontSize = 14.sp, color = C.Dim, modifier = Modifier.press { open("close") }.padding(vertical = 10.dp))
    }
}

private fun stepSub(i: Incident, names: List<String>, n: Int): String = when {
    n == 0 -> "${hhmm(i.openedAt)} ${i.openedBy?.replace("안부전화 에이전트", "AI 안부전화") ?: ""} 신고"
    names[n] == "병원 정함" -> i.first?.chosen ?: "갈 곳 고르는 중"
    names[n] == "입원·역할" -> "입원 · 역할 ${i.roles.size}개 · 가족 결정 ${i.decisions.size}개"
    names[n] == "퇴원 준비" -> i.dischargeDate?.let { "${monthDay(it)} 퇴원 예정" } ?: "퇴원 통보를 받으면 시작해요"
    names[n] == "회복" -> i.lane("CARE")?.headline ?: "재활과 회복 리포트"
    else -> ""
}

/** 첫 칸: 갈 곳(응급실·병원·센터) 고르기. 사고 홈의 '병원 정함' 단계에서 쓴다 */
@Composable
private fun FirstChoices(inc: Incident) {
    val context = LocalContext.current
    val missing = inc.type == "MISSING"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 첫 칸
        val first = inc.first
        Card(color = C.Blue) {
            Text("지금 할 일", fontSize = 13.sp, color = Color.White)
            Text(when (inc.type) { "ISOLATION" -> "어머니께 먼저 전화해 보세요"; "COGNITIVE" -> "가까운 치매안심센터에 선별검사 예약"; else -> first?.title ?: "확인하는 중…" },
                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White, lineHeight = 26.sp)
            if (inc.type == "ISOLATION" && first?.chosen == null) Btn("어머니께 전화", { dial(context, "01000000000") }, bg = Color.White, fg = C.Blue, height = 48.dp, fontSize = 16)
            val src = first?.items?.firstOrNull()?.source
            if (!missing && src?.at != null && src.label.contains("병상"))
                Text((if (src.label.contains("시연")) "시연 병상 값 · " else "응급의료포털 실시간 병상 · ") + "${hhmm(src.at)} 조회", fontSize = 13.sp, color = Color.White)
            if (inc.type == "ACUTE" || inc.type == "FRACTURE")
                Text("이송 병원은 구급대가 정해요 · 가족이 뒤따라갈 곳과 병상 확인용", fontSize = 13.sp, color = Color.White)
        }
        if (first != null && inc.type == "ISOLATION") {
            LadderCard(inc)
        } else if (first != null) {
            val chosen = first.chosen
            // 인지장애: 전화만 있는 칸(119·치매상담콜)은 아래 고정 줄에 있으니 빼고, 예약할 센터를 첫 카드로
            val items = if (inc.type == "COGNITIVE") first.items.filter { it.lat != null || it.tel == null }.ifEmpty { first.items } else first.items
            items.forEachIndexed { i, item ->
                val picked = chosen == item.name
                if (i == 0 || picked) {
                    Card(color = if (picked || chosen == null) C.BlueBg2 else C.Card, border = if (picked || (chosen == null && i == 0)) C.BlueLine else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                            if (picked) Chip("정함", Tone.GREEN)
                        }
                        if (item.detail != null) P(item.detail)
                        if (item.lat != null || item.tel != null) {
                            Spacer(Modifier.height(4.dp))
                            RowGap {
                                if (!picked && item.lat != null) SmallBtn(if (inc.type == "COGNITIVE") "여기에 예약" else "가족이 갈 병원", {
                                    IncidentStore.act { api, me -> api.choose(inc.incidentId, body("guardianId" to me, "name" to item.name)) }
                                }, Modifier.weight(1f))
                                if (item.tel != null) SmallBtn("전화 연결", { dial(context, item.tel) }, Modifier.weight(1f), primary = false)
                            }
                        }
                        if (item.source != null) SourceChip("출처: ${item.source.label}")
                        if (picked && inc.type == "COGNITIVE") BookButton(inc)
                    }
                } else {
                    // 위치가 없고 전화만 있는 칸(인지장애 '지금 판단'의 119·치매상담콜센터)은 누르면 전화
                    val callOnly = item.lat == null && item.tel != null
                    Row(Modifier.fillMaxWidth().press {
                        if (callOnly) dial(context, item.tel!!)
                        else IncidentStore.act { api, me -> api.choose(inc.incidentId, body("guardianId" to me, "name" to item.name)) }
                    }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.name} · ${item.detail ?: ""}", fontSize = 14.sp, color = C.Gray, modifier = Modifier.weight(1f), lineHeight = 21.sp)
                        if (callOnly) Text("전화", fontSize = 13.sp, color = C.Red, fontWeight = FontWeight.Bold)
                        else if (item.lat != null) Text("선택", fontSize = 13.sp, color = C.Blue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

    }
}

/** 단계 줄 칸이 좁아서 짧은 이름으로 (아래 설명 줄에는 원래 이름) */
private val STEP_SHORT = mapOf("병원 정함" to "병원", "입원·역할" to "입원", "퇴원 준비" to "퇴원", "검사 예약" to "검사", "진단·지원" to "지원", "돌봄 연결" to "돌봄", "찾는 중" to "찾기")

/** 진행 단계 줄: 끝난 단계 ✓, 지금 단계 파란 테두리. 누르면 그 단계 내용을 아래에 보여 준다 */
@Composable
private fun StepBar(names: List<String>, now: Int, sel: Int, onPick: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Card).padding(horizontal = 6.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            names.forEachIndexed { i, label ->
                val done = i < now; val cur = i == now; val on = i == sel
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) C.BlueBg else Color.Transparent)
                    .press { onPick(i) }.padding(top = 6.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(2.dp).background(if (i == 0) Color.Transparent else if (i <= now) C.Blue else C.Line))
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(50)).background(if (done) C.Blue else if (cur) Color.White else C.ChipBg)
                            .border(2.dp, if (done || cur) C.Blue else C.Line, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                            Text(if (done) "✓" else "${i + 1}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = if (done) Color.White else if (cur) C.Blue else C.Gray)
                        }
                        Box(Modifier.weight(1f).height(2.dp).background(if (i == names.lastIndex) Color.Transparent else if (i < now) C.Blue else C.Line))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(STEP_SHORT[label] ?: label, fontSize = 13.sp, maxLines = 1, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Medium,
                        color = if (on || cur) C.Blue else if (done) C.Ink else C.Gray, textAlign = TextAlign.Center, lineHeight = 16.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(when {
            sel == now -> "지금 · ${names[now]}" + (names.getOrNull(now + 1)?.let { " → 다음은 $it" } ?: "")
            sel < now -> "${names[sel]} · 끝났어요"
            else -> "${names[sel]} · 아직이에요 (미리 보기)"
        }, fontSize = 13.sp, color = C.Sub, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** 내가 할 일: 내가 맡은 역할 하나. 없으면 나에게 제안된 역할 */
@Composable
private fun MyTaskCard(inc: Incident, me: Long, offer: Boolean = true) {
    val context = LocalContext.current
    val mine = inc.roles.firstOrNull { it.assignee == me && it.state == "ACCEPTED" }
    val offered = if (!offer) null else inc.roles.firstOrNull { it.suggested == me && it.state != "DONE" && it.state != "ACCEPTED" && it.declined.isNullOrEmpty() }
    val tel = inc.first?.items?.firstOrNull { it.name == inc.first?.chosen }?.tel
    val role = mine ?: offered ?: run {
        if (inc.roles.any { it.assignee == me && it.state == "DONE" }) Card(color = C.GreenBg) { H("✓ 내가 맡은 일은 다 했어요", 17, C.GreenInk) }
        return
    }
    val haptic = rememberHaptic()
    Card(color = C.Blue) {
        Text(if (mine != null) "내가 할 일" else "맡아 주실래요?", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(role.title, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 29.sp)
        if (!role.detail.isNullOrBlank()) Text(role.detail, fontSize = 14.sp, color = Color.White, lineHeight = 20.sp)
        Spacer(Modifier.height(4.dp))
        RowGap {
            if (mine != null) Btn("했어요", { haptic(true); IncidentStore.act { api, m -> api.role(inc.incidentId, role.roleId, "done", body("guardianId" to m)) } },
                Modifier.weight(1f), bg = Color.White, fg = C.Blue, height = 48.dp, fontSize = 16)
            else Btn("맡을게요", { haptic(true); IncidentStore.act { api, m -> api.role(inc.incidentId, role.roleId, "accept", body("guardianId" to m)) } },
                Modifier.weight(1f), bg = Color.White, fg = C.Blue, height = 48.dp, fontSize = 16)
        }
    }
}

/** 답해 주세요: 가족 결정 투표, 아직 아무도 맡지 않은 역할 */
@Composable
private fun AnswerCards(inc: Incident, me: Long, nav: IncidentNav, roles: Boolean = true) {
    inc.decisions.filter { it.state != "DECIDED" }.forEach { d ->
        AnswerRow(if (d.votes.containsKey(me.toString())) "투표했어요 · 다른 가족 기다리는 중" else "답해 주세요", d.question, nav.decision)
    }
    if (roles) inc.roles.filter { it.state != "DONE" && it.state != "ACCEPTED" && it.suggested != me }.take(2).forEach { r ->
        AnswerRow("답해 주세요", "${r.title}, 아직 정해지지 않았어요", nav.roles)
    }
}

@Composable
private fun AnswerRow(label: String, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(C.OrangeBg).press(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.OrangeInk)
            Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 22.sp)
        }
        Gap(8.dp)
        Text("보기 ›", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.OrangeInk)
    }
}

/** 가족은: 누가 무엇을 맡았는지 한 줄씩 */
@Composable
private fun FamilyCard(inc: Incident, me: Long, nav: IncidentNav) {
    if (inc.family.isEmpty()) return
    Card(onClick = nav.roles) {
        Row { Text("가족은", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Sub, modifier = Modifier.weight(1f)); Text("›", fontSize = 13.sp, color = C.Gray) }
        inc.family.forEachIndexed { i, f ->
            if (i > 0) Divider()
            val doing = inc.roles.filter { it.assignee == f.id && it.state != "DONE" }.map { it.title }
            val asked = inc.roles.filter { it.assignee == null && it.suggested == f.id && it.state != "DONE" }.map { it.title }
            // 실종을 찾은 뒤(안 다치심): 수색 역할은 끝났고, 다시 길을 잃지 않게 할 일(마감)을 보여 준다
            val afterFound = inc.type == "MISSING" && !inc.admitted && foundYet(inc)
            val todo = inc.deadlines.filter { it.owner == f.id && !it.done }.map { it.title + (it.dueLabel?.let { d -> " · $d" } ?: "") }
            val text = if (afterFound) (todo.joinToString("\n").ifEmpty { "맡은 일 없음" }) + if (f.id == me) " (나)" else "" else when {
                doing.isNotEmpty() -> doing.joinToString(" · ")
                asked.isNotEmpty() -> asked.first() + " · 답 기다림"
                inc.roles.any { it.assignee == f.id } -> "맡은 일 끝"
                else -> "아직 맡은 일 없음"
            } + if (f.id == me) " (나)" else ""
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(f.name.takeLast(2), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.width(52.dp))
                Text(text, fontSize = 15.sp, color = if (!afterFound && doing.isEmpty() && asked.isNotEmpty()) C.OrangeInk else C.Sub, lineHeight = 21.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** 지금이 아닌 단계를 눌렀을 때: 지난 단계는 한 일, 다음 단계는 할 일 */
@Composable
private fun StepPanel(inc: Incident, names: List<String>, now: Int, sel: Int, nav: IncidentNav) {
    if (sel == 0) {
        inc.warning?.let { WarningCard(it, inc.type) }
        Card {
            Text("이 단계에서 한 일", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.GreenInk)
            Done("${hhmm(inc.openedAt)} ${inc.openedBy ?: ""} 신고 · ${inc.typeLabel}")
            Done("가족 모두에게 같은 알림을 보냈어요")
        }
        return
    }
    if (sel == 1 && inc.type != "MISSING") { FirstChoices(inc); return }
    if (sel < now) {
        Card {
            Text("이 단계에서 한 일", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.GreenInk)
            inc.decisions.filter { it.state == "DECIDED" }.forEach { Done("가족 결정 · ${it.decided}안") }
            inc.roles.filter { it.state == "DONE" || it.state == "ACCEPTED" }.forEach { Done("${it.title} · ${it.assigneeName ?: ""}") }
            inc.agents.filter { it.state == "DONE" && !it.headline.isNullOrBlank() }.take(3).forEach { Done("${it.label} · ${it.headline}") }
        }
        return
    }
    // 다음 단계: 남은 마감과 예방·회복 안내
    val last = sel == names.lastIndex
    Card(color = C.BlueBg2) {
        Text("이 단계에서 할 일", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
        if (!last) inc.deadlines.filter { !it.done }.sortedBy { it.due ?: "9999" }.take(4).forEach { d ->
            Upcoming(d.title + (d.ownerName?.let { " · $it" } ?: ""), d.dueLabel ?: "")
        }
        else {
            inc.lane("CARE")?.headline?.let { Upcoming(it, "치료·회복 에이전트") }
            inc.lane("PREVENT")?.takeIf { l -> l.findings.any { !isDetect(it.text) } }?.headline?.let { Upcoming(it, "예방 에이전트") }
            Upcoming("매주 회복 리포트", "어머니가 누른 약·몸 상태·재활 기록으로")
        }
    }
    if (last || sel == names.size - 2) inc.rehab?.let { RehabCard(it) }
    if (last) GrayBtn("회복과 예방 보기", nav.prevent)
}

@Composable
private fun Upcoming(title: String, sub: String) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    Text("·", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 21.sp)
        if (sub.isNotBlank()) Text(sub, fontSize = 13.sp, color = C.Gray, lineHeight = 19.sp)
    }
}

@Composable
private fun Done(text: String) = Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    Text("✓", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.GreenInk)
    Gap(8.dp)
    Text(text, fontSize = 15.sp, color = C.Sub, lineHeight = 21.sp, modifier = Modifier.weight(1f))
}

/** 인지장애: 센터에 전화로 예약한 뒤 날짜를 남긴다 → 검진 마감·동행 담당 */
@Composable
private fun BookButton(inc: Incident) {
    val context = LocalContext.current
    val booked = inc.deadlines.firstOrNull { it.title.startsWith("치매 선별검사") }
    if (booked != null) { P("${monthDay(booked.due)} 검진 예약됨 · ${booked.ownerName ?: ""} 모시고 가기", 14, C.GreenInk); return }
    SmallBtn("예약했어요 · 날짜 고르기", {
        val now = java.time.LocalDate.now()
        android.app.DatePickerDialog(context, { _, y, m, d ->
            val date = java.time.LocalDate.of(y, m + 1, d).toString()
            IncidentStore.act { api, me -> api.booked(inc.incidentId, body("guardianId" to me, "date" to date)) }
        }, now.year, now.monthValue - 1, now.dayOfMonth).apply { datePicker.minDate = System.currentTimeMillis() }.show()
    }, Modifier.fillMaxWidth())
}

/** 인지장애: 돌발 행동 대처 카드 (중재 에이전트가 형제 모두에게 같은 내용으로). 누르면 펼쳐진다 */
@Composable
private fun GuideCards(inc: Incident) {
    val cards = inc.lane("MEDIATOR")?.findings.orEmpty().filter { it.text.startsWith("대처 카드 · ") }
    if (cards.isEmpty()) return
    var open by remember(inc.incidentId) { mutableStateOf<Int?>(null) }
    Card(color = C.BlueBg2, border = C.BlueLine) {
        Text("참고 · 돌발 행동 대처 카드 ${cards.size}장 · 형제 모두 같은 내용", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Blue)
        cards.forEachIndexed { n, f ->
            val rest = f.text.removePrefix("대처 카드 · ")
            val title = rest.substringBefore(" · ")
            val body = rest.substringAfter(" · ")
            if (n > 0) Divider()
            Column(Modifier.fillMaxWidth().press { open = if (open == n) null else n }.padding(vertical = 8.dp)) {
                Text((if (open == n) "▾ " else "▸ ") + title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                if (open == n) body.split(" · ").forEach { line -> Text("· $line", fontSize = 15.sp, color = C.Sub, lineHeight = 22.sp) }
            }
        }
        cards.firstOrNull()?.source?.let { SourceChip(it.label) }
    }
}

/** 실종: 경찰에게 들은 진행 상황을 남기면 가족 모두에게 같은 내용이 간다 (가족 피드·푸시) */
@Composable
private fun PoliceCard(inc: Incident) {
    var text by remember(inc.incidentId) { mutableStateOf("") }
    val last = inc.timeline.lastOrNull { it.text.startsWith("경찰 진행: ") }
    Card {
        Text("경찰 진행 상황 공유", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        if (last != null) P("${hhmm(last.at)} ${agentName(last.who)} · ${last.text.removePrefix("경찰 진행: ")}", 13, C.Sub)
        androidx.compose.material3.OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(),
            placeholder = { Text("예: 중부경찰서에서 CCTV 확인 중이래요", color = C.Dim) }, singleLine = false, shape = RoundedCornerShape(12.dp))
        SmallBtn("가족 모두에게 알리기", {
            val t = text.trim()
            if (t.isNotEmpty()) IncidentStore.act { api, me -> api.police(inc.incidentId, body("guardianId" to me, "text" to t)) }
            text = ""
        }, Modifier.fillMaxWidth(), primary = false)
    }
}

/** 심리고립 연락 사다리: 자녀 → 주민센터 → 119. 시간이 지나면 서버가 한 단계씩 올린다 */
@Composable
private fun LadderCard(inc: Incident) {
    val context = LocalContext.current
    val first = inc.first ?: return
    Card {
        first.items.forEachIndexed { i, item ->
            if (i > 0) Divider()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (item.state == "SKIPPED") C.Dim else C.Ink, lineHeight = 21.sp)
                    if (item.detail != null) P(item.detail, 13)
                }
                Gap(8.dp)
                when (item.state) {
                    "DONE" -> Chip("완료", Tone.GREEN)
                    "NOW" -> Chip("지금", Tone.ORANGE)
                    "SKIPPED" -> Chip("필요 없음")
                    else -> Chip("대기")
                }
            }
            if (item.state == "NOW" && item.tel != null) Btn("${item.tel} 전화", { dial(context, item.tel) }, bg = C.Red, height = 48.dp, fontSize = 16)
        }
        if (first.chosen == null) {
            Spacer(Modifier.height(4.dp))
            Text("연락됐어요 · 이유를 골라 주세요", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            val reached: (String) -> Unit = { cause -> IncidentStore.act { api, me -> api.reached(inc.incidentId, body("guardianId" to me, "cause" to cause)) } }
            RowGap { SmallBtn("휴대폰 문제", { reached("PHONE") }, Modifier.weight(1f), primary = false); SmallBtn("외출 중", { reached("OUTING") }, Modifier.weight(1f), primary = false) }
            RowGap { SmallBtn("주무심", { reached("SLEEP") }, Modifier.weight(1f), primary = false); SmallBtn("기타", { reached("OTHER") }, Modifier.weight(1f), primary = false) }
            P("받지 않으시면 정해진 시간마다 다음 단계로 올라가요. 이유를 남기면 예방 에이전트가 다음에 같은 일로 놀라지 않게 준비해요.", 13)
        } else inc.lane("PREVENT")?.findings?.firstOrNull { it.text.startsWith("연락이 닿은 이유") }?.let { P(it.text, 13, C.GreenInk) }
    }
}

/** 실종을 찾은 뒤 (안 다치심): 치료·회복(상담 연계·마음 체크) · 비용(배회감지기·통신비) · 예방(지문 등록 등)을 바로 보여 준다 */
@Composable
private fun AfterFoundCard(inc: Incident) {
    val lanes = listOf("CARE", "COST", "PREVENT").mapNotNull { a -> inc.lane(a)?.takeIf { it.state != "SKIPPED" } }
        .map { l -> if (l.agent == "PREVENT") l.copy(findings = l.findings.filter { !isDetect(it.text) }) else l }
    if (lanes.isEmpty()) return
    Card {
        Text("찾은 뒤 에이전트가 준비한 것", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        P("눌러서 자세히 보기", 13, C.Sub)
        lanes.forEachIndexed { i, l -> if (i > 0) Divider(); LaneRow(l, startOpen = false) }
    }
}

@Composable
private fun LaneRow(lane: AgentLane, startOpen: Boolean = false) {
    var open by remember { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth().press { open = !open }.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lane.label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            StateChip(lane.state)
        }
        if (!lane.headline.isNullOrBlank()) Text(lane.headline, fontSize = 15.sp, color = C.Sub, lineHeight = 21.sp)
        if (!open && lane.findings.isNotEmpty()) Text("▸ 찾은 자료 ${lane.findings.size}개", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
        if (open) lane.findings.forEach { f ->
            Text("· ${f.text}", fontSize = 13.sp, color = C.Sub, lineHeight = 19.sp)
            if (f.source != null) SourceChip(f.source.label)
        }
    }
}

@Composable
private fun LinkRow(title: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
        Text("$value ›", fontSize = 14.sp, color = C.Gray)
    }
}

@Composable
private fun RoleChip(r: RoleCard) = when {
    r.state == "DONE" -> Chip("완료", Tone.GREEN)
    r.state == "ACCEPTED" -> Chip("맡았어요", Tone.GREEN)
    !r.declined.isNullOrEmpty() -> Chip("다시 찾는 중", Tone.ORANGE)
    else -> Chip("답 기다려요", Tone.ORANGE)
}

private fun dueText(due: String?): String {
    if (due == null || due.length < 16) return ""
    val day = runCatching { LocalDate.parse(due.substring(0, 10)) }.getOrNull() ?: return ""
    val days = ChronoUnit.DAYS.between(LocalDate.now(), day)
    val hour = due.substring(11, 13).toInt()
    return when {
        days <= 0L -> "오늘 ${hour}시까지"
        days == 1L -> "내일까지"
        else -> "${monthDay(due)}까지"
    }
}

/** 35 브리핑과 역할 */
@Composable
fun RolesScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val me by Session.guardianId.collectAsState()
    val i = inc
    Page("역할 나누기", onBack) {
        if (i == null) { Empty("진행 중인 사고가 없어요"); return@Page }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("가족 모두에게 보냈어요", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                Chip(hhmm(i.openedAt))
            }
            P(listOfNotNull(i.note?.ifBlank { null }, i.hospital?.let { "병원: $it" }, i.lane("CARE")?.headline).joinToString("\n"), 14, C.Sub)
        }
        if (i.medCard != null) Card(color = C.OrangeBg) {
            H("약 카드 · 의료진에게 꼭 알리기", 16, C.OrangeInk)
            P(i.medCard, 14, C.OrangeInk)
        }
        SectionLabel("앱이 이렇게 나눠 봤어요 · 정하는 건 가족")
        P("'맡을게요'를 누르면 가족 모두에게 알림이 가요.", 13)
        Message()
        i.roles.sortedBy { if ((it.assignee ?: it.suggested) == me) 0 else 1 }.forEach { r ->
            val who = r.assignee ?: r.suggested
            val whoName = r.assigneeName ?: r.suggestedName
            val role: (String, Map<String, Any>) -> Unit = { action, b -> IncidentStore.act { api, _ -> api.role(i.incidentId, r.roleId, action, b) } }
            Card {
                Row(verticalAlignment = Alignment.Top) {
                    Avatar(who, whoName, 34.dp)
                    Gap(12.dp)
                    Column(Modifier.weight(1f)) {
                        H(r.title)
                        P(listOfNotNull(whoName ?: "맡을 사람 없음", dueText(r.due).ifBlank { null }).joinToString(" · "))
                        Spacer(Modifier.height(4.dp))
                        RoleChip(r)
                    }
                }
                if (r.detail != null) P(r.detail, 13)
                if (r.note != null && r.state == "OPEN") {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.BlueBg2).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        H("다시 나눠 봤어요", 14, C.Blue)
                        P(r.note, 14, C.Sub)
                    }
                }
                when {
                    r.state == "OPEN" && (r.suggested == me || r.suggested == null) -> RowGap {
                        SmallBtn("맡을게요", { role("accept", body("guardianId" to me)) }, Modifier.weight(1f))
                        SmallBtn("어려워요", { role("decline", body("guardianId" to me)) }, Modifier.weight(1f), primary = false)
                    }
                    // 다른 형제에게 제안된 역할: 내가 거절할 일은 아님
                    r.state == "OPEN" -> SmallBtn("제가 대신 맡을게요", { role("accept", body("guardianId" to me)) }, Modifier.fillMaxWidth(), primary = false)
                    r.state == "ACCEPTED" && r.assignee == me -> RowGap {
                        SmallBtn("했어요", { role("done", body("guardianId" to me)) }, Modifier.weight(1f))
                        SmallBtn("넘기기", { role("decline", body("guardianId" to me)) }, Modifier.weight(1f), primary = false)
                    }
                }
            }
        }
    }
}

/** 36 결정 카드 */
@Composable
fun DecisionScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val me by Session.guardianId.collectAsState()
    val i = inc
    var picked by remember { mutableStateOf<String?>(null) }
    Page("결정이 필요해요", onBack) {
        if (i == null) { Empty("진행 중인 사고가 없어요"); return@Page }
        if (i.dischargeDate != null) Card(color = C.OrangeBg) {
            H("퇴원 통보 · ${monthDay(i.dischargeDate)} 퇴원 예정", 16, C.OrangeInk)
            P(if (i.running) "퇴원 날짜에 맞춰 할 일을 다시 정리하고 있어요…" else "퇴원 날짜에 맞춰 할 일을 다시 정리했어요", 15, C.OrangeInk)
        }
        val d = i.decisions.firstOrNull()
        if (d == null) {
            Empty(if (i.running) "에이전트가 계획을 짜는 중이에요" else "아직 가족이 골라야 할 일이 없어요.\n퇴원 통보가 오면 여기서 정해요.")
            return@Page
        }
        val sel = picked ?: d.votes[me.toString()] ?: d.options.minByOrNull { it.burden }?.key
        Card {
            H(d.question, 18)
            if (d.why != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.ChipBg).padding(14.dp)) { P(d.why, 14, C.Sub) }
            d.options.forEach { o ->
                val on = if (d.state == "DECIDED") d.decided == o.key else sel == o.key
                Card(color = if (on) C.BlueBg2 else C.Bg, border = if (on) C.Blue else C.Line, pad = 16.dp, onClick = { picked = o.key }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${o.key} · ${o.title}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                        i.family.filter { d.votes[it.id.toString()] == o.key }.forEach { g -> Avatar(g.id, g.name, 28.dp); Gap(4.dp) }
                    }
                    H(o.burdenLabel, 19, if (on) C.Blue else C.Ink)
                    if (o.notes.isNotEmpty()) P(o.notes.joinToString(" · "))
                }
            }
            if (d.state == "DECIDED") {
                Card(color = C.GreenBg) { H("${d.decided}안으로 정해졌어요", 16, C.GreenInk) }
            } else {
                val voted = d.votes.values.count { it != null }
                P("투표 ${voted}/${i.family.size}")
                Message()
                val voteHaptic = rememberHaptic()
                val mine = d.votes[me.toString()]
                if (mine != null && mine == sel) Btn("${sel}안에 투표했어요", {}, bg = C.ChipBg, fg = C.Gray)
                else Btn("${sel ?: ""}안에 투표하기", {
                    if (sel != null) { voteHaptic(true) }
                    if (sel != null) IncidentStore.act { api, who -> api.vote(i.incidentId, d.decisionId, body("guardianId" to who, "option" to sel)) }
                })
            }
            d.options.flatMap { it.sources }.map { it.label }.distinct().forEach { SourceChip(it) }
        }
        P("금액은 정해진 계산식으로 낸 예시예요.")
    }
}

/** 37 비용과 분담: 사실 먼저 */
@Composable
fun MoneyScreen(onBack: () -> Unit, onSplit: () -> Unit, open: (String) -> Unit = {}) {
    val inc by IncidentStore.incident.collectAsState()
    val i = inc
    val m = i?.money
    Page("비용과 분담", onBack, "사실을 먼저 보여 드려요") {
        if (i == null || m == null) { Empty("아직 비용 계산이 없어요"); return@Page }
        val f = m.facts
        Card {
            P("예상 총비용", 14)
            Text(man(f.estimate), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            KeyValue("보험에서 나와요", "− ${man(f.insuranceTotal)}", C.Blue)
            Divider()
            f.support.forEach { s -> KeyValue("${s.name} 지원", "− ${man(s.amount)}", C.Blue); Divider() }
            KeyValue("실제 부담", man(f.net), bold = true)
        }
        if (f.insurance.isNotEmpty()) Card {
            H("이번 사고에 걸리는 보험 ${f.insurance.size}건")
            f.insurance.forEach { c ->
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.coverage, fontSize = 15.sp, color = C.Ink, lineHeight = 21.sp)
                        if (c.note != null) Text(c.note, fontSize = 12.sp, color = C.Dim, lineHeight = 17.sp)
                    }
                    Gap(8.dp)
                    Text(man(c.amount), fontSize = 14.sp, color = C.Gray)
                }
            }
        }
        if (f.items.isNotEmpty()) Card {
            H("항목별 (총액 → 본인 부담)")
            f.items.forEach { c -> Divider(); KeyValue(c.item, "${man(c.total)} → ${man(c.self)}") }
        }
        Card {
            H("몸으로 한 일도 계산해요")
            m.contributions.forEach { c ->
                Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.guardianId, c.name, 34.dp)
                    Gap(12.dp)
                    Text(c.name + " · " + when (c.kind) { "CARE_DAY" -> "간병 ${c.days ?: 0}일"; "PAID" -> "먼저 낸 돈"; else -> "병원 동행" }, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f))
                    Text(if (c.worth > 0) "${man(c.worth)} 상당" else "기록됨", fontSize = 14.sp, color = C.Gray)
                }
            }
            RowGap {
                SmallBtn("간병 1일 +", { IncidentStore.act { api, me -> api.contribute(i.incidentId, body("guardianId" to me, "kind" to "CARE_DAY", "days" to 1)) } }, Modifier.weight(1f), primary = false)
                SmallBtn("동행 1회 +", { IncidentStore.act { api, me -> api.contribute(i.incidentId, body("guardianId" to me, "kind" to "VISIT")) } }, Modifier.weight(1f), primary = false)
            }
        }
        RowGap {
            SmallBtn("비교표 보기", { open("costTable") }, Modifier.weight(1f), primary = false)
            SmallBtn("청구 서류 보기", { open("claim") }, Modifier.weight(1f), primary = false)
        }
        Message()
        if (m.split == null) Btn("분담안 요청하기", { IncidentStore.act(onSplit) { api, me -> api.split(i.incidentId, body("guardianId" to me)) } })
        else Btn("분담안 보기", onSplit)
        P(if (m.split == null) "회복 장소를 정하면 중재 에이전트가 분담안을 먼저 내요. 어머니 화면에는 금액이 보이지 않아요." else "어머니 화면에는 금액이 보이지 않아요.")
    }
}

/** 39 분담안 */
@Composable
fun SplitScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val me by Session.guardianId.collectAsState()
    val i = inc
    val s = i?.money?.split
    Page("분담안", onBack, if (s != null) "나눌 금액 ${man(s.plan.sumOf { it.amount })} · 입원과 회복 실부담" else if (i?.money != null) "실제 부담 ${man(i.money.facts.net)} 기준" else null, bottom = {
        if (i != null && s != null) {
            Message()
            if (s.state == "AGREED") Btn("모두 동의해 확정됐어요", {}, bg = C.Green)
            else Btn(if (s.agreed.contains(me)) "동의했어요 · 다른 가족을 기다려요" else "이 안에 동의", {
                IncidentStore.act { api, who -> api.agree(i.incidentId, body("guardianId" to who)) }
            }, enabled = !s.agreed.contains(me))
            GrayBtn("수정 요청", onBack)
        }
    }) {
        if (i == null || s == null) { Empty("아직 분담안이 없어요. 비용 화면에서 요청해 주세요."); GrayBtn("비용 화면으로 돌아가기", onBack); return@Page }
        SectionLabel("나누는 방식")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Card)) {
            listOf("EQUAL" to "균등", "INCOME" to "소득 비례", "CARE_WEIGHTED" to "간병 반영").forEach { (key, label) ->
                val on = s.method == key
                Box(
                    Modifier.weight(1f).background(if (on) C.BlueBg else C.Card).press(enabled = key != "INCOME") {
                        IncidentStore.act { api, who -> api.split(i.incidentId, body("guardianId" to who, "method" to key)) }
                    }.padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, fontSize = 15.sp, color = if (on) C.Blue else if (key == "INCOME") C.Dim else C.Sub, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal) }
            }
        }
        if (s.explain != null) Card {
            H("어떻게 나눴나요")
            P(s.explain, 14, C.Sub)
        }
        Card {
            s.plan.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.guardianId, p.name, 34.dp)
                    Gap(12.dp)
                    Text(p.name, fontSize = 16.sp, color = C.Ink, modifier = Modifier.weight(1f))
                    Text(man(p.amount), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                    Gap(10.dp)
                    if (s.agreed.contains(p.guardianId)) Chip("동의", Tone.GREEN) else Chip("대기", Tone.ORANGE)
                }
                Divider()
            }
            KeyValue("합계", man(s.plan.sumOf { it.amount }))
        }
        Card(color = C.ChipBg) { P("모두 동의해야 확정돼요.", 15, C.Sub) }
    }
}

private fun deadlineChip(d: Deadline): Pair<String, Tone> {
    if (d.done) return "완료" to Tone.GREEN
    val day = runCatching { LocalDate.parse(d.due ?: "") }.getOrNull() ?: return "예정" to Tone.GRAY
    val days = ChronoUnit.DAYS.between(LocalDate.now(), day)
    return when {
        days > 365 -> "${days / 365}년" to Tone.GRAY
        days > 30 -> "${days / 30}달" to Tone.GRAY
        days <= 0 -> "오늘" to Tone.RED
        days <= 3 -> "D-$days" to Tone.RED
        else -> "D-$days" to Tone.ORANGE
    }
}

/** 41 마감 타임라인 */
@Composable
fun DeadlinesScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val me by Session.guardianId.collectAsState()
    val i = inc
    var mine by remember { mutableStateOf(false) }
    Page("마감 타임라인", onBack, "오늘 ${monthDay(LocalDate.now().toString())} · 누가 언제까지 할지", bottom = {
        Btn(if (mine) "모두 보기" else "내 할 일만 보기", { mine = !mine })
    }) {
        if (i == null || i.deadlines.isEmpty()) { Empty("아직 마감이 없어요"); return@Page }
        val list = i.deadlines.filter { !mine || it.owner == me }
        Card {
            if (list.isEmpty()) P("내가 맡은 마감이 없어요")
            list.forEachIndexed { n, d ->
                if (n > 0) Divider()
                val (label, tone) = deadlineChip(d)
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(72.dp)) { Chip(label, tone) }
                    Column(Modifier.weight(1f)) {
                        Text(d.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (d.done) C.Gray else C.Ink,
                            textDecoration = if (d.done) TextDecoration.LineThrough else null, lineHeight = 21.sp)
                        P(listOfNotNull(d.dueLabel, d.ownerName ?: "맡을 사람 없음").joinToString(" · "))
                    }
                }
            }
        }
        Card {
            H("구청 통합돌봄 연계")
            P("퇴원 날짜와 필요한 돌봄을 구청에 알리는 기능이에요. 지금은 안내만 해요.")
        }
        i.deadlines.mapNotNull { it.source?.label }.distinct().forEach { SourceChip("출처: $it") }
    }
}

/** 47 회복과 예방 (탭 '회복'에서도 같은 내용) */
@Composable
fun PreventBody(inc: Incident?) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        H("회복과 예방", 22)
        PreventCards(inc)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun PreventScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    Page("회복과 예방", onBack, "다시 일어나지 않게") { PreventCards(inc) }
}

@Composable
private fun PreventCards(inc: Incident?) {
    val lane = inc?.lane("PREVENT")
    val shown = lane?.findings.orEmpty().filter { !isDetect(it.text) }
    when {
        inc == null -> Empty("진행 중인 사고가 없어요.\n사고가 정리되면 회복·예방 계획이 여기에 모여요.")
        lane == null || shown.isEmpty() -> {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("예방 에이전트", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                    StateChip(lane?.state ?: "WAITING")
                }
                P(if (lane != null && shown.isNotEmpty()) lane.headline ?: "" else if (inc.admitted) "퇴원 통보가 오면 집 안 위험·재활·약을 점검해요." else "상황이 정리되면 다음을 준비해요.")
            }
        }
        else -> shown.filter { it.source?.label != "다음 입구 규칙" }.forEach { f ->
            Card {
                P(f.text, 15, C.Ink)
                if (f.source != null) SourceChip(f.source.label)
            }
        }
    }
    if (inc != null) Card(color = C.BlueBg2) {
        H("이런 변화가 보이면 바로 알려 주세요", 16, C.Blue)
        P("회복 중 같은 말을 반복하시는 등 변화가 보이면 '기억이나 행동이 이상해요'로 바로 넘어가요.", 14, C.Sub)
    }
}

@Composable
fun TimelineRows(inc: Incident, limit: Int = Int.MAX_VALUE) {
    inc.timeline.takeLast(limit).forEach { t ->
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("${hhmm(t.at)}  ${agentName(t.who)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (t.who == agentName(t.who)) C.Gray else C.Blue)
            Text(t.text, fontSize = 15.sp, color = C.Ink, lineHeight = 21.sp)
        }
    }
}

/** 34 진행 기록 */
@Composable
fun TimelineScreen(onBack: () -> Unit) {
    val inc by IncidentStore.incident.collectAsState()
    val i = inc
    Page("진행 기록", onBack, i?.let { "${it.typeLabel} · ${hhmm(it.openedAt)} 신고" }) {
        if (i == null) { Empty("진행 중인 사고가 없어요"); return@Page }
        Card {
            H("타임라인")
            TimelineRows(i)
        }
    }
}


/** 종합 에이전트 카드: 시작 이유, 단계 흐름(의존 깊이별), 넘겨주는 것, 다시 짠 기록 */
/** 안부전화 에이전트가 통화에서 위험 신호를 듣고 연 사고: 무엇을 들었는지, 지금 할 일, 진단이 아니라는 말 */
/** 퇴원 뒤 재활 연결: 일정(가족이 고른 장소에 맞춤)과 공공데이터에서 찾은 기관, 전화 연결 */
@Composable
private fun RehabCard(r: com.meonjeobom.app.data.Rehab) {
    val context = LocalContext.current
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("퇴원 뒤 재활", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            if (r.chosen != null) Chip(r.chosen, Tone.GREEN)
        }
        P("치료·회복 에이전트가 찾았어요", 13)
        r.roadmap.forEachIndexed { i, t -> P("${i + 1}. $t", 15, C.Ink) }
        Spacer(Modifier.height(4.dp))
        r.places.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                    if (p.detail != null) P(p.detail, 13)
                }
                if (p.tel != null) SmallBtn("전화", { dial(context, p.tel) }, primary = false)
            }
        }
        r.places.mapNotNull { it.source?.label }.distinct().forEach { SourceChip("출처: $it") }
    }
}

@Composable
private fun WarningCard(w: com.meonjeobom.app.data.IncidentWarning, type: String = "ACUTE", startOpen: Boolean = false) {
    val context = LocalContext.current
    // 사고 첫 단계에서는 들은 말·근거까지 펼쳐 두고, 그 밖에서는 제목과 할 일만 (눌러서 펼침)
    var open by remember(w.title) { mutableStateOf(startOpen) }
    Card(color = C.RedBg, onClick = { open = !open }) {
        Text((if (w.via?.contains("봄이") == true) "봄이가 대화에서" else "${w.via ?: "AI 안부전화"}가") + " 들은 위험 신호", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.RedInk)
        Text(w.title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = C.RedInk, lineHeight = 27.sp)
        if (w.action != null) P(w.action, 15, C.Ink)
        if (w.note != null) P(w.note, 13)   // '진단이 아니라 경고예요'는 접어도 보이게
        if (open) {
            w.signs.orEmpty().takeIf { it.isNotEmpty() }?.let { P("들은 말 · " + it.joinToString(" · "), 15, C.Ink) }
            w.quotes.orEmpty().takeIf { it.isNotEmpty() }?.let { P(it.joinToString("  ") { q -> "“$q”" }, 14) }
            if (w.source != null) SourceChip("기준: ${w.source} · 규칙으로 판정")
        }
        Text(if (open) "접기" else "들은 말·근거 보기 ›", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.RedInk)
    }
}

@Composable
private fun OrchestratorCard(o: com.meonjeobom.app.data.Orchestrator) {
    val byId = o.steps.associateBy { it.id }
    val depth = HashMap<String, Int>()
    fun d(s: com.meonjeobom.app.data.OrchStep): Int = depth.getOrPut(s.id) { if (s.needs.isEmpty()) 0 else 1 + s.needs.maxOf { n -> byId[n]?.let { d(it) } ?: 0 } }
    o.steps.forEach { d(it) }
    Card(color = C.BlueBg2, border = C.BlueLine) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("종합 에이전트", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(C.Blue).padding(horizontal = 8.dp, vertical = 3.dp))
            Gap(8.dp)
            Text(o.headline, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f), lineHeight = 20.sp)
        }
        P("시작 · " + o.trigger, 13)
        o.steps.map { it.`when` }.distinct().forEach { w ->
            val ss = o.steps.filter { it.`when` == w }
            Text(ss.first().whenLabel, fontSize = 12.sp, color = C.Gray, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                ss.map { depth[it.id] ?: 0 }.distinct().sorted().forEachIndexed { k, lv ->
                    if (k > 0) Text("→", fontSize = 14.sp, color = C.Gray, modifier = Modifier.padding(horizontal = 4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ss.filter { (depth[it.id] ?: 0) == lv }.forEach { s ->
                            val (bg, fg) = when (s.state) {
                                "DONE" -> C.GreenBg to C.GreenInk; "RUNNING" -> C.OrangeBg to C.OrangeInk
                                "FAILED" -> C.RedBg to C.RedInk; else -> C.ChipBg to C.Gray
                            }
                            Text(s.agentLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
        o.handoffs.take(5).forEach { h -> P("${h.fromLabel} → ${h.toLabel} · ${h.what}", 12, C.Sub) }
        o.events.lastOrNull()?.let { P("최근 · $it", 12, C.Gray) }
    }
}
