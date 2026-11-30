---
name: migrate-to-v24
description: Use when upgrading an Android app that integrates the Stripe Android SDK (`com.stripe:stripe-android` and related artifacts) from v23 or earlier to v24 — covers the required toolchain bumps, removed APIs (`googlePlacesApiKey`, `returnUrl` setters, default `captureMethod`), and deprecated APIs (external payment methods, `allowsPaymentMethodsRequiringShippingAddress`, `IntentConfiguration` constructors) with before/after replacements.
---

# Migrate to Stripe Android SDK v24

`MIGRATING.md` at the repository root is the source of truth. This skill turns its "Migrating from versions < 24.0.0" section into an ordered procedure. If the two disagree, follow `MIGRATING.md`.

## Establish the starting point

1. Find every Stripe dependency and its current version. Check `build.gradle`, `build.gradle.kts`, and `gradle/libs.versions.toml`:

   ```bash
   rg -n 'com\.stripe' -g '*.gradle' -g '*.gradle.kts' -g '*.toml'
   ```

2. If the app is below 23.0.0, apply each earlier "Migrating from versions < X" section of `MIGRATING.md` first, oldest to newest. This skill covers only the v23 → v24 step.
3. Record the app's current `minSdk`, `compileSdk`, `targetSdk`, Android Gradle Plugin, Gradle wrapper, and Kotlin versions before changing anything.

## Step 1: Meet the toolchain requirements

v24 will not build until these are satisfied, so do them before touching Stripe APIs.

| Requirement | v24 value |
| --- | --- |
| `minSdk` | 24 (Android 7.0) or higher |
| `compileSdk` | 37 |
| Android Gradle Plugin | 9.1.1 or higher |
| Gradle | 9.3.1 or higher |
| Kotlin | 2.3.21 or higher |

The SDK itself targets `targetSdkVersion` 37 and is built against Jetpack Compose 1.12 and AndroidX Lifecycle 2.11. Gradle resolves those transitively; if the app pins older Compose or Lifecycle versions, raise them so the versions do not conflict.

Raising `minSdk` to 24 drops Android 6.0 devices. That is a product decision: if the app currently supports API 23, confirm with the user before changing it.

Build the app after this step, still on the old Stripe version, so toolchain failures are separated from Stripe API failures.

## Step 2: Bump the Stripe dependency

Set every Stripe artifact to the same 24.x version, then build. Use the compile errors and deprecation warnings as the worklist for the next two steps.

## Step 3: Fix removed APIs

These are compile errors in v24.

### `googlePlacesApiKey`

Removed from `PaymentSheet.Configuration.Builder`, from `AddressLauncher.Configuration.Builder`, and from the `AddressLauncher.Configuration` constructor. Delete the call or argument. There is no replacement: address autocomplete keeps working without a key.

```kotlin
// before
val configuration = PaymentSheet.Configuration.Builder("Example Store")
    .googlePlacesApiKey(googlePlacesApiKey)
    .build()

val addressConfiguration = AddressLauncher.Configuration(
    appearance = appearance,
    googlePlacesApiKey = googlePlacesApiKey,
)

// after
val configuration = PaymentSheet.Configuration.Builder("Example Store")
    .build()

val addressConfiguration = AddressLauncher.Configuration(
    appearance = appearance,
)
```

After removing the call sites, check whether the key is still used elsewhere in the app. If not, the constant, `BuildConfig` field, or manifest entry that supplied it is dead code; tell the user rather than deleting shared configuration unprompted.

### `returnUrl` setters

`ConfirmPaymentIntentParams.returnUrl` and `ConfirmSetupIntentParams.returnUrl` are read-only. Kotlin assignments and Java `setReturnUrl(...)` calls no longer compile. Pass the return URL when creating the params instead of mutating them afterwards.

### Default `captureMethod`

`IntentConfiguration.Mode.Payment` no longer supplies a default `captureMethod`, so every call site that omitted it must now pass one explicitly.

The value must match the `capture_method` the app's server uses when it creates the PaymentIntent. That is not visible from the Android code, so ask the developer to select it for each affected call site. Do not choose one yourself, and do not infer it from the previous SDK default:

| Server `capture_method` | Value to pass |
| --- | --- |
| `automatic` | `PaymentSheet.IntentConfiguration.CaptureMethod.Automatic` |
| `automatic_async` | `PaymentSheet.IntentConfiguration.CaptureMethod.AutomaticAsync` |
| `manual` | `PaymentSheet.IntentConfiguration.CaptureMethod.Manual` |

