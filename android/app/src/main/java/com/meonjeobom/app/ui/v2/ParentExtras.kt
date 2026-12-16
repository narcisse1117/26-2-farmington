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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Health
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.SosSender
import com.meonjeobom.app.ui.theme.C

/** 26 AI 말벗 (정해 둔 대화로 보여 주는 시연 화면. 실제 음성 대화는 AI 안부전화가 한다) */
@Composable
fun BuddyScreen(onBack: () -> Unit) {
    val chat = remember { mutableStateListOf(false to "순자 님, 아침에 무릎이 좀 쑤신다고 하셨죠. 지금은 좀 어떠세요?") }
    var step by remember { mutableStateOf(0) }
    fun say(mine: String, reply: String) { chat.add(true to mine); chat.add(false to reply); step++ }
    Column(Modifier.fillMaxSize().background(C.Bg).systemBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", fontSize = 30.sp, color = C.Ink, modifier = Modifier.clickable(onClick = onBack).padding(end = 14.dp))
            Box(Modifier.size(44.dp).clip(CircleShape).background(C.BlueBg), contentAlignment = Alignment.Center) { Text("봄", color = C.Blue, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            Gap(12.dp)
            Column { H("말벗 봄이", 20); P("안부전화 그 목소리예요", 15) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            chat.forEach { (mine, text) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Text(text, fontSize = 18.sp, color = if (mine) Color.White else C.Ink, lineHeight = 27.sp,
                        modifier = Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(18.dp)).background(if (mine) C.Blue else C.ChipBg).padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    0 -> { Reply("아까보다는 나아") { say("아까보다는 나아. 근데 잠이 잘 안 와", "잠이 안 오시면 많이 답답하시겠어요. 따님께 요즘 잠을 설치신다고 전해 드릴까요?") }
                        Reply("아직 쑤셔") { say("아직 좀 쑤셔", "많이 불편하시겠어요. 자녀분께 무릎이 쑤신다고 전해 드릴까요?") } }
                    1 -> { Reply("응, 전해 줘") { say("응, 전해 줘", "네, 전해 드릴게요. (시연: 실제로는 통화 요약 공유를 켜 두셨을 때만 가요)") }
                        Reply("괜찮아") { say("괜찮아", "알겠어요. 전하지 않을게요. 심심하시면 언제든 말 걸어 주세요.") } }
                    else -> { Reply("옛날 노래") { say("옛날 노래 틀어 줘", "좋아하시는 노래를 준비하고 있어요. (준비 중인 기능)") }
                        Reply("두뇌 퀴즈") { say("퀴즈 하나 내 봐", "오늘이 무슨 요일인지 맞혀 보실래요?") } }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(76.dp).clip(CircleShape).background(C.Blue), contentAlignment = Alignment.Center) { Text("🎤", fontSize = 28.sp) }
            P("위 단추를 눌러 대답해 보세요", 16)
            P("자녀에게는 어머님이 '전해 줘'라고 하신 말만 가요", 14, C.Dim)
        }
    }
}

@Composable
private fun Reply(text: String, onClick: () -> Unit) {
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Blue,
        modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(C.BlueBg2).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp))
}

