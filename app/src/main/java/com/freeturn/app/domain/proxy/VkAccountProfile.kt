package com.freeturn.app.domain.proxy

import androidx.compose.runtime.Immutable

/** Метаданные авторизованного аккаунта VK (только для отображения в UI). */
@Immutable
data class VkAccountProfile(
    val displayName: String = "",
    val screenName: String = "",
    val userId: Long = 0L,
    val avatarPath: String = "",
) {
    val hasProfile: Boolean get() = displayName.isNotBlank() || userId > 0L

    val handle: String
        get() = when {
            screenName.isNotBlank() -> "@$screenName"
            userId > 0L -> "id$userId"
            else -> ""
        }
}
