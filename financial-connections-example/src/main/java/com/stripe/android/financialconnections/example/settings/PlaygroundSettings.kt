package com.stripe.android.financialconnections.example.settings

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import com.stripe.android.financialconnections.example.BuildConfig
import com.stripe.android.financialconnections.example.Experience
import com.stripe.android.financialconnections.example.Flow
import com.stripe.android.financialconnections.example.IntegrationType
import com.stripe.android.financialconnections.example.data.model.LinkAccountSessionBody
import com.stripe.android.financialconnections.example.data.model.PaymentIntentBody
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal data class PlaygroundSettings(
    val settings: List<Setting<*>>
) {

    val displayableSettings: List<Setting<*>> by lazy {
        val merchant = get<MerchantSetting>()
        val flow = get<FlowSetting>()
        val experience = get<ExperienceSetting>()
        val integrationType = get<IntegrationTypeSetting>()
        val preCollectedConsentMode = get<PreCollectedConsentModeSetting>().selectedOption
        settings.filter {
            it.shouldDisplay(
                merchant = merchant.selectedOption,
                flow = flow.selectedOption,
                experience = experience.selectedOption,
            ) && supportsPreCollectedConsent(
                setting = it,
                flow = flow.selectedOption,
                experience = experience.selectedOption,
                integrationType = integrationType.selectedOption,
            ) && when (it) {
                is PreCollectedConsentLocaleSetting -> preCollectedConsentMode == PreCollectedConsentMode.Guided
                is ManualConsentIdSetting,
                is ManualConsentCollectedAtSetting -> preCollectedConsentMode == PreCollectedConsentMode.Manual
                else -> true
            }
        }
    }

    private fun supportsPreCollectedConsent(
        setting: Setting<*>,
        flow: Flow,
        experience: Experience,
        integrationType: IntegrationType,
    ): Boolean {
        if (
            setting !is PreCollectedConsentModeSetting &&
            setting !is PreCollectedConsentLocaleSetting &&
            setting !is ManualConsentIdSetting &&
            setting !is ManualConsentCollectedAtSetting
        ) {
            return true
        }
        return experience == Experience.FinancialConnections &&
            (flow != Flow.PaymentIntent || integrationType == IntegrationType.Standalone)
    }

    fun <T> withValue(
        setting: Setting<T>,
        value: T
    ): PlaygroundSettings = copy(settings = setting.valueUpdated(settings, value))

    inline fun <reified T : Setting<*>> get(): T {
        return settings.find { it is T } as T
    }

    inline fun <reified T : Setting<*>> getOrNull(): T? {
        return settings.find { it is T } as T?
    }

    fun lasRequest(): LinkAccountSessionBody = settings.toList().fold(
        LinkAccountSessionBody(testEnvironment = BuildConfig.TEST_ENVIRONMENT)
    ) { acc, setting: Setting<*> -> setting.lasRequest(acc) }

    fun paymentIntentRequest(
        linkMode: String? = null,
    ): PaymentIntentBody {
        return settings.toList().fold(
            PaymentIntentBody(testEnvironment = BuildConfig.TEST_ENVIRONMENT)
        ) { acc, setting: Setting<*> ->
            setting.paymentIntentRequest(acc)
        }.copy(
            linkMode = linkMode,
        )
    }

    fun asJsonString(): String {
        val json = settings
            .mapNotNull { setting ->
                setting.saveable()?.let { it.key to JsonPrimitive(it.convertToString(setting.selectedOption)) }
            }.toMap()
        return Json.encodeToString(JsonObject(json))
    }

    fun asDeeplinkUri(): Uri {
        val builder = Uri.Builder()
            .scheme("stripeconnectionsexample")
            .authority("playground")
        for (definition in settings) {
            val saveable = definition.saveable()
            val value = definition.selectedOption
            if (saveable != null && value != null) {
                builder.appendQueryParameter(saveable.key, saveable.convertToString(value))
            }
        }
        return builder.build()
    }

    fun saveToSharedPreferences(context: Application) {
        val sharedPreferences = context.getSharedPreferences(
            sharedPreferencesName,
            Context.MODE_PRIVATE
        )

        sharedPreferences.edit {
            putString(
                sharedPreferencesKey,
                asJsonString()
            )
        }
    }

    private fun <T> Saveable<T>.convertToString(
        value: Any?,
    ): String? {
        @Suppress("UNCHECKED_CAST")
        return convertToString(value as T)
    }

    companion object {

        private const val sharedPreferencesName = "FINANCIAL_CONNECTIONS_DEBUG"
        private const val sharedPreferencesKey = "json"

        fun createFromSharedPreferences(context: Application): PlaygroundSettings {
            val sharedPreferences = context.getSharedPreferences(
                sharedPreferencesName,
                Context.MODE_PRIVATE
            )
            return runCatching { sharedPreferences.getString(sharedPreferencesKey, null) }
                .onFailure { Log.e("PlaygroundSettings", "Failed to read from shared preferences", it) }
                .getOrNull()
                ?.let { createFromJsonString(it) }
                ?: createFromDefaults()
        }

        fun createFromDefaults(): PlaygroundSettings {
            return PlaygroundSettings(allSettings)
        }

        private fun createFromJsonString(jsonString: String): PlaygroundSettings? {
            var settings = PlaygroundSettings(emptyList())

            return runCatching {
                val jsonObject: JsonObject = Json.decodeFromString(JsonObject.serializer(), jsonString)

                allSettings.map {
                    @Suppress("UNCHECKED_CAST")
                    it as Setting<Any?>
                }.forEach { setting ->
                    val saveable = setting.saveable()
                    val savedValue = saveable?.key?.let { jsonObject[it] as? JsonPrimitive }
                    settings = if (savedValue?.isString == true) {
                        // add item to mutable list
                        settings.withValue(setting, saveable.convertToValue(savedValue.content))
                    } else {
                        settings.withValue(setting, setting.selectedOption)
                    }
                }

                settings
            }.getOrNull()
        }

        fun createFromDeeplinkUri(uri: Uri): PlaygroundSettings {
            var settings = PlaygroundSettings(emptyList())

            allSettings.map {
                @Suppress("UNCHECKED_CAST")
                it as Setting<Any?>
            }.forEach { setting ->
                val saveable = setting.saveable()
                val savedValue: String? = saveable?.key?.let { uri.getQueryParameter(it) }
                if (savedValue != null) {
                    settings = settings.withValue(setting, saveable.convertToValue(savedValue))
                } else if (setting.selectedOption != null) {
                    settings = settings.withValue(setting, setting.selectedOption)
                }
            }

            return settings
        }

        private val allSettings: List<Setting<*>> = listOfNotNull(
            IntegrationTypeSetting(),
            ExperienceSetting(),
            MerchantSetting(),
            PublicKeySetting(),
            PrivateKeySetting(),
            TestModeSetting(),
            ForceOnelinkSetting(),
            ForceOnelinkConsumerSetting(),
            FlowSetting(),
            ConfirmIntentSetting(),
            NativeSetting(),
            SimulateInstantMicrodepositsSetting(),
            PermissionsSetting(),
            EmailSetting(),
            CustomerIdSetting(),
            StripeAccountIdSetting().takeIf { BuildConfig.TEST_ENVIRONMENT != "edge" },
            RelinkAuthorizationSetting(),
            PreCollectedConsentModeSetting(),
            PreCollectedConsentLocaleSetting(),
            ManualConsentIdSetting(),
            ManualConsentCollectedAtSetting(),
        )
    }
}
