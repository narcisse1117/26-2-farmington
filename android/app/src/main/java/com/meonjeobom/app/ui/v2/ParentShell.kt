package com.meonjeobom.app.ui.v2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meonjeobom.app.ui.theme.C

private val parentTabs = listOf("홈", "말벗 봄이", "사고 현황", "오늘 할 일", "설정")
private val parentIcons = listOf(Icons.Outlined.Home, Icons.Outlined.Face, Icons.Outlined.Warning, Icons.Outlined.DateRange, Icons.Outlined.Settings)

/** 부모님 앱 뼈대: 아래 메뉴 5개 (홈 · 말벗 봄이 · 사고 현황 · 오늘 할 일 · 설정). 글씨는 자녀 앱보다 크게 */
@Composable
fun ParentShell(startTab: Int = 0, onSos: () -> Unit, onMedical: () -> Unit, onLogout: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    LocationReporter() // 위치 공유를 켰을 때만, 앱이 켜져 있는 동안 위치를 보낸다
    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding()) {
        // 안쪽 화면들이 상태바·내비게이션 여백을 또 넣지 않게 여기서 써 버린다
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.systemBars)) {
            when (tab) {
                0 -> ParentHomeScreen(onSos = onSos, onMedical = onMedical, onStatus = { tab = 2 }, onToday = { tab = 3 })
                1 -> ParentBuddyScreen(onBack = { tab = 0 })
                2 -> ParentStatusScreen(onBack = null)
                3 -> ParentTodayTab(onSos = onSos)
                else -> ParentSettingsTab(onLogout)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 6.dp)) {
            parentTabs.forEachIndexed { i, label ->
                val color = if (tab == i) C.Blue else C.Gray
                Column(Modifier.weight(1f).clickable { tab = i }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(parentIcons[i], contentDescription = null, tint = color, modifier = Modifier.size(28.dp))
                    Text(label, fontSize = 13.sp, color = color, fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}
