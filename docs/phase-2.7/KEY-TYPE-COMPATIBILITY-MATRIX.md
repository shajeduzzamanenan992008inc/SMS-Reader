# Universal Key Type Compatibility Matrix (20 Built-In + Custom)

All built-in and custom key types defined in `NexOra-Database-key-Gen` (`db/migrations/009_universal_key_platform.sql` & `backend/security/keys.py`) were verified in `Phase27UniversalReaderKeyTest.universalKeyAuthenticationSupportsAllBuiltInAndCustomTypesWithoutPrefixInference` using mismatched prefixes (`LIC-...`, `RDR-...`) to prove zero prefix inference.

| # | `key.type` (`keyTypeId`) | Sample Server `key.type_name` | Server Permissions Checked | Prefix-Inference Used? | Client Verification Result |
|---:|---|---|---|---|---|
| 1 | `reader` | Reader Key | `["read", "device_access"]` | No | PASS (Robolectric loopback) |
| 2 | `license` | License Key | `["read", "device_access"]` | No | PASS |
| 3 | `api` | API Key | `["read", "device_access"]` | No | PASS |
| 4 | `admin` | Admin Key | `["read", "device_access"]` | No | PASS |
| 5 | `service` | Service Key | `["read", "device_access"]` | No | PASS |
| 6 | `webhook` | Webhook Key | `["read", "device_access"]` | No | PASS |
| 7 | `user` | User Key | `["read", "device_access"]` | No | PASS |
| 8 | `device` | Device Key | `["read", "device_access"]` | No | PASS |
| 9 | `temporary` | Temporary Key | `["read", "device_access"]` | No | PASS |
| 10 | `custom` | Custom Key | `["read", "device_access"]` | No | PASS |
| 11 | `oauth_client` | OAuth Client Key | `["read", "device_access"]` | No | PASS |
| 12 | `enterprise` | Enterprise Key | `["read", "device_access"]` | No | PASS |
| 13 | `trial` | Trial Key | `["read", "device_access"]` | No | PASS |
| 14 | `subscription` | Subscription Key | `["read", "device_access"]` | No | PASS |
| 15 | `sandbox` | Sandbox Key | `["read", "device_access"]` | No | PASS |
| 16 | `production` | Production Key | `["read", "device_access"]` | No | PASS |
| 17 | `developer` | Developer Key | `["read", "device_access"]` | No | PASS |
| 18 | `partner` | Partner Key | `["read", "device_access"]` | No | PASS |
| 19 | `access_token` | Access Token Key | `["read", "device_access"]` | No | PASS |
| 20 | `ai_service` | AI Service Key | `["read", "device_access"]` | No | PASS |
| 21+ | `custom_pos_partner` (arbitrary custom slug) | Dynamic `nexora_key_types.name` | `["read", "device_access"]` | No | PASS |

### Negative Fail-Closed Permission Verification

- Any key — even one prefixed `RDR-...` — whose backend response lacks `"device_access"` is rejected with `Status.PERMISSION_DENIED` (`R.string.err_key_permission_denied`).
- Any revoked/expired/archived/device-limited error code from `POST /api/v1/access/authenticate` or `POST /api/v1/reader/activate` maps deterministically without falling back to an unauthorized active state.
