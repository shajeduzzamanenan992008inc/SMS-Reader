# BASELINE-VERIFICATION.md

তারিখ: 2026-12-19  
Workspace: `D:\FTP\SMS-Reader`

## 1. দাবি করা baseline

Mission অনুযায়ী: primary repo `https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git`, branch `main`, baseline commit `7e8ce903196a9d78eb5a004bbffa672789c827386761f6844a655c276b02bdc3` (এটি একটি SHA-256 দৈর্ঘ্যের মান; Git commit SHA-1 সাধারণত 40 হেক্স)।

## 2. এই মেশিনে যা দেখা গেছে

| যাচাই | ফলাফল | প্রমাণ |
|---|---|---|
| Branch | যাচাই করা যায়নি | `git branch --show-current` → `fatal: not a git repository` |
| HEAD commit | যাচাই করা যায়নি | `git log` → একই error |
| Remote | যাচাই করা যায়নি | `git remote -v` → একই error |
| Working tree | যাচাই করা যায়নি | `git status` → একই error |
| `.git` উপস্থিতি | নেই | `ls -la`-তে `.git` নেই |
| Tracked file count | যাচাই করা যায়নি | `git ls-files` ব্যর্থ |
| Baseline commit hash-এর দৈর্ঘ্য | 64 hex (SHA-256), Git SHA-1 নয় | উপরের মান; remote-এ `git rev-parse HEAD` দিয়ে মিলিয়ে নিতে হবে |

কারণ: workspace হয়তো GitHub থেকে ZIP/extracted copy হিসেবে এসেছে; `.freebuff/project-id` আছে কিন্তু `.git` নেই।

## 3. Workspace-এ যা নিশ্চিত করা গেছে

- `settings.gradle`: `rootProject.name = "NexOra-SMS-Reader"`, `include ':app'`।
- `app/build.gradle`: `namespace 'com.omega.nexora'`, `applicationId "com.omega.nexora"`, `compileSdk 36`, `minSdk 24`, `targetSdk 36`, `versionCode 2`, `versionName "1.1"`, AGP `9.1.1`, Gradle wrapper `9.3.1`।
- `.gitignore`-এ `.env`, keystore, `Reference/`, `NexOra-Database-key-Gen/` নিষিদ্ধ তালিকায় আছে।
- কোনো `.git` না থাকায় CI-এর `--require-git` ধাপ (tracked secret check) স্থানীয়ভাবে চালানো যায় না; শুধু `--skip-git` চালানো সম্ভব এবং তা পাস করেছে।

## 4. Reference repository (read-only) baseline

Reference URL: `https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git`  
ক্লোন করা হয়েছে শুধু পড়ার জন্য `/tmp/nexora-key-gen`-এ; কোনো পরিবর্তন, commit বা push করা হয়নি।

| বিষয় | মান |
|---|---|
|Inspected HEAD | `6d0592eaccd08d38e348d4cdaec1260b5ea14e35` |
| Commit message/time | `Add files via upload`, 2026-12-18 23:05:06 +0600 |
| আগের অডিট HEAD (`docs/phase-3.1.3`) | `0be7e77ef28f0c5e230f370d5cd5456a98963e85` |
| `git diff --stat 0be7e77..HEAD` | শুধু `CODE_OF_CONDUCT.md` (+27 lines); কোনো source/database পরিবর্তন নেই |
| Working tree | পরিষ্কার (`git clone` fresh) |

অর্থাৎ source code-এর দিক থেকে আগের অডিটের ফলাফল এখনও প্রযোজ্য; শুধু HEAD hash বদলেছে।

## 5. Baseline অনিশ্চয়তা

401 বলার মতো কিছু নেই, তবে production certification-এর জন্য owner-কে অবশ্যই GitHub-এ এই workspace commit করে `git rev-parse HEAD` রেকর্ড করতে হবে। এই ডকুমেন্টের পরবর্তী দাবিগুলো "workspace-local verification" হিসেবে গণ্য হবে, "remote CI verified" নয়।

## Phase 2 update (2026-12-19)

- `.git` is still absent; Phase 1 baseline was checked by file mtime and inspection, not by a real diff.
- Phase 1 test baseline (19 suites / 101 tests) was re-executed as part of Phase 2: **19 suites / 113 tests, 0 fail/error/skip** (12 new regression tests added; one Phase 1 test expectation was tightened from fail-open to fail-closed per Phase 2 requirement).
- Reference repo inspected read-only at HEAD `6d0592eaccd08d38e348d4cdaec1260b5ea14e35`. Remote SMS-Reader hash is 64 hex (not a Git SHA-1) — baseline verification remains limited.
- Details: `PHASE-2-REGRESSION-REPORT.md`, `PHASE-2-CONTRACT-AUDIT.md`.
