# Physical Device Acceptance — NexOra-SMS-Reader

---

## 1. Execution Boundary Disclosure

**Physical Android hardware & telephony radios are NOT available inside this cloud Linux container (no ADB, no physical SIM slots, no OEM battery daemon).** Therefore, physical device checks are strictly recorded as `NOT EXECUTED — EXTERNAL DEVICE QA REQUIRED`.

---

## 2. Owner Physical Device Verification Protocol (Pre-Play Release)
1. **Dual-SIM Real Telephony Test**:
   - Configure SIM 1-only Project A and SIM 2-only Project B on a dual-SIM Android 12–16 handset.
   - Receive live bKash SMS on SIM 1 -> confirm assigned ONLY to Project A; unknown slot (`0`) rejected cleanly for SIM-pinned projects.
2. **OEM Aggressive Battery Optimization & Broadcast Recovery**:
   - Test on Xiaomi (MIUI/HyperOS), Infinix/Tecno (XOS/HiOS), and Samsung One UI: verify `KeepAliveService` persistent notification, `SmsReceiver` broadcast latency, `SmsInbox` `READ_SMS` 3-day safety-net recovery when broadcast is delayed, and `BootReceiver` reboot auto-resume.
3. **End-to-End Live Universal Key & Offline Queue Toggle**:
   - Activate Project with live Key-Gen `reader` (`RDR-`) key (verify second activation fails closed) AND `device` (`DEV-`) key (verify active status without one-time burn).
   - Enable Airplane Mode -> receive MFS payment SMS -> force-stop app -> reboot device -> re-enable Wi-Fi -> confirm single upload with zero duplicates and raw SMS body wiped (`""`).
4. **30-Language & Dark/Light Visual Check**:
   - Switch between `bn`, `en`, and RTL `ar` on-device across Onboarding, Home, Transactions, Settings, and 3-field Project Dialog; confirm zero clipped glow borders or RTL alignment regressions.