If the developer does not know, point them to where their server creates the PaymentIntent and to the [`capture_method` documentation](https://docs.stripe.com/api/payment_intents/create#create_payment_intent-capture_method). Leave the call site unresolved until they answer. Earlier SDK versions defaulted to `Automatic`; mention that as context, not as the answer.

## Step 4: Replace deprecated APIs

These still compile in v24 but produce warnings. Migrate them now unless the user asks to defer.

### External payment methods → custom payment methods

Existing external payment method (EPM) integrations keep working in v24, but their configuration, confirmation callback, and result APIs are deprecated in favor of custom payment methods (CPMs).

This migration has a prerequisite outside the code: each CPM must be created in the Stripe Dashboard, which yields a `cpmt_...` identifier. See https://docs.stripe.com/payments/custom-payment-methods; every supported EPM has a Dashboard template. Ask the user for the `cpmt_...` ID that corresponds to each `external_...` ID in use. Never invent an ID, and leave the EPM code in place for any method whose ID is not available yet.

1. Replace the configuration:

   ```kotlin
   // before
   val configuration = PaymentSheet.Configuration.Builder(
       merchantDisplayName = "Example, Inc."
   )
       .externalPaymentMethods(listOf("external_fawry"))
       .build()

   // after
   val customPaymentMethod = PaymentSheet.CustomPaymentMethod(
       id = "cpmt_...",
       subtitle = "Optional subtitle"
   )

   val configuration = PaymentSheet.Configuration.Builder(
       merchantDisplayName = "Example, Inc."
   )
       .customPaymentMethods(listOf(customPaymentMethod))
       .build()
   ```

2. If the app sets `paymentMethodOrder`, replace each `external_...` entry with the matching `cpmt_...` ID:

   ```kotlin
   // before
   .paymentMethodOrder(listOf("external_fawry", "card"))

   // after
   .paymentMethodOrder(listOf("cpmt_...", "card"))
   ```

3. Replace the confirmation handler and result reporting:

   | Before | After |
   | --- | --- |
   | `ExternalPaymentMethodConfirmHandler` | `ConfirmCustomPaymentMethodCallback` |
   | `confirmExternalPaymentMethod(externalPaymentMethodType: String, billingDetails)` | `onConfirmCustomPaymentMethod(customPaymentMethod: PaymentSheet.CustomPaymentMethod, billingDetails)` |
   | `ExternalPaymentMethodResultHandler.onExternalPaymentMethodResult(context, result)` | `CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(context, result)` |
   | `ExternalPaymentMethodResult` | `CustomPaymentMethodResult` |

   The callback now receives a `PaymentSheet.CustomPaymentMethod` instead of a type string. Update any branching on the `external_...` string to branch on `customPaymentMethod.id`. Preserve the existing completed, canceled, and failed paths; every path must still report a result.

### `allowsPaymentMethodsRequiringShippingAddress`

Deprecated on `PaymentSheet.Configuration` and `EmbeddedPaymentElement.Configuration`, and it no longer has any effect. Remove the call or argument.

### `IntentConfiguration` constructors

The constructor overloads of `PaymentSheet.IntentConfiguration`, `IntentConfiguration.Mode.Payment`, and `IntentConfiguration.Mode.Setup` that take optional values are deprecated. Use the minimal constructor and chain builder methods for everything optional.

```kotlin
// before
val config = PaymentSheet.IntentConfiguration(
    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
        amount = amount,
        currency = currency,
        captureMethod = captureMethod,
        setupFutureUse = setupFutureUse,
        paymentMethodOptions = paymentMethodOptions,
    ),
    paymentMethodTypes = paymentMethodTypes,
    paymentMethodConfigurationId = paymentMethodConfigurationId,
    onBehalfOf = onBehalfOf,
    requireCvcRecollection = requireCvcRecollection,
)

// after
val config = PaymentSheet.IntentConfiguration(
    mode = PaymentSheet.IntentConfiguration.Mode.Payment(
        amount = amount,
        currency = currency,
        captureMethod = captureMethod,
    )
        .setupFutureUse(setupFutureUse)
        .paymentMethodOptions(paymentMethodOptions)
)
    .paymentMethodTypes(paymentMethodTypes)
    .paymentMethodConfigurationId(paymentMethodConfigurationId)
    .onBehalfOf(onBehalfOf)
    .requireCvcRecollection(requireCvcRecollection)
```

Carry over only the arguments the app actually passed. Do not add builder calls for values that were previously left at their defaults.

## Find the affected call sites

Run this from the app's source root to locate everything above in one pass:

```bash
rg -n 'googlePlacesApiKey|setReturnUrl|\.returnUrl\s*=|externalPaymentMethods|ExternalPaymentMethod|external_[a-z_]+|allowsPaymentMethodsRequiringShippingAddress|IntentConfiguration' \
  -g '*.kt' -g '*.java'
```

`IntentConfiguration` matches are candidates only: inspect each one for a missing `captureMethod` or a deprecated constructor.

## Verify

1. Build every app module and variant that depends on Stripe. Require zero compile errors.
2. Re-run the search above. The only remaining matches should be `IntentConfiguration` usages already on the builder form, plus any EPM code deliberately left in place while waiting for `cpmt_...` IDs.
3. Check the build output for remaining Stripe deprecation warnings and resolve or report each one.
4. Run the app's existing tests that cover checkout, saved payment methods, and address collection.
5. Report what changed, grouped by the sections above, and list anything that needs user action: the `captureMethod` selection, Dashboard CPM setup, the `minSdk` decision, and unused Google Places configuration.

If a compile error involves a Stripe API that this skill does not mention, check the `CHANGELOG.md` entry for the v24 release before guessing at a replacement.
