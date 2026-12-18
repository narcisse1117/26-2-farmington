package com.meonjeobom.app.ui.v2

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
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
private fun Close(onClick: () -> Unit) = Text("✕", fontSize = 24.sp, color = C.Ink, modifier = Modifier.press(onClick = onClick).padding(top = 8.dp, bottom = 16.dp, end = 16.dp))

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
private fun Steps(done: Int, total: Int = 5) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i -> Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i < done) C.Blue else C.Line)) }
    }
    Text("$done/$total 단계", fontSize = 13.sp, color = C.Gray)
}

@Composable
private fun Segments(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, C.Line, RoundedCornerShape(14.dp))) {
        options.forEach { o ->
            val on = o == selected
            Box(Modifier.weight(1f).background(if (on) C.BlueBg else C.Bg).press { onSelect(o) }.padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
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
                Text("가족에게 초대받았어요", fontSize = 15.sp, color = C.Sub, textDecoration = TextDecoration.Underline, modifier = Modifier.press(onClick = onInvited).padding(6.dp))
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
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(C.Bg)
                .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("권한을 허용하지 않으면\n사고 알림을 받을 수 없어요", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 33.sp)
            listOf("🔔" to ("알림" to "사고 알림, 안부전화 결과, 마감일 알림"), "📞" to ("전화" to "부모님께 바로 전화, 119 연결"), "📷" to ("사진" to "보험 캡처, 약 봉투 사진 올리기")).forEach { (icon, t) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(C.BlueBg), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(when (icon) { "🔔" -> androidx.compose.material.icons.Icons.Outlined.Notifications; "📞" -> androidx.compose.material.icons.Icons.Outlined.Call; else -> androidx.compose.material.icons.Icons.Outlined.AccountBox }, null, tint = C.Blue, modifier = Modifier.size(22.dp))
                    }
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

/**
 * 01-1 초대 코드: 시작 화면 '가족에게 초대받았어요'에서 바로 온다.
 * 형제는 글자+숫자 6자리 초대 코드, 부모님은 자녀가 알려 준 숫자 6자리. 로그인 뒤 그에 맞는 화면으로 바로 간다
 */
@Composable
fun InviteCodeScreen(onClose: () -> Unit, onNext: () -> Unit) {
    var code by remember { mutableStateOf(Session.inviteCode) }
    val clean = code.uppercase().filter { it.isLetterOrDigit() }.take(6)
    Page(bottom = { Btn("다음", { Session.inviteCode = clean; onNext() }, enabled = clean.length == 6) }) {
        Close(onClose)
        Title("받은 초대 코드를\n넣어 주세요")
        P("가족이 카카오톡이나 문자로 보낸 6자리예요.", 15)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            clean, { code = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp),
            placeholder = { Text("예: K7Q2MX 또는 482917", color = C.Dim) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, color = C.Ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Characters),
        )
        P("형제는 영문·숫자 코드, 부모님은 숫자만 있는 코드예요. 다음에서 휴대폰 번호로 로그인해요.", 13, C.Dim)
    }
}

/** 초대 코드가 숫자만이면 부모님 폰 연결 코드 */
fun invitedParent(): Boolean = Session.inviteCode.length == 6 && Session.inviteCode.all { it.isDigit() }

/** 03 휴대폰 번호. 시연용: 실제 문자는 보내지 않는다 */
@Composable
fun PhoneScreen(onClose: () -> Unit, onNext: () -> Unit) {
    var phone by remember { mutableStateOf(Session.phone) }
    val ok = phone.length >= 10
    Page {
        Close(onClose)
        Title("휴대폰 번호를\n넣어 주세요")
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
        Title("인증번호 6자리를\n넣어 주세요")
        P("인증번호가 안 오면 '다시 받기'를 눌러 주세요.", 15)
        Spacer(Modifier.height(8.dp))
        RowGap {
            Field(Session.phone, {}, "입력한 휴대폰 번호", KeyboardType.Phone, Modifier.weight(1f), enabled = false)
            Btn("다시 받기", { left = 180 }, Modifier.widthIn(min = 120.dp), bg = C.Bg, fg = C.Ink, border = C.Line, fontSize = 15)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(code, { code = digits(it, 6) }, "숫자 6자리", KeyboardType.Number, Modifier.weight(1f))
            Gap(12.dp)
            Text("%02d:%02d".format(left / 60, left % 60), fontSize = 15.sp, color = C.Ink)
        }
        P("시연용: 아무 숫자 6자리를 넣으면 돼요.", 13, C.Dim)
    }
}

/** 05 서비스 이용 동의 */
@Composable
fun TermsScreen(onNext: () -> Unit) {
    val items = listOf("[필수] 만 14세 이상이에요", "[필수] 서비스 이용약관", "[필수] 개인정보 수집 및 이용 동의", "[필수] 사고 알림 받기")
    var checked by remember { mutableStateOf(setOf<Int>()) }
    val all = checked.size == items.size
    Page(bottom = { Btn("다음", onNext, enabled = all) }) {
        Spacer(Modifier.height(48.dp))
        H("서비스 이용 동의", 25)
        Card(onClick = { checked = if (all) setOf() else items.indices.toSet() }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("필수 약관에 모두 동의", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                Check(all)
            }
        }
        items.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().press { checked = if (i in checked) checked - i else checked + i }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t, fontSize = 15.sp, color = C.Ink, modifier = Modifier.weight(1f))
                Check(i in checked)
            }
        }
        P("사고 메모는 Google Gemini가 정리해요. 이름·주민번호는 보내지 않고, AI 학습에도 쓰지 않아요.", 14)
    }
}

