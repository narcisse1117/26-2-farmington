package com.meonjeobom.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.ui.v2.*
import com.meonjeobom.app.ui.v2.AlarmScreen
import com.meonjeobom.app.ui.v2.DeadlinesScreen
import com.meonjeobom.app.ui.v2.DecisionScreen
import com.meonjeobom.app.ui.v2.GuardianShell
import com.meonjeobom.app.ui.v2.ParentBuddyScreen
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
    fun toStart() { Session.signOut(); Session.inviteCode = ""; nav.navigate(Routes.START) { popUpTo(nav.graph.id) { inclusive = true } } }
    /** 가입이 끝나면 홈으로: 가입 화면들은 기록에서 지운다 */
    fun home(role: String, route: String) { Session.signIn(role); nav.navigate(route) { popUpTo(nav.graph.id) { inclusive = true } } }
    /** 사고가 열리면 사고 탭으로: 입구 화면들은 기록에서 지운다 */
    fun toIncident() { nav.navigate(Routes.GUARDIAN_INCIDENT) { popUpTo(Routes.GUARDIAN) } }

    val incidentNav = IncidentNav(
        roles = { go(Routes.ROLES) }, decision = { go(Routes.DECISION) }, money = { go(Routes.MONEY) }, split = { go(Routes.SPLIT) },
        deadlines = { go(Routes.DEADLINES) }, prevent = { go(Routes.PREVENT) }, timeline = { go(Routes.TIMELINE) }, report = { go(Routes.REPORT) },
        open = { name -> if (name == "prevent") go(Routes.PREVENT) else go(Routes.EXTRA + "/" + name) },
    )

    val start = when (Session.role()) { "guardian" -> Routes.GUARDIAN; "parent" -> Routes.PARENT; else -> Routes.START }

    NavHost(navController = nav, startDestination = start) {
        // 가입 (시연용 로그인)
        composable(Routes.START) { StartScreen(onStart = { Session.inviteCode = ""; go(Routes.PERMISSION) }, onInvited = { go(Routes.INVITE) }) }
        // 초대받은 가족: 코드부터 넣고 로그인 → 형제는 프로필만, 부모님은 가족 확인으로 바로
        composable(Routes.INVITE) { InviteCodeScreen(onClose = back, onNext = { go(Routes.PERMISSION) }) }
        composable(Routes.PERMISSION) { PermissionScreen(onAllow = { go(Routes.PHONE) }) }
        composable(Routes.PHONE) { PhoneScreen(onClose = back, onNext = { go(Routes.CODE) }) }
        composable(Routes.CODE) { CodeScreen(onClose = back, onNext = { go(Routes.TERMS) }) }
        composable(Routes.TERMS) {
            TermsScreen(onNext = { go(if (Session.inviteCode.isBlank()) Routes.ROLE else if (invitedParent()) Routes.PARENT_CONFIRM else Routes.ME) })
        }
        composable(Routes.ROLE) { RoleScreen(onGuardian = { go(Routes.ME) }, onParent = { go(Routes.PARENT_CODE) }) }
        composable(Routes.ME) { MeScreen(onNext = { if (Session.inviteCode.isBlank()) go(Routes.WELCOME) else home("guardian", Routes.GUARDIAN) }) }
        composable(Routes.WELCOME) { WelcomeScreen(onNext = { go(Routes.INTRO) }) }
        composable(Routes.INTRO) { IntroScreen(onNext = { go(Routes.ONBOARD_PARENT) }) }
        composable(Routes.ONBOARD_PARENT) { OnboardParentScreen(onBack = back, onNext = { go(Routes.ONBOARD_HEALTH) }) }
        composable(Routes.ONBOARD_HEALTH) { OnboardHealthScreen(onBack = back, onNext = { go(Routes.ONBOARD_INSURANCE) }) }
        composable(Routes.ONBOARD_INSURANCE) { OnboardInsuranceScreen(onBack = back, onNext = { go(Routes.ONBOARD_FAMILY) }) }
        composable(Routes.ONBOARD_FAMILY) { OnboardFamilyScreen(onBack = back, onNext = { go(Routes.ONBOARD_CONNECT) }) }
        composable(Routes.ONBOARD_CONNECT) { OnboardConnectScreen(onBack = back, onDone = { home("guardian", Routes.GUARDIAN) }) }

        // 부모님
        composable(Routes.PARENT_CODE) { ParentCodeScreen(onNext = { go(Routes.PARENT_CONFIRM) }) }
        composable(Routes.PARENT_CONFIRM) { ParentConfirmScreen(onYes = { go(Routes.PARENT_CONSENT) }, onNo = back) }
        // 약·보험은 자녀 앱에서 넣는다 → 부모님은 동의만 하고 홈으로
        composable(Routes.PARENT_CONSENT) { ParentConsentScreen(onDone = { home("parent", Routes.PARENT) }) }
        composable(Routes.PARENT) {
            ParentShell(onSos = { go(Routes.PARENT_SOS) }, onMedical = { go(Routes.PARENT_MEDICAL) }, onLogout = { toStart() })
        }
        composable(Routes.PARENT_SOS) { ParentSosScreen(sent = true, onBack = back, onStatus = { go(Routes.PARENT_STATUS) }) }
        composable(Routes.PARENT_MEDICAL) { ParentSosScreen(sent = false, onBack = back, onStatus = {}, onLockCard = { go(Routes.PARENT_LOCK) }) }
        composable(Routes.PARENT_STATUS) { ParentStatusScreen(onBack = back) }
        composable(Routes.PARENT_LOCK) { LockCardScreen(onBack = back) }

        // 자녀
        composable(Routes.GUARDIAN) { GuardianShell(startTab = 0, nav = incidentNav, onAlarm = { nav.navigate(Routes.ALARM) }, onLogout = { toStart() }) }
        composable(Routes.GUARDIAN_INCIDENT) { GuardianShell(startTab = 1, nav = incidentNav, onAlarm = { nav.navigate(Routes.ALARM) }, onLogout = { toStart() }) }
        composable(Routes.ALARM) { AlarmScreen(onStart = { toIncident() }, onBack = back) }   // 사고는 이미 열려 있으므로 사고 화면으로
        composable(Routes.REPORT) {
            ReportScreen(onBack = back, onDetail = { type -> go(Routes.REPORT_DETAIL + "/" + type) }, onOpened = { toIncident() })
        }
        composable(Routes.REPORT_DETAIL + "/{type}") { entry ->
            ReportDetailScreen(type = entry.arguments?.getString("type") ?: "FRACTURE", onBack = back, onOpened = { toIncident() })
        }
        composable(Routes.ROLES) { RolesScreen(onBack = back) }
        composable(Routes.DECISION) { DecisionScreen(onBack = back) }
        composable(Routes.MONEY) { MoneyScreen(onBack = back, onSplit = { go(Routes.SPLIT) }, open = incidentNav.open) }
        composable(Routes.SPLIT) { SplitScreen(onBack = back) }
        composable(Routes.DEADLINES) { DeadlinesScreen(onBack = back) }
        composable(Routes.PREVENT) { PreventScreen(onBack = back) }
        composable(Routes.TIMELINE) { TimelineScreen(onBack = back) }
        composable(Routes.EXTRA + "/{name}") { entry ->
            when (entry.arguments?.getString("name")) {
                "calls" -> CallLogScreen(onBack = back)
                "parentInfo" -> ParentInfoScreen(onBack = back, open = { go(Routes.EXTRA + "/" + it) })
                "forms" -> FormsScreen(onBack = back)
                "report" -> IncidentReportScreen(onBack = back)
                "detail" -> IncidentDetailScreen(onBack = back, open = { if (it == "timeline") go(Routes.TIMELINE) else incidentNav.open(it) })
                "agents" -> IncidentDetailScreen(onBack = back, open = { if (it == "timeline") go(Routes.TIMELINE) else incidentNav.open(it) }, initialTab = 2)
                "healthEdit" -> OnboardHealthScreen(onBack = back, onNext = back, edit = true)
                "insuranceEdit" -> OnboardInsuranceScreen(onBack = back, onNext = back, edit = true)
                "alerts" -> AlertsScreen(onBack = back)
                "location" -> ParentMapScreen(onBack = back)
                "fall" -> FallScreen(onBack = back, onConfirmed = { toIncident() })
                "rehab" -> RehabScreen(onBack = back)
                "homeCheck" -> HomeCheckScreen(onBack = back)
                "costTable" -> CostTableScreen(onBack = back)
                "claim" -> ClaimScreen(onBack = back)
                else -> CloseScreen(onBack = back, onClosed = { nav.navigate(Routes.GUARDIAN) { popUpTo(nav.graph.id) { inclusive = true } } },
                    onReport = { go(Routes.EXTRA + "/report") })
            }
        }
    }
}
