package com.meonjeobom.app.ui

/** 화면 이름을 한곳에 모아 둔다 (docs/screens.md 의 라우트) */
object Routes {
    const val ROLE = "role"

    // 부모님
    const val PARENT_CONSENT = "parent/consent"
    const val PARENT = "parent"
    const val PARENT_SOS = "parent/sos"
    const val PARENT_MEDICAL = "parent/medical"
    const val PARENT_STATUS = "parent/status"

    // 자녀
    const val GUARDIAN = "guardian"
    const val GUARDIAN_INCIDENT = "guardian/incident"
    const val ALARM = "guardian/alarm"
    const val REPORT = "guardian/report"
    const val REPORT_DETAIL = "guardian/report/detail"
    const val ROLES = "guardian/incident/roles"
    const val DECISION = "guardian/incident/decision"
    const val MONEY = "guardian/incident/money"
    const val SPLIT = "guardian/incident/split"
    const val DEADLINES = "guardian/incident/deadlines"
    const val PREVENT = "guardian/incident/prevent"
    const val TIMELINE = "guardian/incident/timeline"
}
