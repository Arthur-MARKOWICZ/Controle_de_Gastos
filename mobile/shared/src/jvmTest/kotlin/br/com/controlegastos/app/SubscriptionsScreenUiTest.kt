package br.com.controlegastos.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.awaitCancellation

/** Spec ui-mobile/subscriptions. */
@OptIn(ExperimentalTestApi::class)
class SubscriptionsScreenUiTest {

    private val netflix = SubscriptionView(
        "r1", "e1", "Lazer", "Netflix", Money.fromApiAmount("39.90"), 25, true, "2026-12-25",
        PriceIncreaseView(Money.fromApiAmount("34.90"), Money.fromApiAmount("39.90")),
    )
    private val revista = netflix.copy(id = "r2", description = "Revista", active = false, priceIncrease = null)
    private val academia = SubscriptionSuggestionView("e1", "Lazer", "Academia", Money.fromApiAmount("99.90"), 8)
    private val aluguel =
        BillView("2026-12-09", "Aluguel", "e2", "Casa", Money.fromApiAmount("1800.00"), BillStatus.PENDING)

    private class Fake(
        var items: List<SubscriptionView> = emptyList(),
        var suggestions: List<SubscriptionSuggestionView> = emptyList(),
        var bills: List<BillView> = emptyList(),
        var failure: Throwable? = null,
    ) : SubscriptionsGateway {
        val accepted = mutableListOf<String>()
        val months = mutableListOf<YearMonth>()

        override suspend fun loadSubscriptions(): SubscriptionsView {
            failure?.let { throw it }
            return SubscriptionsView(Money.fromApiAmount("39.90"), items)
        }
        override suspend fun listSubscriptionSuggestions() = suggestions
        override suspend fun acceptSuggestion(envelopeId: String, description: String, amount: Money, dayOfMonth: Int) {
            accepted += "$envelopeId|$description|${amount.cents}|$dayOfMonth"
            suggestions = suggestions.filterNot { it.description == description }
            items = items + SubscriptionView(
                "r3", envelopeId, "Lazer", description, amount, dayOfMonth, true, "2027-01-12", null,
            )
        }
        override suspend fun dismissSuggestion(envelopeId: String, description: String) {
            suggestions = suggestions.filterNot { it.description == description }
        }
        override suspend fun loadBills(month: YearMonth): List<BillView> {
            months += month
            return if (month == YearMonth(2026, 12)) bills else emptyList()
        }
    }

