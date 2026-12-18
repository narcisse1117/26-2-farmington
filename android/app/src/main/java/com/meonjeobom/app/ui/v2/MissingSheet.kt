package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.MissingSheet
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.errorMessage
import com.meonjeobom.app.data.body
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch

/**
 * 실종 '찾는 중'의 112 신고 정보 한 장 (계획서 표 8 ④ 행정).
 * 경찰 시스템에 직접 넣는 길은 없어서, 112에 불러 줄 내용을 한 장으로 모으고 빈칸(오늘 옷차림 등)만 가족이 채운다.
 * 실제 신고·문자는 앱이 보내지 않는다: 112 전화는 다이얼만 열고, 문자 내용은 복사만 한다.
 */
@Composable
fun MissingSheetCard(inc: Incident) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var sheet by remember(inc.incidentId) { mutableStateOf<MissingSheet?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    // 기록이 늘면(경보 확인·가족이 칸 채움) 다시 읽는다
    LaunchedEffect(inc.incidentId, inc.timeline.size) {
        runCatching { IncidentStore.api.missingSheet(inc.incidentId, Session.guardianId.value) }
            .onSuccess { sheet = it; error = null }.onFailure { error = errorMessage(it) }
    }
    fun save(vararg pairs: Pair<String, Any?>) {
        scope.launch {
            runCatching { IncidentStore.api.saveMissingSheet(inc.incidentId, body("guardianId" to Session.guardianId.value, *pairs)) }
                .onSuccess { sheet = it; error = null; IncidentStore.refresh() }.onFailure { error = errorMessage(it) }
        }
    }
    val s = sheet ?: return
    if (s.amber.issued) Card(color = C.RedBg) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("실종경보 확인", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.RedInk, modifier = Modifier.weight(1f))
            Chip(s.amber.at?.let { hhmm(it) } ?: "방금", Tone.RED)
        }
        P(s.amber.text, 14, C.RedInk)
        SmallBtn("112 전화로 확인", { dial(context, "112") }, Modifier.fillMaxWidth())
    }
    Card(color = C.BlueBg2, border = C.BlueLine) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("지금 할 일 · 112 신고", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("112 신고 정보 한 장", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            if (s.blanks == 0) Chip("준비 끝", Tone.GREEN) else Chip("빈칸 ${s.blanks}개", Tone.ORANGE)
        }
        P(s.note, 13)
        // 다 펼치면 12줄이라 마지막 위치·찾았어요 버튼이 두세 화면 아래로 밀림 → 빈칸과 고치는 줄만
        var all by remember(inc.incidentId) { mutableStateOf(false) }
        s.lines.filter { all || it.blank || (editing != null && it.key == editing) }.forEach { l ->
            Divider()
            val editable = l.key != null
            val open = editable && editing == l.key
            Column(Modifier.fillMaxWidth().then(if (editable && !open) Modifier.clickable { editing = l.key; draft = l.value ?: "" } else Modifier)
                .padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.label, fontSize = 13.sp, color = C.Gray, modifier = Modifier.weight(1f))
                    if (editable && !open) Text(if (l.blank) "적기 ›" else "고치기 ›", fontSize = 13.sp, color = C.Blue)
                }
                if (open) {
                    OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        placeholder = { Text(hint(l.key), color = C.Dim) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallBtn("저장", { save(l.key!! to draft.trim()); editing = null }, Modifier.weight(1f))
                        SmallBtn("취소", { editing = null }, Modifier.weight(1f), primary = false)
                    }
                } else Text(l.value ?: "적어 주세요", fontSize = 15.sp, fontWeight = if (l.blank) FontWeight.Normal else FontWeight.Bold,
                    color = if (l.blank) C.OrangeInk else C.Ink, lineHeight = 21.sp)
            }
        }
        Divider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("지문 등 사전등록", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                P(s.fingerprintNote, 13)
            }
            SmallBtn(if (s.fingerprint) "돼 있어요" else "안 돼 있어요", { save("fingerprint" to !s.fingerprint) }, primary = s.fingerprint)
        }
        if (!all) Text("전체 ${s.lines.size}줄 보기 ›", fontSize = 14.sp, color = C.Blue, modifier = Modifier.press { all = true }.padding(vertical = 6.dp))
        // 112 전화는 아래 고정 줄에 늘 있으니 여기선 복사만
        Btn(if (copied) "복사했어요" else "신고 내용 복사 (문자 신고용)", { clipboard.setText(AnnotatedString(s.sms)); copied = true },
            bg = C.Bg, fg = C.Blue, border = C.BlueLine, height = 48.dp, fontSize = 16)
        P("문자 신고는 복사한 내용을 112에 직접 보내요 · 앱이 대신 보내지 않아요 (시연에서는 보내지 마세요)", 12, C.Dim)
        if (!s.amber.issued) P(s.amber.text, 12, C.Dim)
        error?.let { P(it, 13, C.RedInk) }
    }
}

private fun hint(key: String?) = when (key) {
    "clothes" -> "예: 회색 패딩, 검은 바지, 흰 운동화"
    "height" -> "예: 155cm 정도 · 마른 편"
    "features" -> "예: 짧은 흰머리 · 지팡이 · 안경"
    "places" -> "예: 중앙시장 · 공원 산책로 · 경로당"
    else -> ""
}
