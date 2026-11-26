# Migration Guide

## Migrating from versions < 24.0.0
To help facilitate a smoother migration, we have provided a migration skill at `public-skills/migrate-to-v24`. SDK v24 introduces breaking changes organized into two categories:

### 1. Dependency/Version Upgrades
- The SDK now requires Android 7.0+ (API level 24+).
- The SDK now targets `compileSdkVersion` and `targetSdkVersion` 37.
  - The minimum [Android Gradle Plugin](https://developer.android.com/studio/releases/gradle-plugin) version is now 9.1.1.
  - The minimum [Gradle](https://gradle.org/releases/) version is now 9.3.1.
- The SDK now requires Kotlin 2.3.21.
- The SDK uses Jetpack Compose 1.12.
- The SDK uses AndroidX Lifecycle 2.11.

### 2. Deprecated and Removed Features
Features that are deprecated at Stripe or in the SDK. You must migrate away or stop using them.

**Removed APIs:**
- **`googlePlacesApiKey` in Payment Element**: `PaymentSheet.Configuration.Builder.googlePlacesApiKey(...)` has been removed. Address autocomplete within Payment Element continues to work without providing your own Google Places API key; there is no replacement parameter.
    ```kotlin
    // before
    val configuration = PaymentSheet.Configuration.Builder("Example Store")
        .googlePlacesApiKey(googlePlacesApiKey)
        .build()

    // after
    val configuration = PaymentSheet.Configuration.Builder("Example Store")
        .build()
    ```
- **`googlePlacesApiKey` in `AddressLauncher`**: `AddressLauncher.Configuration.Builder.googlePlacesApiKey(...)` and the `googlePlacesApiKey` constructor parameter of `AddressLauncher.Configuration` have been removed. Address autocomplete within `AddressLauncher` continues to work without providing your own Google Places API key; there is no replacement parameter.
    ```kotlin
    // before
    val configuration = AddressLauncher.Configuration.Builder()
        .googlePlacesApiKey(googlePlacesApiKey)
        .build()

    val configuration = AddressLauncher.Configuration(
        appearance = appearance,
        googlePlacesApiKey = googlePlacesApiKey,
    )

    // after
    val configuration = AddressLauncher.Configuration.Builder()
        .build()

    val configuration = AddressLauncher.Configuration(
        appearance = appearance,
    )
    ```
- **`returnUrl` setters on confirmation parameters**: `ConfirmPaymentIntentParams.returnUrl` and `ConfirmSetupIntentParams.returnUrl` are now read-only. Direct Kotlin assignments and the corresponding Java `setReturnUrl(...)` methods are no longer supported.
- **Default `captureMethod` on `IntentConfiguration`**: The default `captureMethod` was removed from the `IntentConfiguration` constructor. If you had not set a `captureMethod` parameter, set it to `Automatic` to retain the behavior from previous SDK versions. For more information, see the [`capture_method` documentation](https://docs.stripe.com/api/payment_intents/create#create_payment_intent-capture_method).

**Deprecated APIs:**
- **External Payment Methods (EPMs)**: Deprecated in favor of Custom Payment Methods (CPMs). Existing EPM integrations continue working in v24, but their configuration, confirmation callback, and result APIs now produce deprecation warnings.

  Replace the list of external payment methods in your `PaymentSheet.Configuration` with a list of custom payment methods. Unlike external payment methods, custom payment methods must be explicitly configured in the Dashboard. Follow [this guide](https://docs.stripe.com/payments/custom-payment-methods) to add custom payment methods in the Dashboard. All supported external payment methods have templates you can use to quickly create the equivalent custom payment method. Make note of the custom payment method identifier, as you need to pass it in your `PaymentSheet.Configuration`.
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

  If you manually order your payment methods using `paymentMethodOrder`, replace your external payment method identifier with the equivalent custom payment method identifier.
    ```kotlin
    // before
    val configuration = PaymentSheet.Configuration.Builder(
        merchantDisplayName = "Example, Inc."
    )
        .paymentMethodOrder(listOf("external_fawry", "card"))
        .build()

    // after
    val configuration = PaymentSheet.Configuration.Builder(
        merchantDisplayName = "Example, Inc."
    )
        .paymentMethodOrder(listOf("cpmt_...", "card"))
        .build()
    ```

  Migrate your `ExternalPaymentMethodConfirmHandler` to a `ConfirmCustomPaymentMethodCallback`. Both APIs expect you to call a result handler once the result of the payment is received. Replace calls to `ExternalPaymentMethodResultHandler.onExternalPaymentMethodResult` with `CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult`, which takes a `CustomPaymentMethodResult` instead of an `ExternalPaymentMethodResult`.
    ```kotlin
    // before
    class CheckoutExternalPaymentMethodConfirmHandler(
        private val context: Context,
    ) : ExternalPaymentMethodConfirmHandler {
        override fun confirmExternalPaymentMethod(
            externalPaymentMethodType: String,
            billingDetails: PaymentMethod.BillingDetails
        ) {
            /* Your implementation needs to complete the payment with the
             * payment method provider. When the payment completes, cancels,
             * or fails, call
             * `ExternalPaymentMethodResultHandler.onExternalPaymentMethodResult`
             * with the result. This example code just immediately completes:
             */
            ExternalPaymentMethodResultHandler.onExternalPaymentMethodResult(
                context,
                ExternalPaymentMethodResult.completed(),
            )
        }
    }

    // after
    class CheckoutCustomPaymentMethodCallback(
        private val context: Context,
    ) : ConfirmCustomPaymentMethodCallback {
        override fun onConfirmCustomPaymentMethod(
            customPaymentMethod: PaymentSheet.CustomPaymentMethod,
            billingDetails: PaymentMethod.BillingDetails
        ) {
            /* Your implementation needs to complete the payment with the
             * payment method provider. When the payment completes, cancels,
             * or fails, call
             * `CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult`
             * with the result. This example code just immediately completes:
             */
            CustomPaymentMethodResultHandler.handleCustomPaymentMethodResult(
                context,
                CustomPaymentMethodResult.completed(),
            )
        }
    }
    ```
- **`allowsPaymentMethodsRequiringShippingAddress`**: The option in `PaymentSheet.Configuration` and `EmbeddedPaymentElement.Configuration` is deprecated. All payment methods shown by Payment Element no longer require a shipping address; setting this value no longer has any effect.
- **`IntentConfiguration`, `IntentConfiguration.Mode.Payment`, and `IntentConfiguration.Mode.Setup` constructors**: Deprecated. Use the simple constructors with the builder methods to build your `IntentConfiguration` instances.
    ```kotlin
    // before
    val config = PaymentSheet.IntentConfiguration(
        mode = PaymentSheet.IntentConfiguration.Mode.Payment(
            amount = amount, // 5000L
            currency = currency, // "CAD"
            captureMethod = captureMethod, // PaymentSheet.IntentConfiguration.CaptureMethod.Automatic
            setupFutureUse = setupFutureUse, // SetupFutureUse.OffSession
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
            amount = amount, // 5000L
            currency = currency, // "CAD"
            captureMethod = captureMethod, // PaymentSheet.IntentConfiguration.CaptureMethod.Automatic
        )
            .setupFutureUse(setupFutureUse) // SetupFutureUse.OffSession
            .paymentMethodOptions(paymentMethodOptions)
    )
        .paymentMethodTypes(paymentMethodTypes)
        .paymentMethodConfigurationId(paymentMethodConfigurationId)
        .onBehalfOf(onBehalfOf)
        .requireCvcRecollection(requireCvcRecollection)
    ```

## Migrating from versions < 23.17.0
- Changes to `googlePlacesApiKey`:
    * `PaymentSheet.Configuration.Builder.googlePlacesApiKey`, `AddressLauncher.Configuration.Builder.googlePlacesApiKey`, and the `AddressLauncher.Configuration` constructor overloads that accept a Google Places API key are deprecated and will be removed in a future release.
    * Remove the builder call or constructor argument from your integration. Address autocomplete continues to work without a Google Places API key, and integrations that did not provide one receive autocomplete automatically.

## Migrating from versions < 23.0.0
- The SDK now requires Android 6.0+ (API level 23+)
- The SDK now targets `compileSdkVersion` and `targetSdkVersion` 36
  - The minimum [Android Gradle Plugin](https://developer.android.com/studio/releases/gradle-plugin) version is now 8.9.1 (previously 8.1)
  - The minimum [Gradle](https://gradle.org/releases/) version is now 8.11.1 (previously 8.0)

## Migrating from versions < 22.0.0
SDK v22 introduces breaking changes organized into four categories:

### 1. Deprecated and Removed Features
Features that are deprecated at Stripe or in the SDK. You must migrate away or stop using them.

**Removed Payment Methods:**
- **Sofort**: Removed. Migrate to SEPA Debit or other EU payment methods. See [this page](https://docs.stripe.com/payments/sofort/replace) for more information.
- **Giropay**: Removed. Use alternative payment methods. See [this page](https://support.stripe.com/questions/availability-of-giropay-june-2024-update) for more information.

**Removed APIs:**
- **CardParams**: Legacy `CardParams` removed from `CardWidget`. Use `PaymentMethodCreateParams` to create PaymentMethods instead of tokens.

    **For creating PaymentMethods (recommended):**
    ```kotlin
    // before - creating tokens with CardParams
    val cardParams = cardWidget.cardParams
    val token = stripe.createCardToken(cardParams)

    // after - creating payment methods with PaymentMethodCreateParams
    val params = cardWidget.paymentMethodCreateParams
    val paymentMethod = stripe.createPaymentMethod(params)
    ```

    **Note:** Stripe recommends using PaymentMethods instead of tokens. PaymentMethods provide a unified API for supporting multiple payment types, simplified payment lifecycle management, and better error handling. They are compatible with modern payment flows like Payment Element and are Stripe's recommended path for all new integrations. See [Transitioning from Source and Tokens to PaymentMethod](https://docs.stripe.com/payments/payment-methods/transitioning) for more details.

- **Deprecated Google Pay APIs**: `GooglePayPaymentMethodLauncherContract` and `rememberLauncher()` removed. Use GooglePayPaymentMethodLauncher directly or `rememberGooglePayPaymentMethodLauncher`, `rememberGooglePayLauncher` for compose.
    ```kotlin
    // before
    rememberLauncher(config, readyCallback, resultCallback)
    GooglePayPaymentMethodLauncherContract.Args(config, currency, amount)

    // after
    // for activity
    GooglePayPaymentMethodLauncher(activity, config, readyCallback, resultCallback)
    GooglePayLauncher(activity, config, readyCallback, resultCallback)
    // for fragment
    GooglePayPaymentMethodLauncher(fragment, config, readyCallback, resultCallback)
    GooglePayPaymentLauncher(fragment, config, readyCallback, resultCallback)
    // for compose
    rememberGooglePayPaymentMethodLauncher(config, readyCallback, resultCallback)
    rememberGooglePayLauncher(config, readyCallback, resultCallback)
    ```
- `PrimaryButtonShape` deprecated constructor removed (public @DimenRes constructor remains)
    ```kotlin
    // before
    val shape = PrimaryButtonShape(
        context = context,
        cornerRadiusDp = 8,
        borderStrokeWidthDp = 2)

    // after
    // Use @DimenRes constructor
    val shape = PrimaryButtonShape(
        context = context,
        cornerRadiusRes = R.dimen.button_corner_radius,
        borderStrokeWidthRes = R.dimen.button_border_width,
        heightRes = R.dimen.button_height
    )
    ```
- **3D Secure 1**: Removed. All authentication now uses 3DS2 automatically (no code changes required).
- **@ExperimentalPaymentSheetDecouplingApi**: Annotation removed as APIs are now stable. Remove `@OptIn` annotations.

### 2. Internal APIs
APIs that are no longer publicly exposed. If you need access to any of these internalized APIs, please [open a GitHub issue](https://github.com/stripe/stripe-android/issues/new) describing your use case so we can evaluate making them public again.

**Remove accidentally exposed APIs**
- Most PaymentSheet properties
- Various class constructors (PaymentSheetContract, etc. - these types weren't intended for merchant use)
- `Appearance.Embedded.RowStyle` constructors (use builder)
- `primaryButtonColor` from Configuration (use `Appearance` API)
- Some constructors were made internal (ie `PaymentSheetResult`). We don't expect merchants to create these, they should only be created from the Stripe SDK

### 3. CardScan Module Removal
- The `stripecardscan` module has been removed:
    * `CardScanSheet` class and its methods (`create()`, `present()`, `attachCardScanFragment()`, `removeCardScanFragment()`) have been removed
    * `CardScanSheetResult` and its implementations (`Completed`, `Canceled`, `Failed`) have been removed
    * `CardScanSheet.CardScanResultCallback` has been removed
    * `ScannedCard` has been removed
    * `CancellationReason` and its implementations (`Closed`, `Back`, `UserCannotScan`, `CameraPermissionDenied`) have been removed                                                                                                      
- The card scanning feature in our UI surfaces has been migrated to [Google Pay Card Recognition](https://developers.google.com/pay/payment-card-recognition/debit-credit-card-recognition), which requires your application to have production access to the Google Pay API. 
  - If you have enabled Google Pay, the card scanning feature is available in our UI surfaces automatically on eligible devices. To learn more about eligible devices, see the [Google Pay API constraints](https://developers.google.com/pay/payment-card-recognition/debit-credit-card-recognition)
  - If you previously used the card scanning feature but have not enabled Google Pay, you can continue using our card scanning feature by [requesting production access](https://developers.google.com/pay/api/android/guides/test-and-deploy/request-prod-access) to the Google Pay API using the [Google Pay & Wallet Console](https://pay.google.com/business/console?utm_source=devsite&utm_medium=devsite&utm_campaign=devsite)
  - **Important:** The card scanning feature will only appear in builds signed with the same signing key registered in the [Google Pay & Wallet Console](https://pay.google.com/business/console). Test or debug builds using different signing keys (e.g., builds distributed via Firebase App Tester) will not show the "Scan card" option. To test card scanning in pre-release builds, you must either:
    * Sign your test builds with your production signing key, or
    * Add your test signing key fingerprint to the Google Pay & Wallet Console
- If you integrate with the `stripecardscan` module directly, you can [migrate to Google Payment Card Recognition API](stripecardscan/MIGRATION_GUIDE.md).

### 4. Other Breaking Changes
**Data Class Removal**
All public classes are no longer data classes for better binary compatibility. If you have a use case that requires `copy()` or destructuring that isn't covered by our builder APIs, please [open a GitHub issue](https://github.com/stripe/stripe-android/issues/new) describing your use case.
```kotlin
// before
// Using copy()
val newConfig = config.copy(merchantDisplayName = "New Name")
// Using destructuring
val (id, type, card) = paymentMethod

// after
// Use builder pattern
val newConfig = PaymentSheet.Configuration.Builder()
    .merchantDisplayName("New Name")
    .customer(config.customer)
    .build()
// Access properties directly
val id = paymentMethod.id
val type = paymentMethod.type
val card = paymentMethod.card
```

**Overriding a Subset of Colors**

If you previously used `.copy()` to override a subset of colors while keeping other default values, use the new builder pattern with `.light()` or `.dark()` factory methods:

```kotlin
// before - using copy() to override specific colors
return PaymentSheet.Appearance(
    colorsLight = PaymentSheet.Colors.defaultLight.copy(
        primary = yourBrandColor,
        surface = yourBackgroundColor,
        onSurface = yourTextColor,
        error = yourErrorColor,
    ),
    ...
)

// after - using Builder.light() to start with defaults
return PaymentSheet.Appearance.Builder()
    .colorsLight(
        PaymentSheet.Colors.Builder.light()
            .primary(yourBrandColor)
            .surface(yourBackgroundColor)
            .onSurface(yourTextColor)
            .error(yourErrorColor)
            .build()
    )
    .build()
```

The same pattern applies to these classes:
- `PaymentSheet.Colors`
- `PaymentSheet.PrimaryButtonColors`
- `PaymentSheet.Appearance.Embedded.RowStyle.FlatWithRadio.Colors`
- `PaymentSheet.Appearance.Embedded.RowStyle.FlatWithCheckmark.Colors`
- `PaymentSheet.Appearance.Embedded.RowStyle.FlatWithDisclosure.Colors`

> Note: While `defaultLight` and `defaultDark` in the classes above still exist, we recommend using the builder pattern with `.light()` or `.dark()` for better forward compatibility.

**PaymentMethod.id Non-Nullable**
`PaymentMethod.id` is now non-nullable:
```kotlin
// before
// Null checks required
val id: String? = paymentMethod.id
paymentMethod.id?.let { id -> processPayment(id) }

// after
// Direct access, no null checks
val id: String = paymentMethod.id
processPayment(paymentMethod.id)
```

## Migrating from versions < 21.24.0
- The `stripecardscan` module has been deprecated and will be removed in a future release:
    * `CardScanSheet` class and its methods (`create()`, `present()`, `attachCardScanFragment()`, `removeCardScanFragment()`) have been deprecated
    * `CardScanSheetResult` and its implementations (`Completed`, `Canceled`, `Failed`) have been deprecated
    * `CardScanSheet.CardScanResultCallback` has been deprecated
    * `ScannedCard` has been deprecated
    * `CancellationReason` and its implementations (`Closed`, `Back`, `UserCannotScan`, `CameraPermissionDenied`) have been deprecated
    * - If your app uses `CardScanSheet` functionality, we recommend migrating to [CardScan in our PaymentSheet](https://docs.corp.stripe.com/payments/mobile/accept-payment?platform=android&type=payment#card-scanning) for better long-term support. 
    * - Also, if you don't use `PaymentSheet`, you can use a product like [Google Payment Card Recognition API](https://developers.google.com/pay/payment-card-recognition/debit-credit-card-recognition)

## Migrating from versions < 21.18.0
- Changes to `PaymentSheet`:
  * The constructors have been deprecated and will be removed in a future release. Use `PaymentSheet.Builder` instead.
- Changes to `PaymentSheet.FlowController`:
  * `FlowController.create()` has been deprecated and will be removed in a future release. Use `FlowController.Builder` instead.
- Changes to `rememberPaymentSheet`:
  * The functions have been deprecated and will be removed in a future release. Use `PaymentSheet.Builder` with `remember` instead.
- Changes to `rememberPaymentSheetFlowController`:
  * The functions have been deprecated and will be removed in a future release. Use `FlowController.Builder` with `remember` instead.

## Migrating from versions < 21.0.0
- Basic Integration has been removed. [Please use Mobile Payment Element instead](https://docs.stripe.com/payments/mobile/migrating-to-mobile-payment-element-from-basic-integration).
- Card image verification has been removed. [Please use card OCR instead](https://github.com/stripe/stripe-android/tree/master/stripecardscan#credit-card-ocr).

### PaymentSheet
- PaymentSheet displays payment methods in either a vertical or horizontal layout. Prior to this major version, PaymentSheet defaulted to a horizontal layout. Now, Stripe optimizes the layout automatically. To set a specific layout instead, set the `PaymentSheet.Configuration.Builder.paymentMethodLayout` property to either Horizontal or Vertical.

### Financial Connections
- Deprecated `PaymentMethod#linkedAccount` has been removed. Use `PaymentMethod#financialConnectionsAccount` instead.

## Migrating from versions < 20.26.0
- Changes to `PaymentSheetContract`:
  * The class has been deprecated and will be removed in a future release. Use the `PaymentSheet` constructor or the new `rememberPaymentSheet()` method.
- Changes to `PaymentLauncher`:
  * `PaymentLauncher.rememberLauncher()` has been deprecated and will be removed in a future release. Use the top-level `rememberPaymentLauncher()` method instead.
- Changes to `GooglePayLauncher`:
  * `GooglePayLauncher.rememberLauncher()` has been deprecated and will be removed in a future release. Use the top-level `rememberGooglePayLauncher()` method instead.
- Changes to `GooglePayPaymentMethodLauncher`:
  * `GooglePayPaymentMethodLauncher.rememberLauncher()` has been deprecated and will be removed in a future release. Use the top-level `rememberGooglePayPaymentMethodLauncher()` method instead.
- Changes to `GooglePayLauncherContract`:
  * The class has been deprecated and will be removed in a future release. Use `GooglePayLauncher` directly.
- Changes to `GooglePayPaymentMethodLauncherContract`:
  * The class has been deprecated and will be removed in a future release. Use `GooglePayPaymentMethodLauncher` directly.

## Migrating from versions < 20.5.0
- Changes to `PaymentSheet.Configuration`
  * `primaryButtonColor` is now deprecated. Please use the new `Appearance` parameter instead:
    * `Appearance.colorsLight/colorsDark.primary`
    * `PrimaryButton.colorsLight/colorsDark.backgroundColor`

## Migrating from versions < 20.2.0
- Changes to `CollectBankAccountLauncher`
  * Required, dependent artifact `com.stripe.connections` has been renamed to `com.stripe.financial-connections`.
  
## Migrating from versions < 20.0.0
- The following classes' packages are changed
  * `com.stripe.android.AppInfo` -> `com.stripe.android.core.AppInfo`
  * `com.stripe.android.model.StripeFile` -> `com.stripe.android.core.model.StripeFile`
  * `com.stripe.android.model.StripeFileParams` -> `com.stripe.android.core.model.StripeFileParams`
  * `com.stripe.android.model.StripeFilePurpose` -> `com.stripe.android.core.model.StripeFilePurpose`
  * `com.stripe.android.exception.AuthenticationException` -> `com.stripe.android.core.exception.AuthenticationException`
  * `com.stripe.android.exception.PermissionException` -> `com.stripe.android.core.exception.PermissionException`
  * `com.stripe.android.exception.RateLimitException` -> `com.stripe.android.core.exception.RateLimitException`

## Migrating from versions < 19.3.0
- Changes to `StripeCardScan.Configuration`
    - Setting custom scan values in `Config` is no longer supported. Configuration values have been moved to the `StripeCardScan.Configuration` object. If a value was removed that you need access to, please file an issue against this repository.

## Migrating from versions < 19.0.0
- The following list of classes' package names are changed from `com.stripe.android` to `com.stripe.android.core`
    - `StripeModel`
    - `StripeError`
    - `StripeException`
    - `APIException`
    - `APIConnectionException`
    - `InvalidRequestException`

## Migrating from versions < 18.0.0
- Changes to `PaymentSheet.Configuration`
    - If you're modifying values in your `Configuration` class after instantiating it then you won't be able to build your project. You should create the object with the final values or use the new [`Builder`](https://github.com/stripe/stripe-android/blob/master/paymentsheet/src/main/java/com/stripe/android/paymentsheet/PaymentSheet.kt#L130). 
## Migrating from versions < 17.0.0
- Changes to `Stripe`
    - `ComponentActivity` is now required for payment confirmation methods to make operations
       lifecycle-aware.
    - `authenticatePayment` and `authenticateSetup` have been removed
    - `createCardToken()` now requires `CardParams` instead of `Card`
- Changes to `ConfirmPaymentIntentParams`
    - `returnUrl` has been removed as a parameter on `ConfirmPaymentIntentParams` static creation
      methods. The SDK manages setting this value internally.
    - `extraParams` property has been removed. Static creation methods that accept this parameter
      have been removed.
- Changes to `ConfirmSetupIntentParams`
    - `returnUrl` has been removed as a parameter on `ConfirmSetupIntentParams` static creation
       methods. The SDK manages setting this value internally.
- Changes to `Card`
     - `number` and `cvc` properties have been removed to reflect the Stripe API
     - `metadata` has been removed to reflect that it is no longer returned to clients using a
       publishable key
     - `Card.Builder` has been removed
     - `fromString()` and `fromJson()` static methods have been removed
     - `toPaymentMethodsParams()`, `toPaymentMethodParamsCard()`, `toBuilder()`, and validation
       instance methods have been removed
- Changes to `PaymentMethod`
     - `metadata` has been removed to reflect that it is no longer returned to clients using a
       publishable key
     - `PaymentMethod.Card.Builder` has been removed
- Changes to `PaymentIntent`
    - `nextAction` property has been removed. Use `nextActionData` instead.
- Changes to `PaymentMethodCreateParams`
     - `Ideal.Builder`, `Fpx.Builder`, and `SepaDebit.Builder` have been removed
- Changes to `Source`
     - `metadata` has been removed to reflect that it is no longer returned to clients using a
       publishable key
- Changes to `SourceParams`
     - Most setter methods have been removed
     - `extraParams` property has been removed
- Changes to `Customer`
    - Remove `fromString()` and `fromJson()`
    - Rename `CustomerSource` to `CustomerPaymentSource` and make a sealed class with types
      `CustomerBankAccount`, `CustomerCard`, and `CustomerSource`
- Changes to `CardBrand`
    - Deprecated methods have been removed
- Changes to `CardInputWidget`
    - `card` and `cardBuilder` properties have been removed; use `cardParams` instead
- Changes to `CardMultilineWidget`
    - `card` and `cardBuilder` properties have been removed; use `cardParams` instead
- Changes to `CardNumberEditText`
    - `lengthMax` and `cardNumber` properties have been removed
- Changes to `CvcEditText`
    - `cvcValue` property has been removed
- Changes to `ExpiryDateEditText`
    - `validDateFields` property has been removed
- Changes to `StripeEditText`
    - `cachedColorStateList` property has been removed
- Other changes
    - `GooglePayConfig` now requires instantiated `PaymentConfiguration`
    - `CardUtils` is now `internal`
    - `StripeTextUtils` has been removed
    - `Stripe.confirmPayment` and `Stripe.confirmSetupIntent` will now use Custom Tabs by default
      when performing 3DS1 Authentication.  If [Custom Tabs](https://developer.chrome.com/docs/android/custom-tabs/overview/) are not available the SDK will launch
      the device browser to perform authentication.

## Migrating from versions < 16.0.0
- Changes to `CardInputWidget` and `CardMultilineWidget`
    -  To enable 19-digit card support, [PaymentConfiguration.init]
       must be called before the card widgets are instantiated.
    - `card` and `cardBuilder` are deprecated. Use `cardParams` instead.
- Changes to `CardNumberEditText`
    - `lengthMax` and `cardNumber` are deprecated
- Changes to `CvcEditText`
    - `cvcValue` is deprecated
- Changes to `Card`
    - `number` and `cvc` are deprecated and will be removed in a future release.
    - `Card.Builder` and `toBuilder()` are deprecated; use `CardParams` instead.
    - `Card.fromString()`, `Card.fromJson()`, and `Card.create()` are deprecated
      and will be removed in a future release.
    - `metadata` is deprecated and no longer populated on the client.
        It must be fetched on your server using your secret key.
        If this is causing issues with your deployed app versions please reach out
        to [Stripe Support](https://support.stripe.com/?contact=true).
        This field will be removed in a future SDK version.
    - `toPaymentMethodsParams()` and `toPaymentMethodParamsCard()` are deprecated;
      use `PaymentMethodCreateParams.createCard()` instead.
    - `validateCard()`, `validateNumber()`, `validateExpiryDate()`,
      `validateCVC()`, `validateExpMonth()` are deprecated
- Changes to `CardBrand`
    - Methods `fromCardNumber()`, `formatNumber()`, `groupNumber()`,
      `getSpacePositionsForCardNumber()`,
      `getMaxLengthWithSpacesForCardNumber()`,
      `getMaxLengthForCardNumber()` are deprecated
    - Properties `defaultMaxLength`, `pattern`, and
      `defaultSpacePositions` are deprecated
- Changes to `CardUtils`
    - `getPossibleCardBrand()` and `isValidCardNumber` are deprecated
- Changes to `StripeTextUtils`
    - `removeSpacesAndHyphens()` is deprecated
- Changes to `SourceParams`
    - `createCardToken()` that accepts a `Card` parameter is deprecated.
      Use `createCardToken()` that accepts a `CardParams` parameter instead.
    - `createCardTokenSynchronous()` that accepts a `Card` parameter is deprecated.
      Use `createCardTokenSynchronous()` that accepts a `CardParams` parameter instead.
- Changes to `Source`
    - `metadata` is deprecated and no longer populated on the client.
        It must be fetched on your server using your secret key.
        If this is causing issues with your deployed app versions please reach out
        to [Stripe Support](https://support.stripe.com/?contact=true).
        This field will be removed in a future SDK version.
- Changes to `PaymentMethod`
    - `metadata` is deprecated and no longer populated on the client.
        It must be fetched on your server using your secret key.
        If this is causing issues with your deployed app versions please reach out
        to [Stripe Support](https://support.stripe.com/?contact=true).
        This field will be removed in a future SDK version.
- Changes to `Stripe`
    - `createCardParams()` that accepts a `Card` parameter is deprecated.
      Use `createCardParams()` that accepts a `CardParams` parameter instead.
    - `createToken()` has been removed; use `createCardToken()` instead.

## Migrating from versions < 15.0.0
- The SDK now targets JVM 1.8
- The SDK now requires Android 5.0+ (API level 21+)
- Changes to `PaymentIntent`
    - `PaymentIntent#captureMethod` is now an enum, `PaymentIntent.CaptureMethod`
        ```kotlin
        // before
        if (paymentIntent.captureMethod == "automatic") {

        } else if (paymentIntent.captureMethod == "manual") {

        }

        // after
        when (paymentIntent.captureMethod) {
            PaymentIntent.CaptureMethod.Automatic -> {}
            PaymentIntent.CaptureMethod.Manual -> {}
        }
        ```
    - `PaymentIntent#confirmationMethod` is now an enum, `PaymentIntent.ConfirmationMethod`
        ```kotlin
        // before
        if (paymentIntent.confirmationMethod == "automatic") {

        } else if (paymentIntent.confirmationMethod == "manual") {

        }

        // after
        when (paymentIntent.confirmationMethod) {
            PaymentIntent.ConfirmationMethod.Automatic -> {}
            PaymentIntent.ConfirmationMethod.Manual -> {}
        }
        ```
- Changes to `PaymentMethod`
    - `PaymentMethod.Card#brand` is now a `CardBrand`
        ```kotlin
        // before
        when (paymentMethod.card?.brand) {
            "visa" -> {}
            "mastercard" -> {}
            else -> {}
        }

        // after
        when (paymentMethod.card?.brand) {
            CardBrand.Visa -> {}
            CardBrand.MasterCard -> {}
            else -> {}
        }
        ```
- Changes to `Token`
    - `Token.TokenType` is renamed to `Token.Type` and is now an enum
        ```kotlin
        // before
        when (token.type) {
            Token.TokenType.CARD -> {}
            Token.TokenType.BANK_ACCOUNT -> {}
            else -> {}
        }

        // after
        when (token.type) {
            Token.Type.Card -> {}
            Token.Type.BankAccount -> {}
            else -> {}
        }
        ```
- Changes to `PaymentSession`
    - Remove `PaymentSession#ActivityPaymentSessionListener`
- Changes to `CustomerSession`
    - `CustomerSession`'s constructor no longer takes a `stripeAccountId`;
      instead, instantiate `PaymentConfiguration` with a `stripeAccountId`
        ```kotlin
        // before
        PaymentConfiguration.init(
            context,
            "pk_test"
        )
        CustomerSession.initCustomerSession(
            context
            ephemeralKeyProvider,
            "acct_1234"
        )

        // after
        PaymentConfiguration.init(
            context,
            "pk_test",
            "acct_1234"
        )
        CustomerSession.initCustomerSession(
            context
            ephemeralKeyProvider
        )
        ```
    - Remove `CustomerSession#ActivityCustomerRetrievalListener`, `CustomerSession#ActivityPaymentMethodRetrievalListener`,
      `CustomerSession#ActivityPaymentMethodsRetrievalListener`, and `CustomerSession#ActivitySourceRetrievalListener`
- Changes to `AddPaymentMethodActivity`
    - When `PaymentConfiguration` is instantiated with a `stripeAccountId`, it will be used in `AddPaymentMethodActivity`
      when creating a payment method
        ```kotlin
        PaymentConfiguration.init(context, "pk_test", "acct_1234")
        ```
    - `AddPaymentMethodActivity.Result` is now a sealed class with `Success`, `Failure`, and `Canceled` subclasses
        ```kotlin
        // before
        val result = AddPaymentMethodActivityStarter.Result.fromIntent(
            intent
        )
        when {
            result != null -> result.paymentMethod
            else -> {
                // error happened or customer canceled
            }
        }
    
        // after
        val result = AddPaymentMethodActivityStarter.Result.fromIntent(
            intent
        )
        when (result) {
            is AddPaymentMethodActivityStarter.Result.Success -> {
                result.paymentMethod
            }
            is AddPaymentMethodActivityStarter.Result.Failure -> {
                result.exception
            }
            is AddPaymentMethodActivityStarter.Result.Canceled -> {
                // customer canceled
            }
        }
        ```
- Changes to `ShippingInfoWidget`
    - `setOptionalFields()` is now `optionalFields`
    - `setHiddenFields()` is now `hiddenFields`
    - `CustomizableShippingField` is now an enum
- Changes to `Source`
    - `Source.SourceFlow` has been renamed to `Source.Flow` and is now an enum
    - `Source.SourceStatus` has been renamed to `Source.Status` and is now an enum
    - `Source.Usage` is now an enum
    - `SourceCodeVerification` has been moved to `Source.CodeVerification`
    - `SourceOwner` has been moved to `Source.Owner`
    - `SourceReceiver` has been moved to `Source.Receiver`
    - `SourceRedirect` has been moved to `Source.Redirect`
- Changes to `CustomerSource`
    - `CustomerSource#tokenizationMethod` is now a `TokenizationMethod?`
- Changes to `SourceTypeModel.Card`
    - `SourceTypeModel.Card.ThreeDSecureStatus` is now an enum
- Changes to `BankAccount`
    - public constructors have been removed
    - `BankAccount#accountNumber` has been removed
    - `Stripe#createBankAccountToken()` no longer accepts a `BankAccount` instance;
      instead, use `BankAccountTokenParams`
    - `Stripe#createBankAccountTokenSynchronous()` no longer accepts a `BankAccount` instance;
      instead, use `BankAccountTokenParams`
- Changes to `AccountParams`
    - Remove `AccountParams.create()` that takes a raw map; instead, use `create()` method that takes a
      `AccountParams.BusinessTypeParams.Individual` or `AccountParams.BusinessTypeParams.Company`
- Changes to `CardInputListener`
    - `FocusField` is now an enum

## Migrating from versions < 14.5.0
- Changes to `StripeIntent`
    - `redirectData` is now deprecated.

        If a `PaymentIntent` or `SetupIntent` requires a redirect to authenticate, this information will be in `nextActionData`.
        However, as before, this action will be handled by the SDK in `Stripe.confirmPayment`/`Stripe.confirmSetupIntent`.

        ```kotlin
        // before
        if (intent.redirectData != null) {
            // requires redirect
        }

        // after
        when (intent.nextActionData) {
            is StripeIntent.RedirectData.RedirectToUrl -> // requires redirect
        }
        ```
    - `stripeSdkData` is now deprecated.

        If a `PaymentIntent` or `SetupIntent` requires 3DS1 or 3DS2 authentication, this information will be in `nextActionData`.
        However, as before, this action will be handled by the SDK in `Stripe.confirmPayment`/`Stripe.confirmSetupIntent`.

        ```kotlin
        // before
        if (intent.stripeSdkData != null) {
            // requires 3D Secure auth
        }

        // after
        when (intent.nextActionData) {
            is StripeIntent.RedirectData.SdkData -> // requires 3D Secure auth
        }
        ```

## Migrating from versions < 14.0.0
- Changes to Stripe Error localization
    - All [Stripe Error messages](https://stripe.com/docs/api/errors#errors-message) are now localized
      based on the device locale.
      
      For example, when retrieving a SetupIntent with a nonexistent `id`
      when the device locale is set to `Locale.JAPAN`, the error message will now be localized.
      ```
      // before - English
      "No such setupintent: seti_invalid123"

      // after - Japanese
      "そのような setupintent はありません : seti_invalid123"
      ```
- Changes to [Material Components](https://material.io/develop/android/docs/getting-started/)
    - `com.google.android.material:material` has been updated to `v1.1.0`
- Changes to `PaymentSession`
    - When instantiating a `PaymentSession()` with an `Activity`, it must now be a `ComponentActivity`
      (e.g. `AppCompatActivity` or `FragmentActivity`)
    - `PaymentSession#init()` no longer takes a `savedInstanceState` argument
      ```kotlin
      // before
      paymentSession.init(listener, savedInstancedState)

      // after
      paymentSession.init(listener)
      ```
    - `PaymentSession#savePaymentSessionInstanceState()` has been removed; state management is handled
      by `PaymentSession`
    - `PaymentSession#onDestroy()` has been removed; the `listener` instance is now released
      automatically when the host `Activity` or `Fragment` is destroyed
    - Remove `PaymentSessionData.paymentSessionData`; this data will be returned via
      `PaymentSessionListener#onPaymentSessionDataChanged()`
- Changes to `StripeSourceTypeModel`
    - Rename to `SourceTypeModel` and make a sealed class
    - Move `SourceCardData` subclass to `SourceTypeModel.Card`
    - Move `SourceSepaDebitData` subclass to `SourceTypeModel.SepaDebit`
    - Change type of `Source#sourceTypeModel` to `SourceTypeModel?`
- Changes to `Card.FundingType`
    - Rename to `CardFunding` and convert to an `enum`
- Changes to `StripeException` subclasses
    - `InvalidRequestException` is now `final`
    - Remove `InvalidRequestException`'s `param`, `errorCode`, and `errorDeclineCode` properties;
      these can be accessed via the `stripeError` property
      ```kotlin
      // before
      invalidRequestException.param
      invalidRequestException.errorCode
      invalidRequestException.errorDeclineCode

      // after
      invalidRequestException.stripeError?.param
      invalidRequestException.stripeError?.code
      invalidRequestException.stripeError?.declineCode
      ```
    - `RateLimitException` now extends `StripeException`
- Update 3DS2 styles
    - Create `BaseStripe3DS2TextInputLayout` that extends `Widget.MaterialComponents.TextInputLayout.OutlinedBox`
    - Create `Stripe3DS2TextInputLayout` that extends `BaseStripe3DS2TextInputLayout`
    - Apply `Stripe3DS2TextInputLayout` to `TextInputLayout`
    - Create `BaseStripe3DS2EditText` with parent `Widget.MaterialComponents.TextInputEditText.OutlinedBox`
    - Rename `Stripe3DS2EditTextTheme` to `Stripe3DS2EditText` and change its parent to `BaseStripe3DS2EditText`
    - Apply `Stripe3DS2EditText` to `TextInputEditText`

## Migrating from versions < 13.0.0
- Changes to `Card` and `SourceCardData`
    - Change the type of `brand` property from `String?` to `CardBrand`
    - Remove `Card.CardBrand`
    - Change the type of `tokenizationMethod` property from `String?` to `TokenizationMethod?`
      ```kotlin
      // before
      card.tokenizationMethod == "google_pay"

      // after
      card.tokenizationMethod == TokenizationMethod.GooglePay
      ```
- Changes to `PaymentMethod`
    - Change the type of `type` property from `String?` to `PaymentMethod.Type?`
      ```kotlin
      // before
      paymentMethod.type == "card"

      // after
      paymentMethod.type == PaymentMethod.Type.Card
      ```
- Changes to `SourceParams`
    - `setOwner()` now takes `OwnerParams` instead of `Map`
      ```kotlin
      // before
      sourceParams
          .setOwner(mapOf(
              "name" to "Jenny Rosen"
          ))

      // after
      sourceParams
          .setOwner(OwnerParams(
              name = "Jenny Rosen"
          ))
      ```
    - `setRedirect()` has been removed; use `setReturnUrl()` instead
      ```kotlin
      // before
      sourceParams
          .setRedirect(mapOf("return_url" to "myapp://return"))

      // after
      sourceParams
          .setReturnUrl("myapp://return")
      ```
- Changes to `AccountParams`
    - `AccountParams.createAccountParams()` is now deprecated; use the appropriate `AccountParams.create()` method.
      ```kotlin
      // before
      AccountParams.createAccountParams(
          true,
          AccountParams.BusinessType.Individual,
          mapOf(
              "address" to mapOf(
                  "line1" to "123 Market St",
                  "line2" to "#345",
                  "city" to "San Francisco",
                  "state" to "CA",
                  "postal_code" to "94107",
                  "country" to "US"
              ),
              "ssn_last_4" to "1234",
              "first_name" to "Jenny",
              "last_name" to "Rosen"
          )
      )

      // after
      AccountParams.create(
          true,
          AccountParams.BusinessTypeParams.Individual(
              address = Address(
                  line1 = "123 Market St",
                  line2 = "#345",
                  city = "San Francisco",
                  state = "CA",
                  postal_code = "94107",
                  country = "US"
              ),
              ssnLast4 = "1234",
              firstName = "Jenny",
              lastName = "Rosen"
          )
      )
      ```
- Changes to `StripeEditText`
    - `StripeEditText` now extends `TextInputEditText` instead of `AppCompatEditText`
- Changes to `CardInputWidget`
    - The postal code field is now displayed by default
    - The postal code input is not validated
    - `StripeEditText` subclasses (e.g. `CardNumberEditText`) used in this widget are now wrapped in `TextInputLayout`
- Changes to `CardMultilineWidget`
    - The postal code field is now displayed by default
    - The postal code field is now optional when displayed
    - The postal code input is not validated
    - `CardInputListener.onPostalCodeComplete()` has been removed
- Changes to `Stripe`
    - Bindings for API POST methods now take an optional `idempotencyKey`.
      Read about [Idempotent Requests](https://stripe.com/docs/api/idempotent_requests) for more details.
      ```kotlin
      // before
      stripe.createPaymentMethod(
            paymentMethodCreateParams,
            callback
      )

      // after - without idempotency key
      stripe.createPaymentMethod(
            paymentMethodCreateParams,
            callback = callback
      )

      // after - with idempotency key
      stripe.createPaymentMethod(
            paymentMethodCreateParams,
            idempotencyKey = idempotencyKey,
            callback = callback
      )
      ```
- Changes to `PaymentMethodsActivityStarter.Result`
    - The type of `paymentMethod` has been changed from `PaymentMethod` to `PaymentMethod?` (i.e. it is nullable)
- Changes to `PaymentSession`
    - `PaymentSession` now takes the `PaymentSessionConfig` instance through its constructor, instead of `init()`
      ```kotlin
      // before
      val paymentSession = PaymentSession(activity)
      paymentSession.init(listener, paymentSessionConfig)

      // after
      val paymentSession = PaymentSession(activity, paymentSessionConfig)
      paymentSession.init(listener)
      ```
    - By default, users will be asked for their postal code (i.e. `BillingAddressFields.PostalCode`) when adding a new
      card payment method.
    - `PaymentSession#init()` no longer takes a `shouldPrefetchCustomer` argument.
      If you need to specify `shouldPrefetchCustomer`, use `PaymentSessionConfig.Builder.setShouldPrefetchCustomer()`.
    - `PaymentSession#presentPaymentMethodSelection(shouldRequirePostalCode, userSelectedPaymentMethodId)` is deleted.
      If you need to specify billing details, use `PaymentSessionConfig.Builder#setBillingAddressFields()`.
    - `setShouldRequirePostalCode()` has been removed from `AddPaymentMethodActivityStarter.Args` and
      `PaymentMethodsActivityStarter.Args`. Use `setBillingAddressFields()` instead.
    - Shipping information validation and shipping methods creation logic when using `PaymentSession` has been improved.
      Previously, this was accomplished by creating a `BroadcastReceiver` and registering it for a
      particular `Intent`. This has been greatly simplified by providing `ShippingInformationValidator`
      and `ShippingMethodsFactory` interfaces that can be defined when creating the `PaymentSessionConfig`.
      See below for an example.
    
      - **Before**, using `BroadcastReceiver`
        ```kotlin
        class PaymentSessionActivity : AppCompatActivity() {
            private lateinit var broadcastReceiver: BroadcastReceiver

            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)

                val localBroadcastManager = LocalBroadcastManager.getInstance(this)
                broadcastReceiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        val shippingInformation = intent
                            .getParcelableExtra<ShippingInformation>(EXTRA_SHIPPING_INFO_DATA)
                        val shippingInfoProcessedIntent = Intent(EVENT_SHIPPING_INFO_PROCESSED)
                        if (!isValidShippingInfo(shippingInformation)) {
                            shippingInfoProcessedIntent.putExtra(EXTRA_IS_SHIPPING_INFO_VALID, false)
                        } else {
                            shippingInfoProcessedIntent
                                .putExtra(EXTRA_IS_SHIPPING_INFO_VALID, true)
                                .putParcelableArrayListExtra(
                                    EXTRA_VALID_SHIPPING_METHODS, SHIPPING_METHODS
                                )
                                .putExtra(
                                    EXTRA_DEFAULT_SHIPPING_METHOD, SHIPPING_METHODS.last()
                                )
                        }
                        localBroadcastManager.sendBroadcast(shippingInfoProcessedIntent)
                    }

                    private fun isValidShippingInfo(shippingInfo: ShippingInformation?): Boolean {
                        return shippingInfo?.address?.country == Locale.US.country
                    }
                }
                localBroadcastManager.registerReceiver(broadcastReceiver,
                    IntentFilter(EVENT_SHIPPING_INFO_SUBMITTED))
            }

            override fun onDestroy() {
                LocalBroadcastManager.getInstance(this)
                    .unregisterReceiver(broadcastReceiver)
                super.onDestroy()
            }

            private companion object {
                private val SHIPPING_METHODS = arrayListOf(
                    ShippingMethod("UPS Ground", "ups-ground",
                        0, "USD", "Arrives in 3-5 days"),
                    ShippingMethod("FedEx", "fedex",
                        599, "USD", "Arrives tomorrow")
                )
            }
        }
        ```

      - **After**, using `ShippingInformationValidator` and `ShippingMethodsFactory`
        ```kotlin
        class PaymentSessionActivity : AppCompatActivity() {
            private fun createPaymentSession(): PaymentSession {
                val customerSession = createCustomerSession()
                val paymentSession = PaymentSession(this)
                paymentSession.init(
                    listener = createPaymentSessionListener(),
                    paymentSessionConfig = createPaymentSessionConfig(),
                    savedInstanceState = savedInstanceState
                )
                return paymentSession
            }

            private fun createPaymentSessionConfig(): PaymentSessionConfig {
                PaymentSessionConfig.Builder()
                    .setShippingInformationValidator(ShippingInformationValidator())
                    .setShippingMethodsFactory(ShippingMethodsFactory())
                    .build()
            }

            private class ShippingInformationValidator :
                    PaymentSessionConfig.ShippingInformationValidator {
                override fun isValid(
                    shippingInformation: ShippingInformation
                ): Boolean {
                    return shippingInformation.address?.country == Locale.US.country
                }

                override fun getErrorMessage(
                    shippingInformation: ShippingInformation
                ): String {
                    return "The country must be US."
                }
            }

            private class ShippingMethodsFactory :
                    PaymentSessionConfig.ShippingMethodsFactory {
                override fun create(
                    shippingInformation: ShippingInformation
                ): List<ShippingMethod> {
                    return listOf(
                        ShippingMethod("UPS Ground", "ups-ground",
                            0, "USD", "Arrives in 3-5 days"),
                        ShippingMethod("FedEx", "fedex",
                            599, "USD", "Arrives tomorrow")
                    )
                }
            }
        }
        ```
    - Related to the above, `PaymentFlowExtras` is deleted

## Migrating from versions < 12.0.0
- Replace `Stripe#createTokenSynchronous(Card)` with `Stripe#createCardTokenSynchronous(Card)`
    ```java
    // Java

    // before
    stripe.createTokenSynchronous(card);

    // after
    stripe.createCardTokenSynchronous(card);
    ```

    ```kotlin
    // Kotlin

    // before
    stripe.createTokenSynchronous(card)

    // after
    stripe.createCardTokenSynchronous(card)
    ```

- Replace `Card#getCVC()` with `Card#getCvc()`
    ```java
    // Java

    // before
    card.getCVC();

    // after
    card.getCvc();
    ```

    ```kotlin
    // Kotlin

    // before
    card.getCVC()

    // after
    card.cvc
    ```

- Remove `AddPaymentMethodActivity#EXTRA_NEW_PAYMENT_METHOD`, use `AddPaymentMethodActivityStarter.Result.fromIntent()` instead
    ```java
    // Java

    // before
    private PaymentMethod getPaymentMethodFromIntent(@NonNull Intent intent) {
        return intent.getParcelableExtra<PaymentMethod>(AddPaymentMethodActivity.EXTRA_NEW_PAYMENT_METHOD);
    }

    // after
    private PaymentMethod getPaymentMethodFromIntent(@NonNull Intent intent) {
        final AddPaymentMethodActivityStarter.Result result =
            AddPaymentMethodActivityStarter.Result.fromIntent(intent)
        return result != null ? result.paymentMethod : null;
    }
    ```

    ```kotlin
    // Kotlin

    // before
    private fun getPaymentMethodFromIntent(intent: Intent): PaymentMethod? {
        return intent.getParcelableExtra(AddPaymentMethodActivity.EXTRA_NEW_PAYMENT_METHOD)
    }

    // after
    private fun getPaymentMethodFromIntent(intent: Intent): PaymentMethod? {
        val result: AddPaymentMethodActivityStarter.Result? =
            AddPaymentMethodActivityStarter.Result.fromIntent(intent)
        return result?.paymentMethod
    }
    ```

- Create overloaded `ShippingMethod` constructor with optional `detail` argument
    ```java
    // Java

    // before
    ShippingMethod("FedEx", "fedex", null, 599, "USD");
    ShippingMethod("FedEx", "fedex", "Arrives tomorrow", 599, "USD");

    // after
    ShippingMethod("FedEx", "fedex", 599, "USD");
    ShippingMethod("FedEx", "fedex", 599, "USD", "Arrives tomorrow");
    ```

    ```kotlin
    // Kotlin

    // before
    ShippingMethod("FedEx", "fedex", null, 599, "USD")
    ShippingMethod("FedEx", "fedex", "Arrives tomorrow", 599, "USD")

    // after
    ShippingMethod("FedEx", "fedex", 599, "USD")
    ShippingMethod("FedEx", "fedex", 599, "USD", "Arrives tomorrow")
    ```
    
- Payment Intent requests (i.e. requests to `/v1/payment_intents`) now return localized error messages
    ```java
    // Java

    // before
    @Test
    public void testErrorMessage() {
        Locale.setDefault(Locale.GERMANY);

        final Stripe stripe = createStripe();
        final InvalidRequestException exception = assertThrows(
                InvalidRequestException.class,
                new ThrowingRunnable() {
                    @Override
                    public void run() throws Throwable {
                        stripe.retrievePaymentIntentSynchronous("invalid");
                    }
                });
        
        // Locale is Germany, error message is in English
        assertEquals(
                "No such payment_intent: invalid",
                exception.getStripeError().getMessage()
        );
    }

    // after
    @Test
    public void testErrorMessage() {
        Locale.setDefault(Locale.GERMANY);

        final Stripe stripe = createStripe();
        final InvalidRequestException exception = assertThrows(
                InvalidRequestException.class,
                new ThrowingRunnable() {
                    @Override
                    public void run() throws Throwable {
                        stripe.retrievePaymentIntentSynchronous("invalid");
                    }
                });

        // Locale is Germany, error message is in Germany
        assertEquals(
                "Keine solche payment_intent: invalid",
                exception.getStripeError().getMessage()
        );
    }
    ```

## Migrating from versions < 11.0.0
- [AndroidX](https://developer.android.com/jetpack/androidx) is required. Please read the [Migrating to AndroidX](https://developer.android.com/jetpack/androidx/migrate) guide for more information. See [#1478](https://github.com/stripe/stripe-android/pull/1478).
- The signatures of `PaymentConfiguration.init()` and `PaymentConfiguration.getInstance()` have been changed. They now both take a `Context` instance as the first argument. See [#1479](https://github.com/stripe/stripe-android/pull/1479).
    ```kotlin
    // before
    PaymentConfiguration.init("publishable_key")
    PaymentConfiguration.getInstance()

    // after
    PaymentConfiguration.init(context, "publishable_key")
    PaymentConfiguration.getInstance(context)
    ```
- Remove `Stripe` methods that accept a publishable key. Pass publishable key in the `Stripe` constructor.
    ```
    // Example

    // before
    val stripe = Stripe(context)
    stripe.createPaymentMethodSynchronous(params, "pk_test_demo123")

    // after
    val stripe = Stripe(context, "pk_test_demo123")
    stripe.createPaymentMethodSynchronous(params)
    ```
- `Source` is immutable. All setter methods have been removed. See [#1480](https://github.com/stripe/stripe-android/pull/1480).
- `TokenCallback` and `SourceCallback` have been removed. Use `ApiResultCallback<Token>` and `ApiResultCallback<Source>` instead. See [#1481](https://github.com/stripe/stripe-android/pull/1481).
- `StripeIntent#getStatus()` has been removed. Use `StripeIntent#getOutcome()` instead.
- `PaymentIntent#getSource()` has been removed. Use `PaymentIntent#getPaymentMethodId()` instead.
- `SetupIntent#getCustomerId()` has been removed. This method was unintentionally added and always returned `null`.
- The `samplestore` app has moved to [stripe-samples/sample-store-android](https://github.com/stripe-samples/sample-store-android).
- Remove `PaymentMethodsActivity.newIntent()`. Use `PaymentMethodsActivityStarter#startForResult()` to start `PaymentMethodsActivity`.
- Remove `PaymentMethodsActivity.EXTRA_SELECTED_PAYMENT`. Use `PaymentMethodsActivityStarter.Result#fromIntent(intent)` to obtain the result of `PaymentMethodsActivity`.
- Remove `Stripe#createToken()` with `Executor` argument. Use [Stripe#createCardToken()](https://stripe.dev/stripe-android/stripe/com.stripe.android/-stripe/create-card-token.html) instead.

## Migration from versions < 10.1.0
- You must call `PaymentConfiguration.init()` before calling `CustomerSession.initCustomerSession()`.
    ```java
    PaymentConfiguration.init(PUBLISHABLE_KEY);
    CustomerSession.initCustomerSession(context, ephemeralKeyProvider);
    ```

## Migration from versions < 10.0.0
- The signature of `Stripe#retrievePaymentIntentSynchronous()` has [changed](https://github.com/stripe/stripe-android/commit/5e56663c739ec694a6a393e96b651bd3d3c7a3e7#diff-26062503dd732750d15be3173b992de6R618). It now takes a [client_secret](https://stripe.com/docs/api/payment_intents/object#payment_intent_object-client_secret) `String` instead of a `PaymentIntentParams` instance.
  See [#1172](https://github.com/stripe/stripe-android/pull/1172).
    ```java
    // before
    stripe.retrievePaymentIntentSynchronous(
          PaymentIntentParams.createRetrievePaymentIntentParams(clientSecret));

    // after
    stripe.retrievePaymentIntentSynchronous(clientSecret);
    ```

- `PaymentIntentParams` is now [`ConfirmPaymentIntentParams`](https://github.com/stripe/stripe-android/blob/master/payments-core/src/main/java/com/stripe/android/model/ConfirmPaymentIntentParams.java) and its method names have been simplified.
  See [#1172](https://github.com/stripe/stripe-android/pull/1172).
    ```java
    // before
    PaymentIntentParams.createConfirmPaymentIntentWithPaymentMethodId(
          paymentMethodId, clientSecret, returnUrl);

    // after
    ConfirmPaymentIntentParams.createWithPaymentMethodId(paymentMethodId, clientSecret, returnUrl);
    ```

- All `@StringDef` constants have been inlined in their respective `@interface`. Below is an example from `Card.FundingType`.
  See [#1173](https://github.com/stripe/stripe-android/pull/1173).
    ```java
    // before
    @Retention(RetentionPolicy.SOURCE)
    @StringDef({
            FUNDING_CREDIT,
            FUNDING_DEBIT,
            FUNDING_PREPAID,
            FUNDING_UNKNOWN
    })
    public @interface FundingType { }
    public static final String FUNDING_CREDIT = "credit";
    public static final String FUNDING_DEBIT = "debit";
    public static final String FUNDING_PREPAID = "prepaid";
    public static final String FUNDING_UNKNOWN = "unknown";

    // after
    @Retention(RetentionPolicy.SOURCE)
    @StringDef({
            FundingType.CREDIT,
            FundingType.DEBIT,
            FundingType.PREPAID,
            FundingType.UNKNOWN
    })
    public @interface FundingType {
        String CREDIT = "credit";
        String DEBIT = "debit";
        String PREPAID = "prepaid";
        String UNKNOWN = "unknown";
    }
    ```

## Migration from versions < 9.3.3
- The enum `PaymentIntent.Status` is now `StripeIntent.Status`
- The enum `PaymentIntent.NextActionType` is now `StripeIntent.NextActionType`

These changes should not impact Java integrations. For Kotlin integrations, please change your reference as shown in the example below.

```kotlin
// before
PaymentIntent.Status.Succeeded

// after
StripeIntent.Status.Succeeded
```

## Migration from versions < 9.3.0
- `CustomerSession`'s Listener interfaces's `onError()` method now have a `@NonNull` `errorMessage` argument
    ```java
    // before
    new CustomerSession.CustomerRetrievalListener() {
        @Override
        public void onError(int errorCode, @Nullable String errorMessage,
                            @Nullable StripeError stripeError) {

        }
    }

    // after
    new CustomerSession.CustomerRetrievalListener() {
        @Override
        public void onError(int errorCode, @NonNull String errorMessage,
                            @Nullable StripeError stripeError) {

        }
    }
    ```

- `PaymentResultListener` has been removed
- `PaymentSession#completePayment()` has been replaced with `PaymentSession#onCompleted()`
    ```java
    // before
    private void chargePaymentMethod() {
        mPaymentSession.completePayment(new PaymentCompletionProvider() {
            @Override
            public void completePayment(@NonNull PaymentSessionData data,
                                        @NonNull PaymentResultListener listener) {
                // Make async request to your backend to charge the payment method.
                // Upon success, call:
                listener.onPaymentResult(PaymentResultListener.SUCCESS);
            }
        });
    }

    // after
    private void chargePaymentMethod() {
        // Make async request to your backend to charge the payment method.
        // Upon success, call:
        mPaymentSession.onCompleted();
    }
    ```

## Migration from versions < 9.2.0
- `Card` model is now immutable
  - `Card#getType()` is now `Card#getBrand()`

## Migration from versions < 9.1.0
- [Standard UI components](https://stripe.com/docs/mobile/android/standard) now use `PaymentMethod` instead of `Source`
    - Setting a customer's default payment method is not available for PaymentMethod objects
    - `CustomerSession#getPaymentMethods()` and `CustomerSession#attachPaymentMethod()` have been added
    - `PaymentSessionData#getSelectedPaymentMethodId()` is now `PaymentSessionData#getPaymentMethod()` and returns a `PaymentMethod`. See usage in the samplestore app's [PaymentActivity.java](https://github.com/stripe/stripe-android/blob/194fef4c1c1981b8423125f26abf4b23f12631f8/samplestore/src/main/java/com/stripe/samplestore/PaymentActivity.java).
- Remove the following unused methods from `PaymentConfiguration`
  - `getRequiredBillingAddressFields()`
  - `setRequiredBillingAddressFields()`
  - `getShouldUseSourcesForCards()`
  - `setShouldUseSourcesForCards()`

## Migration from versions < 9.0.0
- `minSdkVersion` is now 19

- `AccountParams.createAccountParams()` requires a `AccountParams#BusinessType` parameter
    ```java
    // before
    AccountParams.createAccountParams(
      true,
      createBusinessData()
    );
    
    // after, AccountParams.BusinessType is required
    
    // for Individual entities
    AccountParams.createAccountParams(
      true,
      BusinessType.Individual,
      createBusinessData()
    );
    
    // for Company entities
    AccountParams.createAccountParams(
      true,
      BusinessType.Company,
      createBusinessData()
    );
    ```

- `CustomerSession.initCustomerSession()` now has a `Context` parameter.
   Related, `CustomerSession` public instance methods no longer have a `Context` parameter.
   ```java
   // before
   CustomerSession.initCustomerSession(ephemeralKeyProvider);
   CustomerSession.getInstance().setCustomerShippingInformation(this, listener);

   // after
   CustomerSession.initCustomerSession(this, ephemeralKeyProvider);
   CustomerSession.getInstance().setCustomerShippingInformation(listener);
   ```

- [`PaymentIntent`](https://github.com/stripe/stripe-android/blob/master/payments-core/src/main/java/com/stripe/android/model/PaymentIntent.java) has been updated to reflect [API version 2019-02-11](https://stripe.com/docs/upgrades#2019-02-11)
    - `PaymentIntent.Status.RequiresSource` is now `PaymentIntent.Status.RequiresPaymentMethod`
    - `PaymentIntent.Status.RequiresSourceAction` is now `PaymentIntent.Status.RequiresAction`
    - `PaymentIntent.NextActionType.AuthorizeWithUrl` has been removed
    - `PaymentIntent#getNextSourceAction()` is now `PaymentIntent#getNextAction()`
    - `PaymentIntent#getAuthorizationUrl()` is now `PaymentIntent#getRedirectUrl()`
    - `PaymentIntent#requiresAction()` has been added as a convenience
    - `PaymentIntent#getStatus()` now returns a `PaymentIntent.Status` enum value instead of a `String`

- [`Address`](https://github.com/stripe/stripe-android/blob/master/payments-core/src/main/java/com/stripe/android/model/Address.java) is now immutable and its setters have been removed.
  Use `Address.Builder` to create a new `Address` object.

## Migrating from versions < 7.0.0
- Remove Bitcoin source support because Stripe [no longer processes Bitcoin payments](https://stripe.com/blog/ending-bitcoin-support)
    - Sources can no longer have a "BITCOIN" source type. These sources will now be interpreted as "UNKNOWN".
    - You can no longer `createBitcoinParams`. Please use a different payment method.

## Migrating from versions < 5.0.0
- `StripeApiHandler` methods can no longer be called directly.
- `PaymentConfiguration` now stores your public key and is depended upon for `CustomerSession`.
- Many *Utils* classes have been migrated to package-private access.

## Migrating from versions < 4.0.0

- Instantiation of a Stripe object can no longer throw an `AuthenticationException`.
    - Any time you were instantiating a Stripe object in a try/catch block will be simplified.
    ```java
    Stripe stripe;
    try {
       stripe = new Stripe(mContext, MY_PUBLISHABLE_KEY);
    } catch (AuthenticationException authEx) {
       // This never happens because you check your key.
    }
    ```
    now becomes
    ```java
    Stripe stripe = new Stripe(mContext, MY_PUBLISHABLE_KEY);
    ```
- `Stripe#setDefaultPublishableKey(String key)` has similarly been changed, and no longer needs to be wrapped.
- Both methods can still throw an `IllegalArgumentException` if an invalid key is used, but as a
runtime exception, that does not need to be wrapped.
- `AuthenticationException` will now only be thrown if you attempt to create a `Token` or `Source`
with an invalid key.
