package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Health
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Policy
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Beige = Brush.verticalGradient(listOf(Color(0xFFFAE8D6), Color(0xFFF8E4D0)))

/** 시연 가구의 삼 남매 */
val demoFamily = listOf(
    Triple(101L, "김민지", "딸 · 서울 마포구"),
    Triple(102L, "김민수", "아들 · 대전"),
    Triple(103L, "김민서", "딸 · 인천"),
)

@Composable
private fun Title(text: String) = Text(text, fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 38.sp)

@Composable
private fun Close(onClick: () -> Unit) = Text("✕", fontSize = 24.sp, color = C.Ink, modifier = Modifier.clickable(onClick = onClick).padding(top = 8.dp, bottom = 16.dp, end = 16.dp))

@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String = "", keyboard: KeyboardType = KeyboardType.Text, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true) {
    OutlinedTextField(
        value, onChange, modifier, enabled = enabled, singleLine = true, shape = RoundedCornerShape(14.dp),
        placeholder = { Text(placeholder, color = C.Dim) }, keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun Label(text: String) = Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Sub, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun Steps(done: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(4) { i -> Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i < done) C.Blue else Color(0xFFE5E0D8))) }
    }
    Text("$done/4 단계", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
}

@Composable
private fun Segments(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, C.Line, RoundedCornerShape(14.dp))) {
        options.forEach { o ->
            val on = o == selected
            Box(Modifier.weight(1f).background(if (on) C.BlueBg else C.Bg).clickable { onSelect(o) }.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                Text(o, fontSize = 15.sp, color = if (on) C.Blue else C.Sub, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

/** 01 시작 화면: 배경 영상(res/raw/start_video) 위에 제목, 아래에 시작하기 */
@Composable
fun StartScreen(onStart: () -> Unit, onInvited: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Beige)) {
        LoopVideo(com.meonjeobom.app.R.raw.start_video, Modifier.fillMaxSize())
        // 글자가 영상 위에서도 읽히게 위·아래만 흰색으로 흐리게 덮는다
        Box(Modifier.fillMaxWidth().height(260.dp).align(Alignment.TopCenter)
            .background(Brush.verticalGradient(listOf(Color(0xEEFFFFFF), Color(0x00FFFFFF)))))
        Box(Modifier.fillMaxWidth().height(300.dp).align(Alignment.BottomCenter)
            .background(Brush.verticalGradient(listOf(Color(0x00FFFFFF), Color(0xF2FFFFFF)))))
        Column(Modifier.fillMaxSize().systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(56.dp))
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.meonjeobom.app.R.drawable.logo_wordmark), contentDescription = "함께이음",
                // 그림 왼쪽 여백(90px)이 오른쪽(30px)보다 넓어 글자가 오른쪽으로 쏠려 보인다 → 그 차이의 절반만큼 왼쪽으로
                modifier = Modifier.height(56.dp).offset(x = (-4.4).dp))
            Spacer(Modifier.height(12.dp))
            Text("부모님께 일이 생긴 날\n형제가 함께 움직여요", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = C.Sub, lineHeight = 29.sp, textAlign = TextAlign.Center, modifier = Modifier.offset(x = 6.dp))
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Btn("시작하기", onStart)
                Text("가족에게 초대받았어요", fontSize = 15.sp, color = C.Sub, textDecoration = TextDecoration.Underline, modifier = Modifier.clickable(onClick = onInvited).padding(6.dp))
            }
        }
    }
}

/**
 * 02 권한 안내 → 봄이 연결 중 (한 화면 안에서 이어짐)
 * 허용하기를 누르면 시트가 내려가고 어두운 막이 걷히며 위쪽만 바탕색이 된다. 같은 사람이 손 모은 영상에서 휴대폰을 보는 영상으로 겹쳐 바뀐다.
 * 진행 막대가 다 차면 [onAllow]로 다음 화면(번호 입력)에 간다.
 */
