package com.meonjeobom.app.ui.v2

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.em

/**
 * 누르는 느낌 (Apple 방식): 손가락이 닿는 순간 살짝 줄어들고(0.97) 떼면 스프링으로 돌아온다.
 * 스프링은 감쇠비 1(튀지 않음)·응답 약 0.3초. 물결(ripple) 대신 눌림 자체가 피드백. 동작은 손을 뗄 때.
 * 시스템 '애니메이션 줄이기'를 켜면 Compose 가 알아서 짧게 줄인다.
 */
fun Modifier.press(enabled: Boolean = true, scale: Float = 0.97f, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (pressed && enabled) scale else 1f, spring(dampingRatio = 1f, stiffness = 440f), label = "press")
    val a by animateFloatAsState(if (pressed && enabled) .86f else 1f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium), label = "dim")
    this.graphicsLayer { scaleX = k; scaleY = k; alpha = a }.clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

/** 의미 있는 순간에만 손끝 진동 (확정 · 실패). 버튼마다 울리지 않는다 */
@Composable
fun rememberHaptic(): (Boolean) -> Unit {
    val h = LocalHapticFeedback.current
    return remember(h) { { ok: Boolean -> h.performHapticFeedback(if (ok) HapticFeedbackType.Confirm else HapticFeedbackType.Reject) } }
}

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
                        Box(Modifier.offset(x = (-10).dp).size(44.dp).clip(CircleShape).press(scale = .9f, onClick = onBack), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowLeft, "뒤로", tint = C.Ink, modifier = Modifier.size(30.dp))
                        }
                    }
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = C.Ink, letterSpacing = (-0.02).em, modifier = Modifier.offset(x = if (onBack != null) (-10).dp else 0.dp))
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
    if (onClick != null) m = Modifier.fillMaxWidth().press(scale = .985f, onClick = onClick).clip(shape)
    Surface(modifier = m, shape = shape, color = color, border = border?.let { BorderStroke(1.dp, it) }) {
        Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

enum class Tone(val bg: Color, val fg: Color) {
    GREEN(C.GreenBg, C.GreenInk), ORANGE(C.OrangeBg, C.OrangeInk), RED(C.RedBg, C.RedInk), GRAY(C.ChipBg, C.ChipInk), BLUE(C.BlueBg, C.Blue)
}

@Composable
fun Chip(text: String, tone: Tone = Tone.GRAY, size: Int = 13) {
    Text(
        text, fontSize = size.sp, fontWeight = FontWeight.Bold, color = tone.fg,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(tone.bg).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/** 출처 칩: 숫자·판단마다 어디서 온 값인지 */
@Composable
fun SourceChip(label: String) {
    // 회색 카드 안 회색 상자 대신 작은 회색 글씨 한 줄 (출처는 눈에 덜 띄어야 본문이 산다)
    Text(label, fontSize = 13.sp, color = C.Dim, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 2.dp))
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
        modifier = modifier.heightIn(min = height).press(enabled = enabled, onClick = onClick).clip(shape),
        // 꺼진 버튼은 같은 색을 옅게 (회색으로 바꾸면 '나중에 할게요' 같은 보조 버튼과 똑같아 보임)
        shape = shape, color = if (enabled) bg else C.ChipBg, border = border?.let { BorderStroke(1.dp, it) },
    ) {
        // 글자 폭에 맞는 작은 버튼도 양옆에 숨 쉴 틈을 둔다
        Box(Modifier.heightIn(min = height).padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            Text(text, fontSize = fontSize.sp, fontWeight = FontWeight.Bold, color = if (enabled) fg else C.Gray, textAlign = TextAlign.Center)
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
fun H(text: String, size: Int = 16, color: Color = C.Ink) = Text(text, fontSize = size.sp, fontWeight = FontWeight.Bold, color = color,
    lineHeight = (size * (if (size >= 22) 1.32 else 1.4)).sp, letterSpacing = if (size >= 20) (-0.02).em else if (size >= 17) (-0.01).em else 0.sp)

@Composable
fun P(text: String, size: Int = 14, color: Color = C.Gray) = Text(text, fontSize = maxOf(size, 13).sp, color = color, lineHeight = (size * 1.55).sp)

/** 왼쪽 글 · 오른쪽 값 한 줄 */
@Composable
fun KeyValue(key: String, value: String, valueColor: Color = C.Ink, bold: Boolean = false) {
    // 값이 짧으면 한 줄(이름 왼쪽 · 값 오른쪽), 길면 이름 아래에 값을 왼쪽 정렬로 (오른쪽 정렬 여러 줄은 들쭉날쭉)
    if (value.length > 14 || key.length > 8) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(key, fontSize = 14.sp, color = C.Sub, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, fontSize = 16.sp, color = valueColor, fontWeight = FontWeight.Bold)
    } else Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Text(key, fontSize = 15.sp, color = if (bold) C.Ink else C.Gray, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(end = 12.dp))
        Text(value, fontSize = 15.sp, color = valueColor, fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** 불러오는 중: 글자만 덩그러니 두지 않고 작은 원 + 회색 글씨, 가운데 */
@Composable
fun Loading(text: String = "불러오는 중…") =
    Row(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), color = C.Gray, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 15.sp, color = C.Gray)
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


/**
 * 나란히 놓인 탭 (진행·마감 / 신청서 …). 흰 바탕 조각이 손가락이 누른 칸으로 스프링(튀지 않음)으로 미끄러진다.
 * 같은 길로 갔다가 같은 길로 돌아온다 (공간 일관성).
 */
@Composable
fun Segmented(labels: List<String>, sel: Int, onSel: (Int) -> Unit, accent: (Int) -> Color = { C.Ink }, height: Dp = 44.dp) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.ChipBg).padding(4.dp)
    ) {
        val w = maxWidth / labels.size
        val x by androidx.compose.animation.core.animateDpAsState(w * sel, spring(dampingRatio = 1f, stiffness = 520f), label = "seg")
        Box(Modifier.padding(start = x).width(w).height(height).clip(RoundedCornerShape(9.dp)).background(Color.White))
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { n, label ->
                Box(Modifier.weight(1f).height(height).press(scale = .96f) { onSel(n) }, contentAlignment = Alignment.Center) {
                    val c by androidx.compose.animation.animateColorAsState(if (sel == n) accent(n) else C.Gray, label = "segc")
                    Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1)
                }
            }
        }
    }
}