@Composable
private fun Check(on: Boolean) {
    Box(Modifier.size(28.dp).clip(CircleShape).background(if (on) C.Blue else C.Bg).border(1.5.dp, if (on) C.Blue else C.Dim, CircleShape), contentAlignment = Alignment.Center) {
        Text("✓", color = if (on) Color.White else C.Dim, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** 07 프로필 입력. 시연 가구의 삼 남매 중 한 명으로 들어간다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeScreen(onNext: () -> Unit) {
    var id by remember { mutableStateOf(Session.guardianId.value) }
    var name by remember { mutableStateOf(demoFamily.first { it.first == id }.second) }
    var relation by remember { mutableStateOf(if (id == 102L) "아들" else "딸") }
    var other by remember { mutableStateOf("") }
    var lives by remember { mutableStateOf(demoFamily.first { it.first == id }.third.substringAfter("· ")) }
    val relations = listOf("딸", "아들", "며느리", "사위", "손주", "조카", "그 밖에")
    Page(bottom = { Btn("다음", { Session.myName = name.ifBlank { "김민지" }; Session.setGuardian(id); onNext() }, enabled = name.isNotBlank() && (relation != "그 밖에" || other.isNotBlank())) }) {
        Spacer(Modifier.height(12.dp))
        H("프로필 입력", 25)
        P("형제가 나를 알아볼 수 있게 넣어 주세요.", 15)
        Label("이름")
        Field(name, { name = it.take(20) })
        Label("부모님과의 관계")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            relations.forEach { r -> ChoiceChip(r, r == relation) { relation = r } }
        }
        if (relation == "그 밖에") Field(other, { other = it.take(10) }, "예: 사촌, 이모, 이웃")
        Label("사는 곳")
        AddressField(lives, regionOnly = true, placeholder = "동네 이름으로 찾기 (예: 마포구)") { lives = it }
        P("형제 중 누가 병원에 가까운지 정할 때 써요. 구까지만 저장해요.", 13)
        Label("시연 가족으로 들어가기")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            demoFamily.forEach { (gid, n, info) ->
                ChoiceChip(n, id == gid) { id = gid; name = n; relation = info.substringBefore(" ·"); lives = info.substringAfter("· ") }
            }
        }
    }
}

/** 고르기 칩 (하나만) */
@Composable
fun ChoiceChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (on) C.Blue else C.ChipInk,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) C.BlueBg else C.ChipBg)
            .border(1.dp, if (on) C.Blue else C.ChipBg, RoundedCornerShape(20.dp)).press(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp))
}

