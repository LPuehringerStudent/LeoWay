#!/usr/bin/env node
// Logs in to LeoWay with a WebUntis username and access key and saves the session cookie, so a browser test
// (Playwright) can open the site signed in.
//
//   node scripts/session-cookie.mjs                       # production, https://leoway.lpuehringer.dev
//   node scripts/session-cookie.mjs http://localhost:5080 # local backend
//
// Writes a Playwright storage state to ~/.config/leoway/session-<host>.json (mode 600, outside the repo).
// Load it with `browser.newContext({ storageState: file })`. The cookie is valid for 30 days of inactivity.
// The access key is read without echo, is only sent to LeoWay's /j_security_check and is never written anywhere.

import { chmodSync, mkdirSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { createInterface } from 'node:readline/promises';

const base = (process.argv[2] ?? 'https://leoway.lpuehringer.dev').replace(/\/+$/, '');
const url = new URL(base);

async function ask(question) {
  const rl = createInterface({ input: process.stdin, output: process.stdout });
  try {
    return (await rl.question(question)).trim();
  } finally {
    rl.close();
  }
}

/** Reads one line without showing it. */
function askHidden(question) {
  return new Promise((resolve, reject) => {
    const stdin = process.stdin;
    if (!stdin.isTTY) return reject(new Error('Needs a terminal to read the access key without echo.'));
    process.stdout.write(question);
    let value = '';
    stdin.setRawMode(true);
    stdin.resume();
    stdin.setEncoding('utf8');
    const onData = (chunk) => {
      for (const ch of chunk) {
        if (ch === '\r' || ch === '\n') {
          stdin.setRawMode(false);
          stdin.pause();
          stdin.off('data', onData);
          process.stdout.write('\n');
          return resolve(value.trim());
        }
        if (ch === '\u0003') {
          stdin.setRawMode(false);
          process.stdout.write('\n');
          process.exit(130);
        }
        if (ch === '\u007f' || ch === '\b') value = value.slice(0, -1);
        else value += ch;
      }
    };
    stdin.on('data', onData);
  });
}

const username = await ask('WebUntis username: ');
const accessKey = await askHidden('WebUntis access key (hidden): ');
if (!username || !accessKey) {
  console.error('Username and access key are both needed.');
  process.exit(1);
}

const login = await fetch(`${base}/j_security_check`, {
  method: 'POST',
  redirect: 'manual',
  headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
  body: new URLSearchParams({ j_username: username, j_password: accessKey }),
});
const raw = login.headers.getSetCookie().find((c) => c.startsWith('leoway-session='));
if (!raw) {
  console.error(`Login failed (HTTP ${login.status}). Wrong username/key, or WebUntis is not reachable.`);
  process.exit(1);
}
const value = raw.split(';')[0].slice('leoway-session='.length);

// Check the cookie before saving it.
const check = await fetch(`${base}/api/session`, { headers: { Cookie: `leoway-session=${value}` } });
if (!check.ok) {
  console.error(`Got a cookie, but /api/session answered HTTP ${check.status}.`);
  process.exit(1);
}
const me = await check.json();

const state = {
  cookies: [
    {
      name: 'leoway-session',
      value,
      domain: url.hostname,
      path: '/',
      expires: Math.floor(Date.now() / 1000) + 30 * 24 * 3600,
      httpOnly: true,
      secure: url.protocol === 'https:',
      sameSite: 'Strict',
    },
  ],
  origins: [],
};
const dir = join(homedir(), '.config', 'leoway');
mkdirSync(dir, { recursive: true, mode: 0o700 });
const file = join(dir, `session-${url.host.replace(/[^a-z0-9.-]/gi, '_')}.json`);
writeFileSync(file, JSON.stringify(state, null, 2) + '\n', { mode: 0o600 });
chmodSync(file, 0o600);

console.log(`Signed in as ${me.username}${me.admin ? ' (admin)' : ''}. Session saved to ${file}`);
