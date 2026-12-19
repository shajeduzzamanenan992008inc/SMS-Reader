# Changelog

## 1.2.0 — Production Release (2026-12-19)

- **Version bump**: 1.2 (versionCode 3) — production-ready release
- **Brand integrity**: Added release certificate pinning documentation in `Brand.java` with keytool instructions
- **ProGuard/R8 hardening**: Comprehensive keep rules for all critical classes (Brand, CryptoEngine, Room entities, Sync, ReaderActivation, Supabase auth, custom views, parsers, utility classes)
- **Security audit**: Verified minifyEnabled/shrinkResources in release build, encrypted keystore signing via env vars
- **Localization**: 30 languages + RTL (ar, ur, fa, ps) with system/default/30 explicit options
- **Universal Reader Key**: Key-Gen Platform (/api/v1/reader/activate) + fallback /api/v1/access/authenticate with 20+ key types
- **Payment parsing**: Strict bKash/Nagad/Rocket CREDIT-only parsing with OTP/PIN/auth-code rejection
- **Single-project ownership**: Deterministic routing with ASSIGNED/UNASSIGNED/AMBIGUOUS/LEGACY_UNVERIFIED states
- **Offline-first sync**: Room + WorkManager with 8-point verified cleanup, batch Supabase RPC, integrity seals
- **Encrypted Supabase Auth**: AES-256-GCM session vault with auto-refresh, scoped bearer tokens
- **Cosmic UI**: Dark/Light/System themes, 30-language selector, animated startup/shutdown, cosmic background

## 1.1.0 — Feature Complete

- Added Supabase PostgreSQL migrations 0001-0007 with RLS and immutable payment facts
- Added Universal Reader Key lifecycle with one-time consumption + recovery nonce
- Added encrypted project credentials vault (Android Keystore)
- Added project-scoped Supabase batch ingestion (`ingest_nexora_payments_batch`)
- Added 8-point verified local cleanup with CleanupAuditEntity audit trail
- Added Brand certificate pinning with debug/release integrity checks
- Added 30-language LocaleManager with RTL layout support
- Added Dashboard telemetry: DB stats, provider breakdown, worker state

## 1.0.0 — Universal foundation

- Replaced application-specific repository-wide instructions with stack- and domain-neutral engineering guidance.
- Added a project profile and standard-library CI command runner.
- Added generic CI and GitHub configuration validation workflows.
- Added specialist agents, broader path-specific instructions, reusable prompts, and neutral operational runbooks.
- Added optional Dependabot ecosystem and workflow templates.
- Isolated any legacy project-specific instructions and deployment workflows from the distributable universal core.
- Added support matrix, product sheet, licensing template, and enterprise security setup guide.
