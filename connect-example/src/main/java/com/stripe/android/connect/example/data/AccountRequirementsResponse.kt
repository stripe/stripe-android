package com.stripe.android.connect.example.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AccountRequirementsResponse(
    @SerialName("disabled_reason")
    val disabledReason: String?,
    @SerialName("currently_due")
    val currentlyDue: List<String>,
    @SerialName("past_due")
    val pastDue: List<String>,
    @SerialName("pending_verification")
    val pendingVerification: List<String>,
) {
    /**
     * What the notification banner should show, judging by the requirements. Risk interventions aren't
     * requirements, so an account with only an intervention still expects no banner here.
     */
    val expectedBanner: String
        get() = when {
            disabledReason != null -> "Banner: account disabled ($disabledReason)"
            pastDue.isNotEmpty() -> "Banner: ${tasks(currentlyDue.size)}, ${pastDue.size} past due"
            currentlyDue.isNotEmpty() -> "Banner: ${tasks(currentlyDue.size)}"
            pendingVerification.isNotEmpty() -> "Banner: information in review"
            else -> "No banner expected"
        }

    private fun tasks(count: Int): String = if (count == 1) "1 task" else "$count tasks"
}