@Composable
fun PermissionScreen(onAllow: () -> Unit) {
    var connecting by remember { mutableStateOf(false) }
    var clipShown by remember { mutableStateOf(false) }
    val sheetOut by animateFloatAsState(if (connecting) 1f else 0f, tween(350, easing = FastOutSlowInEasing), label = "sheet")
    val veil by animateFloatAsState(if (connecting) 1f else 0f, tween(550, delayMillis = 150), label = "veil")
    val clipAlpha by animateFloatAsState(if (clipShown) 1f else 0f, tween(900, delayMillis = 200), label = "clip")
    val totalMs = 5600

    LaunchedEffect(connecting) {
        if (!connecting) return@LaunchedEffect
        delay(totalMs.toLong())
        onAllow()
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        // 1) 시작 화면과 같은 영상 + 어두운 막. 새 영상이 나타나는 만큼 사라진다
        LoopVideo(com.meonjeobom.app.R.raw.start_video, Modifier.fillMaxSize().alpha(1f - clipAlpha), play = !connecting) // 누르는 순간 멈춰 디코더를 새 영상에 양보
        Box(Modifier.fillMaxSize().background(Color(0x73000000)).alpha(1f - veil))
        // 2) 위쪽만 바탕색으로 서서히 덮는다 (사람은 계속 보이게)
        Box(Modifier.fillMaxWidth().fillMaxHeight(0.5f).alpha(veil)
            .background(Brush.verticalGradient(0f to C.Bg, 0.62f to C.Bg, 1f to Color(0x00FFFFFF))))
        // 3) 휴대폰을 보는 영상: 처음부터 미리 불러 두고, 연결이 시작되면 재생하며 같은 사람 위로 겹쳐 바뀐다
        // 영상 비율(9:16) 그대로 화면 폭에 맞춰 아래에 붙인다 → 잘리는 곳 없음. 영상 맨 위는 커튼뿐이라 글 아래로 살짝 겹쳐도 된다
        Box(Modifier.fillMaxWidth().aspectRatio(9f / 16f).align(Alignment.BottomCenter).alpha(clipAlpha)) {
            LoopVideo(com.meonjeobom.app.R.raw.connect_video, Modifier.fillMaxSize(),
                play = connecting, crossfade = false, onStarted = { clipShown = true })
            Box(Modifier.fillMaxWidth().height(80.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(C.Bg, Color(0x00FFFFFF)))))
        }

        // 위쪽 글: 인사(흰 글씨) → 연결 중(검은 글씨 + 진행 표시)
        Column(Modifier.fillMaxWidth().systemBarsPadding().padding(top = 72.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.TopCenter) {
                Text("만나서 반가워요!\n가족이 함께 움직이도록 도와드릴게요", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    lineHeight = 32.sp, textAlign = TextAlign.Center, modifier = Modifier.alpha(1f - veil))
                Text("봄이가 먼저 인사드리고 싶대요\n잠시만 기다려 주세요", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.Ink,
                    lineHeight = 34.sp, textAlign = TextAlign.Center, modifier = Modifier.alpha(veil))
            }
            Column(Modifier.alpha(veil), horizontalAlignment = Alignment.CenterHorizontally) {
                ConnectingStatus(active = connecting, totalMs = totalMs)
            }
        }

        // 아래 시트: 허용하기를 누르면 아래로 빠진다
        Column(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                .graphicsLayer { translationY = size.height * sheetOut }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(C.Bg).systemBarsPadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text("권한을 허용하지 않으면\n사고 알림을 받을 수 없어요", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 33.sp)
            listOf("🔔" to ("알림" to "사고 알림, 안부전화 결과, 마감일 알림"), "📞" to ("전화" to "부모님께 바로 전화, 119 연결"), "📷" to ("사진" to "보험 캡처, 약 봉투 사진 올리기")).forEach { (icon, t) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(C.Blue), contentAlignment = Alignment.Center) { Text(icon, fontSize = 18.sp) }
                    Gap(14.dp)
                    Column { H(t.first, 17); P(t.second) }
                }
            }
            Btn("허용하기", { if (!connecting) connecting = true })
        }
    }
}

