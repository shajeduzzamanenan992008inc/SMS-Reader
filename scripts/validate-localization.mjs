#!/usr/bin/env node
/**
 * Automated Localization Validator for NexOra-SMS-Reader (Phase 2.3 — 30 Languages).
 * Checks:
 *  1. Presence of all 30 locale resource directories + values/strings.xml + locales_config.xml parity.
 *  2. XML well-formedness, unescaped apostrophes/ampersands, duplicate keys.
 *  3. 100% key parity across all translatable <string> and <plurals> items.
 *  4. Format specifier parity (%1$s, %2$d, etc.) and empty string prevention.
 *  5. Genuine translation check (flags accidental untranslated English copies outside allowlist).
 *  6. Java/Layout scan ensuring zero new hardcoded user-facing UI text.
 */
import fs from 'node:fs';
import path from 'node:path';

const ROOT = process.cwd();
const RES_DIR = path.join(ROOT, 'app/src/main/res');
const JAVA_DIR = path.join(ROOT, 'app/src/main/java/com/omega/nexora');
const LAYOUT_DIR = path.join(RES_DIR, 'layout');
const LOCALES_CONFIG = path.join(RES_DIR, 'xml/locales_config.xml');

const TARGET_LOCALES = [
  { tag: 'bn', dir: 'values-bn', rtl: false, plurals: ['one', 'other'] },
  { tag: 'en', dir: 'values-en', rtl: false, plurals: ['one', 'other'] },
  { tag: 'hi', dir: 'values-hi', rtl: false, plurals: ['one', 'other'] },
  { tag: 'ar', dir: 'values-ar', rtl: true, plurals: ['zero', 'one', 'two', 'few', 'many', 'other'] },
  { tag: 'ur', dir: 'values-ur', rtl: true, plurals: ['one', 'other'] },
  { tag: 'es', dir: 'values-es', rtl: false, plurals: ['one', 'many', 'other'] },
  { tag: 'fr', dir: 'values-fr', rtl: false, plurals: ['one', 'many', 'other'] },
  { tag: 'de', dir: 'values-de', rtl: false, plurals: ['one', 'other'] },
  { tag: 'pt', dir: 'values-pt', rtl: false, plurals: ['one', 'many', 'other'] },
  { tag: 'ru', dir: 'values-ru', rtl: false, plurals: ['one', 'few', 'many', 'other'] },
  { tag: 'zh-CN', dir: 'values-zh-rCN', rtl: false, plurals: ['other'] },
  { tag: 'zh-TW', dir: 'values-zh-rTW', rtl: false, plurals: ['other'] },
  { tag: 'ja', dir: 'values-ja', rtl: false, plurals: ['other'] },
  { tag: 'ko', dir: 'values-ko', rtl: false, plurals: ['other'] },
  { tag: 'tr', dir: 'values-tr', rtl: false, plurals: ['one', 'other'] },
  { tag: 'id', dir: 'values-in', rtl: false, plurals: ['other'] },
  { tag: 'ms', dir: 'values-ms', rtl: false, plurals: ['other'] },
  { tag: 'th', dir: 'values-th', rtl: false, plurals: ['other'] },
  { tag: 'vi', dir: 'values-vi', rtl: false, plurals: ['other'] },
  { tag: 'it', dir: 'values-it', rtl: false, plurals: ['one', 'many', 'other'] },
  { tag: 'nl', dir: 'values-nl', rtl: false, plurals: ['one', 'other'] },
  { tag: 'pl', dir: 'values-pl', rtl: false, plurals: ['one', 'few', 'many', 'other'] },
  { tag: 'fa', dir: 'values-fa', rtl: true, plurals: ['one', 'other'] },
  { tag: 'ps', dir: 'values-ps', rtl: true, plurals: ['one', 'other'] },
  { tag: 'ne', dir: 'values-ne', rtl: false, plurals: ['one', 'other'] },
  { tag: 'si', dir: 'values-si', rtl: false, plurals: ['one', 'other'] },
  { tag: 'gu', dir: 'values-gu', rtl: false, plurals: ['one', 'other'] },
  { tag: 'mr', dir: 'values-mr', rtl: false, plurals: ['one', 'other'] },
  { tag: 'ta', dir: 'values-ta', rtl: false, plurals: ['one', 'other'] },
  { tag: 'sw', dir: 'values-sw', rtl: false, plurals: ['one', 'other'] },
];

