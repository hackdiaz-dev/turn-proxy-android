package com.freeturn.app.service

/**
 * Команды [ProxyService]. Ими же приходят внешние входы (тайл, виджет, ярлык,
 * кнопка в шторке) через [ProxyReceiver].
 */
object ProxyActions {
    const val START = "com.freeturn.app.START_PROXY"
    const val STOP = "com.freeturn.app.STOP_PROXY"
    internal const val ALLOW_VK_CALL_CREATION = "com.freeturn.app.ALLOW_VK_CALL_CREATION"
}
