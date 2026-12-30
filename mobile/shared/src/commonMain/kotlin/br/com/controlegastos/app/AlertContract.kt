package br.com.controlegastos.app

/** Alerta persistente in-app (sem valores monetários). */
data class InAppAlertView(
    val id: String,
    val type: String,
    /** Nulos nos avisos do negócio, que não têm verba. */
    val envelopeId: String?,
    val envelopeName: String?,
    val referenceMonth: String,
    val createdAt: String,
    /** Nulo nos avisos do negócio. */
    val envelopePurpose: String? = null,
)

interface AlertGateway {
    suspend fun listActiveAlerts(): List<InAppAlertView>
    suspend fun dismissAlert(id: String)
}
