# Physical Device QA Report — Status: BLOCKED / NOT EXECUTED

**Status:** `BLOCKED / NOT EXECUTED`  
**Environment:** Headless Linux container — no Android Emulator, no ADB daemon, and no physical dual-SIM OEM handset attached.

---

## 1. Required On-Device Scenarios Pending Owner QA

| # | Scenario | Why Device Verification Is Required | Automated Coverage Present |
|---|---|---|---|
| 1 | Real dual-SIM `SMS_RECEIVED` slot attribution (`SUBSCRIPTION_ID` / `slot`) | OEM telephony stacks (Xiaomi/Oppo/Vivo/Infinix/Samsung) vary in `SmsReceiver` intent extras | Logic unit-tested in `Phase24LifecycleAndSyncTest` & `OwnershipAndIsolationTest` |
| 2 | Live `READ_SMS` 3-day inbox fallback recovery | Requires real Telephony ContentProvider queries | Mocked Robolectric tests pass |
| 3 | Background survival & OEM Battery Optimization / Autostart (`KeepAliveService` + `BootReceiver`) | Requires real OS Doze & vendor power-manager enforcement | Manifest + scheduler unit-tested |
| 4 | Visual UI/animation & RTL rendering across all `30` languages & Dark/Light themes | Real OLED rendering, font fallback, and keyboard insets require screen inspection | `DesignSystemAndThemeTest`, `Phase232UiAndAnimationTest`, `ThirtyLanguageLocalizationTest` pass |
| 5 | App-data-clear / uninstall-reinstall & One-Time Key replay resistance | Validates Android Keystore key lifecycle & server ledger enforcement | Encrypted storage & key replay ledger unit-tested |