/**
 * 주소 고르기: 글자를 넣으면 서버(카카오 주소 검색)에서 실제 주소를 찾아 목록으로 보여 주고, 골라야 들어간다.
 * regionOnly 면 "서울 마포구"까지만 넣는다. 검색을 못 쓰면(키 없음·연결 안 됨) 적은 그대로 쓴다.
 */
@Composable
fun AddressField(value: String, regionOnly: Boolean, placeholder: String, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<com.meonjeobom.app.data.AddressHit>>(emptyList()) }
    var editing by remember { mutableStateOf(value.isBlank()) }
    var offline by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        if (query.length < 2) { hits = emptyList(); note = null; return@LaunchedEffect }
        delay(350)
        runCatching { IncidentStore.api.findAddress(query) }
            .onSuccess { hits = it; offline = false; note = if (it.isEmpty()) "찾는 주소가 없어요. 동 이름이나 도로명으로 찾아 보세요" else null }
            .onFailure { hits = emptyList(); offline = true; note = "주소 검색을 쓸 수 없어 적은 그대로 넣어요" }
    }
    if (!editing) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, C.Line, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(value, fontSize = 16.sp, color = C.Ink, modifier = Modifier.weight(1f))
            Text("바꾸기", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Blue, modifier = Modifier.press { editing = true; query = "" }.padding(4.dp))
        }
        return
    }
    Field(query, { query = it.take(60) }, placeholder)
    hits.take(6).forEach { h ->
        val shown = if (regionOnly) h.region else h.label
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Card).press { onPick(shown); editing = false; query = ""; hits = emptyList() }
            .padding(horizontal = 14.dp, vertical = 11.dp)) {
            Text(shown, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = C.Ink)
            if (!regionOnly && !h.jibun.isNullOrBlank() && h.jibun != h.label) Text(h.jibun, fontSize = 13.sp, color = C.Gray)
            if (regionOnly) Text(h.label, fontSize = 13.sp, color = C.Gray)
        }
    }
    if (note != null) P(note!!, 13, if (offline) C.Gray else C.Sub)
    if (offline && query.isNotBlank()) Text("'$query'(으)로 넣기", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Blue,
        modifier = Modifier.press { onPick(query.trim()); editing = false }.padding(vertical = 6.dp))
}

/** 08 환영 */
@Composable
fun WelcomeScreen(onNext: () -> Unit) {
    Page(bottom = { Btn("다음", onNext) }) {
        Spacer(Modifier.height(220.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(66.dp).clip(CircleShape).background(C.Blue), contentAlignment = Alignment.Center) { Text("✓", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(8.dp))
            H("${Session.myName} 님, 환영해요!", 25)
            P("이제 어머니와 형제를 연결해 볼게요.", 16)
        }
    }
}

/** 09 서비스 소개: 한 화면에 다 보이게 (작은 폰이면 가운데만 스크롤) */
@Composable
fun IntroScreen(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Column(Modifier.fillMaxWidth().systemBarsPadding().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 8.dp)) {
            Text("에이전트가 정보를 모으고\n결정은 가족이 해요", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = C.Ink, lineHeight = 34.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            H("이용 가능한 서비스", 18)
            listOf(
                listOf(Triple("!", "사고 대응", "응급실을 찾고 할 일을 정리해요"), Triple("P", "역할 나누기", "형제가 누가 무엇을 할지 함께 정해요")),
                listOf(Triple("₩", "비용·보험 계산", "걸리는 담보와 실제 부담을 알려 줘요"), Triple("C", "AI 안부전화", "정한 시간에 안부를 묻고 결과를 알려요")),
            ).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (icon, t, d) ->
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(C.Card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(C.BlueBg), contentAlignment = Alignment.Center) {
                                when (icon) {
                                    "₩" -> Text("₩", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.Blue)
                                    else -> androidx.compose.material3.Icon(when (icon) { "!" -> androidx.compose.material.icons.Icons.Outlined.Warning; "P" -> androidx.compose.material.icons.Icons.Outlined.Person; else -> androidx.compose.material.icons.Icons.Outlined.Call }, null, tint = C.Blue, modifier = Modifier.size(20.dp))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            H(t, 16)
                            P(d, 13)
                        }
                    }
                }
            }
        }
        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) { Btn("가족 연결 시작하기", onNext) }
    }
}