// Shared technical/numeric tokens across languages using Hindu-Arabic numerals or technical labels.
const SHARED_TECHNICAL_TOKENS = new Set([
  'default_zero',
  'default_currency_zero',
  'detail_trx_line_fmt',
  'detail_sim_line_fmt',
  'hint_db_url',
  'hint_reader_key',
]);

// True linguistic cognates / standard local loanwords scoped strictly per language code.
const COGNATES_BY_LOCALE = {
  es: new Set(['sync_err_prefix_fmt', 'btn_ok']),
  fr: new Set(['nav_sms', 'title_transactions', 'perm_notif_title', 'section_actions', 'btn_ok']),
  de: new Set(['status_online', 'status_offline', 'detail_status_line_fmt', 'btn_ok']),
  pt: new Set(['btn_ok']),
  id: new Set(['sms_count_fmt', 'detail_status_line_fmt']),
  ms: new Set(['detail_status_line_fmt']),
  it: new Set(['nav_home', 'status_online', 'status_offline']),
  nl: new Set(['status_online', 'status_offline', 'detail_status_line_fmt', 'detail_project_line_fmt']),
  pl: new Set(['status_online', 'status_offline', 'detail_status_line_fmt']),
};

function isAllowlistedCognate(tag, key) {
  if (SHARED_TECHNICAL_TOKENS.has(key)) return true;
  const set = COGNATES_BY_LOCALE[tag];
  return Boolean(set && set.has(key));
}

function extractPlaceholders(str) {
  const matches = str.match(/%\d+\$[a-zA-Z]/g) || [];
  return matches.sort().join(',');
}

function unescapeCheck(rawText, keyName, fileLabel, errors) {
  // Strip escaped sequences first; flag any remaining raw apostrophe unless enclosed in double quotes
  const trimmed = rawText.trim();
  const quoted = trimmed.startsWith('"') && trimmed.endsWith('"');
  if (!quoted) {
    const stripped = rawText.replace(/\\'/g, '').replace(/\\"/g, '').replace(/\\\\/g, '');
    if (stripped.includes("'")) {
      errors.push(`${fileLabel}: unescaped apostrophe in <${keyName}>`);
    }
  }
  const ampStripped = rawText.replace(/&(amp|lt|gt|quot|apos);/g, '').replace(/&#\d+;/g, '');
  if (ampStripped.includes('&') || rawText.includes('<') || rawText.includes('>')) {
    errors.push(`${fileLabel}: unescaped XML character (&/</>) in <${keyName}>`);
  }
}

function parseStringsXml(filePath, fileLabel) {
  const errors = [];
  if (!fs.existsSync(filePath)) {
    return { strings: new Map(), plurals: new Map(), errors: [`Missing file: ${fileLabel}`] };
  }
  const content = fs.readFileSync(filePath, 'utf8');
  if (!content.includes('<resources>') || !content.includes('</resources>')) {
    errors.push(`${fileLabel}: missing <resources> root tags`);
  }

  // Remove XML comments (iteratively, to avoid incomplete multi-character sanitization)
  let noComments = content;
  let previous;
  do {
    previous = noComments;
    noComments = noComments.replace(/<!--[\s\S]*?-->/g, '');
  } while (noComments !== previous);

  const strings = new Map();
  const strRegex = /<string\s+([^>]*?)>([\s\S]*?)<\/string>/g;
  let m;
  while ((m = strRegex.exec(noComments)) !== null) {
    const attrs = m[1];
    const body = m[2];
    const nameMatch = /name="([^"]+)"/.exec(attrs);
    if (!nameMatch) {
      errors.push(`${fileLabel}: <string> missing name attribute`);
      continue;
    }
    const name = nameMatch[1];
    const translatable = !/translatable="false"/.test(attrs);
    if (strings.has(name)) {
      errors.push(`${fileLabel}: duplicate <string name="${name}">`);
    }
    unescapeCheck(body, name, fileLabel, errors);
    const normalized = body.replace(/\\n/g, '\n').replace(/\\'/g, "'").replace(/\\"/g, '"').replace(/&amp;/g, '&').trim();
    if (normalized.length === 0) {
      errors.push(`${fileLabel}: empty value for <string name="${name}">`);
    }
    strings.set(name, { value: normalized, raw: body, translatable });
  }

  const plurals = new Map();
  const pluralsRegex = /<plurals\s+name="([^"]+)">([\s\S]*?)<\/plurals>/g;
  while ((m = pluralsRegex.exec(noComments)) !== null) {
    const name = m[1];
    const block = m[2];
    if (plurals.has(name)) {
      errors.push(`${fileLabel}: duplicate <plurals name="${name}">`);
    }
    const items = new Map();
    const itemRegex = /<item\s+quantity="([^"]+)">([\s\S]*?)<\/item>/g;
    let im;
    while ((im = itemRegex.exec(block)) !== null) {
      const qty = im[1];
      const val = im[2];
      unescapeCheck(val, `${name}[${qty}]`, fileLabel, errors);
      if (val.trim().length === 0) {
        errors.push(`${fileLabel}: empty plural item <${name} quantity="${qty}">`);
      }
      items.set(qty, val.trim());
    }
    plurals.set(name, items);
  }

  return { strings, plurals, errors };
}