/** 27 잠금화면 응급 카드 (미리보기) */
@Composable
fun LockCardScreen(onBack: () -> Unit) {
    var health by remember { mutableStateOf<Health?>(null) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.health(Session.seniorId) }.onSuccess { health = it } }
    Column(Modifier.fillMaxSize().background(Color(0xFF1A2233)).systemBarsPadding().clickable(onClick = onBack).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(30.dp))
        Text("9:41", fontSize = 64.sp, color = Color.White)
        Text("잠금화면 미리보기 · 눌러서 돌아가기", fontSize = 14.sp, color = Color(0xFFB8C0CC))
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White)) {
            Row(Modifier.fillMaxWidth().background(C.Red).padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text("+ 응급 의료 정보", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
                Text("구급대원용", fontSize = 13.sp, color = Color.White)
            }
            Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("김순자 (79세, 여)", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Text("A형 Rh+", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Red) }
                val h = health
                if (h != null) {
                    KeyValue("주요 질환", h.conditions.orEmpty().joinToString(", ")); Divider()
                    KeyValue("복용 약", h.medicines.orEmpty().joinToString(" · ") { it.substringBefore(" ") }); Divider()
                    KeyValue("알레르기", h.allergies.orEmpty().joinToString(", "), C.Red); Divider()
                    KeyValue("다니는 병원", h.hospital ?: ""); Divider()
                } else P("'약·지병' 공유를 켜면 여기에 보여요", 15)
                KeyValue("보호자", "딸 김민지 010-0000-0000")
            }
        }
        Text("주민번호와 상세 주소는 넣지 않아요", fontSize = 13.sp, color = Color(0xFFB8C0CC), textAlign = TextAlign.Center)
    }
}

/** 46 회복 기간 홈 (부모님): 퇴원 통보 뒤 '오늘 할 일' */
@Composable
fun ParentRecoveryScreen(onBack: () -> Unit, onSos: () -> Unit, onStatus: () -> Unit) {
    var took by remember { mutableStateOf(false) }
    var moved by remember { mutableStateOf(false) }
    var feel by remember { mutableStateOf<String?>(null) }
    Page(bottom = { GrayBtn("자녀들이 하는 일 보기", onStatus, height = 62.dp); GrayBtn("돌아가기", onBack) }) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { P("회복 중", 15); Text("오늘 할 일", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink) }
            Btn("도와주세요", { SosSender.send(Session.seniorId); onSos() }, Modifier.width(132.dp), bg = C.Red, height = 50.dp, fontSize = 16)
        }
        Card(color = C.Bg, border = C.Blue) {
            Row { Text("약 드실 시간", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Text("아침 8:00", fontSize = 16.sp, color = C.Gray) }
            H("아침 약 3알", 23)
            P("식사하고 30분 뒤", 16)
            Btn(if (took) "✓ 드셨어요" else "먹었어요", { took = true }, bg = if (took) C.Green else C.Blue, height = 62.dp, fontSize = 21)
        }
        Card {
            P("오늘 일정 (예시)", 15)
            Row(Modifier.padding(vertical = 6.dp)) { Text("오후 2:00", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.padding(end = 14.dp)); Column { H("방문간호사가 와요", 19); P("상처 소독, 혈압 확인", 15) } }
            Divider()
            Row(Modifier.padding(vertical = 6.dp)) { Text("내일 10:00", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.padding(end = 14.dp)); Column { H("정형외과 외래", 19); P("자녀가 모시러 와요", 15) } }
        }
        Card {
            Row { Text("재활 운동", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f)); Text(if (moved) "오늘 했어요" else "이번 주 3번 중 1번", fontSize = 15.sp, color = C.Gray) }
            H("앉아서 무릎 펴기 · 10번 × 2세트", 19)
            Btn(if (moved) "✓ 했어요" else "했어요", { moved = true }, bg = if (moved) C.Green else C.Blue, height = 58.dp, fontSize = 19)
        }
        Card {
            H("오늘 몸은 어떠세요?", 18)
            RowGap {
                listOf(Triple("좋아요", C.GreenBg, C.GreenInk), Triple("그저 그래요", C.OrangeBg, C.OrangeInk), Triple("아파요", C.RedBg, C.RedInk)).forEach { (t, bg, fg) ->
                    Btn(t, { feel = t }, Modifier.weight(1f), bg = if (feel == null || feel == t) bg else C.ChipBg, fg = fg, height = 58.dp, fontSize = 17)
                }
            }
            if (feel != null) P(if (feel == "아파요") "많이 아프시면 위의 '도와주세요'를 눌러 주세요." else "알려 주셔서 고마워요.", 16)
        }
    }
}
