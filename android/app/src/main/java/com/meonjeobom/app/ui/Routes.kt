package com.meonjeobom.app.ui

/** 화면 이름을 한곳에 모아 둔다. 오타로 인한 이동 오류를 막기 위해서다. */
object Routes {
    const val SPLASH = "splash"
    const val ROLE = "role"

    // 부모님
    const val PARENT_CODE = "parent/code"
    const val PARENT_CONSENT = "parent/consent"
    const val PARENT = "parent"
    const val PARENT_CALL = "parent/call"
    const val PARENT_SOS = "parent/sos"
    const val PARENT_SETTINGS = "parent/settings"

    // 자녀·보호자
    const val GUARDIAN_LOGIN = "guardian/login"
    const val GUARDIAN_LINK = "guardian/link"
    const val GUARDIAN = "guardian"
    const val GUARDIAN_NO_ANSWER = "guardian/no-answer"

    // 당번(통장·이웃)
    const val HELPER_LOGIN = "helper/login"
    const val HELPER = "helper"
    const val HELPER_REQUEST = "helper/request"
    const val HELPER_VISIT = "helper/visit"
    const val HELPER_REPORT = "helper/report"
    const val HELPER_SETTINGS = "helper/settings"
}
