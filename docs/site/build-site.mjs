/*
 * Builds the docs site into dist/: the user-facing registers under docs/ —
 * guides, architecture, concepts, reference — rendered with the studio design
 * language (docs/site/style.css), a sidebar grouped by register, per-page TOC,
 * client-side search, and the product guide promoted to the root landing page.
 * The internal registers (decisions, evidence, research, the docs index) stay
 * repository-only; links from published pages to them leave for GitHub.
 *
 * Run from the repository root: node docs/site/build-site.mjs [outDir]
 */
import { readFileSync, writeFileSync, mkdirSync, readdirSync, statSync, rmSync, existsSync, copyFileSync } from 'node:fs';
import { join, relative, basename, dirname, resolve } from 'node:path';
import { execSync } from 'node:child_process';
import { marked } from 'marked';
import matter from 'gray-matter';
import { markedHighlight } from 'marked-highlight';
import hljs from 'highlight.js';

const ROOT = process.cwd();
const DOCS = join(ROOT, 'docs');
const SITE = join(DOCS, 'site');
const OUT = resolve(ROOT, process.argv[2] || 'dist');
const REPO = process.env.GITHUB_REPOSITORY || 'iromu/embabel-smith';
const BRANCH = process.env.GITHUB_REF_NAME || 'main';

// The published registers, in sidebar order; unlisted dirs are appended.
const CATEGORY_ORDER = ['guides', 'architecture', 'concepts', 'reference'];
const CATEGORY_LABELS = {
  guides: 'Guides — operate',
  architecture: 'Architecture',
  concepts: 'Concepts',
  reference: 'Reference',
};
// Internal registers serve the project's own development, not its users; they
// stay in the repo and links to them leave the site for GitHub.
const INTERNAL_TOP_DIRS = new Set(['decisions', 'evidence', 'research']);

// --- markdown setup -------------------------------------------------------

marked.use(markedHighlight({
  langPrefix: 'hljs language-',
  emptyLangClass: 'hljs',
  highlight(code, lang) {
    if (lang && hljs.getLanguage(lang)) {
      try { return hljs.highlight(code, { language: lang, ignoreIllegals: true }).value; } catch { /* plain */ }
    }
    return code.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  },
}));

// --- helpers --------------------------------------------------------------

const escapeHtml = s => String(s)
  .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

// Render a mermaid fenced block to an SVG file and return its absolute path.
// The SVG lands beside the page so the widget's relative src works. The
// builder's dependencies live in docs/site's own node_modules, beside its manifest.
const MMDC = join(SITE, 'node_modules', '.bin', 'mmdc');

// The diagram palette is the site sheet's own token set (docs/site/style.css):
// dark surfaces with the kind hues as strokes, light ink — so a drawing reads
// as part of the page instead of a pasted-on white slab. The default look's
// drop shadow and gradient stroke are overridden to flat tokens; the neo look
// bakes in a grey shadow that smears on the dark ground.
const MERMAID_THEME_CONFIG = JSON.stringify({
  theme: 'base',
  themeVariables: {
    background: '#0c1126',
    primaryColor: '#141a35',
    primaryBorderColor: '#6aa9ff',
    primaryTextColor: '#e8edf6',
    secondaryColor: '#1a2140',
    tertiaryColor: '#141a35',
    lineColor: '#6f7f97',
    textColor: '#a6b2c6',
    fontFamily: '-apple-system,BlinkMacSystemFont,"Segoe UI",Inter,Roboto,Helvetica,Arial,sans-serif',
    fontSize: '14px',
    edgeLabelBackground: '#141a35',
    clusterBkg: '#141a35',
    clusterBorder: '#273259',
    titleColor: '#e8edf6',
  },
});

