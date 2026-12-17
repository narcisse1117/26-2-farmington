package com.meonjeobom.app.ui.v2

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.BuddyView
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.body
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch

/**
 * 26 말벗 봄이 (P07). 부모님이 먼저 말을 건다. 봄이는 AI 안부전화와 같은 기록을 보고 이어서 말한다.
 * 자녀에게는 부모님이 '응, 전해 줘'를 누르신 말만 간다 (넘어졌어·숨이 차 같은 긴급은 바로 알림).
 */
@Composable
fun ParentBuddyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = IncidentStore.api
    var view by remember { mutableStateOf<BuddyView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var toChild by remember { mutableStateOf(false) } // '자녀에게 전할 말'을 쓰는 중
    var draft by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    fun run(call: suspend () -> BuddyView) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { call() }
                .onSuccess { view = it; error = null }
                .onFailure { error = "봄이와 연결이 안 됐어요. 다시 말씀해 주세요" }
            busy = false
        }
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (toChild) run { api.buddyRelay(Session.seniorId, body("text" to t)) } else run { api.buddySay(Session.seniorId, body("text" to t)) }
        toChild = false
        draft = ""
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { send(it) }
        }
    }
    fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (toChild) "자녀에게 전할 말을 하세요" else "봄이에게 말씀하세요")
        runCatching { speech.launch(i) }.onFailure { typing = true } // 음성 인식이 없는 폰이면 글자로
    }

    LaunchedEffect(Unit) { run { api.buddy(Session.seniorId) } }
    val count = view?.messages?.size ?: 0
    LaunchedEffect(count) { if (count > 0) list.animateScrollToItem(count - 1) }

    Column(Modifier.fillMaxSize().background(C.Bg).systemBarsPadding()) {
        // 머리
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", fontSize = 30.sp, color = C.Ink, modifier = Modifier.press(onClick = onBack).padding(end = 14.dp, bottom = 4.dp))
            Box(Modifier.size(48.dp).clip(CircleShape).background(C.BlueBg), contentAlignment = Alignment.Center) {
                Text("봄", color = C.Blue, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.size(12.dp))
            Column {
                Text("말벗 봄이", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                Text("매일 안부전화 드리는 봄이예요", fontSize = 16.sp, color = C.Gray)
            }
        }

        // 대화
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            state = list,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(view?.messages.orEmpty()) { m -> Bubble(m.text, mine = m.who == "PARENT") }
            val v = view
            if (v != null && v.emergency) {
                item {
                    Btn("119 전화", { dial(context, "119") }, bg = C.Red, height = 68.dp, fontSize = 22)
                }
            }
            if (v != null && !v.quick.isNullOrEmpty()) {
                item {
                    // '응, 전해 줘 / 괜찮아' 는 전할지 묻는 버튼, 그 밖(마음 체크 '잘 잤어요' 등)은 그 말로 답한다
                    val relayAsk = v.quick.any { it.startsWith("응") }
                    val buttons: @Composable (String) -> Unit = { q ->
                        val yes = q.startsWith("응")
                        QuickReply(q, primary = yes) {
                            when {
                                yes -> run { api.buddyRelay(Session.seniorId, body()) }
                                relayAsk -> run { api.buddyDecline(Session.seniorId) }
                                else -> send(q)
                            }
                        }
                    }
                    if (v.quick.size <= 2) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { v.quick.forEach { buttons(it) } }
                    else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { v.quick.forEach { buttons(it) } }
                }
            }
            if (busy) item { Text("봄이가 생각하는 중…", fontSize = 17.sp, color = C.Sub) }
        }

        // 아래
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp, top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (error != null) Text(error!!, fontSize = 15.sp, color = C.RedInk)
            if (toChild) Text("자녀에게 전할 말을 해 주세요", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Blue)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Topic("옛날 노래") { send("옛날 노래 불러 줘") }
                Topic("두뇌 체조") { send("두뇌 체조 문제 내 줘") }
            }
            GrayBtn("자녀에게 전할 말 남기기", { toChild = true; if (!typing) listen() }, height = 56.dp)
            if (typing) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f),
                        placeholder = { Text(if (toChild) "자녀에게 전할 말" else "봄이에게 할 말", fontSize = 17.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp),
                    )
                    Btn("보내기", { send(draft) }, modifier = Modifier.widthIn(min = 96.dp), height = 56.dp)
                }
            } else {
                Surface(
                    modifier = Modifier.size(84.dp).clip(CircleShape).press { listen() },
                    shape = CircleShape, color = C.Blue,
                ) {
                    Box(contentAlignment = Alignment.Center) { Text("🎤", fontSize = 34.sp) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (typing) "글자로 쓰는 중 · " else "누르고 말씀하세요 · ", fontSize = 16.sp, color = C.Gray)
                Text(
                    if (typing) "말로 하기" else "글자로 쓰기", fontSize = 17.sp, color = C.Blue,
                    textDecoration = TextDecoration.Underline, modifier = Modifier.press { typing = !typing }.padding(vertical = 14.dp),
                )
            }
            Text("자녀에게는 ‘전해 줘’라고 하신 말만 가요", fontSize = 16.sp, color = C.Sub, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Bubble(text: String, mine: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Text(
            text, fontSize = 19.sp, lineHeight = 28.sp, color = if (mine) Color.White else C.Ink,
            modifier = Modifier.widthIn(max = 300.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = if (mine) 22.dp else 6.dp, bottomEnd = if (mine) 6.dp else 22.dp))
                .background(if (mine) C.Blue else C.ChipBg)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}

@Composable
private fun QuickReply(text: String, primary: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).press(onClick = onClick),
        shape = RoundedCornerShape(26.dp),
        color = if (primary) C.Bg else C.ChipBg,
        border = if (primary) BorderStroke(1.5.dp, C.Blue) else null,
    ) {
        Box(Modifier.padding(horizontal = 22.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (primary) C.Blue else C.ChipInk)
        }
    }
}

@Composable
private fun Topic(text: String, onClick: () -> Unit) {
    Text(
        text, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = C.ChipInk,
        modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(C.ChipBg).press(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 15.dp),
    )
}
