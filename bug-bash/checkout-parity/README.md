# Checkout Sessions: Android bugs found by comparing against iOS

This folder records Android Checkout bugs found by checking each iOS bug in the [Mobile Checkout Elements Bug Tracker](https://docs.google.com/document/d/1bV3WyCppVILnOFxwnyVmY0bFxOTO_5gd3LsZ0xzLrD0/edit) and the [private preview bug bash doc](https://docs.google.com/document/d/1NOs05ny3S_QYwwmsQt7Tk7iRYMxWY1mM955HhTfcHqo/edit?tab=t.zcgjhmlu28pt) against Android. "iOS #N" below refers to entry N in the tracker, and "iOS P#" is the priority humans set on that entry (as of Dec 1, 2026).

All results were re-checked on Nov 30, 2026 against master [`500472cf99`](https://github.com/stripe/stripe-android/commit/500472cf99869a8060108bbccc1489144573589f), using the CheckoutElementsController Example playground (`paymentsheet-example`, base debug) on an API 36 emulator.

| # | Bug | iOS counterpart | iOS P# | Status on `500472cf99` | Evidence |
|---|---|---|---|---|---|
| [1](#1-removed-saved-card-comes-back-after-a-local-update-and-confirming-it-fails) | Removed saved card comes back after a local update, and confirming it fails | iOS #1 | P1 | Reproduces | Emulator |
| [2](#2-guest-checkout-cant-opt-into-saving-a-card) | Guest checkout can't opt into saving a card | iOS #2 | P2 | Reproduces | Emulator + control |
| [3](#3-editing-the-selected-saved-cards-billing-address-in-the-sheet-skips-tax-sync) | Editing the selected saved card's billing address in the sheet skips tax sync | iOS #22 | P2 | Reproduces | Emulator |
| [4](#4-a-card-saved-during-checkout-isnt-preselected-in-the-next-session) | A card saved during Checkout isn't preselected in the next session | iOS #24 (Android: filed as #44) | P4 | Reproduces | Emulator |
| [5](#5-link-inline-signup-in-passthrough-mode-ignores-the-save-checkbox) | Link inline signup in passthrough mode ignores the save checkbox | iOS #25 | P3 | Reproduces | Emulator + control |
| [6](#6-local-updates-still-apply-after-the-session-completes) | Local updates still apply after the session completes | iOS bug bash, Bundle E finding 2 | None set (Bundle E report suggested P1) | Reproduces | Unit test |
| ~~[7](#7-links-pay-another-way-in-the-embedded-element-just-closes-link)~~ | ~~Link's "Pay another way" in the embedded element just closes Link~~ | ~~Bug bash log row~~ | ~~P0 for iOS ECE; P3 for Android~~ | Dropped: not a bug | ~~Emulator~~ |
| [8](#8-updateemail-keeps-the-previous-emails-link-account) | `updateEmail` keeps the previous email's Link account | Same symptom as iOS #6 | P1 | Reproduces | Unit test |
| [9](#9-fixed-successful-link-wallet-payments-reported-as-failed) | Successful Link wallet payments reported as failed | Android only (tracker #33) | — (Android #33: P0) | **Fixed** by [`18b530bc44`](https://github.com/stripe/stripe-android/commit/18b530bc44) | Emulator |

The two unit tests are in [`CheckoutElementsControllerTest.kt`](../../paymentsheet/src/test/java/com/stripe/android/checkout/CheckoutElementsControllerTest.kt) on this branch. Both fail on master, which is the bug.

```bash
./gradlew :paymentsheet:testDebugUnitTest \
  --tests 'com.stripe.android.checkout.CheckoutElementsControllerTest.updateEmail looks up the new email in Link after the previous email had a Link account' \
  --tests 'com.stripe.android.checkout.CheckoutElementsControllerTest.local updates are rejected after the session completes'
```

## Using the settings files

The [`settings/`](settings) folder has playground settings for the emulator repros. Each file overrides only the listed settings; everything else keeps the playground defaults. To use one:

1. Push it to the device: `adb push settings/<file>.json /sdcard/Download/`
2. In the playground, tap ⋮ → **Import settings from JSON** and pick the file.

---

## 1. Removed saved card comes back after a local update, and confirming it fails

**iOS counterpart:** iOS #1. On Android it's worse: the customer can select the detached card, and confirming it fails.

**Repro** (settings: [`01-returning-customer.json`](settings/01-returning-customer.json))
1. Tap **Create Checkout Session**. The returning customer's saved Visa 4242 is listed.
2. Tap **Edit** on Visa 4242 → **Remove** → **Remove**. The card disappears from the list.
3. Select Google Pay, then tap **Clear** (this calls `clearPaymentOption()`, a local-only update).
4. Visa 4242 is back in the list.
5. Select it and tap **Confirm**.

**Actual:** Confirmation fails with *"The provided PaymentMethod … was detached from a Customer. It may not be used again."*

**Expected:** The removed card stays removed.

| After remove | After Clear | Confirming the card |
|---|---|---|
| <img src="images/01-after-remove.png" width="250"> | <img src="images/01-card-reappears.png" width="250"> | <img src="images/01-confirm-fails.png" width="250"> |

**Root cause:** For Checkout, [`SavedPaymentMethodRepository.detachPaymentMethod`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentsheet/repositories/SavedPaymentMethodRepository.kt#L49-L56) throws away the session response the server returns, so the controller's `checkoutSessionResponse.customer` still lists the card. Any update that doesn't call the server then calls [`CheckoutStateLoader.reload`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/checkout/CheckoutStateLoader.kt#L50-L64), which rebuilds the customer from that stale response ([`CustomerState.kt#L36`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentsheet/state/CustomerState.kt#L36)) and publishes it. Card edits (expiry, billing address) are reverted the same way.

**Triggers:** Any update that doesn't call the server, not just `clearPaymentOption`.
- **Seen on the emulator:** `clearPaymentOption`, and `updateEmail` before [`0fb19bf9a6`](https://github.com/stripe/stripe-android/commit/0fb19bf9a6) made it fail for sessions with a server email.
- **From code:** `updateShippingAddress` when tax isn't calculated from shipping; selecting a saved card when tax isn't calculated from billing.
- **Not affected:** updates that call the server (promotion codes, currency, tax-region updates), because they return a fresh customer.

## 2. Guest checkout can't opt into saving a card

**iOS counterpart:** iOS #2.

**Repro** (settings: [`02-guest-save-enabled.json`](settings/02-guest-save-enabled.json))
1. Tap **Create Checkout Session**. With Guest plus "Save payment methods", the playground sends `customer_creation=always` and `saved_payment_method_options.payment_method_save=enabled`.
2. Tap **Card**.

**Actual:** There's no save checkbox, only Link's "Save my info for faster checkout".

**Expected:** A save checkbox, so the card can be saved to the customer created at confirmation.

**Control** ([`02-control-new-customer.json`](settings/02-control-new-customer.json)): the same merchant with a New customer shows "Save payment details to Mobile Example Account for future purchases".

| Guest (bug) | New customer (control) |
|---|---|
| <img src="images/02-guest-card-form.png" width="250"> | <img src="images/02-control-new-customer.png" width="250"> |

**Root cause:** [`CreateCustomerMetadata.kt#L33`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentsheet/state/CreateCustomerMetadata.kt#L33) returns no customer metadata when the session has no customer yet. That drops the server's `payment_method_save=enabled`, so the form falls back to "no customer" and hides the checkbox.

**Playground note:** The playground hides "Save payment methods" for Guest, but an imported value is still used.

## 3. Editing the selected saved card's billing address in the sheet skips tax sync

**iOS counterpart:** iOS #22, the "edit" manifestation.

**Repro** (settings: [`03-billing-tax-returning.json`](settings/03-billing-tax-returning.json); see the playground note below)
1. Tap **Create Checkout Session**. Visa 4242 (South San Francisco, CA) is selected, with Sales Tax $11.85 and a total of $131.85.
2. Tap **Select** to open the sheet, then tap **Edit** on Visa 4242.
3. Change the billing address to 1120 SW 5th Ave, Portland, OR 97204 (no sales tax) and tap **Save**.
4. Close the sheet with **×**. Don't tap Continue.

**Actual:** The cart still shows $11.85 tax. Tapping **Confirm** fails with "Something went wrong", and the tax then refreshes to $0.00. A second Confirm succeeds.

**Expected:** Tax updates to $0.00 when the edit is saved, and the first Confirm succeeds.

| Before | After editing and closing | First Confirm |
|---|---|---|
| <img src="images/03-before-edit.png" width="250"> | <img src="images/03-stale-tax-after-close.png" width="250"> | <img src="images/03-first-confirm-fails.png" width="250"> |

**Root cause:** In this sheet mode the selector is [`ImmediateSavedPaymentMethodSelector`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentelement/embedded/EmbeddedActivityModule.kt#L303-L320), whose `syncBillingAfterEdit` doesn't update the tax region. When the sheet is closed, [`CheckoutSheetLauncher`'s `Cancelled` branch](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/checkout/CheckoutSheetLauncher.kt#L150-L153) takes the edited card's new address without a tax update. At confirm, the tax total no longer matches, so confirmation fails once and the session is re-fetched. Tapping Continue does sync tax.

**Playground note:** Master's own tax scenarios currently fail to create a session for a returning customer:
- Without invoice creation, the backend returns *"Automatic tax requires invoice creation for this Checkout Session."*
- With the playground's **Invoice creation** setting, it returns *"You can not pass `invoice_creation[invoice_data]` in `modeless` mode."*

To run this repro I built the playground locally with `invoice_data` removed from [`CheckoutSessionParamsFactory.putInvoiceCreation`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet-example/src/main/java/com/stripe/android/paymentsheet/example/playground/checkout/CheckoutSessionParamsFactory.kt). That change isn't on this branch.

## 4. A card saved during Checkout isn't preselected in the next session

**iOS counterpart:** iOS #24.

**Repro** (one returning customer across three sessions: set **Customer ID** to the same customer each time)
1. Session 1: pay with **Link**.
2. Session 2: Link is preselected (correct, it was last used). Pay with a new card (Visa 4000 0566 5566 5556) with **Save payment details** checked.
3. Session 3: start a new session.

**Actual:** Link is preselected. The just-saved Visa •••• 5556 is listed first but not selected.

**Expected:** Visa •••• 5556, the last payment method used, is preselected.

| Session 2 start | Session 3 start |
|---|---|
| <img src="images/04-session2-start.png" width="250"> | <img src="images/04-session3-preselects-link.png" width="250"> |

**Root cause:** The preference is written and read under different keys:
- **Write:** [`ConfirmationSaver`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentelement/confirmation/ConfirmationSaver.kt#L40) writes under `stripeIntent.paymentMethod?.customerId`, which is the customer for a saved card but empty (the guest key) for Link and Google Pay.
- **Read:** [`PaymentElementLoader`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentsheet/state/PaymentElementLoader.kt#L895) reads under `configuration.customer?.id`, and Checkout always sets that to null ([`CheckoutCommonConfigurationFactory.kt#L92`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/checkout/CheckoutCommonConfigurationFactory.kt#L92)).

So a saved card's preference is never read back, and an older Link or Google Pay preference wins.

## 5. Link inline signup in passthrough mode ignores the save checkbox

**iOS counterpart:** iOS #25.

**Repro** (settings: [`05-card-only-fresh-customer.json`](settings/05-card-only-fresh-customer.json); replace the customer ID with a new customer whose email has no Link account)
1. Tap **Create Checkout Session**. It's card-only, so Link runs in passthrough mode and shows the "Bank" row.
2. Tap **Card**, enter Mastercard 5555 5555 5555 4444, check **Save payment details…**, and enter a phone number in Link's signup field.
3. Tap **Continue**, then **Confirm**. The payment completes.
4. Start a new session for the same customer.

**Actual:** No saved card. The Link account was created (the Link row now shows the email).

**Expected:** Mastercard 4444 is saved to the customer.

**Control:** In the next session, pay with Visa 4242 and **Save** checked, with no Link signup. The session after that lists Visa 4242.

| Save + Link signup | Next session (bug) | After control payment |
|---|---|---|
| <img src="images/05-save-and-link-signup.png" width="250"> | <img src="images/05-next-session-not-saved.png" width="250"> | <img src="images/05-control-card-saved.png" width="250"> |

**Root cause:** After passthrough signup, Link hands Checkout the shared card as an existing payment method. Checkout's saved-payment-method branch hard-codes [`savePaymentMethod = null`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/paymentelement/confirmation/intent/CheckoutSessionConfirmationInterceptor.kt#L84). The customer's choice only reaches `setupFutureUsage`, which the Checkout confirm request doesn't send.

## 6. Local updates still apply after the session completes

**iOS counterpart:** the iOS bug bash's Bundle E finding 2: an address change requested during confirmation can change the local session after payment completes.

**Repro:** the unit test `local updates are rejected after the session completes` in [`CheckoutElementsControllerTest.kt`](../../paymentsheet/src/test/java/com/stripe/android/checkout/CheckoutElementsControllerTest.kt). It commits a COMPLETE session (as the coordinator does after a successful confirm), then calls `updateShippingAddress` and `updateEmail`.

**Actual:** `expected instance of: …OperationResult.Failed but was instance of: …OperationResult.Succeeded`. The completed session takes the new address.

**Expected:** Both updates are rejected once the session is complete.

**Root cause:** [`withCheckoutState`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/checkout/CheckoutElementsController.kt#L435-L460) only rejects a mutation if the controller isn't configured or a sheet is open; it never checks the session's status. The existing coordinator test `mutation waits for confirmation to complete without loading state flicker` shows that a mutation started during confirmation waits and then runs after the completed session is committed.

**Not checked:** I haven't run this end to end in the playground; it has no control that updates shipping while a confirmation is in flight.

## ~~7. Link's "Pay another way" in the embedded element just closes Link~~

**Dropped: not a bug.** Closing Link is the right behavior here: in the embedded element, the other payment methods are right there, so the customer can pick one. The original bug bash row was about the button's label, and it's been decided that's fine.

**Counterpart:** bug bash log row "[iOS/Android] ECE, Embedded iOS" (Bella Koch). The Android ECE path was fixed in [`32bf471f7d`](https://github.com/stripe/stripe-android/commit/32bf471f7d); the bug bash rated removing it elsewhere on Android P3.

**Repro** (default settings)
1. Tap **Create Checkout Session**, select **Link**, and tap **Confirm**.
2. Enter the test code 000000. The wallet shows **Pay another way**.
3. Tap **Pay another way**.

**Actual:** Link closes, the playground shows "Confirmation canceled", and Link is still selected. No other payment method is offered.

**Expected:** No "Pay another way" button outside PaymentSheet, or a button that actually leads to another payment method.

| Link wallet | After tapping it |
|---|---|
| <img src="images/07-link-wallet-pay-another-way.png" width="250"> | <img src="images/07-after-pay-another-way.png" width="250"> |

**Root cause:** [`CheckoutConfirmationPerformer`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/checkout/CheckoutConfirmationPerformer.kt#L81-L85) calls `toConfirmationOption` without `showSecondaryButtonForLink = false`, which the ECE path passes.

## 8. `updateEmail` keeps the previous email's Link account

**Counterpart:** same symptom as iOS #6, different root cause.

**Repro:** the unit test `updateEmail looks up the new email in Link after the previous email had a Link account` in [`CheckoutElementsControllerTest.kt`](../../paymentsheet/src/test/java/com/stripe/android/checkout/CheckoutElementsControllerTest.kt). It runs the real controller against a stubbed network: it sets an email that has a Link account, then a different email. This test first lived on [`yuki/checkout-update-email-stale-link-account-repro`](https://github.com/stripe/stripe-android/tree/yuki/checkout-update-email-stale-link-account-repro).

**Actual:** `expected: new@example.com but was: previous@example.com`

**Expected:** Link looks up the new email.

**Root cause:** Every mutation rebuilds the Link configuration with the new email, but [`DefaultLinkAccountManager.lookupAccount`](https://github.com/stripe/stripe-android/blob/500472cf99869a8060108bbccc1489144573589f/paymentsheet/src/main/java/com/stripe/android/link/account/DefaultLinkAccountManager.kt#L594-L616) returns the account it already holds ("If we already have an account, return it"). Nothing on the `updateEmail` path clears it.

**Not checked:** Not verified against the live backend or in the playground.

## 9. Fixed: successful Link wallet payments reported as failed

**Counterpart:** Android only. Found on `1516eff220`.

**Bug:** A Link wallet payment completed on the server, but the result callback got `Failed("Checkout confirmation succeeded without returning the confirmed session.")`. The coordinator's post-confirm refresh failed with "This Checkout Session is no longer active". This was introduced by [#15374](https://github.com/stripe/stripe-android/commit/51ac1f1586).

**Now:** Fixed by [`18b530bc44`](https://github.com/stripe/stripe-android/commit/18b530bc44) "Fix successful native Link payments reported as failed in Checkout". On `500472cf99`, a Link wallet payment returned `Result: Completed(paymentStatus=Paid)`.

---

## Checked and not affected on Android

These iOS bugs were checked on Android and don't reproduce:
- **Run on the emulator (against `1516eff220`):**
  - iOS #27: Link signup box pre-checked. Its backend fix was already merged.
  - iOS #28: bank linking in $0 sessions. Both the US bank account and Link Bank rows open Financial Connections.
  - iOS #29: adding a bank in the native Link wallet. The bank was added and selected.
  - Bug bash P0: new US bank account not selected after Continue.
  - Bug bash P0: backing out of the bank flow leaves a blank sheet.
  - Bug bash P0: can't save a card for a New customer.
- **Code reading only:**
  - iOS #3, #4, #5, #26, #30, #31, #32
  - The currency selector mismatch
  - Losing the saved card after a failed tax update
  - `clearPaymentOption` with the sheet
  - The decline-then-retry error
  - Bug bash P0: PE view forms not opening after Done

Already tracked as Android entries: iOS #11 is Android #15, and iOS #23 is Android #14. iOS #21 doesn't apply, because Android hides card network selection for Checkout saved cards.
