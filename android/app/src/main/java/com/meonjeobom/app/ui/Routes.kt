package com.meonjeobom.app.ui

/** 화면 이름을 한곳에 모아 둔다 (docs/screens.md 의 라우트) */
object Routes {
    // 가입 (시연용 로그인: 실제 문자는 보내지 않는다)
    const val START = "start"
    const val PERMISSION = "permission"
    const val PHONE = "auth/phone"
    const val CODE = "auth/code"
    const val TERMS = "terms"
    const val ROLE = "role"
    const val ME = "guardian/me"
    const val WELCOME = "guardian/welcome"
    const val INTRO = "guardian/intro"
    const val ONBOARD_PARENT = "guardian/onboard/parent"
    const val ONBOARD_HEALTH = "guardian/onboard/health"
    const val ONBOARD_FAMILY = "guardian/onboard/family"
    const val ONBOARD_CONNECT = "guardian/onboard/connect"

    // 부모님
    const val PARENT_CODE = "parent/code"
    const val PARENT_CONFIRM = "parent/confirm"
    const val PARENT_CONSENT = "parent/consent"
    const val PARENT_HEALTH = "parent/health"
    const val PARENT_INSURANCE = "parent/insurance"
    const val PARENT = "parent"
    const val PARENT_SOS = "parent/sos"
    const val PARENT_MEDICAL = "parent/medical"
    const val PARENT_STATUS = "parent/status"
    const val PARENT_BUDDY = "parent/buddy"
    const val PARENT_LOCK = "parent/lock-card"
    const val PARENT_RECOVERY = "parent/recovery"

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
    /** 그 밖의 자녀 화면: guardian/x/{calls · parentInfo · alerts · fall · rehab · homeCheck · costTable · claim · close} */
    const val EXTRA = "guardian/x"
}