/** 점 3개 + "봄이 연결 중..." + 진행 막대. 자주 바뀌는 상태를 여기 가둬서 영상이 있는 바깥 화면은 다시 그리지 않게 한다 */
@Composable
private fun ConnectingStatus(active: Boolean, totalMs: Int) {
    val progress by animateFloatAsState(if (active) 1f else 0f, tween(totalMs, easing = LinearEasing), label = "progress")
    var dot by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        while (active) { delay(420); dot = (dot + 1) % 3 }
    }
    Spacer(Modifier.height(26.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            Box(Modifier.padding(horizontal = 4.dp).size(if (i == dot) 10.dp else 8.dp).clip(CircleShape)
                .background(if (i == dot) C.Blue else C.Line))
        }
        Spacer(Modifier.size(10.dp))
        Text("봄이 연결 중...", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Blue)
    }
    Spacer(Modifier.height(18.dp))
    Box(Modifier.fillMaxWidth(0.72f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.ChipBg)) {
        // 막대 길이는 그리기 단계에서만 읽어서, 매 프레임 레이아웃·재구성이 일어나지 않게
        Box(Modifier.fillMaxSize().drawWithContent {
            drawRoundRect(C.Blue, size = size.copy(width = size.width * progress), cornerRadius = CornerRadius(size.height / 2))
        })
    }
}

private fun digits(s: String, max: Int) = s.filter { it.isDigit() }.take(max)

/** 03 휴대폰 번호. 시연용: 실제 문자는 보내지 않는다 */
@Composable
fun PhoneScreen(onClose: () -> Unit, onNext: () -> Unit) {
    var phone by remember { mutableStateOf(Session.phone) }
    val ok = phone.length >= 10
    Page {
        Close(onClose)
        Title("휴대폰 번호를\n입력해주세요")
        P("사고가 나면 이 번호로 가장 먼저 알려 드려요.", 15)
        Spacer(Modifier.height(8.dp))
        RowGap {
            Field(phone, { phone = digits(it, 11) }, "010-1234-5678", KeyboardType.Phone, Modifier.weight(1f))
            Btn("인증번호 받기", { Session.phone = phone; onNext() }, Modifier, bg = C.Bg, fg = C.Ink, border = C.Line, fontSize = 15, enabled = ok)
        }
        P("시연용 로그인이에요. 아무 번호나 넣어도 되고, 실제 문자는 보내지 않아요.", 13, C.Dim)
    }
}

/** 04 인증번호 */
@Composable
fun CodeScreen(onClose: () -> Unit, onNext: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var left by remember { mutableIntStateOf(180) }
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    Page(bottom = { Btn("확인", onNext, enabled = code.length == 6) }) {
        Close(onClose)
        Title("인증번호 6자리를\n입력해주세요")
        P("인증번호가 오지 않는다면 재전송을 눌러보세요.", 15)
        Spacer(Modifier.height(8.dp))
        RowGap {
            Field(Session.phone, {}, "", KeyboardType.Phone, Modifier.weight(1f), enabled = false)
            Btn("재전송", { left = 180 }, Modifier, bg = C.Bg, fg = C.Ink, border = C.Line, fontSize = 15)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(code, { code = digits(it, 6) }, "입력", KeyboardType.Number, Modifier.weight(1f))
            Gap(12.dp)
            Text("%02d:%02d".format(left / 60, left % 60), fontSize = 15.sp, color = C.Ink)
        }
        P("시연용: 아무 숫자 6자리를 넣으면 돼요.", 13, C.Dim)
    }
}

