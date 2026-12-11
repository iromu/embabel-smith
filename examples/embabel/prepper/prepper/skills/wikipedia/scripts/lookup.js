/*
 * Wikipedia lookup for the prepper pack — the search-and-summary pair the
 * upstream agent's Wikipedia MCP tool offered. The Wikipedia API is public, so
 * the script needs no credential. Prints the search hits and the top hit's
 * summary as JSON on stdout; an unreachable API or a malformed answer goes to
 * stderr with a non-zero exit.
 *
 * Needs fetch, so it runs under the process script engine's node and refuses
 * under the in-JVM GraalJS engine, which denies network.
 */

const API_URL = 'https://en.wikipedia.org/w/api.php';
const SUMMARY_URL = 'https://en.wikipedia.org/api/rest_v1/page/summary/';
const USER_AGENT = 'embabel-smith-prepper/1.0 (meeting-research skill script)';
const DEFAULT_LIMIT = 5;
const MAX_LIMIT = 10;
const MAX_SNIPPET = 300;
const MAX_EXTRACT = 2000;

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

function stripTags(text) {
  return decodeEntities(String(text).replace(/<[^>]*>/g, ''));
}

// The search snippets arrive as HTML with entities; the model quotes them, so
// they are decoded here rather than left to be read as markup.
function decodeEntities(text) {
  return String(text)
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#039;/g, "'")
    .replace(/&#39;/g, "'");
}

function articleUrl(title) {
  return 'https://en.wikipedia.org/wiki/' + encodeURIComponent(title.replace(/ /g, '_'));
}

async function main() {
  if (typeof fetch !== 'function') {
    fail('this host has no fetch — the in-JVM script engine denies network, so run the script under node (embabel-smith.tools.scripts.engine=process)', 3);
  }
  const { flags, positional } = parseArgs(argv());
  let query = positional.join(' ').trim();
  if (!query) query = readStdin();
  if (!query) fail('usage: lookup.js <query> [--limit=<n>] — no query given', 2);
  const limit = Math.min(MAX_LIMIT, Math.max(1, Number.parseInt(flags.limit, 10) || DEFAULT_LIMIT));
  const headers = { Accept: 'application/json', 'User-Agent': USER_AGENT };

  let response;
  try {
    response = await fetch(
      API_URL + '?action=query&list=search&format=json&formatversion=2&srlimit=' + limit + '&srsearch=' + encodeURIComponent(query),
      { headers });
  }
  catch (cause) {
    fail('Wikipedia could not be reached: ' + (cause && cause.message ? cause.message : cause), 3);
  }
  if (!response.ok) {
    fail('Wikipedia answered ' + response.status + ' ' + (response.statusText || ''), 4);
  }
  let body;
  try {
    body = await response.json();
  }
  catch (cause) {
    fail('Wikipedia answered ' + response.status + ' with a body that is not JSON', 4);
  }
  const hits = body && body.query && Array.isArray(body.query.search) ? body.query.search : [];
  const results = hits.map((hit) => ({
    title: hit.title || '',
    snippet: truncate(stripTags(hit.snippet || ''), MAX_SNIPPET),
    url: articleUrl(hit.title || ''),
  }));

  // The search results stand on their own; a failed summary is a fact to note,
  // not a reason to discard them.
  let summary = null;
  if (results.length > 0) {
    try {
      const summaryResponse = await fetch(SUMMARY_URL + encodeURIComponent(results[0].title.replace(/ /g, '_')),
        { headers });
      if (summaryResponse.ok) {
        const summaryBody = await summaryResponse.json();
        summary = {
          title: summaryBody.title || results[0].title,
          extract: truncate(decodeEntities(summaryBody.extract || ''), MAX_EXTRACT),
          url: summaryBody.content_urls && summaryBody.content_urls.desktop
            ? summaryBody.content_urls.desktop.page
            : articleUrl(results[0].title),
        };
      }
    }
    catch (cause) {
      summary = null;
    }
  }
  console.log(JSON.stringify({ query, results, summary }, null, 2));
}

main();
