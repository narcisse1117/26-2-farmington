package com.meonjeobom.app.ui.v2

import androidx.compose.material.icons.outlined.Search
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.CatalogItem
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.delay

/**
 * 지병·알레르기 고르기: 넣은 것은 칩(✕로 빼기), 아래 칸에 치면 서버 목록에서 찾아 눌러서 넣는다.
 * 목록에 없으면 친 글자 그대로 넣을 수 있다.
 * [search]: 서버 찾기 (지병 → api.findConditions, 알레르기 → api.findAllergies). 실패하면 직접 넣기만 된다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagSearch(
    title: String,
    placeholder: String,
    items: List<String>,
    tone: Tone,
    big: Boolean,
    search: suspend (String) -> List<CatalogItem>,
    onChange: (List<String>) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(q, open) {
        if (!open) return@LaunchedEffect
        delay(200) // 치는 동안 매 글자마다 부르지 않게
        found = runCatching { search(q.trim()) }.getOrDefault(emptyList())
    }

    fun add(name: String) {
        val t = name.trim()
        if (t.isNotEmpty() && t !in items) onChange(items + t)
        q = ""; open = false
    }

    Card {
        H(title, if (big) 18 else 16)
        if (items.isEmpty()) P("아직 없어요", if (big) 15 else 13)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { name ->
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(tone.bg).press { onChange(items - name) }
                        .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, fontSize = if (big) 16.sp else 14.sp, fontWeight = FontWeight.Bold, color = tone.fg)
                    Text("  ✕", fontSize = if (big) 15.sp else 13.sp, color = tone.fg)
                }
            }
        }
        OutlinedTextField(
            q, { q = it; open = true }, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, shape = RoundedCornerShape(14.dp),
            placeholder = { Text(placeholder, color = C.Dim, fontSize = 14.sp) },
            leadingIcon = { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Search, null, tint = C.Gray) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { if (q.isNotBlank()) add(found.firstOrNull()?.name ?: q) }),
        )
        if (open && q.isNotBlank()) {
            Column(Modifier.fillMaxWidth()) {
                found.filter { it.name !in items }.take(6).forEach { it ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).press { add(it.name) }.padding(horizontal = 6.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(it.name, fontSize = if (big) 17.sp else 15.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
                        Text(listOfNotNull(it.code, it.group).joinToString(" · "), fontSize = 13.sp, color = C.Gray)
                    }
                }
                if (found.none { it.name == q.trim() }) {
                    Text("'${q.trim()}' 그대로 넣기", fontSize = if (big) 16.sp else 14.sp, color = C.Blue, fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).press { add(q) }.padding(horizontal = 6.dp, vertical = 12.dp))
                }
            }
        }
    }
}