/** 05 서비스 이용 동의 */
@Composable
fun TermsScreen(onNext: () -> Unit) {
    val items = listOf("[필수] 만 14세 이상입니다.", "[필수] 서비스 이용약관", "[필수] 개인정보 수집 및 이용 동의", "[필수] 사고 알림 받기")
    var checked by remember { mutableStateOf(setOf<Int>()) }
    val all = checked.size == items.size
    Page(bottom = { Btn("다음", onNext, enabled = all) }) {
        Spacer(Modifier.height(48.dp))
        H("서비스 이용 동의", 25)
        items.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().clickable { checked = if (i in checked) checked - i else checked + i }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f))
                Check(i in checked)
            }
        }
        Card(onClick = { checked = if (all) setOf() else items.indices.toSet() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("필수 약관에 모두 동의", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                Check(all)
            }
        }
        P("AI 에이전트 기능을 위해 입력한 내용이 Google Gemini로 전송되어 처리될 수 있습니다.\n· 이용 목적: 사고 상황 정리, 설명 문장 만들기\n· 전송 데이터: 사고 메모 (이름·주민번호는 보내지 않음)\n· 보관 여부: 유료 API를 써서 모델 학습에 쓰이지 않음", 13)
    }
}

@Composable
private fun Check(on: Boolean) {
    Box(Modifier.size(28.dp).clip(CircleShape).background(if (on) C.Blue else C.Line), contentAlignment = Alignment.Center) {
        Text("✓", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** 07 프로필 입력. 시연 가구의 삼 남매 중 한 명으로 들어간다 */
@Composable
fun MeScreen(onNext: () -> Unit) {
    var id by remember { mutableStateOf(Session.guardianId.value) }
    var name by remember { mutableStateOf(demoFamily.first { it.first == id }.second) }
    var relation by remember { mutableStateOf(if (id == 102L) "아들" else "딸") }
    var lives by remember { mutableStateOf(demoFamily.first { it.first == id }.third.substringAfter("· ")) }
    Page(bottom = { Btn("다음", { Session.myName = name.ifBlank { "김민지" }; Session.setGuardian(id); onNext() }) }) {
        Spacer(Modifier.height(48.dp))
        H("프로필 입력", 25)
        P("형제가 나를 알아볼 수 있도록 입력하세요.", 15)
        Label("이름")
        Field(name, { name = it })
        Label("부모님과의 관계")
        Segments(listOf("딸", "아들", "그 밖에"), relation) { relation = it }
        Label("사는 곳")
        Field(lives, { lives = it })
        P("형제 중 누가 병원에 가까운지 정할 때 써요.", 13)
        Label("시연 가족에서 고르기")
        RowGap {
            demoFamily.forEach { (gid, n, info) ->
                SmallBtn(n, { id = gid; name = n; relation = info.substringBefore(" ·"); lives = info.substringAfter("· ") }, Modifier.weight(1f), primary = id == gid)
            }
        }
    }
}

/** 08 환영 */
@Composable
fun WelcomeScreen(onNext: () -> Unit) {
    Page(bottom = { Btn("시작하기", onNext) }) {
        Spacer(Modifier.height(220.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(66.dp).clip(CircleShape).background(C.Blue), contentAlignment = Alignment.Center) { Text("✓", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(8.dp))
            H("${Session.myName} 님, 환영해요!", 25)
            P("이제 어머니와 형제를 연결해 볼게요.", 16)
        }
    }
}

/** 09 서비스 소개 */
@Composable
fun IntroScreen(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Column(Modifier.fillMaxWidth().background(Beige).systemBarsPadding().padding(20.dp)) {
            Spacer(Modifier.height(40.dp))
            Title("AI 에이전트가\n우리 가족의 결정을\n도와드려요")
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().height(100.dp).background(Color(0x66FFFFFF)), contentAlignment = Alignment.Center) { Text("캐릭터 이미지 자리", fontSize = 13.sp, color = Color(0xFF8B6B4A)) }
        }
        Column(Modifier.weight(1f).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            H("이용 가능한 서비스", 19)
            listOf(
                listOf(Triple("🚨", "사고 대응", "응급실·112를 먼저 찾고 할 일을 정리해요"), Triple("👥", "역할 나누기", "형제가 누가 무엇을 할지 함께 정해요")),
                listOf(Triple("🧾", "비용·보험 계산", "걸리는 담보와 실제 부담을 알려 줘요"), Triple("📞", "AI 안부전화", "하루 두 번 안부를 묻고 결과를 알려요")),
            ).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (icon, t, d) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(C.Card).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(icon, fontSize = 24.sp)
                            H(t, 17)
                            P(d)
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp).systemBarsPadding()) { Btn("가족 연결 시작하기", onNext) }
    }
}

/** 10 부모님 정보 */
@Composable
fun OnboardParentScreen(onBack: () -> Unit, onNext: () -> Unit) {
    var name by remember { mutableStateOf("김순자") }
    var year by remember { mutableStateOf("1947") }
    var call by remember { mutableStateOf("어머니") }
    var address by remember { mutableStateOf("서울 중구 [예시 주소]") }
    var phone by remember { mutableStateOf("010-0000-0000") }
    Page("부모님 정보", onBack, bottom = { Btn("다음", onNext) }) {
        Steps(1)
        H("어머니를 알려 주세요", 25)
        RowGap {
            Column(Modifier.weight(2f)) { Label("이름"); Field(name, { name = it }) }
            Column(Modifier.weight(1f)) { Label("태어난 해"); Field(year, { year = digits(it, 4) }, keyboard = KeyboardType.Number) }
        }
        Label("부르는 말")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("어머니", "아버지", "엄마", "아빠").forEach { c ->
                val on = c == call
                Text(c, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (on) C.GreenInk else C.ChipInk,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) C.GreenBg else C.ChipBg).clickable { call = c }.padding(horizontal = 14.dp, vertical = 9.dp))
            }
        }
        Label("집 주소")
        Field(address, { address = it })
        P("가까운 응급실·지구대·센터를 찾는 데만 써요", 13)
        Label("어머니 전화번호")
        Field(phone, { phone = it }, keyboard = KeyboardType.Phone)
        P("안부전화를 이 번호로 걸어요. 시연에서는 등록된 시연 가구(김순자 어머님)로 이어져요.", 13)
    }
}