    private fun ComposeUiTest.show(gateway: SubscriptionsGateway) {
        setContent {
            VerbasTheme(darkTheme = false) { SubscriptionsScreen(gateway, YearMonth(2026, 12)) }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.assertShown(text: String) =
        onAllNodesWithText(text, substring = true, ignoreCase = true)[0].assertExists()

    @Test
    fun `mostra total, lista com pausada e reajuste, e a conta com data e situacao`() = runComposeUiTest {
        show(Fake(items = listOf(netflix, revista), bills = listOf(aluguel)))

        listOf("Total mensal", "Netflix", "Revista", "Pausada", "Reajuste", "Aluguel", "09/12", "Pendente")
            .forEach { assertShown(it) }
    }

    @Test
    fun `navega para o mes seguinte`() = runComposeUiTest {
        val gateway = Fake(items = listOf(netflix), bills = listOf(aluguel))
        show(gateway)

        onNodeWithContentDescription("Próximo mês").performClick()
        waitForIdle()

        assertEquals(YearMonth(2027, 1), gateway.months.last())
        onNodeWithText("Aluguel").assertDoesNotExist()
    }

    @Test
    fun `trocar de mes com a busca em andamento nao vira erro`() = runComposeUiTest {
        val fake = Fake(items = listOf(netflix))
        show(object : SubscriptionsGateway by fake {
            override suspend fun loadBills(month: YearMonth): List<BillView> =
                if (month == YearMonth(2027, 1)) awaitCancellation() else emptyList()
        })

        onNodeWithContentDescription("Próximo mês").performClick()
        waitForIdle()
        onNodeWithContentDescription("Próximo mês").performClick()
        waitForIdle()

        onNodeWithText("Tentar novamente").assertDoesNotExist()
        assertShown("Netflix")
    }

    @Test
    fun `sem nada cadastrado explica como cadastrar uma recorrencia`() = runComposeUiTest {
        show(Fake())

        assertShown("recorrência")
    }

    @Test
    fun `premium negado informa o recurso, sem erro generico`() = runComposeUiTest {
        show(Fake(failure = ApiException(403, "PREMIUM_REQUIRED", "")))

        assertShown("premium")
        onNodeWithText("Tentar novamente").assertDoesNotExist()
    }

    @Test
    fun `erro permite tentar novamente`() = runComposeUiTest {
        val gateway = Fake(items = listOf(netflix), failure = IllegalStateException("rede"))
        show(gateway)

        gateway.failure = null
        onNodeWithText("Tentar novamente").performClick()
        waitForIdle()

        assertShown("Netflix")
    }

    @Test
    fun `aceitar revisando valor e dia tira da sugestao e poe na lista`() = runComposeUiTest {
        val gateway = Fake(items = listOf(netflix), suggestions = listOf(academia))
        show(gateway)

        onNodeWithContentDescription("Aceitar Academia").performClick()
        onNodeWithText("Valor").performTextReplacement("10990")
        onNodeWithText("Dia do mês").performTextReplacement("12")
        onNodeWithText("Confirmar").performClick()
        waitForIdle()

        assertEquals(listOf("e1|Academia|10990|12"), gateway.accepted)
        onNodeWithContentDescription("Aceitar Academia").assertDoesNotExist()
        assertShown("Academia")
    }

    @Test
    fun `ignorar faz a sugestao sumir e nao voltar`() = runComposeUiTest {
        val gateway = Fake(items = listOf(netflix), suggestions = listOf(academia))
        show(gateway)

        onNodeWithContentDescription("Ignorar Academia").performClick()
        waitForIdle()

        onNodeWithText("Academia").assertDoesNotExist()
        assertEquals(emptyList(), gateway.suggestions)
    }

    @Test
    fun `Mais leva a Assinaturas`() = runComposeUiTest {
        var opened: Route? = null
        val notifications = object : NotificationGateway {
            override suspend fun loadNotificationPreferences() =
                NotificationPreferencesView(false, false, false, "20:00")
            override suspend fun saveNotificationPreferences(preferences: NotificationPreferencesView) = preferences
            override suspend fun hasExpenseToday() = false
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                MoreScreen(
                    "p@example.com", ThemeMode.SYSTEM, {}, { opened = it },
                    ReminderSettingsController(notifications, NoReminderScheduler), {},
                )
            }
        }

        onNodeWithText("Assinaturas").performClick()

        assertEquals<Route?>(Route.Subscriptions, opened)
    }

    @Test
    fun `alertas novos tem texto proprio e tipo desconhecido nao vira saldo negativo`() = runComposeUiTest {
        fun alert(id: String, type: String, name: String) =
            InAppAlertView(id, type, "e-$id", name, "2027-01", "2027-01-09T12:00:00Z")
        setContent {
            VerbasTheme(darkTheme = false) {
                PersistentNegativeAlerts(
                    listOf(
                        alert("1", "BILL_DUE", "Lazer"),
                        alert("2", "PRICE_INCREASE", "Casa"),
                        alert("3", "TIPO_FUTURO", "Outra"),
                    ),
                    onDismiss = {},
                )
            }
        }

        assertShown("conta a vencer")
        assertShown("reajuste")
        onNodeWithText("negativa", substring = true).assertDoesNotExist()
    }

    @Test
    fun `configuracoes ligam os dois tipos novos`() = runComposeUiTest {
        var stored = NotificationPreferencesView(false, false, false, "20:00")
        val notifications = object : NotificationGateway {
            override suspend fun loadNotificationPreferences() = stored
            override suspend fun saveNotificationPreferences(preferences: NotificationPreferencesView) =
                preferences.also { stored = it }
            override suspend fun hasExpenseToday() = false
        }
        setContent {
            VerbasTheme(darkTheme = false) {
                DailyReminderCard(ReminderSettingsController(notifications, NoReminderScheduler))
            }
        }
        waitForIdle()

        onNodeWithText("Reajuste de assinatura").performClick()
        waitForIdle()
        onNodeWithText("Conta a vencer").performClick()
        waitForIdle()

        assertEquals(true to true, stored.priceIncrease to stored.billDue)
    }
}
