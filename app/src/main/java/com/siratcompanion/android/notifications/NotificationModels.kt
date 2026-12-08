package com.siratcompanion.android.notifications

enum class NotificationPriority(val value: Int) {
    LOW(1), MEDIUM(2), HIGH(3)
}

enum class NotificationCategory(val value: String) {
    PRAYER("prayer"),
    RAMADAN("ramadan"),
    EVENT("event"),
    ACHIEVEMENT("achievement")
}

data class AppNotification(
    val id: String,
    val titleKey: String,
    val messageKey: String,
    val category: NotificationCategory,
    val priority: NotificationPriority,
    val createdAt: Long,
    val isRead: Boolean,
    val payload: String? = null
)

data class NotificationSummary(
    val items: List<AppNotification>,
    val unreadCount: Int
)
