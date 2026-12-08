package com.stripe.android.paymentsheet.forms

import com.stripe.android.paymentsheet.model.PaymentSelection
import com.stripe.android.uicore.elements.FormFieldId
import com.stripe.android.uicore.forms.FormFieldEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * This class will take a list of form elements, hidden identifiers and default values.
 * [filterFlow] is the only public method and it will transform
 * the list of form elements into a [FormFieldValues].
 */
internal class CompleteFormFieldValueFilter(
    private val currentFieldValueMap: Flow<Map<FormFieldId, FormFieldEntry>>,
    private val hiddenIdentifiers: Flow<Set<FormFieldId>>,
    private val userRequestedReuse: Flow<PaymentSelection.CustomerRequestedSave>,
    private val defaultValues: Map<FormFieldId, String>,
) {
    /**
     * This flow does not emit any value until all form field values are complete, then it emits an
     * object representing all the complete, non-hidden fields.
     */
    fun filterFlow() = combine(
        currentFieldValueMap,
        hiddenIdentifiers,
        userRequestedReuse,
    ) { idFieldSnapshotMap, hiddenIdentifiers, userRequestedReuse ->
        filterFlow(
            idFieldSnapshotMap,
            hiddenIdentifiers,
            userRequestedReuse,
            defaultValues,
        )
    }

    private fun filterFlow(
        idFieldSnapshotMap: Map<FormFieldId, FormFieldEntry>,
        hiddenIdentifiers: Set<FormFieldId>,
        userRequestedReuse: PaymentSelection.CustomerRequestedSave,
        defaultValues: Map<FormFieldId, String>,
    ): FormFieldValues? {
        // This will run twice in a row when the save for future use state changes: once for the
        // saveController changing and once for the the hidden fields changing
        var processedFieldsMap = idFieldSnapshotMap.filter {
            !hiddenIdentifiers.contains(it.key)
        }.toMutableMap()

        // Only fill fields the customer can't see (hidden or not in the form). Visible fields start
        // prefilled with their defaults, so a blank visible value reflects the customer's input.
        for (entry in defaultValues) {
            if (entry.key !in processedFieldsMap && !entry.value.isNullOrBlank()) {
                processedFieldsMap[entry.key] = FormFieldEntry(entry.value, true)
            }
        }

        return FormFieldValues(
            processedFieldsMap,
            userRequestedReuse
        ).takeIf {
            processedFieldsMap.values.map { it.isComplete }
                .none { complete -> !complete }
        }
    }
}
