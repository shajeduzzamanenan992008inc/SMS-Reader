# Privacy Policy — NexOra-SMS-Reader

**Effective Date:** December 19, 2026  
**Application:** NexOra-SMS-Reader (`com.omega.nexora`, v1.2)  
**Publisher:** Shajeduzzaman Enan (OMEGA Future Experience)  
**Repository:** https://github.com/shajeduzzamanenan992008inc/SMS-Reader

---

## 1. Summary

NexOra-SMS-Reader is a **payment-only** SMS reader for merchants and operators who connect their own database project (Firebase Realtime Database or Supabase HTTPS endpoint) using a one-time Reader Key.

- **Only verified payment transaction SMS alerts** (such as bKash, Nagad, Rocket, and explicitly supported payment providers) are parsed and synchronized.
- **OTPs, PINs, passwords, login/verification codes, promotional messages, and personal SMS conversations are strictly blocked** and never uploaded.
- **Your Android system SMS Inbox is read-only** — NexOra never edits, marks, or deletes messages in your system inbox.
- **No third-party advertising, analytics SDKs, or data selling** are included in the app.

---

## 2. Information Processed

When you grant permission and configure an active project, NexOra processes only:

1. **Payment Transaction Details** extracted from supported incoming payment SMS alerts (`RECEIVE_SMS` / `READ_SMS`):
   - Payment provider name (e.g., bKash, Nagad, Rocket)
   - Transaction type and direction (e.g., Payment Received, Cash In, Send Money, Cash Out, Payment)
   - Transaction ID (`TrxID`), amount, currency, balance (if present), timestamp, and sender/receiver account identifiers when present in the payment alert
2. **SIM Slot Identifier** (`READ_PHONE_STATE`):
   - Used solely to attribute incoming payment alerts to SIM 1 or SIM 2 for multi-SIM routing. NexOra does not read call logs or make phone calls.
3. **Project & Reader Configuration** (entered by the user):
   - Project name, HTTPS database endpoint URL, one-time Reader Key, and optional Supabase account session credentials.
4. **Device Installation Identifier**:
   - A locally generated random UUID (`nxdev-...`) used solely for one-time Reader Key attribution and revocation checks.

### Data Explicitly NOT Processed or Uploaded
- Personal conversations or contacts
- One-time passwords (OTPs), PINs, passwords, or security/login codes
- Unknown or unclassified SMS messages (fail-closed policy)
- Location, microphone, camera, photos, media, or advertising IDs

---

## 3. How Data Is Stored & Protected

- **On-Device Encryption**: Local payment records, project credentials, and session tokens are protected with **AES-256-GCM** backed by the **Android Keystore**.
- **Backup & Transfer Exclusion**: Android Auto Backup and Android 12+ device-to-device/cloud extraction are explicitly disabled for application databases, preferences, and files.
- **Transport Security**: All network sync uses **HTTPS only** (`usesCleartextTraffic="false"`). Release builds enforce signing certificate verification (fail-closed when unconfigured).
- **Local Cleanup**: Users can run *Safe Verified Cleanup* to clear temporary local raw SMS payload text for records already confirmed as synced, while preserving structured payment history.

---

## 4. Data Sharing & Destination

Data is transmitted **exclusively** to the HTTPS project endpoint that you explicitly configure and authenticate (your Firebase Realtime Database or Supabase project). NexOra does not operate a shared consumer advertising or brokerage server.

---

## 5. Background Operation & Notifications

NexOra uses a `specialUse` foreground service (`sms_listener`) with a persistent status notification (`POST_NOTIFICATIONS`) to keep payment SMS monitoring reliable while the app is closed. Users can pause or disable background monitoring anytime in **Settings**.

Exempting NexOra from battery optimization (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) is **optional** and helps deliver real-time payment alerts in Doze mode. Declining still allows periodic background sync via WorkManager.

---

## 6. User Controls, Retention & Deletion

- **Pause / Disable Monitoring**: Toggle *Keep Always Running* off in Settings, or revoke SMS/notification permissions in Android Settings at any time.
- **Delete Local History**: Use *Clear Local History* in Settings to remove records stored on the device.
- **Delete a Project**: Deleting a project stops syncing to that project and removes local routing/project data. Simply closing the app does **not** delete a project.
- **Remote Deletion**: For supported Supabase-backed synced records, users can choose local-only, remote-only, or local-and-remote deletion from the Transactions screen.
- **Review Disclosures**: Re-open **Settings → Privacy & Permission Disclosures** at any time.

---

## 7. Contact

For privacy or security inquiries, please open a report via the official repository:  
https://github.com/shajeduzzamanenan992008inc/SMS-Reader/issues