/** 10 부모님 정보 */
@Composable
fun OnboardParentScreen(onBack: () -> Unit, onNext: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var call by remember { mutableStateOf("어머니") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    Page("부모님 정보", onBack, bottom = { Btn("다음", onNext, enabled = name.isNotBlank() && address.isNotBlank()) }) {
        Steps(1)
        H("어머니를 알려 주세요", 25)
        RowGap {
            Column(Modifier.weight(2f)) { Label("이름"); Field(name, { name = it.take(20) }, "예: 김순자") }
            Column(Modifier.weight(1f)) { Label("태어난 해"); Field(year, { year = digits(it, 4) }, "1947", keyboard = KeyboardType.Number) }
        }
        Label("부르는 말")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("어머니", "아버지", "엄마", "아빠").forEach { c -> ChoiceChip(c, c == call) { call = c } }
        }
        Label("집 주소")
        AddressField(address, regionOnly = false, placeholder = "동·도로명·아파트 이름으로 찾기") { address = it }
        P("목록에서 골라야 가까운 응급실·지구대·센터를 정확히 찾아요. 동·호수는 넣지 않아요.", 13)
        Label("어머니 전화번호")
        Field(phone, { phone = digits(it, 11) }, "010-1234-5678", keyboard = KeyboardType.Phone)
        P("AI 안부전화를 이 번호로 걸어요. 시연에서는 등록된 시연 가구(김순자 어머니)로 이어져요.", 13)
    }
}

