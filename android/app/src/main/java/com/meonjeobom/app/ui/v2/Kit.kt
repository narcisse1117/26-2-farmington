package com.meonjeobom.app.ui.v2

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.ui.theme.C

/** 화면 틀: 흰 바탕, 위는 '‹ 제목', 가운데는 스크롤, 아래는 고정 버튼 */
@Composable
fun Page(
    title: String? = null,
    onBack: (() -> Unit)? = null,
    sub: String? = null,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(C.Bg).systemBarsPadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        Text("‹", fontSize = 28.sp, color = C.Ink, modifier = Modifier.clickable(onClick = onBack).padding(end = 12.dp, bottom = 4.dp))
                    }
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                }
            }
            if (sub != null) Text(sub, fontSize = 14.sp, color = C.Gray, lineHeight = 21.sp)
            content()
            Spacer(Modifier.height(12.dp))
        }
        if (bottom != null) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { bottom() }
        }
    }
}

@Composable
fun Card(
    color: Color = C.Card,
    border: Color? = null,
    pad: Dp = 18.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    var m = Modifier.fillMaxWidth().clip(shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Surface(modifier = m, shape = shape, color = color, border = border?.let { BorderStroke(1.5.dp, it) }) {
        Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

enum class Tone(val bg: Color, val fg: Color) {
    GREEN(C.GreenBg, C.GreenInk), ORANGE(C.OrangeBg, C.OrangeInk), RED(C.RedBg, C.RedInk), GRAY(C.ChipBg, C.ChipInk), BLUE(C.BlueBg, C.Blue)
}

@Composable
fun Chip(text: String, tone: Tone = Tone.GRAY) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = tone.fg,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(tone.bg).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** 출처 칩: 숫자·판단마다 어디서 온 값인지 */
@Composable
fun SourceChip(label: String) {
    Text(
        label, fontSize = 12.sp, color = C.ChipInk,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(C.ChipBg).padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun Btn(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    bg: Color = C.Blue,
    fg: Color = Color.White,
    border: Color? = null,
    height: Dp = 56.dp,
    fontSize: Int = 17,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier.height(height).clip(shape).clickable(enabled = enabled, onClick = onClick),
        shape = shape, color = if (enabled) bg else C.ChipBg, border = border?.let { BorderStroke(1.5.dp, it) },
    ) {
        // 글자 폭에 맞는 작은 버튼도 양옆에 숨 쉴 틈을 둔다
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, color = if (enabled) fg else C.Dim, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun GrayBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), height: Dp = 56.dp) =
    Btn(text, onClick, modifier, bg = C.ChipBg, fg = C.BtnInk, height = height)

@Composable
fun SmallBtn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true) =
    Btn(text, onClick, modifier, bg = if (primary) C.Blue else C.ChipBg, fg = if (primary) Color.White else C.BtnInk, height = 44.dp, fontSize = 15)

fun avatarColor(id: Long?): Color = when (id) {
    101L -> C.Blue
    102L -> Color(0xFF8B7E6A)
    103L -> Color(0xFF6E8A84)
    else -> C.Dim
}

/** 이름 마지막 글자를 넣은 동그라미 (지·수·서) */
@Composable
fun Avatar(id: Long?, name: String?, size: Dp = 30.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(avatarColor(id)), contentAlignment = Alignment.Center) {
        Text(name?.takeLast(1) ?: "?", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))

@Composable
fun SectionLabel(text: String) = Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Sub, modifier = Modifier.padding(top = 6.dp, start = 2.dp))

@Composable
fun H(text: String, size: Int = 16, color: Color = C.Ink) = Text(text, fontSize = size.sp, fontWeight = FontWeight.Bold, color = color, lineHeight = (size * 1.4).sp)

@Composable
fun P(text: String, size: Int = 14, color: Color = C.Gray) = Text(text, fontSize = size.sp, color = color, lineHeight = (size * 1.55).sp)

/** 왼쪽 글 · 오른쪽 값 한 줄 */
@Composable
fun KeyValue(key: String, value: String, valueColor: Color = C.Ink, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        // 왼쪽 이름은 자기 폭만큼(길면 150dp에서 줄바꿈), 값은 남은 폭에서 오른쪽 정렬로 줄바꿈.
        // (예전엔 값이 길면 이름 칸이 0으로 눌려 글자가 겹쳤다: 복약표 '아침')
        Text(key, fontSize = 15.sp, color = C.Ink, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.widthIn(max = 150.dp).padding(end = 12.dp))
        Text(value, fontSize = 15.sp, color = valueColor, fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
fun RowGap(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = content)

@Composable
fun Gap(w: Dp) = Spacer(Modifier.width(w))

/** 전화 앱을 번호만 채워 연다. 앱이 직접 걸지는 않는다 */
fun dial(context: Context, number: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

fun man(won: Long): String = if (won % 10000 == 0L) "${won / 10000}만원" else "%,d원".format(won)

/** "2026-12-18T21:03:10.123" → "21:03" */
fun hhmm(iso: String?): String = if (iso != null && iso.length >= 16) iso.substring(11, 16) else ""

/** "2026-12-22" → "12월 22일" */
fun monthDay(iso: String?): String {
    if (iso == null || iso.length < 10) return ""
    return "${iso.substring(5, 7).toInt()}월 ${iso.substring(8, 10).toInt()}일"
}
