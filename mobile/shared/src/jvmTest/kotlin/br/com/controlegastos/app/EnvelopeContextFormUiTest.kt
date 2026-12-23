package br.com.controlegastos.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Spec ui-mobile/business-profile: contexto na verba. */
@OptIn(ExperimentalTestApi::class)
class EnvelopeContextFormUiTest {

    @Test
    fun `sem perfil nao ha campo de contexto`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                EnvelopeFormDialog(EnvelopePurpose.LIMIT, listOf(EnvelopePurpose.LIMIT), { _, _ -> }, {})
            }
        }

        onNodeWithText("Negócio").assertDoesNotExist()
        onNodeWithText("Pessoal").assertDoesNotExist()
    }

    @Test
    fun `com perfil cria a verba do negocio`() = runComposeUiTest {
        val submitted = mutableListOf<NewEnvelope>()
        setContent {
            VerbasTheme(darkTheme = false) {
                EnvelopeFormDialog(
                    EnvelopePurpose.LIMIT,
                    listOf(EnvelopePurpose.LIMIT),
                    { envelope, done -> submitted += envelope; done(null) },
                    {},
                    showContext = true,
                )
            }
        }

        onNodeWithText("Nome").performTextInput("Estoque")
        onNodeWithText("Valor reservado por mês").performTextReplacement("1000")
        onNodeWithText("Negócio").performClick()
        onNodeWithText("Criar verba").performClick()
        waitForIdle()

        assertEquals(EnvelopeContext.BUSINESS, submitted.single().context)
    }

    private fun envelope(system: Boolean = false, role: EnvelopeRole = EnvelopeRole.OWNER) =
        EnvelopeView("e1", "Estoque", "LIMIT", Money(50000), Money(50000), false, system = system, role = role)

    @Test
    fun `edicao muda o contexto de verba existente`() = runComposeUiTest {
        val edits = mutableListOf<EnvelopeEdit>()
        setContent {
            VerbasTheme(darkTheme = false) {
                EnvelopeEditDialog(envelope(), { edit, done -> edits += edit; done(null) }, {}, showContext = true)
            }
        }

        onNodeWithText("Negócio").performClick()
        onNodeWithText("Salvar").performClick()
        waitForIdle()

        assertEquals(EnvelopeContext.BUSINESS, edits.single().context)
    }

    @Test
    fun `edicao mostra o erro da API`() = runComposeUiTest {
        setContent {
            VerbasTheme(darkTheme = false) {
                EnvelopeEditDialog(envelope(), { _, done -> done("Ative o perfil de negócio antes") }, {}, showContext = true)
            }
        }

        onNodeWithText("Negócio").performClick()
        onNodeWithText("Salvar").performClick()
        waitForIdle()

        onNodeWithText("Ative o perfil de negócio antes").assertExists()
    }

    @Test
    fun `sem perfil, sem categoria e participante nao veem o contexto na edicao`() {
        listOf(
            envelope() to false,
            envelope(system = true) to true,
            envelope(role = EnvelopeRole.PARTICIPANT) to true,
        ).forEach { (view, showContext) ->
            runComposeUiTest {
                setContent {
                    VerbasTheme(darkTheme = false) {
                        EnvelopeEditDialog(view, { _, _ -> }, {}, showContext = showContext)
                    }
                }

                onNodeWithText("Negócio").assertDoesNotExist()
            }
        }
    }
}
