# FINAL-OWNER-ACTION-CHECKLIST.md

তারিখ: 2026-12-19  
এই তালিকার বাইরের সব কাজ এই ফেজে করা হয়েছে; নিচের কাজগুলো শুধু repository owner/operators করতে পারবেন। কোনো secret এই রিপোর্টে বা কোডে বসানো হয়নি।

## A. Git ও CI baseline

1. এই workspace-এর পরিবর্তনগুলো (নিচের ফাইল তালিকা) GitHub `main`-এ commit করুন এবং واقعিক `git rev-parse HEAD` রেকর্ড করুন।
   - পরিবর্তিত: `app/src/main/java/com/omega/nexora/ReaderActivation.java`, `Projects.java`, `Sync.java`, `scripts/test-verify-release-signing.mjs`
   - নতুন: `app/src/test/java/com/omega/nexora/FinalRegressionTest.java`, `docs/final/*.md`
2. Verify করুন `.github/workflows/android-ci.yml` সব job সবুজ (বিশেষত security gate `--require-git`, Firebase emulator, unit tests, lint, R8)।
3. CodeQL-এর সর্বশেষ run-এ কোনো high/critical alert নেই নিশ্চিত করুন।

## B. Reader Key contract ও provisioning

4. Admin/Key-Gen provisioning-এ `nexora_reader_keys.reader_name` সেট করুন (না হলে activation `READER_NAME_NOT_CONFIGURED` দিয়ে fail করবে — এটি ইচ্ছাকৃত fail-closed)।
5. Supabase project-এ migration 0001–0007 apply করুন; প্রযোজ্য হলে `NOTIFY pgrst, 'reload schema';` চালান। তারপর `preflight_nexora_reader_key` ও `consume_nexora_reader_key` 4-arg/3-arg আচরণ যাচাই করুন।
6. Key-Gen upstream (আলাদা repo, read-only ছিল) owner হিসেবে সিদ্ধান্ত নিন:
   - `POST /api/v1/reader/activate` response-এ `reader_id`, `reader_name`, `key_type`, `permissions`, `expires_at` যোগ করুন (additive, backward-compatible)।
   - `_update_key_row`-কে caller fragment-এর বদলে column→value allowlist dict-এ রূপান্তর করুন।
   - `reader_keys` ও `nexora_reader_keys`-এর sync/মালিকানা নীতি নির্ধারণ করুন।

## C. Release signing ও certificate pin

7. GitHub repository secrets সেট করুন:
   - `ANDROID_UPLOAD_KEYSTORE_BASE64` — আপনার আসল upload keystore-এর base64
   - `ANDROID_UPLOAD_STORE_PASSWORD`
   - `ANDROID_UPLOAD_KEY_ALIAS`
   - `ANDROID_UPLOAD_KEY_PASSWORD`
8. আপনার keystore থেকে release certificate SHA-256 বের করুন:
   ```bash
   keytool -list -v -keystore upload-keystore.jks -alias <alias> | grep -i "SHA256:"
   ```
   (অথবা `apksigner verify --print-certs app-release.apk`)
9. সেই SHA-256 `app/src/main/java/com/omega/nexora/Brand.java`-এর `CERT` constant-এ বসান (`<64 uppercase hex>`), এবং local.properties/CI ছাড়া commit করুন। এটি না করা পর্যন্ত signed release অ্যাপের sync fail-closed থাকবে (`RELEASE_CERTIFICATE_NOT_CONFIGURED`)।
10. `android-release.yml` চালিয়ে signed APK/AAB, R8 mapping, SHA-256 checksum ও `verify-release-signing.sh` সফলতা নিশ্চিত করুন। (`Brand.CERT` পিন ভুল হলে অ্যাপ চলবে না—এই check release QA-তে যাচাই করুন।)
11. Release artifact logs-এ কোনো keystore/password/secret না আছে যাচাই করুন।

