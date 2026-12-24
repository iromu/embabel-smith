/* The docs site's client: search over the build-generated index, and the
   table-of-contents scroll spy. Loaded from every page; window.SITE.root is
   the page-relative path to the site root, injected by the builder. */
(function () {
  'use strict';
  var root = (window.SITE && window.SITE.root) || '';

  // The search index loads lazily on first use.
  var input = document.getElementById('search');
  var results = document.getElementById('search-results');
  if (input && results) {
    var index = null;
    var loading = false;
    function ensureIndex(cb) {
      if (index) { cb(); return; }
      if (loading) return;
      loading = true;
      var s = document.createElement('script');
      s.src = root + 'search-index.js';
      s.onload = function () { index = window.SEARCH_INDEX || []; loading = false; cb(); };
      s.onerror = function () {
        loading = false;
        results.innerHTML = '<li class="sr-none">Search unavailable</li>';
        results.classList.add('open');
      };
      document.head.appendChild(s);
    }
    function doSearch(q) {
      q = q.trim().toLowerCase();
      if (!q) { results.classList.remove('open'); results.innerHTML = ''; return; }
      ensureIndex(function () {
        var hits = index
          .filter(function (p) {
            return p.title.toLowerCase().indexOf(q) !== -1 || p.text.indexOf(q) !== -1;
          })
          .slice(0, 20);
        results.innerHTML = hits.length
          ? hits.map(function (p) {
              return '<li><a href="' + root + p.path + '">' + p.title + '</a></li>';
            }).join('')
          : '<li class="sr-none">No results for "' + q + '"</li>';
        results.classList.add('open');
      });
    }
    input.addEventListener('input', function () { doSearch(input.value); });
    input.addEventListener('focus', function () { if (results.innerHTML) results.classList.add('open'); });
    input.addEventListener('blur', function () { setTimeout(function () { results.classList.remove('open'); }, 150); });
    input.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') { input.value = ''; doSearch(''); input.blur(); }
    });
  }

  // The TOC highlights the heading currently in view.
  var tocLinks = Array.prototype.slice.call(document.querySelectorAll('.toc-list a'));
  if (tocLinks.length && 'IntersectionObserver' in window) {
    var heads = tocLinks
      .map(function (a) { return document.querySelector(a.getAttribute('href')); })
      .filter(Boolean);
    if (heads.length) {
      var spy = new IntersectionObserver(function (entries) {
        entries.forEach(function (e) {
          if (!e.isIntersecting) return;
          tocLinks.forEach(function (a) {
            a.classList.toggle('on', a.getAttribute('href') === '#' + e.target.id);
          });
        });
      }, { rootMargin: '-64px 0px -70% 0px', threshold: 0 });
      heads.forEach(function (h) { spy.observe(h); });
    }
  }
})();