/** 11 건강 정보 */
@Composable
fun OnboardHealthScreen(onBack: () -> Unit, onNext: () -> Unit) {
    var health by remember { mutableStateOf<Health?>(null) }
    var meds by remember { mutableStateOf<List<String>>(emptyList()) }
    var conds by remember { mutableStateOf<List<String>>(emptyList()) }
    var allergies by remember { mutableStateOf<List<String>>(emptyList()) }
    var changed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.health(Session.seniorId) }.onSuccess {
            health = it
            if (!changed) { meds = it.medicines.orEmpty(); conds = it.conditions.orEmpty(); allergies = it.allergies.orEmpty() }
        }
    }
    fun next() {
        if (!changed) { onNext(); return }
        scope.launch {
            val h = health ?: Health(null, null, null, null)
            runCatching { IncidentStore.api.saveHealthByGuardian(Session.seniorId, h.copy(medicines = meds, conditions = conds, allergies = allergies)) }
            onNext()
        }
    }
    Page("건강 정보", onBack, bottom = { Btn("다음", { next() }) }) {
        Steps(2)
        H("사고가 나면 바로 쓸\n어머니 정보를 넣어 주세요", 23)
        MedScan(big = false) { read -> meds = MedOcr.merge(meds, read); changed = true }
        MedListEditor(meds, big = false) { meds = it; changed = true }
        TagSearch("지병", "찾기 (예: 혈압, 당뇨, I10)", conds, Tone.GREEN, big = false,
            search = { IncidentStore.api.findConditions(it) }) { conds = it; changed = true }
        TagSearch("알레르기", "찾기 (예: 페니실린, 계란)", allergies, Tone.RED, big = false,
            search = { IncidentStore.api.findAllergies(it) }) { allergies = it; changed = true }
        Card {
            val h = health
            KeyValue("혈액형", "A형 Rh+"); Divider()
            KeyValue("다니는 병원", h?.hospital ?: "[예시] 성모내과"); Divider()
            KeyValue("장기요양 등급", "없음", C.Gray)
        }
        Card(color = C.BlueBg2) {
            H("다음 단계에서 할 일", 15)
            P("3 · 형제 초대 링크 보내기\n4 · 어머니 폰 연결 → 어머니가 건강·보험·통화 요약 공유를 직접 골라요", 14, C.Sub)
        }
        P("주민번호와 상세 주소는 받지 않아요. 어머니가 동의하기 전에는 가족에게 보이지 않아요.", 13)
    }
}

