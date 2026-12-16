package com.meonjeobom.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.meonjeobom.app.ui.v2.AlarmScreen
import com.meonjeobom.app.ui.v2.DeadlinesScreen
import com.meonjeobom.app.ui.v2.DecisionScreen
import com.meonjeobom.app.ui.v2.GuardianShell
import com.meonjeobom.app.ui.v2.IncidentNav
import com.meonjeobom.app.ui.v2.MoneyScreen
import com.meonjeobom.app.ui.v2.ParentConsentScreen
import com.meonjeobom.app.ui.v2.ParentHomeScreen
import com.meonjeobom.app.ui.v2.ParentSosScreen
import com.meonjeobom.app.ui.v2.ParentStatusScreen
import com.meonjeobom.app.ui.v2.PreventScreen
import com.meonjeobom.app.ui.v2.ReportDetailScreen
import com.meonjeobom.app.ui.v2.ReportScreen
import com.meonjeobom.app.ui.v2.RoleScreen
import com.meonjeobom.app.ui.v2.RolesScreen
import com.meonjeobom.app.ui.v2.SplitScreen
import com.meonjeobom.app.ui.v2.TimelineScreen

/** 모든 화면 이동은 여기서만 정한다. 화면은 콜백만 받고 Routes를 모른다. */
@Composable
fun AppNav(nav: NavHostController = rememberNavController()) {
    // 화면이 바뀌는 중에 들어온 두 번째 누름은 버린다 (연타로 같은 화면이 두 번 열리는 것을 막는다)
    fun ready() = nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED
    val back: () -> Unit = { if (ready()) nav.popBackStack() }
    fun go(route: String) { if (ready()) nav.navigate(route) }
    fun toStart() { nav.navigate(Routes.ROLE) { popUpTo(nav.graph.id) { inclusive = true } } }
    /** 사고가 열리면 사고 탭으로: 입구 화면들은 기록에서 지운다 */
    fun toIncident() { nav.navigate(Routes.GUARDIAN_INCIDENT) { popUpTo(Routes.ROLE) } }

    val incidentNav = IncidentNav(
        roles = { go(Routes.ROLES) }, decision = { go(Routes.DECISION) }, money = { go(Routes.MONEY) }, split = { go(Routes.SPLIT) },
        deadlines = { go(Routes.DEADLINES) }, prevent = { go(Routes.PREVENT) }, timeline = { go(Routes.TIMELINE) }, report = { go(Routes.REPORT) },
    )

    NavHost(navController = nav, startDestination = Routes.ROLE) {
        composable(Routes.ROLE) { RoleScreen(onGuardian = { go(Routes.GUARDIAN) }, onParent = { go(Routes.PARENT_CONSENT) }) }

        // 부모님
        composable(Routes.PARENT_CONSENT) { ParentConsentScreen(onDone = { go(Routes.PARENT) }) }
        composable(Routes.PARENT) {
            ParentHomeScreen(onSos = { go(Routes.PARENT_SOS) }, onMedical = { go(Routes.PARENT_MEDICAL) }, onStatus = { go(Routes.PARENT_STATUS) })
        }
        composable(Routes.PARENT_SOS) { ParentSosScreen(sent = true, onBack = back, onStatus = { go(Routes.PARENT_STATUS) }) }
        composable(Routes.PARENT_MEDICAL) { ParentSosScreen(sent = false, onBack = back, onStatus = {}) }
        composable(Routes.PARENT_STATUS) { ParentStatusScreen(onBack = back) }

        // 자녀
        composable(Routes.GUARDIAN) { GuardianShell(startTab = 0, nav = incidentNav, onAlarm = { nav.navigate(Routes.ALARM) }, onLogout = { toStart() }) }
        composable(Routes.GUARDIAN_INCIDENT) { GuardianShell(startTab = 1, nav = incidentNav, onAlarm = { nav.navigate(Routes.ALARM) }, onLogout = { toStart() }) }
        composable(Routes.ALARM) { AlarmScreen(onStart = { go(Routes.REPORT) }, onBack = back) }
        composable(Routes.REPORT) {
            ReportScreen(onBack = back, onDetail = { type -> go(Routes.REPORT_DETAIL + "/" + type) }, onOpened = { toIncident() })
        }
        composable(Routes.REPORT_DETAIL + "/{type}") { entry ->
            ReportDetailScreen(type = entry.arguments?.getString("type") ?: "FRACTURE", onBack = back, onOpened = { toIncident() })
        }
        composable(Routes.ROLES) { RolesScreen(onBack = back) }
        composable(Routes.DECISION) { DecisionScreen(onBack = back) }
        composable(Routes.MONEY) { MoneyScreen(onBack = back, onSplit = { go(Routes.SPLIT) }) }
        composable(Routes.SPLIT) { SplitScreen(onBack = back) }
        composable(Routes.DEADLINES) { DeadlinesScreen(onBack = back) }
        composable(Routes.PREVENT) { PreventScreen(onBack = back) }
        composable(Routes.TIMELINE) { TimelineScreen(onBack = back) }
    }
}
