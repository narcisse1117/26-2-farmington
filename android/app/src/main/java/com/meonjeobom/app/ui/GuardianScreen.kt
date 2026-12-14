package com.meonjeobom.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.data.Api
import com.meonjeobom.app.data.ParentStatus

/** 자녀 화면: 부모 상태 카드 (TODO: 기획 확정 후 항목 추가) */
@Composable
fun GuardianScreen(seniorId: Long = 1L) {
    var status by remember { mutableStateOf<ParentStatus?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(seniorId) {
        runCatching { Api.service.parentStatus(seniorId) }
            .onSuccess { status = it }
            .onFailure { error = "서버 연결 실패" }
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("부모님 상태", fontSize = 26.sp)
        Spacer(Modifier.height(16.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                when {
                    status != null -> {
                        Text(status!!.name, fontSize = 22.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("상태: ${status!!.status}", fontSize = 18.sp)
                        Text("갱신: ${status!!.updatedAt}", fontSize = 14.sp)
                    }
                    error != null -> Text(error!!, fontSize = 18.sp)
                    else -> Text("불러오는 중…", fontSize = 18.sp)
                }
            }
        }
    }
}