/** 12 형제 초대 */
@Composable
fun OnboardFamilyScreen(onBack: () -> Unit, onNext: () -> Unit) {
    var copied by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val me = Session.guardianId.value
    Page("형제 초대", onBack, bottom = {
        Btn(if (sent) "초대를 보냈어요 (시연: 실제로는 안 나가요)" else "카카오톡으로 초대 보내기", { sent = true }, bg = Color(0xFFFEE500), fg = C.Ink, fontSize = 16)
        GrayBtn("다음", onNext)
    }) {
        Steps(3)
        H("형제를 초대해요", 25)
        P("사고가 나면 여기 있는 가족에게 같은 내용이 동시에 가요.", 15)
        Card {
            demoFamily.forEach { (id, name, info) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(id, name, 34.dp)
                    Gap(12.dp)
                    Column(Modifier.weight(1f)) { H(name + if (id == me) " (나)" else "", 15); P(info, 13) }
                    if (id == me) Chip("연결", Tone.GREEN) else if (sent) Chip("초대 보냄", Tone.ORANGE) else Chip("수락", Tone.GREEN)
                }
            }
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { P("초대 링크", 13); H("hamkkeieum.app/i/[코드]", 15) }
                Text(if (copied) "복사됨" else "복사", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.ChipInk,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(C.ChipBg).clickable { copied = true }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
    }
}

/** 13 어머니 폰 연결 */
@Composable
fun OnboardConnectScreen(onBack: () -> Unit, onDone: () -> Unit) {
    var sent by remember { mutableStateOf(false) }
    Page("어머니 폰 연결", onBack, bottom = {
        Btn(if (sent) "보냈어요 (시연: 실제 문자는 안 나가요)" else "어머니께 문자로 보내기", { sent = true })
        GrayBtn("홈으로", onDone)
    }) {
        Steps(4)
        H("어머니 폰에서\n이 숫자를 넣어 주세요", 25)
        Card(pad = 24.dp) {
            Text("가족 코드 · 24시간 동안 쓸 수 있어요", fontSize = 14.sp, color = C.Gray, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text("482 917", fontSize = 42.sp, fontWeight = FontWeight.Bold, color = C.Blue, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), letterSpacing = 6.sp)
        }
        Card {
            listOf("1 · 어머니 폰에 함께이음 설치" to ("완료" to Tone.GREEN), "2 · '부모님이에요' 고르고 숫자 입력" to ("기다리는 중" to Tone.ORANGE),
                "3 · 알려 줄 항목 고르기 (동의)" to ("다음" to Tone.GRAY), "4 · 보험 등록" to ("다음" to Tone.GRAY)).forEachIndexed { i, (t, c) ->
                if (i > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f))
                    Chip(c.first, c.second)
                }
            }
        }
        P("어머니 곁에서 같이 하면 가장 쉬워요. 동의 항목은 어머니만 고를 수 있어요.", 14)
    }
}

