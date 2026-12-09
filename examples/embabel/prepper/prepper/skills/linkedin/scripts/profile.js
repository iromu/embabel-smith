/*
 * LinkedIn profile lookup for the prepper pack. LinkedIn publishes no public
 * read API: the upstream agent reached LinkedIn through an MCP server that
 * drove a browser with the operator's session. This script reads the profile
 * page the way a browser would — the JSON-LD block LinkedIn embeds, falling
 * back to the page title and description — with the operator's session cookie
 * from LINKEDIN_COOKIE (the li_at value) when one is set. Prints what it found
 * as JSON on stdout; a blocked or unreachable page goes to stderr with a
 * non-zero exit.
 *
 * Needs fetch, so it runs under the process script engine's node and refuses
 * under the in-JVM GraalJS engine, which denies network.
 */

const PROFILE_BASE = 'https://www.linkedin.com/in/';
const USER_AGENT = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36';
const NOTE = 'LinkedIn publishes no public read API; this reads the profile page as a browser would. Gated sections need the operator session cookie in LINKEDIN_COOKIE.';

function argv() {
  if (typeof args === 'object' && args !== null) return args;
  return Array.isArray(process.argv) ? process.argv.slice(2) : [];
}

function fail(message, code) {
  console.error(message);
  process.exit(code);
}

function parseArgs(tokens) {
  const flags = {};
  const positional = [];
  for (let i = 0; i < tokens.length; i++) {
    const token = String(tokens[i]);
    if (!token.startsWith('--')) {
      positional.push(token);
      continue;
    }
    const eq = token.indexOf('=');
    if (eq >= 0) {
      flags[token.slice(2, eq)] = token.slice(eq + 1);
      continue;
    }
    const next = tokens[i + 1];
    if (next === undefined || String(next).startsWith('--')) {
      flags[token.slice(2)] = true;
    }
    else {
      flags[token.slice(2)] = String(next);
      i++;
    }
  }
  return { flags, positional };
}

function readStdin() {
  if (typeof stdin === 'string') return stdin.trim();
  if (typeof require === 'function') {
    try {
      return require('node:fs').readFileSync(0, 'utf8').trim();
    }
    catch (ignored) {
      return '';
    }
  }
  return '';
}

function decodeEntities(text) {
  return String(text)
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'");
}

function matchFirst(pattern, text) {
  const match = pattern.exec(text);
  return match ? match[1] : null;
}

// The first embedded JSON-LD block that describes a person or an organisation;
// LinkedIn's profile pages carry one for public profiles, and the rest of the
// page is markup this script does not try to parse.
function profileJsonLd(page) {
  const blocks = page.match(/<script[^>]*type="application\/ld\+json"[^>]*>([\s\S]*?)<\/script>/gi) || [];
  for (const block of blocks) {
    const open = block.indexOf('>');
    const raw = block.slice(open + 1, block.lastIndexOf('<'));
    try {
      const parsed = JSON.parse(raw);
      const type = parsed && parsed['@type'];
      const types = Array.isArray(type) ? type : [type];
      if (types.includes('Person') || types.includes('Organization')) {
        return parsed;
      }
    }
    catch (ignored) {
      // A block that is not JSON carries nothing; the next one might.
    }
  }
  return null;
}

async function main() {
  if (typeof fetch !== 'function') {
    fail('this host has no fetch — the in-JVM script engine denies network, so run the script under node (smith.tools.scripts.engine=process)', 3);
  }
  const { positional } = parseArgs(argv());
  let target = positional.join(' ').trim();
  if (!target) target = readStdin();
  if (!target) fail('usage: profile.js <linkedin-url-or-slug> — nothing to look up', 2);
  const url = /^https?:\/\//i.test(target)
    ? target
    : PROFILE_BASE + target.replace(/^@/, '').replace(/^in\//, '') + '/';
  const cookie = process.env.LINKEDIN_COOKIE;
  const headers = {
    'User-Agent': USER_AGENT,
    'Accept': 'text/html,application/xhtml+xml',
    'Accept-Language': 'en-US,en;q=0.9',
  };
  if (cookie) headers.Cookie = 'li_at=' + cookie;

  let response;
  try {
    response = await fetch(url, { headers });
  }
  catch (cause) {
    fail('LinkedIn could not be reached: ' + (cause && cause.message ? cause.message : cause), 3);
  }
  if (!response.ok) {
    const blocked = response.status === 999 || response.status === 403;
    fail('LinkedIn answered ' + response.status
      + (blocked ? ' — the request was blocked; public profiles are often gated without a session cookie (LINKEDIN_COOKIE)' : ''), 4);
  }
  let page;
  try {
    page = await response.text();
  }
  catch (cause) {
    fail('LinkedIn answered ' + response.status + ' with a body that could not be read', 4);
  }

  const title = matchFirst(/<title[^>]*>([\s\S]*?)<\/title>/i, page);
  const description = matchFirst(/<meta[^>]+name="description"[^>]+content="([^"]*)"/i, page)
    || matchFirst(/<meta[^>]+content="([^"]*)"[^>]+name="description"/i, page);
  console.log(JSON.stringify({
    url,
    status: response.status,
    authenticated: Boolean(cookie),
    jsonLd: profileJsonLd(page),
    title: title ? decodeEntities(title.trim()) : null,
    description: description ? decodeEntities(description.trim()) : null,
    note: NOTE,
  }, null, 2));
}

main();
