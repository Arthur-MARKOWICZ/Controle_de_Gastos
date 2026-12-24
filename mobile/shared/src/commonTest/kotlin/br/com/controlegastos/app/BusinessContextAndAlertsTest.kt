package br.com.controlegastos.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec ui-mobile/business-profile: filtro por contexto e avisos do negócio. */
class BusinessContextAndAlertsTest {

    private class Notifications : NotificationGateway {
        var stored = NotificationPreferencesView(false, false, false, "20:00")
        override suspend fun loadNotificationPreferences() = stored
        override suspend fun saveNotificationPreferences(preferences: NotificationPreferencesView) =
            preferences.also { stored = it }
        override suspend fun hasExpenseToday() = false
    }

    private fun envelope(id: String, context: EnvelopeContext) =
        EnvelopeView(id, id, "LIMIT", Money(100), Money(100), false, context = context)

    @Test
    fun `filtra verbas por pessoal ou negocio e sem filtro mostra todas`() {
        val all = listOf(envelope("casa", EnvelopeContext.PERSONAL), envelope("loja", EnvelopeContext.BUSINESS))

        assertEquals(listOf("casa"), all.inContext(EnvelopeContext.PERSONAL).map { it.id })
        assertEquals(listOf("loja"), all.inContext(EnvelopeContext.BUSINESS).map { it.id })
        assertEquals(all, all.inContext(null))
    }

    @Test
    fun `avisos do negocio comecam desligados e ligam sem mexer no resto`() = runSuspend {
        val gateway = Notifications()
        val controller = ReminderSettingsController(gateway, NoReminderScheduler)
        controller.load()
        assertFalse(gateway.stored.meiLimit || gateway.stored.dasDue)

        controller.setMeiLimit(true)
        controller.setDasDue(true)

        assertTrue(gateway.stored.meiLimit && gateway.stored.dasDue)
        assertFalse(gateway.stored.dailyReminder || gateway.stored.billDue)
    }

    @Test
    fun `orcamento pessoal segue o campo da API, nao o perfil de quem olha`() {
        val all = listOf(
            envelope("casa", EnvelopeContext.PERSONAL),
            envelope("loja do dono", EnvelopeContext.BUSINESS).copy(countsInPersonalBudget = false),
            envelope("loja junto", EnvelopeContext.BUSINESS),
        )

        assertEquals(listOf("casa", "loja junto"), all.inPersonalBudget().map { it.id })
    }
}