/** 11 건강 정보: 빈 칸에서 시작한다. 약 봉투·지병·알레르기·혈액형·다니는 병원·장기요양 등급을 자녀가 넣는다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardHealthScreen(onBack: () -> Unit, onNext: () -> Unit, edit: Boolean = false) {
    var meds by remember { mutableStateOf<List<String>>(emptyList()) }
    var conds by remember { mutableStateOf<List<String>>(emptyList()) }
    var allergies by remember { mutableStateOf<List<String>>(emptyList()) }
    var blood by remember { mutableStateOf<String?>(null) }
    var hospital by remember { mutableStateOf("") }
    var grade by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 고치기(어머니 정보에서 열 때)는 저장된 값에서 시작, 처음 가입은 빈 칸에서 시작
    LaunchedEffect(edit) {
        if (edit) runCatching { IncidentStore.api.health(Session.seniorId) }.onSuccess {
            meds = it.medicines.orEmpty(); conds = it.conditions.orEmpty(); allergies = it.allergies.orEmpty()
            blood = it.bloodType; hospital = it.hospital.orEmpty(); grade = it.careGrade
        }
    }
    val empty = !edit && meds.isEmpty() && conds.isEmpty() && allergies.isEmpty() && blood == null && hospital.isBlank() && grade == null
    fun next() {
        if (empty) { onNext(); return }
        saving = true; message = null
        scope.launch {
            runCatching { IncidentStore.api.saveHealthByGuardian(Session.seniorId, Health(meds, conds, allergies, hospital.ifBlank { null }, blood, grade)) }
                .onSuccess { saving = false; onNext() }
                .onFailure { saving = false; message = com.meonjeobom.app.data.errorMessage(it) + " · 나중에 '어머니 정보'에서 넣어도 돼요" }
        }
    }
    Page("건강 정보", onBack, bottom = {
        if (message != null) P(message!!, 14, C.RedInk)
        if (edit || !empty) Btn(if (saving) "저장 중…" else if (edit) "저장" else "다음", { if (!saving) next() })
        if (!edit && empty) GrayBtn("나중에 할게요", onNext)
    }) {
        if (!edit) Steps(2)
        H("사고가 나면 바로 쓸\n어머니 정보를 넣어 주세요", 23)
        MedScan(big = false) { read -> meds = MedOcr.merge(meds, read) }
        MedListEditor(meds, big = false) { meds = it }
        TagSearch("지병", "찾기 (예: 혈압, 당뇨, I10)", conds, Tone.GREEN, big = false,
            search = { IncidentStore.api.findConditions(it) }) { conds = it }
        TagSearch("알레르기", "찾기 (예: 페니실린, 계란)", allergies, Tone.RED, big = false,
            search = { IncidentStore.api.findAllergies(it) }) { allergies = it }
        Label("혈액형")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("A형 Rh+", "B형 Rh+", "O형 Rh+", "AB형 Rh+", "A형 Rh-", "B형 Rh-", "O형 Rh-", "AB형 Rh-", "모름").forEach { b ->
                ChoiceChip(b, blood == b) { blood = if (blood == b) null else b }
            }
        }
        Label("다니는 병원")
        Field(hospital, { hospital = it.take(40) }, "예: 성모내과")
        Label("장기요양 등급")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("없음", "1등급", "2등급", "3등급", "4등급", "5등급", "인지지원등급", "신청 중", "모름").forEach { g ->
                ChoiceChip(g, grade == g) { grade = if (grade == g) null else g }
            }
        }
        P("모르는 칸은 비워 두고 넘어가도 돼요. 주민번호와 상세 주소는 받지 않아요. 어머니가 동의하기 전에는 가족에게 보이지 않아요.", 13)
    }
}

/** 11-1 보험 등록 (자녀): 보장내용 캡처를 올리면 서버가 읽어 담보를 등록한다. 보험은 자녀 쪽에서만 넣는다 */
@Composable
fun OnboardInsuranceScreen(onBack: () -> Unit, onNext: () -> Unit, edit: Boolean = false) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var policies by remember { mutableStateOf<List<Policy>>(emptyList()) } // 이 화면에서 올린 것만 (예시를 미리 보여 주지 않는다)
    var message by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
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
                IncidentStore.api.uploadInsuranceByGuardian(Session.seniorId, parts)
            }.onSuccess { policies = it }.onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
            reading = false
        }
    }
    Page("보험 등록", onBack, bottom = {
        if (edit || policies.isNotEmpty()) Btn(if (edit) "닫기" else "다음", onNext)
        if (!edit && policies.isEmpty()) GrayBtn("나중에 할게요", onNext)
    }) {
        if (!edit) Steps(3)
        H("어머니 보험을\n한 번만 올려 두세요", 23)
        Card {
            P("보험 앱에서 보장내용 화면을 열고 길게 캡처(스크롤 캡처)해 주세요. 여러 장도 돼요.", 15, C.Sub)
            Box(Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, C.Dim, RoundedCornerShape(14.dp)).press(enabled = !reading) {
                picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (reading) { H("AI가 캡처를 읽는 중이에요…", 16, C.Blue); P("30초쯤 걸려요", 13) }
                    else { Text("↑", fontSize = 22.sp, color = C.Sub); H("캡처 올리기", 16, C.Sub) }
                }
            }
            if (message != null) P(message!!, 14, C.RedInk)
            Text("시연용 보험 넣기", fontSize = 15.sp, color = C.Blue, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline, modifier = Modifier.press(enabled = !reading) {
                scope.launch {
                    runCatching { IncidentStore.api.demoInsuranceByGuardian(Session.seniorId) }.onSuccess { policies = it; message = null }
                        .onFailure { message = com.meonjeobom.app.data.errorMessage(it) }
                }
            }.padding(vertical = 12.dp))
        }
        if (policies.isNotEmpty()) Card(color = C.Bg, border = C.Blue) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("보험 ${policies.size}개, 담보 ${policies.sumOf { it.coverageCount }}개를 읽었어요", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                Chip("완료", Tone.GREEN)
            }
            policies.forEach { p ->
                Divider()
                KeyValue(p.product.replace("무배당 ", "").let { if (it.length > 26) it.take(26) + "…" else it },
                    if (p.kind == "SILSON") "${p.silsonGeneration ?: ""}세대 실손" else "담보 ${p.coverageCount}개", C.Gray)
            }
        }
        P("이름·주민번호·증권번호는 저장하지 않고, 캡처 사진도 서버에 남기지 않아요. 어머니가 '보험' 공유를 켜야 올릴 수 있어요.", 13)
    }
}

