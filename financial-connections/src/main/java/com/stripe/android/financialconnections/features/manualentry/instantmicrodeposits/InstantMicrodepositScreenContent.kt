package com.stripe.android.financialconnections.features.manualentry.instantmicrodeposits

import FinancialConnectionsGenericInfoScreen
import FinancialConnectionsGenericInfoScreen.Body.Entry
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId

/**
 * Helpers to read the server-driven content of the instant microdeposit verification panes.
 *
 * Entries are looked up by id, rather than by position, so that reordering or adding entries on the
 * backend doesn't break the client.
 */
internal fun FinancialConnectionsGenericInfoScreen.textEntry(id: String): String? {
    return body?.entries
        ?.filterIsInstance<Entry.Text>()
        ?.firstOrNull { it.id == id }
        ?.text
}

internal object AmountsVerificationEntryIds {
    const val MESSAGE = "manual_entry_verify_amounts_text_body"
    const val DRAWER_HEADING = "manual_entry_verify_descriptor_code_drawer_heading"
    const val DRAWER_BODY = "manual_entry_verify_descriptor_code_drawer_body"
    const val DRAWER_CTA = "manual_entry_verify_descriptor_code_drawer_cta"
    const val LINK_CTA = "manual_entry_verify_descriptor_code_link_cta"
    const val LINK_CTA_AFTER_FIRST_CLICK = "manual_entry_verify_descriptor_code_cta_after_first_click"
    const val STILL_HAVING_TROUBLE_HEADING = "manual_entry_verify_amounts_still_having_trouble_drawer_heading"
    const val STILL_HAVING_TROUBLE_INSTRUCTIONS =
        "manual_entry_verify_amounts_still_having_trouble_drawer_instructions"
    const val STILL_HAVING_TROUBLE_FOLLOW_UP = "manual_entry_verify_amounts_still_having_trouble_drawer_follow_up"
    const val STILL_HAVING_TROUBLE_CTA = "manual_entry_verify_amounts_still_having_trouble_drawer_cta"
}

internal const val FAILED_PANE_FAILURE_TYPE_ENTRY_ID = "manual_entry_failed_failure_type"

/**
 * Applies a test tag that's also exposed as a resource id, so UI automation tools (e.g. Maestro) can find it.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.resourceIdTestTag(tag: String): Modifier = this
    .semantics { testTagsAsResourceId = true }
    .testTag(tag)