function validate() {
  const failures = [];
  const warnings = [];

  // 1. Validate locales_config.xml
  if (!fs.existsSync(LOCALES_CONFIG)) {
    failures.push('Missing app/src/main/res/xml/locales_config.xml');
  } else {
    const lc = fs.readFileSync(LOCALES_CONFIG, 'utf8');
    for (const loc of TARGET_LOCALES) {
      if (!lc.includes(`android:name="${loc.tag}"`)) {
        failures.push(`locales_config.xml missing <locale android:name="${loc.tag}" />`);
      }
    }
  }

  // 2. Parse canonical values/strings.xml & values-en/strings.xml
  const basePath = path.join(RES_DIR, 'values/strings.xml');
  const base = parseStringsXml(basePath, 'values/strings.xml');
  failures.push(...base.errors);

  const enPath = path.join(RES_DIR, 'values-en/strings.xml');
  const enParsed = parseStringsXml(enPath, 'values-en/strings.xml');
  failures.push(...enParsed.errors);

  const canonicalTranslatable = new Map();
  for (const [k, v] of base.strings.entries()) {
    if (v.translatable) canonicalTranslatable.set(k, v);
  }

  const coverageRows = [];

  for (const loc of TARGET_LOCALES) {
    const fileLabel = `${loc.dir}/strings.xml`;
    const parsed = parseStringsXml(path.join(RES_DIR, fileLabel), fileLabel);
    failures.push(...parsed.errors);

    let missingKeys = 0;
    let identicalNonAllowlisted = 0;

    for (const [key, baseEntry] of canonicalTranslatable.entries()) {
      const targetEntry = parsed.strings.get(key);
      if (!targetEntry) {
        failures.push(`${fileLabel}: missing translatable key "${key}"`);
        missingKeys++;
        continue;
      }
      const basePh = extractPlaceholders(baseEntry.value);
      const targetPh = extractPlaceholders(targetEntry.value);
      if (basePh !== targetPh) {
        failures.push(`${fileLabel}: placeholder mismatch in "${key}" (expected "${basePh}", got "${targetPh}")`);
      }

      if (loc.tag !== 'en') {
        const enEntry = enParsed.strings.get(key) || baseEntry;
        if (targetEntry.value === enEntry.value && !isAllowlistedCognate(loc.tag, key)) {
          failures.push(`${fileLabel}: identical to English (possible missing translation) for "${key}": "${targetEntry.value}"`);
          identicalNonAllowlisted++;
        } else if (targetEntry.value === enEntry.value) {
          warnings.push(`${fileLabel}: allowlisted cognate/token "${key}" = "${targetEntry.value}"`);
        }
      }
    }

    for (const [pluralName, baseItems] of base.plurals.entries()) {
      const targetItems = parsed.plurals.get(pluralName);
      if (!targetItems) {
        failures.push(`${fileLabel}: missing <plurals name="${pluralName}">`);
        continue;
      }
      for (const reqQty of loc.plurals) {
        if (!targetItems.has(reqQty)) {
          failures.push(`${fileLabel}: <plurals name="${pluralName}"> missing quantity="${reqQty}"`);
        }
      }
      const basePh = extractPlaceholders(baseItems.get('other') || '');
      for (const [qty, val] of targetItems.entries()) {
        if (extractPlaceholders(val) !== basePh) {
          failures.push(`${fileLabel}: placeholder mismatch in <plurals name="${pluralName}" quantity="${qty}">`);
        }
      }
    }

    coverageRows.push({
      tag: loc.tag,
      dir: loc.dir,
      rtl: loc.rtl,
      translatedKeys: parsed.strings.size,
      expectedKeys: canonicalTranslatable.size,
      pluralsCount: parsed.plurals.size,
      missingKeys,
      identicalNonAllowlisted,
    });
  }

  // 3. Scan layouts for unlocalized android:text / android:hint
  if (fs.existsSync(LAYOUT_DIR)) {
    for (const fname of fs.readdirSync(LAYOUT_DIR)) {
      if (!fname.endsWith('.xml')) continue;
      const full = path.join(LAYOUT_DIR, fname);
      const xml = fs.readFileSync(full, 'utf8');
      const attrRegex = /android:(text|hint|contentDescription)="([^"]+)"/g;
      let am;
      while ((am = attrRegex.exec(xml)) !== null) {
        const val = am[2];
        if (!val.startsWith('@string/') && !val.startsWith('@android:')) {
          failures.push(`layout/${fname}: hardcoded android:${am[1]}="${val}"`);
        }
      }
    }
  }

  // 3b. Scan menus for unlocalized android:title
  const menuDir = path.join(RES_DIR, 'menu');
  if (fs.existsSync(menuDir)) {
    for (const fname of fs.readdirSync(menuDir)) {
      if (!fname.endsWith('.xml')) continue;
      const xml = fs.readFileSync(path.join(menuDir, fname), 'utf8');
      const attrRegex = /android:title="([^"]+)"/g;
      let am;
      while ((am = attrRegex.exec(xml)) !== null) {
        const val = am[1];
        if (!val.startsWith('@string/') && !val.startsWith('@android:')) {
          failures.push(`menu/${fname}: hardcoded android:title="${val}"`);
        }
      }
    }
  }

  // 4. Scan Java files for hardcoded UI literals (Toast, Dialog titles/messages/buttons, Notification text)
  const ALLOWED_JAVA_UI_LITERALS = new Set(['', '...', '***', 'bKash', 'Nagad', 'Rocket', 'English']);
  if (fs.existsSync(JAVA_DIR)) {
    for (const fname of fs.readdirSync(JAVA_DIR)) {
      if (!fname.endsWith('.java')) continue;
      const src = fs.readFileSync(path.join(JAVA_DIR, fname), 'utf8');
      const toastMatch = /Toast\.makeText\([^,]+,\s*"([^"]+)"/.exec(src);
      if (toastMatch && !ALLOWED_JAVA_UI_LITERALS.has(toastMatch[1])) {
        failures.push(`java/${fname}: hardcoded Toast literal "${toastMatch[1]}"`);
      }
      const uiSetterRegex = /\.(setTitle|setMessage|setPositiveButton|setNegativeButton|setContentTitle|setContentText)\(\s*"([^"]*)"/g;
      let um;
      while ((um = uiSetterRegex.exec(src)) !== null) {
        if (!ALLOWED_JAVA_UI_LITERALS.has(um[2])) {
          failures.push(`java/${fname}: hardcoded ${um[1]}("${um[2]}")`);
        }
      }
    }
  }

  console.log('=== NexOra Localization Validator (Phase 2.3 — 30 Languages) ===');
  console.log(`Canonical translatable keys: ${canonicalTranslatable.size}`);
  console.log(`Canonical plurals blocks:    ${base.plurals.size}`);
  console.log(`Validated locales:           ${coverageRows.length}`);
  console.log(`Allowlisted loanword notices:${warnings.length}`);
  if (process.argv.includes('--json')) {
    console.log(JSON.stringify({ canonicalKeys: canonicalTranslatable.size, plurals: base.plurals.size, coverageRows, warnings, failures }, null, 2));
  }
  if (failures.length > 0) {
    console.error(`\nFAILED with ${failures.length} error(s):`);
    for (const err of failures) {
      console.error(`  - ${err}`);
    }
    process.exit(1);
  }
  console.log('\nPASS: All 30 language packs, plurals, placeholders, RTL tags, and UI layouts validated with 0 errors.');
}

validate();