## D. Live backend acceptance (actual credentials দিয়ে)

12. Key-Gen/Supabase live environment-এ E2E চালান:
    - Reader activation (Key-Gen পথ ও Supabase RPC পথ), rejection cases;
    - Heartbeat ও Status;
    - Revocation ও deleted-project tombstone;
    - Supabase batch sync, idempotent replay, partial failure;
    - Firebase RTDB access ও RLS cross-project denial;
    - Network loss → restore recovery;
    - Expired credential → `REAUTH_REQUIRED` → reauth।
13. Own Supabase project-এ cross-project RLS test চালান (দুই project, দুই key, ভুল project দিয়ে consume/sync attempt)।
14. Live Firebase RTDB-তে নিয়ম যাচাই করুন (`firebase/database.rules.json` deploy করার পর)।

## E. Physical device QA (আসল ফোন, সিম)

15. Dual SIM ডিভাইসে:
    - bKash/Nagad/Rocket আসল transaction SMS → শুধু সঠিক project-এ queue/upload;
    - OTP/PIN/auth/promo/failed SMS → কিছুই upload হয় না;
    - SIM switch ও unknown SIM → ভুল project assignment হয় না;
    - Background SMS reception, Doze/battery restriction, reboot-এর পর delivery;
    - Network loss ও restoration; permission revoke/re-grant;
    - Project deletion/revocation-এর পর sync denial;
    - App upgrade (পুরোনো version থেকে) data/credential migration।
16. প্রতিটি ফলাফল তারিখ/ডিভাইস/Android version/SIM opertor সহ `docs/final/LIVE-ACCEPTANCE-<date>.md`-এ লিখুন।

## F. Firebase emulator (ঐচ্ছিক লোকাল)

17. CI-তে Firebase emulator চালু আছে; লোকাল reproduction দরকার হলে:
    ```bash
    npx -y firebase-tools@15.35.0 emulators:exec \
      --only database --config firebase/firebase.json \
      "node scripts/test-firebase-emulator.mjs"
    ```
    (JDK 21 ও Node 20+ প্রয়োজন।)

## G. Cleanup

18. এই মেশিনে অস্থায়ীভাবে ইনস্টল করা Android SDK/JDK (`/tmp/androidsdk`, `/tmp/jdk21`), reference clone (`/tmp/nexora-key-gen`) ও scratch files (`/tmp/aapttest`, `/tmp/nexora-*`, `/tmp/*.log`) আপনি মুছে ফেলতে পারেন; এগুলো project folder-এর বাইরে ছিল। (এই সেশনের শেষে assistant এগুলো মুছে দিয়েছে।)

## সংক্ষিপ্ত blocker তালিকা

- Missing ৪টি GitHub signing secrets।
- `Brand.CERT` pin missing।
- Live credentials/live Supabase-Key-Gen-Firebase acceptance।
- Physical dual-SIM device QA।
- Key-Gen upstream identity metadata ও `reader_name` provisioning।
- Git baseline commit/CI remote verification।

## Phase 2 update (2026-12-19)

- New owner/upstream items confirmed in Phase 2:
  1. Key-Gen upstream: add an internal allowlist to `_update_key_row` (`universal_service.py:2713`) and add metadata (`reader_name`, `key_type`, `permissions`, `expires_at`) to `/reader/activate` or expose a supported read endpoint. Read-only reference repo was not modified.
  2. Decide reconciliation between Key-Gen `reader_keys` and Supabase `nexora_reader_keys` (and provision `nexora_reader_keys.reader_name`).
  3. Apply migrations 0006/0007 to live Supabase and reload PostgREST schema cache.
  4. Confirm a real production baseline Git commit SHA (the current baseline value is 64 hex, not a Git SHA-1).
- Existing blockers (four signing secrets, real `Brand.CERT` SHA-256, live backend acceptance, physical dual-SIM QA, remote CI) remain open.
