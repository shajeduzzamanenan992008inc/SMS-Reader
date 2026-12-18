#!/usr/bin/env node
/**
 * NexOra — Deterministic Comment-Aware Raw SMS Reference Scanner
 *
 * Parses Kotlin/Java source files character-by-character so:
 *  - True non-executable `// ...` and nested block comments do NOT produce false positives.
 *  - Executable code followed by a trailing `//` comment (e.g. `sms.body // note`) STILL FAILS.
 *  - Multiline executable expressions (e.g. `putIfMapped(\n mapping.smsBody, ... \n)`) STILL FAIL.
 *  - Preserves 1-based line numbering for accurate diagnostics.
 */
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

export function stripKotlinCommentsPreserveLines(source) {
  let out = '';
  let i = 0;
  const n = source.length;
  let state = 'CODE'; // CODE | LINE_COMMENT | BLOCK_COMMENT | STRING | RAW_STRING | CHAR
  let blockDepth = 0;

  while (i < n) {
    const ch = source[i];
    const next = i + 1 < n ? source[i + 1] : '';

    if (state === 'CODE') {
      if (ch === '/' && next === '/') {
        state = 'LINE_COMMENT';
        out += '  ';
        i += 2;
        continue;
      }
      if (ch === '/' && next === '*') {
        state = 'BLOCK_COMMENT';
        blockDepth = 1;
        out += '  ';
        i += 2;
        continue;
      }
      if (ch === '"' && source.slice(i, i + 3) === '"""') {
        state = 'RAW_STRING';
        out += '"""';
        i += 3;
        continue;
      }
      if (ch === '"') {
        state = 'STRING';
        out += ch;
        i += 1;
        continue;
      }
      if (ch === "'") {
        state = 'CHAR';
        out += ch;
        i += 1;
        continue;
      }
      out += ch;
      i += 1;
      continue;
    }

    if (state === 'LINE_COMMENT') {
      if (ch === '\n') {
        state = 'CODE';
        out += '\n';
      } else {
        out += ' ';
      }
      i += 1;
      continue;
    }

    if (state === 'BLOCK_COMMENT') {
      if (ch === '/' && next === '*') {
        blockDepth += 1;
        out += '  ';
        i += 2;
        continue;
      }
      if (ch === '*' && next === '/') {
        blockDepth -= 1;
        out += '  ';
        i += 2;
        if (blockDepth === 0) {
          state = 'CODE';
        }
        continue;
      }
      out += ch === '\n' ? '\n' : ' ';
      i += 1;
      continue;
    }

    if (state === 'RAW_STRING') {
      if (ch === '"' && source.slice(i, i + 3) === '"""') {
        state = 'CODE';
        out += '"""';
        i += 3;
        continue;
      }
      out += ch;
      i += 1;
      continue;
    }

    if (state === 'STRING') {
      if (ch === '\\' && i + 1 < n) {
        out += ch + next;
        i += 2;
        continue;
      }
      if (ch === '"') {
        state = 'CODE';
      }
      out += ch;
      i += 1;
      continue;
    }

    if (state === 'CHAR') {
      if (ch === '\\' && i + 1 < n) {
        out += ch + next;
        i += 2;
        continue;
      }
      if (ch === "'") {
        state = 'CODE';
      }
      out += ch;
      i += 1;
      continue;
    }
  }

  return out;
}

const FORBIDDEN_EXECUTABLE_PATTERNS = [
  {
    name: 'raw_sms_body_member_access',
    regex: /\b(?:s|sms|record|entity|smsRecord|parsedSms|rawSms)\s*\.\s*body\b/g,
  },
  {
    name: 'putIfMapped_smsBody',
    regex: /\bputIfMapped\s*\([^;{}]*?\.\s*smsBody\b/g,
  },
  {
    name: 'mapping_smsBody_usage',
    regex: /\b(?:mapping|safeMapping)\s*\.\s*smsBody\b/g,
  },
  {
    name: 'json_raw_sms_or_auth_put',
    regex: /\bput\s*\(\s*["'](?:sms_body|raw_body|body|message|otp|pin|auth_code)["']\s*,/g,
  },
  {
    name: 'json_nonempty_smsBody_put',
    regex: /\bput\s*\(\s*"smsBody"\s*,\s*(?!""\s*\))(?=\S)[^)]+/g,
  },
];

export function scanSourceTextForExecutableSmsRefs(source, filePath = '<input>') {
  const codeOnly = stripKotlinCommentsPreserveLines(source);
  const violations = [];
  const lineStartOffsets = [0];
  for (let idx = 0; idx < codeOnly.length; idx += 1) {
    if (codeOnly[idx] === '\n') {
      lineStartOffsets.push(idx + 1);
    }
  }

  function offsetToLine(offset) {
    let lo = 0;
    let hi = lineStartOffsets.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (lineStartOffsets[mid] <= offset) {
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return hi + 1;
  }

  const lines = codeOnly.split('\n');
  for (const { name, regex } of FORBIDDEN_EXECUTABLE_PATTERNS) {
    regex.lastIndex = 0;
    let match;
    while ((match = regex.exec(codeOnly)) !== null) {
      const line = offsetToLine(match.index);
      const snippet = (lines[line - 1] || '').trim().slice(0, 140);
      violations.push({
        file: filePath,
        line,
        rule: name,
        snippet,
      });
    }
  }
  return violations;
}

function collectSourceFiles(dirPath) {
  const out = [];
  if (!fs.existsSync(dirPath)) {
    throw new Error(`Required scan directory does not exist: ${dirPath}`);
  }
  const entries = fs.readdirSync(dirPath, { withFileTypes: true });
  for (const entry of entries) {
    const full = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      out.push(...collectSourceFiles(full));
    } else if (entry.isFile() && /\.(kt|kts|java)$/i.test(entry.name)) {
      out.push(full);
    }
  }
  return out;
}

function main() {
  const args = process.argv.slice(2);
  if (args.length === 0) {
    console.error('Usage: check-executable-sms-refs.mjs [--scan-dirs dir1 dir2 | file1 file2 ...]');
    process.exit(2);
  }

  const files = [];
  if (args[0] === '--scan-dirs') {
    const dirs = args.slice(1);
    if (dirs.length === 0) {
      console.error('ERROR: --scan-dirs requires at least one directory path');
      process.exit(2);
    }
    for (const d of dirs) {
      files.push(...collectSourceFiles(d));
    }
  } else {
    for (const f of args) {
      if (!fs.existsSync(f)) {
        console.error(`ERROR: Target file not found: ${f}`);
        process.exit(2);
      }
      files.push(f);
    }
  }

  const allViolations = [];
  for (const file of files) {
    const text = fs.readFileSync(file, 'utf8');
    allViolations.push(...scanSourceTextForExecutableSmsRefs(text, file));
  }

  if (allViolations.length > 0) {
    console.error('ERROR: Forbidden executable raw SMS body reference(s) detected in remote network/sync layer:');
    for (const v of allViolations) {
      console.error(`  ${v.file}:${v.line} [${v.rule}] -> ${v.snippet}`);
    }
    process.exit(1);
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href) {
  try {
    main();
  } catch (err) {
    console.error(`ERROR: ${err?.message || err}`);
    process.exit(2);
  }
}