/** 14 가족 코드 입력 (부모님) */
@Composable
fun ParentCodeScreen(onNext: () -> Unit) {
    var code by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(C.Bg).systemBarsPadding().padding(20.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("자녀가 보낸\n숫자 6개를 눌러 주세요", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 39.sp)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(6) { i ->
                val shape = RoundedCornerShape(12.dp)
                Box(Modifier.weight(1f).height(62.dp).clip(shape).border(if (i == code.length) 2.dp else 1.dp, if (i == code.length) C.Blue else C.Line, shape), contentAlignment = Alignment.Center) {
                    Text(code.getOrNull(i)?.toString() ?: "", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        P("문자로 받은 숫자예요. 모르면 자녀에게 전화해 주세요.\n(시연용: 아무 숫자 6개를 눌러도 돼요)", 16)
        Spacer(Modifier.weight(1f))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("지우기", "0", "확인")).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { k ->
                    Box(Modifier.weight(1f).height(66.dp).clickable {
                        when (k) {
                            "지우기" -> code = code.dropLast(1)
                            "확인" -> if (code.length == 6) onNext()
                            else -> if (code.length < 6) code += k
                        }
                    }, contentAlignment = Alignment.Center) {
                        Text(k, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (k == "확인" && code.length < 6) C.Dim else C.Ink)
                    }
                }
            }
        }
    }
}

/** 15 가족 확인 (부모님) */
@Composable
fun ParentConfirmScreen(onYes: () -> Unit, onNo: () -> Unit) {
    Page(bottom = { Btn("네, 맞아요", onYes, height = 62.dp, fontSize = 20); GrayBtn("아니에요", onNo) }) {
        Spacer(Modifier.height(24.dp))
        Text("우리 가족이 맞나요?", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 39.sp, maxLines = 1, softWrap = false)
        Card {
            demoFamily.forEachIndexed { i, (id, name, info) ->
                if (i > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(id, name, 34.dp)
                    Gap(14.dp)
                    Text(name, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                    Text(info.substringBefore(" ·"), fontSize = 16.sp, color = C.Gray)
                }
            }
        }
        P("맞으면 이 세 사람에게만 어머님 소식이 가요.", 16)
    }
}

/** 17 약과 지병 (부모님): 약 봉투 사진(카메라·갤러리·파일)으로 약 이름을 채우고, 지병·알레르기는 찾아서 넣고, 고쳐서 저장 */
@Composable
fun ParentHealthScreen(onNext: () -> Unit) {
    var health by remember { mutableStateOf<Health?>(null) }
    var meds by remember { mutableStateOf<List<String>>(emptyList()) }
    var conds by remember { mutableStateOf<List<String>>(emptyList()) }
    var allergies by remember { mutableStateOf<List<String>>(emptyList()) }
    var changed by remember { mutableStateOf(false) }
    var off by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        runCatching { IncidentStore.api.health(Session.seniorId) }
            .onSuccess {
                health = it
                if (!changed) { meds = it.medicines.orEmpty(); conds = it.conditions.orEmpty(); allergies = it.allergies.orEmpty() }
            }
            .onFailure { off = true }
    }
    fun next() {
        if (!changed || off) { onNext(); return }
        saving = true
        scope.launch {
            val h = health ?: Health(null, null, null, null)
            runCatching { IncidentStore.api.saveHealth(Session.seniorId, h.copy(medicines = meds, conditions = conds, allergies = allergies)) }
            saving = false
            onNext()
        }
    }
    Page(bottom = { Btn(if (saving) "저장 중..." else "다음", { if (!saving) next() }, height = 62.dp, fontSize = 20) }) {
        Spacer(Modifier.height(24.dp))
        Text("드시는 약을\n알려 주세요", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 39.sp)
        if (off) {
            Card(color = C.ChipBg) { P("'약·지병' 공유를 꺼 두셨어요. 넘어가셔도 돼요.", 17, C.Sub) }
        } else {
            MedScan(big = true) { read -> meds = MedOcr.merge(meds, read); changed = true }
            MedListEditor(meds, big = true) { meds = it; changed = true }
            TagSearch("앓고 계신 병", "찾기 (예: 혈압, 당뇨, 관절)", conds, Tone.GREEN, big = true,
                search = { IncidentStore.api.findConditions(it) }) { conds = it; changed = true }
            TagSearch("알레르기", "찾기 (예: 페니실린, 계란)", allergies, Tone.RED, big = true,
                search = { IncidentStore.api.findAllergies(it) }) { allergies = it; changed = true }
            P("자녀가 대신 넣어도 돼요. 이 정보는 119와 병원에만 전해요.", 16)
        }
    }
}

