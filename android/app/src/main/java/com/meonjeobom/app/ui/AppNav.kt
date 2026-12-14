package com.meonjeobom.app.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.meonjeobom.app.ui.common.RoleScreen
import com.meonjeobom.app.ui.common.SplashScreen
import com.meonjeobom.app.ui.guardian.GuardianLinkScreen
import com.meonjeobom.app.ui.guardian.GuardianLoginScreen
import com.meonjeobom.app.ui.guardian.GuardianNoAnswerScreen
import com.meonjeobom.app.ui.guardian.GuardianShell
import com.meonjeobom.app.ui.helper.HelperHomeScreen
import com.meonjeobom.app.ui.helper.HelperLoginScreen
import com.meonjeobom.app.ui.helper.HelperReportScreen
import com.meonjeobom.app.ui.helper.HelperRequestScreen
import com.meonjeobom.app.ui.helper.HelperSettingsScreen
import com.meonjeobom.app.ui.helper.HelperVisitScreen
import com.meonjeobom.app.ui.parent.ParentCallScreen
import com.meonjeobom.app.ui.parent.ParentCodeScreen
import com.meonjeobom.app.ui.parent.ParentConsentScreen
import com.meonjeobom.app.ui.parent.ParentHomeScreen
import com.meonjeobom.app.ui.parent.ParentSettingsScreen
import com.meonjeobom.app.ui.parent.ParentSosScreen

/**
 * 모든 화면 이동은 여기서만 정한다. 화면은 콜백만 받고 Routes를 모른다.
 * 껍데기 단계라 어디서든 뒤로 갈 수 있게 기록을 지우지 않는다. 실제 출시 땐 로그인 뒤 기록을 지운다.
 */
@Composable
fun AppNav(nav: NavHostController = rememberNavController()) {
    val back: () -> Unit = { nav.popBackStack() }
    fun go(route: String) = nav.navigate(route)
    fun toStart() = nav.navigate(Routes.SPLASH) { popUpTo(nav.graph.id) { inclusive = true } }

    NavHost(navController = nav, startDestination = Routes.SPLASH) {
        composable(Routes.SPLASH) { SplashScreen(onStart = { go(Routes.ROLE) }, onHasCode = { go(Routes.PARENT_CODE) }) }
        composable(Routes.ROLE) {
            RoleScreen(
                onBack = back,
                onParent = { go(Routes.PARENT_CODE) },
                onGuardian = { go(Routes.GUARDIAN_LOGIN) },
                onHelper = { go(Routes.HELPER_LOGIN) },
            )
        }

        // 부모님
        composable(Routes.PARENT_CODE) { ParentCodeScreen(onBack = back, onNext = { go(Routes.PARENT_CONSENT) }) }
        composable(Routes.PARENT_CONSENT) { ParentConsentScreen(onBack = back, onAgree = { go(Routes.PARENT) }) }
        composable(Routes.PARENT) {
            ParentHomeScreen(
                onBack = back,
                onSettings = { go(Routes.PARENT_SETTINGS) },
                onSos = { go(Routes.PARENT_SOS) },
                onCallPreview = { go(Routes.PARENT_CALL) },
            )
        }
        composable(Routes.PARENT_CALL) { ParentCallScreen(onBack = back) }
        composable(Routes.PARENT_SOS) { ParentSosScreen(onBack = back) }
        composable(Routes.PARENT_SETTINGS) { ParentSettingsScreen(onBack = back, onLeave = { toStart() }) }

        // 자녀·보호자
        composable(Routes.GUARDIAN_LOGIN) { GuardianLoginScreen(onBack = back, onNext = { go(Routes.GUARDIAN_LINK) }) }
        composable(Routes.GUARDIAN_LINK) { GuardianLinkScreen(onBack = back, onDone = { go(Routes.GUARDIAN) }) }
        composable(Routes.GUARDIAN) {
            GuardianShell(onBack = back, onNoAnswer = { go(Routes.GUARDIAN_NO_ANSWER) }, onLogout = { toStart() })
        }
        composable(Routes.GUARDIAN_NO_ANSWER) { GuardianNoAnswerScreen(onBack = back) }

        // 당번
        composable(Routes.HELPER_LOGIN) { HelperLoginScreen(onBack = back, onNext = { go(Routes.HELPER) }) }
        composable(Routes.HELPER) {
            HelperHomeScreen(onBack = back, onSettings = { go(Routes.HELPER_SETTINGS) }, onRequest = { go(Routes.HELPER_REQUEST) })
        }
        composable(Routes.HELPER_REQUEST) { HelperRequestScreen(onBack = back, onAccept = { go(Routes.HELPER_VISIT) }) }
        composable(Routes.HELPER_VISIT) { HelperVisitScreen(onBack = back, onDone = { go(Routes.HELPER_REPORT) }) }
        composable(Routes.HELPER_REPORT) {
            HelperReportScreen(onBack = back, onSend = { nav.popBackStack(Routes.HELPER, inclusive = false) })
        }
        composable(Routes.HELPER_SETTINGS) { HelperSettingsScreen(onBack = back, onLogout = { toStart() }) }
    }
}
