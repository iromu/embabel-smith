/*
 * Brave web search for the prepper pack — the same service the upstream
 * meeting-prep agent reached through its MCP gateway. Prints the results as
 * JSON on stdout; a missing query, a missing key or an unreachable API goes to
 * stderr with a non-zero exit.
 *
 * Needs fetch, so it runs under the process script engine's node and refuses
 * under the in-JVM GraalJS engine, which denies network. The API key comes
 * from BRAVE_API_KEY in the script environment only — never from an argument,
 * so the key never enters the model's context.
 */

const SEARCH_URL = 'https://api.search.brave.com/res/v1/web/search';
const DEFAULT_COUNT = 5;
const MAX_COUNT = 10;
const MAX_DESCRIPTION = 500;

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

function truncate(text, max) {
  const value = String(text);
  return value.length > max ? value.slice(0, max) + '…' : value;
}

async function main() {
  if (typeof fetch !== 'function') {
    fail('this host has no fetch — the in-JVM script engine denies network, so run the script under node (smith.tools.scripts.engine=process)', 3);
  }
  const { flags, positional } = parseArgs(argv());
  let query = positional.join(' ').trim();
  if (!query) query = readStdin();
  if (!query) fail('usage: search.js <query> [--count=<n>] — no query given', 2);
  const key = process.env.BRAVE_API_KEY;
  if (!key) {
    fail('BRAVE_API_KEY is not in the script environment — the Brave Search API needs a key, and the runtime engine withholds host variables outside its allowlist, so a deployment must supply one', 2);
  }
  const count = Math.min(MAX_COUNT, Math.max(1, Number.parseInt(flags.count, 10) || DEFAULT_COUNT));
  let response;
  try {
    response = await fetch(SEARCH_URL + '?q=' + encodeURIComponent(query) + '&count=' + count, {
      headers: { Accept: 'application/json', 'X-Subscription-Token': key },
    });
  }
  catch (cause) {
    fail('the Brave Search API could not be reached: ' + (cause && cause.message ? cause.message : cause), 3);
  }
  if (!response.ok) {
    fail('the Brave Search API answered ' + response.status + ' ' + (response.statusText || ''), 4);
  }
  let body;
  try {
    body = await response.json();
  }
  catch (cause) {
    fail('the Brave Search API answered ' + response.status + ' with a body that is not JSON', 4);
  }
  const hits = body && body.web && Array.isArray(body.web.results) ? body.web.results : [];
  const results = hits.slice(0, count).map((hit) => ({
    title: hit.title || '',
    url: hit.url || '',
    description: truncate(hit.description || '', MAX_DESCRIPTION),
  }));
  console.log(JSON.stringify({ query, count: results.length, results }, null, 2));
}

main();