/** 초대 코드·연결 번호를 카카오톡·문자 등 고르는 앱으로 보낸다 (받는 사람은 그 앱에서 고른다) */
fun shareText(context: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
    context.startActivity(android.content.Intent.createChooser(send, "보낼 앱 고르기").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** 12 형제 초대: 아직 형제 정보는 모른다 → 초대 코드를 보내고, 형제가 들어오면 가족 탭에 보인다 */
@Composable
fun OnboardFamilyScreen(onBack: () -> Unit, onNext: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    val code = Session.familyInvite
    val text = "[함께이음] 어머니 일을 형제가 같이 챙기려고 초대해요.\n앱을 설치하고 '가족에게 초대받았어요'를 눌러 이 코드를 넣어 주세요: $code"
    Page("형제 초대", onBack, bottom = {
        Btn("초대 메시지 보내기", { shareText(context, text) })
        GrayBtn("나중에 할게요", onNext)
    }) {
        Steps(4)
        H("형제를 초대해요", 25)
        P("사고가 나면 가족 모두에게 같은 내용이 동시에 가요. 초대를 받은 형제가 들어오면 '가족' 탭에 보여요.", 15)
        Card(pad = 22.dp) {
            Text("형제 초대 코드", fontSize = 14.sp, color = C.Gray, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(code, fontSize = 36.sp, fontWeight = FontWeight.Bold, color = C.Blue, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), letterSpacing = 5.sp)
            Text(if (copied) "복사했어요" else "코드 복사", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.ChipInk, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.ChipBg)
                    .press { clipboard.setText(androidx.compose.ui.text.AnnotatedString(code)); copied = true }.padding(vertical = 10.dp))
        }
        P("'초대 메시지 보내기'를 누르면 카카오톡·문자 중 보낼 앱과 받을 사람을 고를 수 있어요.", 13)
    }
}

/** 13 어머니 폰 연결: 어머니 폰이 연결됐는지는 여기서 알 수 없으니 순서만 보여 준다 */
@Composable
fun OnboardConnectScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val code = "482917"
    Page("어머니 폰 연결", onBack, bottom = {
        Btn("어머니께 코드 보내기", { shareText(context, "[함께이음] 어머니 폰에 함께이음을 설치하고 '부모님이에요'를 고른 뒤 이 숫자를 넣어 주세요: $code") })
        GrayBtn("다 했어요", onDone)
    }) {
        Steps(5)
        H("어머니 폰에서\n이 숫자를 넣어 주세요", 25)
        Card(pad = 24.dp) {
            Text("어머니 연결 코드\n24시간 동안 쓸 수 있어요", fontSize = 14.sp, color = C.Gray, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(code.chunked(3).joinToString(" "), fontSize = 42.sp, fontWeight = FontWeight.Bold, color = C.Blue, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), letterSpacing = 6.sp)
        }
        Card {
            H("어머니 폰에서 할 일", 16)
            listOf("함께이음 설치", "'부모님이에요' 고르기", "이 숫자 6개 넣기", "자녀에게 알려 줄 것 고르기").forEachIndexed { i, t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(C.BlueBg), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Blue)
                    }
                    Gap(12.dp)
                    Text(t, fontSize = 15.sp, color = C.Ink)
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
                Box(Modifier.weight(1f).height(62.dp).clip(shape).border(if (i == code.length) 2.dp else 1.dp, if (i == code.length) C.Blue else C.Dim, shape), contentAlignment = Alignment.Center) {
                    Text(code.getOrNull(i)?.toString() ?: "", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        P("문자로 받은 숫자예요. 모르면 자녀에게 전화해 주세요.", 16)
        Spacer(Modifier.weight(1f))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("지우기", "0", "확인")).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { k ->
                    Box(Modifier.weight(1f).padding(4.dp).height(66.dp).clip(RoundedCornerShape(14.dp)).background(if (k == "확인" && code.length == 6) C.Blue else C.ChipBg).press {
                        when (k) {
                            "지우기" -> code = code.dropLast(1)
                            "확인" -> if (code.length == 6) onNext()
                            else -> if (code.length < 6) code += k
                        }
                    }, contentAlignment = Alignment.Center) {
                        Text(k, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (k == "확인") (if (code.length == 6) Color.White else C.Dim) else C.Ink)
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
        P("맞으면 이 세 사람에게만 소식이 가요.", 18)
    }
}
