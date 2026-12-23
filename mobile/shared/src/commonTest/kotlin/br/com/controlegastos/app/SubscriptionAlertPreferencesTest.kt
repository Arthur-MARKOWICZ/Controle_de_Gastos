package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubscriptionAlertPreferencesTest {

    private class Notifications : NotificationGateway {
        var stored = NotificationPreferencesView(false, false, false, "20:00")
        override suspend fun loadNotificationPreferences() = stored
        override suspend fun saveNotificationPreferences(preferences: NotificationPreferencesView) =
            preferences.also { stored = it }
        override suspend fun hasExpenseToday() = false
    }

    @Test
    fun `os dois tipos novos comecam desligados e ligam e desligam sem mexer no resto`() = runSuspend {
        val gateway = Notifications()
        val controller = ReminderSettingsController(gateway, NoReminderScheduler)
        controller.load()
        assertFalse(gateway.stored.priceIncrease || gateway.stored.billDue)

        controller.setPriceIncrease(true)
        controller.setBillDue(true)

        assertTrue(gateway.stored.priceIncrease && gateway.stored.billDue)
        assertFalse(gateway.stored.dailyReminder)

        controller.setBillDue(false)

        assertTrue(gateway.stored.priceIncrease)
        assertFalse(gateway.stored.billDue)
    }
}
