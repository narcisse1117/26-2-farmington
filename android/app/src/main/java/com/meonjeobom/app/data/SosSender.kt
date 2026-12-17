package com.meonjeobom.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * '도와주세요' 신고 전송.
 * 화면이 아니라 앱 전체 범위에서 보낸다: 전송 중에 화면을 나가거나 화면이 다시 만들어져도
 * 신고가 취소되지 않는다. 결과는 result로 화면에 알린다.
 */
object SosSender {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _result = MutableStateFlow<String?>(null)
    val result: StateFlow<String?> = _result

    fun send(seniorId: Long) {
        _result.value = "신고를 보내는 중…"
        scope.launch {
            _result.value = runCatching { Api.service.sos(seniorId); "신고를 보냈어요" }
                .getOrElse { "보내지 못했어요 · 아래 '119 전화'를 눌러 주세요" }
        }
    }
}