// Flattens the rendered SVG onto the sheet's tokens: kills the neo look's
// gradient stroke and grey drop shadow, lifts edge labels off the ground.
function flattenSvg(svg) {
  return svg
    .replace(/url\(#my-svg-gradient\)/g, '#6aa9ff')
    .replace(/drop-shadow\([^)]*\)/g, 'none')
    .replace(/\.edgeLabel\{[^}]*\}/g, '.edgeLabel{background-color:#141a35}')
    .replace(/\.edgeLabel rect\{[^}]*\}/g, '.edgeLabel rect{opacity:1;fill:#141a35}')
    .replace(/\.labelBkg\{[^}]*\}/g, '.labelBkg{background-color:#141a35}')
    .replace(/stroke:#000\b/g, 'stroke:#6f7f97')
    .replace(/fill:#000\b/g, 'fill:#a6b2c6');
}

function renderMermaid(code, outDir, slug) {
  const tmpMmd = join(outDir, `_mermaid_${slug}.mmd`);
  const tmpSvg = join(outDir, `_mermaid_${slug}.svg`);
  const tmpCfg = join(outDir, `_mermaid_${slug}.json`);
  mkdirSync(dirname(tmpMmd), { recursive: true });
  writeFileSync(tmpMmd, code);
  writeFileSync(tmpCfg, MERMAID_THEME_CONFIG);
  const chrome = process.env.PUPPETEER_EXECUTABLE_PATH || '/usr/bin/google-chrome';
  execSync(`${MMDC} -i ${tmpMmd} -o ${tmpSvg} -b transparent -c ${tmpCfg}`, {
    stdio: 'pipe',
    env: { ...process.env, PUPPETEER_EXECUTABLE_PATH: chrome },
  });
  writeFileSync(tmpSvg, flattenSvg(readFileSync(tmpSvg, 'utf8')));
  rmSync(tmpMmd);
  rmSync(tmpCfg);
  return tmpSvg;
}

function slugify(s) {
  return String(s).toLowerCase().trim()
    .replace(/[^\p{L}\p{N}\s_-]/gu, '')
    .replace(/\s+/g, '-').replace(/-+/g, '-').replace(/^-|-$/g, '');
}

function firstHeading(content) {
  let inFence = false;
  for (const line of content.split('\n')) {
    if (/^\s*(?:```|~~~)/.test(line)) { inFence = !inFence; continue; }
    if (inFence) continue;
    const m = line.match(/^#[ \t]+(.+?)[ \t]*#*[ \t]*$/);
    if (m) return m[1].trim();
  }
  return '';
}

// docs/site/ holds the builder's own sources — never published as pages.
const isSiteSource = rel => rel.split(/[\\/]/).join('/').startsWith('site' + '/');

function findMarkdown(dir, base = dir, out = []) {
  for (const name of readdirSync(dir)) {
    const full = join(dir, name);
    if (statSync(full).isDirectory()) {
      if (base === dir && name === 'site') continue;
      findMarkdown(full, base, out);
    } else if (name.endsWith('.md')) {
      const rel = relative(base, full);
      // Root-level pages (the docs index) and internal registers stay unpublished.
      if (rel.includes('/') && !INTERNAL_TOP_DIRS.has(rel.split('/')[0])) out.push(rel);
    }
  }
  return out;
}

function copyNonMarkdown(dir, base, outDir) {
  for (const name of readdirSync(dir)) {
    const full = join(dir, name);
    if (statSync(full).isDirectory()) {
      if (base === dir && name === 'site') continue;
      copyNonMarkdown(full, base, outDir);
    } else {
      const rel = relative(base, full);
      // A root-level .md is a page source rendered to .html; copying the raw
      // file would let index.md shadow the landing page on a clean URL.
      // Internal registers stay repository-only, assets included.
      if (isSiteSource(rel) || (!rel.includes('/') && rel.endsWith('.md'))) continue;
      if (rel.includes('/') && INTERNAL_TOP_DIRS.has(rel.split('/')[0])) continue;
      const dest = join(outDir, rel);
      mkdirSync(dirname(dest), { recursive: true });
      copyFileSync(full, dest);
    }
  }
}

// --- link resolution ------------------------------------------------------
// A standard Markdown link is rewritten the way the published site needs it:
// sibling .md pages become .html; links to copied assets stay relative; links
// to other repo files become GitHub blob/tree URLs; everything else passes
// through untouched.

let pageByRel = new Map();
let currentPageDir = '.';

function normPath(p) {
  const n = p.split(/[\\/]/).join('/');
  const parts = [];
  for (const seg of n.split('/')) {
    if (seg === '' || seg === '.') continue;
    if (seg === '..') { if (parts.length) parts.pop(); continue; }
    parts.push(seg);
  }
  return parts.join('/') || '.';
}

function resolveLinkHref(href) {
  if (!href || href.startsWith('#') || href.startsWith('//') || href.startsWith('/')
    || /^[a-z][a-z0-9+.-]*:/i.test(href)) return href;
  const hashAt = href.indexOf('#');
  const pathPart = hashAt >= 0 ? href.slice(0, hashAt) : href;
  const anchor = hashAt >= 0 ? href.slice(hashAt) : '';
  if (!pathPart) return href;
  let decoded;
  try { decoded = decodeURIComponent(pathPart); } catch { decoded = pathPart; }
  const joined = normPath(join(currentPageDir, decoded));
  const inside = !joined.startsWith('..');
  if (inside && joined.endsWith('.md')) {
    const page = pageByRel.get(joined.slice(0, -3));
    if (page) return relative(currentPageDir, page.outRelPath).split(/[\\/]/).join('/') + anchor;
    // A .md that is not a published page is an internal register; it falls
    // through to the GitHub URL below rather than shipping a dead relative link.
  } else if (inside && !INTERNAL_TOP_DIRS.has(joined.split('/')[0]) && existsSync(join(DOCS, joined))) {
    return href;
  }
  const repoRel = normPath(join('docs', joined));
  if (!repoRel.startsWith('..')) {
    const kind = (decoded.endsWith('/') || !/\.[^/]+$/.test(repoRel)) ? 'tree' : 'blob';
    const encoded = repoRel.split('/').map(encodeURIComponent).join('/');
    return `https://github.com/${REPO}/${kind}/${BRANCH}/${encoded}${anchor}`;
  }
  return href;
}

marked.use({
  renderer: {
    heading(token) {
      const { depth, text } = token;
      const id = headingId(text);
      if (depth >= 2 && depth <= 3) toc.push({ depth, id, text: text.replace(/[`*_]/g, '').trim() });
      return `<h${depth} id="${id}">${marked.parseInline(text)}</h${depth}>\n`;
    },
    link(token) {
      const label = token.tokens ? this.parser.parseInline(token.tokens) : escapeHtml(String(token.text ?? ''));
      const title = token.title ? ` title="${escapeHtml(token.title)}"` : '';
      return `<a href="${resolveLinkHref(token.href || '')}"${title}>${label}</a>`;
    },
    image(token) {
      // Mermaid-rendered diagram SVGs become zoom-and-pan widgets on a dark
      // stage; the widget lives in site.js, its chrome in style.css. The raw
      // token href is checked before resolveLinkHref: these SVGs are written
      // into the output dir at build time, so they never exist under docs/ and
      // resolveLinkHref would turn them into GitHub blob URLs.
      const raw = String(token.href || '');
      if (!/^https?:/i.test(raw) && /_mermaid_[^/?#]+\.svg$/i.test(raw)) {
        const alt = escapeHtml(String(token.text ?? ''));
        const src = escapeHtml(raw);
        return `<figure class="diagram" data-diagram>
  <div class="diagram__stage" tabindex="0" aria-label="${alt}"><img src="${src}" alt="${alt}" draggable="false"></div>
  <div class="diagram__bar">
    <button type="button" data-zoom="out" aria-label="Zoom out">&minus;</button>
    <button type="button" data-zoom="in" aria-label="Zoom in">+</button>
    <button type="button" data-zoom="reset">Reset</button>
    <span class="diagram__hint">Click to maximize &middot; Ctrl/&#8984;+scroll zooms &middot; drag pans</span>
  </div>
</figure>
`;
      }
      return false;
    },
  },
});

// --- per-page state -------------------------------------------------------

let slugMap = {};
let brokenLinks = new Set();
let toc = [];
let usedHeadingIds = new Set();

function headingId(text) {
  const base = slugify(text) || 'section';
  let id = base;
  let n = 1;
  while (usedHeadingIds.has(id)) id = `${base}-${n++}`;
  usedHeadingIds.add(id);
  return id;
}

// --- page assembly --------------------------------------------------------

function buildSidebar(pages, activeOutRelPath, root) {
  const byCat = new Map();
  for (const p of pages) {
    if (!byCat.has(p.category)) byCat.set(p.category, []);
    byCat.get(p.category).push(p);
  }
  const ordered = [];
  for (const key of CATEGORY_ORDER) if (byCat.has(key)) ordered.push(key);
  for (const key of byCat.keys()) if (!CATEGORY_ORDER.includes(key)) ordered.push(key);

  const sections = ordered.map(cat => {
    const items = byCat.get(cat).sort((a, b) => a.title.localeCompare(b.title));
    const links = items.map(p => {
      const cls = p.outRelPath === activeOutRelPath ? ' class="active"' : '';
      return `      <a href="${root}${p.outRelPath}"${cls}>${escapeHtml(p.title)}</a>\n`;
    }).join('');
    return `    <div class="nav-group">
      <div class="nav-label">${escapeHtml(CATEGORY_LABELS[cat] ?? cat)}</div>
${links}    </div>\n`;
  }).join('');

  const homeCls = activeOutRelPath === 'index.html' ? ' class="active"' : '';
  return `    <div class="nav-group">
      <div class="nav-label">Site</div>
      <a href="${root}index.html"${homeCls}>Home</a>
      <a href="${root}guide.html">Product guide</a>
    </div>
${sections}`;
}

function buildTocHtml(tocItems) {
  if (!tocItems.length) return '';
  const items = tocItems.map(h =>
    `        <a class="toc-item toc-h${h.depth}" href="#${h.id}">${escapeHtml(h.text)}</a>\n`).join('');
  return `  <aside class="page-toc"><div class="toc-title">On this page</div><ul class="toc-list">\n${items}      </ul></aside>\n`;
}

function buildPageHtml({ page, bodyHtml, sidebar, tocHtml }) {
  const root = '../'.repeat(page.outRelPath.split('/').length - 1);
  const crumb = CATEGORY_LABELS[page.category] ?? page.category;
  const docTitle = `${page.title} · Embabel Smith`;
  const sourceChips = (page.sourcePaths ?? []).map(sp =>
    `      <a class="src-chip" href="https://github.com/${REPO}/blob/${BRANCH}/${sp}" target="_blank" rel="noreferrer" title="${escapeHtml(sp)}">${escapeHtml(sp)}</a>`
  ).join('\n');
  const meta = [
    page.updatedAt ? `<span class="meta-updated">Updated ${escapeHtml(page.updatedAt)}</span>` : '',
    sourceChips ? `<span class="meta-sources">\n${sourceChips}\n      </span>` : '',
  ].filter(Boolean).join('\n');

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>${escapeHtml(docTitle)}</title>
  <meta name="description" content="${escapeHtml(page.title)} — Embabel Smith documentation">
  <link rel="stylesheet" href="${root}style.css">
  <link rel="stylesheet" href="${root}highlight.css" data-hl="light">
  <link rel="stylesheet" href="${root}highlight-dark.css" data-hl="dark">
  <script>window.SITE = { root: "${root}" };</script>
  <script>(function(){var d=document.documentElement;var ls=document.querySelectorAll('link[data-hl]');for(var i=0;i<ls.length;i++){if(ls[i].getAttribute('data-hl')!=='dark')ls[i].disabled=true;}})();</script>
</head>
<body>
  <header class="topbar"><div class="topbar__in">
    <a class="brand" href="${root}index.html"><span class="brandmark" aria-hidden="true"></span>Embabel Smith</a>
    <nav class="topnav" aria-label="Registers">
      <a href="${root}guides/quickstart.html">Guides</a>
      <a href="${root}architecture/modules.html">Architecture</a>
      <a href="${root}concepts/skill-scripts.html">Concepts</a>
      <a href="${root}reference/spec-format.html">Reference</a>
    </nav>
    <div class="search">
      <input id="search" type="search" placeholder="Search the docs…" autocomplete="off" spellcheck="false" aria-label="Search">
      <ul id="search-results" class="search-results" role="listbox"></ul>
    </div>
    <a class="gh-link" href="https://github.com/${REPO}" target="_blank" rel="noopener noreferrer" aria-label="Open ${REPO} on GitHub" title="Open on GitHub"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="M8 0c4.42 0 8 3.58 8 8a8.001 8.001 0 0 1-5.45 7.59c-.39.07-.54-.17-.54-.38 0-.28.01-1.04.01-2.03 0-.72-.24-1.17-.7-1.42 2.28-.2 4.65-1.12 4.65-5.02 0-1.11-.39-2.02-1.03-2.73.1-.26.45-1.29-.1-2.69 0 0-.84-.28-2.75 1.05a9.34 9.34 0 0 0-5 0c-1.91-1.33-2.75-1.05-2.75-1.05-.55 1.4-.2 2.43-.1 2.69-.64.71-1.03 1.62-1.03 2.73 0 3.9 2.36 4.82 4.65 5.02-.29.25-.54.71-.63 1.37-.57.27-1.96.71-2.93-.85a5.473 5.473 0 0 1-.38-2c0 0-.78.21-.25 1.03.26.48.77 1.38 2.6 1.35a9.26 9.26 0 0 1-5.22-1.78 9.416 9.416 0 0 1 0-13.41A8.009 8.009 0 0 1 8 0z"></path></svg></a>
  </div></header>
  <div class="layout">
    <aside class="sidebar">
${sidebar}
    </aside>
    <main class="content">
      <article>
        <header class="page-header">
          <div class="crumb">${escapeHtml(crumb)}</div>
          ${meta ? `<div class="meta">\n${meta}\n          </div>` : ''}
        </header>
        <div class="prose">
${bodyHtml}
        </div>
        <footer class="page-footer">
          <a href="${root}index.html">&larr; Home</a>
          <a href="https://github.com/${REPO}/edit/${BRANCH}/docs/${page.relPath}" target="_blank" rel="noreferrer">Edit this page on GitHub</a>
        </footer>
      </article>
    </main>
${tocHtml ? tocHtml : ''}  </div>
  <script src="${root}site.js"></script>
</body>
</html>
`;
}

// --- build ----------------------------------------------------------------

rmSync(OUT, { recursive: true, force: true });
mkdirSync(OUT, { recursive: true });

const pages = findMarkdown(DOCS).map(relPath => {
  const raw = readFileSync(join(DOCS, relPath), 'utf8');
  const { data, content } = matter(raw);
  const slug = basename(relPath, '.md');
  const parts = relPath.split('/');
  return {
    relPath,
    slug,
    category: parts.length === 1 ? '' : parts[0],
    outRelPath: relPath.replace(/\.md$/, '.html'),
    title: data.title || firstHeading(content) || slug,
    updatedAt: data.updated_at || '',
    sourcePaths: Array.isArray(data.source_paths) ? data.source_paths : (data.source_paths ? [data.source_paths] : []),
    content,
  };
});

slugMap = {};
pageByRel = new Map();
for (const p of pages) {
  const relNoMd = p.relPath.split(/[\\/]/).join('/').replace(/\.md$/, '');
  slugMap[p.slug] = p;
  slugMap[relNoMd] = p;
  pageByRel.set(relNoMd, p);
}

const searchIndex = [];
for (const p of pages) {
  currentPageDir = dirname(p.outRelPath);
  toc = [];
  usedHeadingIds = new Set();

  // Render mermaid fenced blocks to SVG files beside the page, then replace
  // the block with an image link the widget renderer picks up.
  let content = p.content;
  const mermaidRe = /```mermaid\n([\s\S]*?)```/g;
  let m;
  let idx = 0;
  while ((m = mermaidRe.exec(content)) !== null) {
    const svgPath = renderMermaid(m[1], join(OUT, dirname(p.outRelPath)), `${p.slug}_${idx}`);
    const relSvg = relative(join(OUT, dirname(p.outRelPath)), svgPath);
    content = content.replace(m[0], `![diagram](${relSvg})`);
    idx++;
    mermaidRe.lastIndex = 0; // restart after replacement
  }

  // A diagram image sits in a markdown paragraph; the widget is flow content,
  // so the paragraph wrapper the parser emits around it is unwrapped.
  const bodyHtml = marked.parse(content)
    .replace(/<p>(<figure class="diagram"[\s\S]*?<\/figure>)\s*<\/p>/g, '$1');
  const root = '../'.repeat(p.outRelPath.split('/').length - 1);
  const sidebar = buildSidebar(pages, p.outRelPath, root);
  const tocHtml = buildTocHtml(toc);
  const html = buildPageHtml({ page: p, bodyHtml, sidebar, tocHtml });

  const outPath = join(OUT, p.outRelPath);
  mkdirSync(dirname(outPath), { recursive: true });
  writeFileSync(outPath, html);

  const searchText = p.content
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/[#*`>|_~\[\]]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .toLowerCase();
  searchIndex.push({ title: p.title, path: p.outRelPath, category: p.category, text: searchText });
}

// Static assets: the site sheet, the script, the search index, the two
// highlight themes, and every non-md file under docs/ (media, diagrams)
// mirrored at its source-relative path. The guide is site source, not an
// asset: it is read from docs/site and promoted below, never copied raw.
copyNonMarkdown(DOCS, DOCS, OUT);
writeFileSync(join(OUT, 'style.css'), readFileSync(join(SITE, 'style.css'), 'utf8'));
writeFileSync(join(OUT, 'site.js'), readFileSync(join(SITE, 'site.js'), 'utf8'));
writeFileSync(join(OUT, 'search-index.js'), `window.SEARCH_INDEX = ${JSON.stringify(searchIndex)};\n`);
writeFileSync(join(OUT, 'highlight.css'), readFileSync(join(SITE, 'vendor', 'github.min.css'), 'utf8'));
writeFileSync(join(OUT, 'highlight-dark.css'), readFileSync(join(SITE, 'vendor', 'github-dark.min.css'), 'utf8'));

// The product guide is the landing hero: promoted to the site root, and kept
// reachable under its own name. It gains the register nav above the masthead,
// and its footer links split: published pages become site links, the two
// internal-register links are dropped from the published variant.
const GH_BLOB = 'https://github.com/iromu/embabel-smith/blob/main/docs/';
const heroNavHtml = `
<header class="sitonav"><div class="wrap sitonav__in">
  <span class="sitonav__brand"><span class="brandmark" aria-hidden="true"></span>Embabel Smith</span>
  <nav class="sitonav__links" aria-label="Documentation">
    <a href="guides/quickstart.html">Guides</a>
    <a href="architecture/modules.html">Architecture</a>
    <a href="concepts/skill-scripts.html">Concepts</a>
    <a href="reference/spec-format.html">Reference</a>
    <a href="https://github.com/${REPO}" target="_blank" rel="noopener noreferrer">GitHub</a>
  </nav>
</div></header>`;
const heroNavCss = `
  /* ---------- site nav: the published registers, one bar above the masthead ---------- */
  .sitonav{background:rgba(10,14,33,.85); border-bottom:1px solid var(--p-line); position:relative; z-index:5}
  .sitonav__in{display:flex; align-items:center; justify-content:space-between; gap:12px;
    flex-wrap:wrap; padding:9px 24px}
  .sitonav__brand{display:flex; align-items:center; gap:9px; font-family:var(--mono);
    font-size:.76rem; letter-spacing:.1em; text-transform:uppercase; color:var(--p-ink)}
  .sitonav__links{display:flex; gap:2px; flex-wrap:wrap}
  .sitonav__links a{font-family:var(--mono); font-size:.74rem; color:var(--p-ink-3);
    padding:.4em .7em; border-radius:6px; border:1px solid transparent;
    transition:all var(--dur) var(--ease)}
  .sitonav__links a:hover{color:var(--p-accent); background:var(--p-surface-2);
    border-color:var(--p-line-2); text-decoration:none}`;
const guideHtml = readFileSync(join(SITE, 'guide.html'), 'utf8')
  .replace('<body>', '<body>' + heroNavHtml)
  .replace('</style>', heroNavCss + '\n</style>')
  .replaceAll(`href="${GH_BLOB}guides/quickstart.md"`, 'href="guides/quickstart.html"')
  .replaceAll(`href="${GH_BLOB}reference/spec-format.md"`, 'href="reference/spec-format.html"')
  .replaceAll(`href="${GH_BLOB}architecture/engineering_principles.md"`, 'href="architecture/engineering_principles.html"')
  .replace(`\n    <a href="${GH_BLOB}index.md">docs/index.md</a>`, '')
  .replace('\n    <a href="https://github.com/iromu/embabel-smith/tree/main/docs/decisions">decisions</a>', '')
  .replace('>quickstart<', '>Quickstart<')
  .replace('>spec format<', '>Spec format<')
  .replace('>engineering principles<', '>Engineering principles<');
writeFileSync(join(OUT, 'guide.html'), guideHtml);
writeFileSync(join(OUT, 'index.html'), guideHtml);

// 404: Pages serves this for unknown paths; it carries the site chrome so a
// dead link still lands somewhere navigable.
writeFileSync(join(OUT, '404.html'), `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Page not found · Embabel Smith</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <header class="topbar"><div class="topbar__in">
    <a class="brand" href="index.html"><span class="brandmark" aria-hidden="true"></span>Embabel Smith</a>
  </div></header>
  <div class="layout" style="grid-template-columns:minmax(0,1fr)">
    <main class="content">
      <div class="crumb">404</div>
      <h1>That page doesn't exist</h1>
      <p>The link may be stale, or the page moved with a register. The
      <a href="index.html">product guide</a> and the
      <a href="guides/quickstart.html">quickstart</a> are the doors in.</p>
    </main>
  </div>
</body>
</html>
`);

console.log(`Built ${pages.length} docs pages → ${relative(ROOT, OUT)}`);
if (brokenLinks.size) console.warn(`Unresolved links: ${[...brokenLinks].join(', ')}`);