/** 18 보험 등록 (부모님): 보장내용 캡처를 고르면 서버가 Gemini 로 읽어 담보를 등록한다. 시연용 보험 넣기도 남겨 둔다 */
@Composable
fun ParentInsuranceScreen(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var policies by remember { mutableStateOf<List<Policy>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.insurance(Session.seniorId) }.onSuccess { policies = it } }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        reading = true; message = null
        scope.launch {
            runCatching {
                val parts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    uris.mapIndexed { i, uri ->
                        val mime = context.contentResolver.getType(uri) ?: "image/png"
                        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                        okhttp3.MultipartBody.Part.createFormData("images", "capture$i", okhttp3.RequestBody.create(okhttp3.MediaType.parse(mime), bytes))
                    }
                }
                IncidentStore.api.uploadInsurance(Session.seniorId, parts)
            }.onSuccess { policies = it }.onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
            reading = false
        }
    }
    Page(bottom = { Btn("다 됐어요", onDone, height = 62.dp, fontSize = 20) }) {
        Spacer(Modifier.height(16.dp))
        P("마지막 단계", 15)
        Text("보험을 한 번만\n올려 두세요", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 39.sp)
        Card {
            P("보험 앱에서 보장내용 화면을 열고 길게 캡처(스크롤 캡처)해 주세요.", 16, C.Sub)
            Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, C.Dim, RoundedCornerShape(14.dp)).clickable(enabled = !reading) {
                picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (reading) { H("AI가 캡처를 읽는 중이에요…", 17, C.Blue); P("30초쯤 걸려요", 14) }
                    else { Text("↑", fontSize = 22.sp, color = C.Sub); H("캡처 올리기", 17, C.Sub) }
                }
            }
            if (message != null) P(message!!, 15, C.RedInk)
            Text("시연용 보험 넣기", fontSize = 14.sp, color = C.Gray, modifier = Modifier.clickable(enabled = !reading) {
                scope.launch {
                    runCatching { IncidentStore.api.demoInsurance(Session.seniorId) }.onSuccess { policies = it; message = null }
                        .onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
                }
            }.padding(vertical = 4.dp))
        }
        if (policies.isNotEmpty()) Card(color = C.Bg, border = C.Blue) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("보험 ${policies.size}개, 담보 ${policies.sumOf { it.coverageCount }}개를 읽었어요", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                Chip("완료", Tone.GREEN)
            }
            policies.forEach { p ->
                Divider()
                KeyValue(p.product.replace("무배당 ", "") .let { if (it.length > 26) it.take(26) + "…" else it },
                    if (p.kind == "SILSON") "${p.silsonGeneration ?: ""}세대 실손" else "담보 ${p.coverageCount}개", C.Gray)
            }
            P("사고가 나면 이 중 해당하는 담보만 골라 보여 드려요.", 15)
        }
        Card(color = C.ChipBg) { P("이름·주민번호·증권번호는 저장하지 않고, 캡처 사진도 서버에 남기지 않아요.", 15, C.Sub) }
    }
}
