package com.meonjeobom.app.ui.v2

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.launch
import java.io.File

/**
 * 약 봉투·처방전 사진으로 약 이름 채우기: [사진 찍기] [갤러리] [파일] 세 가지로 사진을 받는다.
 * 읽기는 폰 안에서만 하고(MedOcr), 골라낸 약 목록만 [onRead]로 넘긴다.
 * [big]: 부모님 화면용 큰 버튼·글씨.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedScan(big: Boolean, onRead: (List<String>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    fun read(uri: Uri?) {
        if (uri == null) return
        busy = true; note = null
        scope.launch {
            runCatching { MedOcr.parse(MedOcr.readText(context, uri)) }
                .onSuccess { meds ->
                    note = if (meds.isEmpty()) "약 이름을 찾지 못했어요. 글자가 잘 보이게 다시 찍거나, 아래에 직접 넣어 주세요."
                    else "약 ${meds.size}가지를 읽었어요. 맞는지 확인해 주세요."
                    if (meds.isNotEmpty()) onRead(meds)
                }
                .onFailure { note = "사진을 읽지 못했어요. 다른 사진으로 해 주세요." }
            busy = false
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) read(cameraUri) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { read(it) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { read(it) }

    var sheet by remember { mutableStateOf(false) }

    // 카메라 모양 버튼 하나 → 아래에서 [카메라] [갤러리] [파일] 고르는 시트
    Card(color = C.Bg, border = C.Blue, onClick = { if (!busy) sheet = true }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (big) 56.dp else 46.dp).clip(RoundedCornerShape(16.dp)).background(C.Blue), contentAlignment = Alignment.Center) {
                Text("📷", fontSize = if (big) 26.sp else 21.sp)
            }
            Gap(14.dp)
            Column(Modifier.weight(1f)) {
                H("약 봉투 사진으로 채우기", if (big) 19 else 16)
                P("글자를 읽어서 약 이름을 채워요", if (big) 15 else 13)
            }
            Text("›", fontSize = 26.sp, color = C.Gray)
        }
        if (busy) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = C.Blue)
            Gap(10.dp); P("글자 읽는 중...", if (big) 16 else 14, C.Sub)
        }
        note?.let { P(it, if (big) 16 else 14, if (it.startsWith("약 ")) C.Blue else C.Sub) }
    }

    if (sheet) {
        ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = C.Bg) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
                H("사진 가져오기", if (big) 20 else 18)
                P("사진은 폰 밖으로 보내지 않아요. 읽은 약 이름만 저장해요.", if (big) 15 else 13)
                Spacer(Modifier.height(10.dp))
                SheetItem("📷", "카메라로 찍기", big) {
                    sheet = false
                    newPhotoUri(context).also { cameraUri = it }.let { camera.launch(it) }
                }
                SheetItem("🖼️", "갤러리에서 고르기", big) {
                    sheet = false
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                SheetItem("📁", "파일에서 고르기", big) {
                    sheet = false
                    file.launch(arrayOf("image/*"))
                }
            }
        }
    }
}

@Composable
private fun SheetItem(icon: String, label: String, big: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(if (big) 68.dp else 58.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (big) 46.dp else 40.dp).clip(RoundedCornerShape(12.dp)).background(C.BlueBg), contentAlignment = Alignment.Center) {
            Text(icon, fontSize = if (big) 22.sp else 19.sp)
        }
        Gap(14.dp)
        Text(label, fontSize = if (big) 19.sp else 17.sp, fontWeight = FontWeight.Bold, color = C.Ink)
    }
}

/** 카메라가 찍은 사진을 둘 자리 (앱 캐시, FileProvider로 카메라 앱에 빌려준다) */
private fun newPhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "photos").apply { mkdirs() }
    val f = File(dir, "med_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
}

/**
 * 약 목록 고치기: 한 줄씩 지우기(✕) + 직접 넣기.
 * 줄 모양은 "이름 용량 복용시간" (예: 아모디핀정 5mg 아침).
 */
@Composable
fun MedListEditor(meds: List<String>, big: Boolean, onChange: (List<String>) -> Unit) {
    var adding by remember { mutableStateOf("") }
    Card {
        H(if (meds.isEmpty()) "아직 넣은 약이 없어요" else "드시는 약 ${meds.size}가지", if (big) 18 else 16)
        meds.forEachIndexed { i, m ->
            Divider()
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val name = m.substringBefore(" ")
                val rest = m.substringAfter(" ", "")
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = if (big) 18.sp else 16.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                    if (rest.isNotBlank()) Text(rest, fontSize = if (big) 15.sp else 13.sp, color = C.Gray)
                }
                Text("✕", fontSize = if (big) 20.sp else 17.sp, color = C.Gray,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onChange(meds.toMutableList().also { it.removeAt(i) }) }
                        .padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        Divider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            fun add() { val t = adding.trim(); if (t.isNotEmpty() && t !in meds) onChange(meds + t); adding = "" }
            OutlinedTextField(
                adding, { adding = it }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp),
                placeholder = { Text("직접 넣기 (예: 아스피린 100mg)", color = C.Dim, fontSize = 14.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
            )
            Text("추가", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (adding.isBlank()) C.Dim else C.Blue,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, C.Line, RoundedCornerShape(12.dp))
                    .clickable { add() }.padding(horizontal = 16.dp, vertical = 14.dp))
        }
    }
}
