package com.freeturn.app.domain.proxy

import androidx.compose.runtime.Immutable

/** Стадия сессии. Idle/Starting ставит приложение, остальное приходит от ядра. */
enum class ProxyPhase { Idle, Starting, Connecting, Connected, AuthRequired, Error }

/**
 * Всё, что показывает UI про прокси, одним снимком: расходиться нечему.
 *
 * [authPromptId] меняется на каждый новый запрос входа в VK - по нему диалог
 * открывается повторно, если сессия истекла заново.
 */
@Immutable
data class ProxyStatus(
    val captchaUrl: String = "",
    val captchaId: Long = 0,
    val phase: ProxyPhase = ProxyPhase.Idle,
    val active: Int = 0,
    val total: Int = 0,
    val tunnelUp: Boolean = false,
    val connectedSince: Long? = null,
    val error: String = "",
    val authRequired: Boolean = false,
    val authPromptId: Long = 0,
) {
    /** Прокси запущен или запускается - настройки подключения трогать нельзя. */
    val busy: Boolean get() = phase != ProxyPhase.Idle && phase != ProxyPhase.Error
}
