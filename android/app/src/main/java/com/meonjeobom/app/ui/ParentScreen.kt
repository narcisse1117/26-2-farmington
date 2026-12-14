package com.meonjeobom.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Api
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 부모 화면: 신고 버튼 하나.
 * 누르면 5초 취소 시간 → 서버에 신고 전송 + 전화 앱에 119 띄움(ACTION_DIAL, 자동 발신 아님)
 */
@Composable
fun ParentScreen(seniorId: Long = 1L) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var countdown by remember { mutableIntStateOf(-1) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        } else if (countdown == 0) {
            countdown = -1
            scope.launch {
                message = runCatching { Api.service.sos(seniorId); "신고를 보냈어요" }
                    .getOrElse { "서버 연결 실패 (TODO: 재전송)" }
            }
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:119")))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (countdown > 0) {
            Text("${countdown}초 뒤 신고해요", fontSize = 28.sp)
            Spacer(Modifier.height(24.dp))
            Button(onClick = { countdown = -1 }, modifier = Modifier.fillMaxWidth().height(96.dp)) {
                Text("취소", fontSize = 30.sp)
            }
        } else {
            Button(
                onClick = { countdown = 5 },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE2544A)),
                modifier = Modifier.fillMaxWidth().aspectRatio(1f)
            ) {
                Text("도와주세요", fontSize = 40.sp)
            }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(message, fontSize = 20.sp)
            }
        }
    }
}
