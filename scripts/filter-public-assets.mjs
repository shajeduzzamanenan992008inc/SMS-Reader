#!/usr/bin/env node
/**
 * NexOra — `public/` Asset Filter & Classification Helper (Phase 6.9)
 *
 * Ensures ONLY disposable scratch AI Studio artifacts under `public/assets/aistudio/`
 * (or raw Paste_* scratch dumps / workspace scratch) are flagged/blocked while preserving
 * legitimate production branding & launcher icon assets under `public/`:
 *   - public/NexOra-SMS-Reader-icon/**
 *   - public/assets/banner.svg, favicon.svg, logo.svg
 *
 * Secret & keystore scanning still runs separately across ALL files in `public/`.
 */
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const ALLOWED_EXACT_PATHS = new Set([
  'public/assets/banner.svg',
  'public/assets/favicon.svg',
  'public/assets/logo.svg',
]);

const ALLOWED_ICON_PREFIX = 'public/NexOra-SMS-Reader-icon/';
const ALLOWED_ICON_EXTS = new Set(['.png', '.webp', '.svg', '.xml', '.txt']);

const BLOCKED_SCRATCH_PREFIXES = ['public/assets/aistudio/'];
const BLOCKED_BASENAME_RE = /^Paste_/i;

export function normalizeRelPath(relPath) {
  return String(relPath).replaceAll('\\', '/').replace(/^\.\//, '');
}

export function classifyPublicPath(relPath) {
  const norm = normalizeRelPath(relPath);
  if (norm !== 'public' && !norm.startsWith('public/')) {
    return { status: 'not_public', path: norm, reason: 'Outside public/' };
  }

  for (const prefix of BLOCKED_SCRATCH_PREFIXES) {
    if (norm === prefix.slice(0, -1) || norm.startsWith(prefix)) {
      return { status: 'blocked_scratch', path: norm, reason: 'AI Studio scratch artifact directory (public/assets/aistudio/)' };
    }
  }

  const base = path.posix.basename(norm);
  if (BLOCKED_BASENAME_RE.test(base)) {
    return { status: 'blocked_scratch', path: norm, reason: 'AI Studio prompt paste dump (Paste_*)' };
  }

  if (ALLOWED_EXACT_PATHS.has(norm)) {
    return { status: 'allowed_branding', path: norm, reason: 'Production branding SVG asset' };
  }

  if (norm.startsWith(ALLOWED_ICON_PREFIX)) {
    const ext = path.posix.extname(norm).toLowerCase();
    if (ALLOWED_ICON_EXTS.has(ext)) {
      return { status: 'allowed_branding', path: norm, reason: 'Production adaptive/mipmap icon asset' };
    }
    return { status: 'blocked_unknown', path: norm, reason: `Unsupported icon pack file extension '${ext || '(none)'}'` };
  }

  if (norm.startsWith('public/assets/') && path.posix.extname(norm).toLowerCase() === '.svg') {
    return { status: 'allowed_branding', path: norm, reason: 'Production branding SVG asset' };
  }

  return { status: 'blocked_unknown', path: norm, reason: 'Unapproved file under public/' };
}

function walkPublicDir(rootDir) {
  const publicDir = path.join(rootDir, 'public');
  if (!fs.existsSync(publicDir)) return [];
  const results = [];
  function visit(absDir) {
    const entries = fs.readdirSync(absDir, { withFileTypes: true }).sort((a, b) => a.name.localeCompare(b.name));
    for (const entry of entries) {
      const absPath = path.join(absDir, entry.name);
      if (entry.isDirectory()) {
        visit(absPath);
      } else {
        results.push(normalizeRelPath(path.relative(rootDir, absPath)));
      }
    }
  }
  visit(publicDir);
  return results;
}

function parseArgs(argv) {
  const opts = {
    root: '.',
    pathsFromNulStdin: false,
    failOnBlocked: false,
    json: false,
    paths: [],
  };
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === '--root') {
      opts.root = argv[++i];
    } else if (arg === '--paths-from-nul-stdin') {
      opts.pathsFromNulStdin = true;
    } else if (arg === '--fail-on-blocked') {
      opts.failOnBlocked = true;
    } else if (arg === '--json') {
      opts.json = true;
    } else {
      opts.paths.push(arg);
    }
  }
  return opts;
}

if (process.argv[1] && import.meta.url === pathToFileURL(fs.realpathSync(process.argv[1])).href) {
  const opts = parseArgs(process.argv.slice(2));
  let candidates = [];

  if (opts.pathsFromNulStdin) {
    const raw = fs.readFileSync(0, 'utf8');
    candidates = raw.split('\0').filter(Boolean).map(normalizeRelPath).filter((p) => p === 'public' || p.startsWith('public/'));
  } else if (opts.paths.length > 0) {
    candidates = opts.paths.map(normalizeRelPath);
  } else {
    candidates = walkPublicDir(path.resolve(opts.root));
  }

  const allowed = [];
  const blocked = [];
  for (const rel of candidates) {
    const classified = classifyPublicPath(rel);
    if (classified.status === 'allowed_branding') {
      allowed.push(classified);
    } else if (classified.status !== 'not_public') {
      blocked.push(classified);
    }
  }

  if (opts.json) {
    console.log(JSON.stringify({ allowed, blocked }, null, 2));
  } else {
    for (const item of blocked) {
      console.error(`BLOCKED public/ asset: ${item.path} (${item.reason})`);
    }
    if (!opts.pathsFromNulStdin) {
      console.log(`PUBLIC_FILTER_SUMMARY: allowed=${allowed.length} blocked=${blocked.length}`);
    }
  }

  if (opts.failOnBlocked && blocked.length > 0) {
    process.exit(1);
  }
}
