package com.meonjeobom.app.ui.v2

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 약 봉투 사진에서 약 이름을 읽는다.
 * 글자 읽기(OCR)는 폰 안에서만 한다 (ML Kit 한국어, 모델이 앱에 들어 있음). 사진은 서버나 외부 AI로 보내지 않는다.
 * 약 봉투에는 이름·약국·처방 정보가 있어서, 서버에는 골라낸 약 이름만 보낸다.
 */
object MedOcr {

    /** 사진 → 글자 전체 (줄 단위) */
    suspend fun readText(context: Context, uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri) // 사진 회전(EXIF)도 맞춰 준다
        val recognizer = TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
        val result = try {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
        } finally {
            recognizer.close()
        }
        return rows(result)
    }

    /**
     * 약 봉투는 표라서 OCR이 '약품명' 칸과 '용량'·'복용' 칸을 따로 읽는다.
     * 줄마다 위치(세로 가운데)를 보고 같은 높이의 조각을 왼쪽부터 이어 붙여 한 행으로 만든다.
     */
    private fun rows(result: com.google.mlkit.vision.text.Text): String {
        val pieces = result.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { Triple(it.centerY(), it.left, l) } }
        if (pieces.isEmpty()) return result.text
        val sorted = pieces.sortedBy { it.first }
        val out = mutableListOf<MutableList<Triple<Int, Int, com.google.mlkit.vision.text.Text.Line>>>()
        for (p in sorted) {
            val h = p.third.boundingBox?.height() ?: 0
            val row = out.lastOrNull()
            if (row != null && kotlin.math.abs(row.first().first - p.first) < h * 0.6) row += p else out += mutableListOf(p)
        }
        return out.joinToString("\n") { r -> r.sortedBy { it.second }.joinToString("  ") { it.third.text } }
    }

    // 약 이름 끝말 (긴 것부터). 예: 아모디핀정, 오메프라졸캡슐, 타이레놀8시간이알서방정
    private const val SUFFIX = "(?:필름코팅정|서방정|장용정|츄어블정|구강붕해정|연질캡슐|경질캡슐|캡슐|시럽|현탁액|과립|정)"
    private val DOSE = Regex("(\\d+(?:[.,]\\d+)?)\\s*(mg|mcg|μg|ug|g|ml|mL|밀리그램|밀리그람)", RegexOption.IGNORE_CASE)
    private val KOREAN_NAME = Regex("([가-힣A-Za-z][가-힣A-Za-z0-9\\-]{0,24}?$SUFFIX)(?![가-힣])")
    private val LATIN_NAME = Regex("\\b([A-Za-z][A-Za-z\\-]{3,}(?:\\s?(?:Tab|Cap|Tablet|Capsule)s?\\.?)?)\\s*\\d+(?:[.,]\\d+)?\\s*(?:mg|mcg|g|ml)", RegexOption.IGNORE_CASE)

    // '정'으로 끝나지만 약이 아닌 낱말
    private val NOT_DRUG = setOf(
        "일정", "결정", "조정", "측정", "가정", "지정", "약정", "규정", "인정", "확정", "예정", "선정", "변경정", "수정", "개정", "설정",
        "안정", "진정", "열정", "정정", "공정", "적정", "추정", "판정", "검정", "과정", "사정", "감정", "표정", "걱정",
    )
    private val TIMES = listOf("아침", "점심", "저녁", "자기 전", "취침 전", "취침전", "자기전")

    /** 약 이름의 뼈대: 제형 끝말(정·서방정·캡슐…)을 떼고 비교한다. 아모디핀 = 아모디핀정 */
    private fun base(line: String): String = line.substringBefore(" ").replace(Regex("$SUFFIX$"), "")

    /** 있던 목록에 새로 읽은 약을 합친다. 같은 약이면 새로 읽은 줄(용량·시간이 더 정확)로 바꾼다 */
    fun merge(old: List<String>, read: List<String>): List<String> {
        val out = old.toMutableList()
        for (r in read) {
            val i = out.indexOfFirst { base(it) == base(r) }
            if (i >= 0) out[i] = r else out += r
        }
        return out
    }

    /**
     * 읽은 글자 → ["아모디핀정 5mg 아침", ...]
     * 같은 줄에 용량·복용 시간이 있으면 붙인다. 중복은 하나로.
     */
    fun parse(text: String): List<String> {
        val out = LinkedHashMap<String, String>() // 이름 → 한 줄
        for (raw in text.lines()) {
            val line = raw.replace("㎎", "mg").replace("㎖", "ml").trim()
            if (line.isEmpty()) continue
            val names = KOREAN_NAME.findAll(line).map { it.groupValues[1] }
                .filter { it.length >= 3 && it !in NOT_DRUG && NOT_DRUG.none { w -> it.endsWith(w) && it.length <= w.length + 1 } }
                .toMutableList()
            if (names.isEmpty()) LATIN_NAME.findAll(line).forEach { names += it.groupValues[1].trim() }
            if (names.isEmpty()) continue

            val dose = DOSE.find(line)?.let { "${it.groupValues[1].replace(',', '.')}${it.groupValues[2].lowercase().let { u -> if (u.startsWith("밀리")) "mg" else u }}" }
            val times = TIMES.filter { line.contains(it) }.map { if (it.startsWith("취침") || it.startsWith("자기")) "자기 전" else it }.distinct()

            for (n in names) {
                // 이름 안에 용량이 붙어 읽힌 경우(아모디핀정5mg)는 이름만 남긴다
                val name = n.replace(DOSE, "").trim()
                if (name.length < 2 || out.containsKey(name)) continue
                // 한 줄에 약이 여럿이면 용량은 첫 약에만 확실하다
                val d = if (names.size == 1) dose else null
                out[name] = listOfNotNull(name, d, times.joinToString("·").ifBlank { null }).joinToString(" ")
            }
        }
        return out.values.toList()
    }
}
