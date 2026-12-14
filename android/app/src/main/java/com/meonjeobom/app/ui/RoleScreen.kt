package com.meonjeobom.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 첫 화면: 부모 / 자녀 선택 */
@Composable
fun RoleScreen(onParent: () -> Unit, onGuardian: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("먼저봄", fontSize = 36.sp)
        Spacer(Modifier.height(48.dp))
        Button(onClick = onParent, modifier = Modifier.fillMaxWidth().height(80.dp)) {
            Text("부모님이에요", fontSize = 24.sp)
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onGuardian, modifier = Modifier.fillMaxWidth().height(80.dp)) {
            Text("자녀예요", fontSize = 24.sp)
        }
    }
}
