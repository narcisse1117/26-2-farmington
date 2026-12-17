package com.meonjeobom.app.ui.v2

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/**
 * 한국어 어절 단위 줄바꿈.
 * 안드로이드는 한글을 글자마다 끊을 수 있어서 "아스/피린", "있어/요"처럼 어절 중간에서 줄이 바뀐다.
 * 어절 안 글자 사이에 보이지 않는 '붙임 문자'(U+2060 WORD JOINER)를 넣어 띄어쓰기에서만 줄이 바뀌게 한다.
 * 버전(API)과 상관없이 같은 결과. 한 어절이 한 줄보다 길면 안드로이드가 알아서 그 어절을 끊는다.
 */
private val PAREN = Regex("""\([^()\n]{1,10}\)""")
private val CAN = Regex("""(\S) (수|줄) (있|없)""")
private val MONTH_DAY = Regex("""(\d+월) (\d+일)""")

fun ko(raw: String): String {
    if (raw.length < 2) return raw
    // 구분점 '·'이 줄 맨 앞으로 가지 않게 앞 단어에 붙임 (줄바꿈 안 되는 공백)
    // 줄 끝의 짧은 어절("있어요", "와요")이 혼자 다음 줄로 가지 않게 앞 어절에 붙임
    val text = raw.replace(" · ", "\u00A0· ")
        .replace(PAREN) { it.value.replace(' ', '\u00A0') }   // (퇴원 전) 한 덩어리
        .replace(MONTH_DAY, "$1\u00A0$2")                       // 12월 22일
        .replace(CAN, "$1\u00A0$2\u00A0$3")                    // 바꿀 수 있어요
        .replace("할 일", "할\u00A0일").replace("아직 안 ", "아직\u00A0안\u00A0")
        .split('\n').joinToString("\n") { line ->
        val sp = line.lastIndexOf(' ')
        if (sp > 0 && line.count { it == ' ' } >= 2 && line.length - sp - 1 in 1..4) line.substring(0, sp) + '\u00A0' + line.substring(sp + 1) else line
    }
    val sb = StringBuilder(text.length * 2)
    for (i in text.indices) {
        val c = text[i]
        if (i > 0) {
            val p = text[i - 1]
            if (!p.isWhitespace() && !c.isWhitespace() && (isHangul(p) || isHangul(c)) && p != '/' && c != '/') sb.append('\u2060')
        }
        sb.append(c)
    }
    return sb.toString()
}

private fun isHangul(c: Char) = c in '\uAC00'..'\uD7A3' || c in '\u3131'..'\u318E'

/** material3 Text 와 같은 모양. 글자만 ko() 를 거친다 (이 패키지의 모든 화면이 이 Text 를 쓴다) */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) = androidx.compose.material3.Text(
    ko(text), modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration, textAlign,
    lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style,
)
