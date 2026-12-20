# KeyChain — VibeOS v5

AOSP `packages/apps/KeyChain` (`com.android.keychain`) serves `com.android.keychain.CHOOSER` when an app or browser requests a client TLS certificate via `KeyChain.choosePrivateKeyAlias()`.

## Screens covered
1. **Certificate Chooser Dialog** (`KeyChainActivity.java`, `res/values/styles.xml`, `cert_chooser_header.xml`, `cert_item.xml`):
   - Reparented `KeyChainTransparent` from `Theme.AppCompat.DayNight.NoActionBar` (which rendered AppCompat Light in day mode) to always-dark `Theme.AppCompat.NoActionBar` + `VibeAlertDialogTheme` (`#000000` fill, `1.5 dp` `#F4ECDB` outline, `24 dp` corners, `0 dp` elevation, `0.6` scrim, dark bars, `forceDarkAllowed=false`).
   - Restyled rows (`cert_item.xml`) to `64 dp` non-ripple `vibe_row_bg`, `#59F4ECDB` inset hairlines (`vibe_divider.xml`), cream/orange `vibe_radio.xml` indicators, `#F4ECDB` `17 sp` Inter Light alias, `#B3F4ECDB` `14 sp` subject.
   - Styled **Select** as filled `#F4ECDB` pill (with `35%` disabled state when unselected, preserving `setFilterTouchesWhenObscured(true)`) and **Deny** as cream-outlined pill.
2. **Slow-Loading Certificate Snackbar** (`KeyChainActivity.showSnackBar()`):
   - Restyled Material `Snackbar` to `#000000` fill with `1.5 dp` `#F4ECDB` cream outline (`vibe_snackbar_bg.xml`), `#F4ECDB` text, `0 dp` elevation.

## How to reach on the phone
- Open a mutual-TLS website in **Browser** (or any VPN/email app invoking `KeyChain.choosePrivateKeyAlias()` after at least one user certificate is installed).

## On-phone checks
1. Trigger a client-certificate request with 2+ installed certificates: verify pure black cream-outlined dialog, Inter Light alias/subject rows, cream/orange radio dots, and outlined Deny / filled Select pills.
2. Verify **Select** stays disabled until a certificate is selected and respects obscured-touch filtering.
