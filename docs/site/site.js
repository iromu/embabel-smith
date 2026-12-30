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

  // Diagram widgets: the builder marks the large diagram SVGs with
  // data-diagram. Each stage pans by drag and zooms on Ctrl/⌘+scroll or
  // the bar buttons; plain wheel stays with the page. Clicking the stage
  // maximizes the diagram into a page-level lightbox (closed by Esc, the
  // Close button, or a backdrop click) with arrow-key navigation between
  // diagrams.
  var MIN = 0.1, MAX = 12;

  function panZoom(stage, img) {
    var s = 1, tx = 0, ty = 0;
    function apply() {
      img.style.transform = 'translate(' + tx + 'px,' + ty + 'px) scale(' + s + ')';
    }
    // Fit the whole diagram into the stage, centered; a width-bound diagram
    // shorter than the stage gets the stage shrunk to it, so wide diagrams
    // do not float in a tall empty canvas.
    function fit() {
      var w = img.offsetWidth, h = img.offsetHeight;
      if (!w || !h) return;
      if (stage.clientHeight > h && w <= stage.clientWidth) stage.style.height = Math.max(160, h) + 'px';
      s = Math.min(1, stage.clientHeight / h);
      tx = (stage.clientWidth - w * s) / 2;
      ty = (stage.clientHeight - h * s) / 2;
      apply();
    }
    function zoomTo(next, cx, cy) {
      next = Math.max(MIN, Math.min(MAX, next));
      if (next === s) return;
      var r = stage.getBoundingClientRect();
      var px = cx - r.left, py = cy - r.top;
      var wx = (px - tx) / s, wy = (py - ty) / s;
      s = next;
      tx = px - wx * s;
      ty = py - wy * s;
      apply();
    }
    function zoomCentered(mult) {
      var r = stage.getBoundingClientRect();
      zoomTo(s * mult, r.left + r.width / 2, r.top + r.height / 2);
    }
    function panBy(dx, dy) { tx += dx; ty += dy; apply(); }
    function zoomAt(mult, cx, cy) {
      var r = stage.getBoundingClientRect();
      zoomTo(s * mult, cx != null ? cx : r.left + r.width / 2, cy != null ? cy : r.top + r.height / 2);
    }
    // Drag tracking lives on the window, not the stage: a gesture that
    // leaves the stage keeps panning instead of dying at the boundary.
    // Pointer capture keeps events flowing while the cursor is off the
    // stage; the buttons check ends the drag when the button is released
    // outside the window, where no pointerup ever arrives.
    var drag = null;
    function endDrag() {
      if (!drag) return;
      drag = null;
      stage.classList.remove('grabbing');
    }
    stage.addEventListener('pointerdown', function (e) {
      if (e.button !== 0) return;
      // preventDefault suppresses the browser's native image drag (ghost
      // image + OS drag-and-drop) that would otherwise fire alongside our
      // pan; without it the stage's own img triggers dragstart on mousedown.
      // Mouse only: on touch it would also block page scrolling over the
      // stage, which native pointercancel already handles cleanly.
      if (e.pointerType === 'mouse') e.preventDefault();
      drag = { x: e.clientX, y: e.clientY, tx: tx, ty: ty };
      try { stage.setPointerCapture(e.pointerId); } catch { /* synthetic pointer */ }
      stage.classList.add('grabbing');
    });
    window.addEventListener('pointermove', function (e) {
      if (!drag) return;
      if (e.buttons === 0) { endDrag(); return; }
      tx = drag.tx + e.clientX - drag.x;
      ty = drag.ty + e.clientY - drag.y;
      apply();
    });
    window.addEventListener('pointerup', endDrag);
    window.addEventListener('pointercancel', endDrag);
    stage.addEventListener('lostpointercapture', endDrag);
    stage.addEventListener('wheel', function (e) {
      if (!e.ctrlKey && !e.metaKey) return;
      e.preventDefault();
      zoomTo(s * Math.pow(1.002, -e.deltaY), e.clientX, e.clientY);
    }, { passive: false });
    function onKey(e) {
      var pan = 60;
      if (e.key === '+' || e.key === '=') zoomCentered(1.4);
      else if (e.key === '-' || e.key === '_') zoomCentered(1 / 1.4);
      else if (e.key === '0') fit();
      else if (e.key === 'ArrowLeft') panBy(pan, 0);
      else if (e.key === 'ArrowRight') panBy(-pan, 0);
      else if (e.key === 'ArrowUp') panBy(0, pan);
      else if (e.key === 'ArrowDown') panBy(0, -pan);
      else return;
      e.preventDefault();
    }
    stage.addEventListener('keydown', onKey);
    if (img.complete) fit(); else img.addEventListener('load', fit);
    window.addEventListener('resize', fit);
    return { fit: fit, zoomAt: zoomAt, onKey: onKey };
  }

  // One lightbox for the whole page; the stage's clone is moved in and out.
  var lb = null;
  function ensureLightbox() {
    if (lb) return lb;
    var overlay = document.createElement('div');
    overlay.className = 'lightbox';
    overlay.hidden = true;
    overlay.setAttribute('role', 'dialog');
    overlay.setAttribute('aria-modal', 'true');
    overlay.setAttribute('aria-label', 'Diagram viewer');
    overlay.innerHTML =
      '<div class="lightbox__bar">' +
      '  <span class="lightbox__count"></span>' +
      '  <span class="lightbox__hint">drag pans &middot; scroll zooms &middot; &larr; &rarr; switch diagram</span>' +
      '  <button type="button" data-lb="out" aria-label="Zoom out">&minus;</button>' +
      '  <button type="button" data-lb="in" aria-label="Zoom in">+</button>' +
      '  <button type="button" data-lb="reset">Fit</button>' +
      '  <button type="button" data-lb="close" aria-label="Close viewer">Close &times;</button>' +
      '</div>' +
      '<div class="lightbox__stage" tabindex="0"><img alt="" draggable="false"></div>';
    document.body.appendChild(overlay);
    lb = {
      overlay: overlay,
      stage: overlay.querySelector('.lightbox__stage'),
      img: overlay.querySelector('img'),
      count: overlay.querySelector('.lightbox__count'),
    };
    lb.ctrl = panZoom(lb.stage, lb.img);
    overlay.addEventListener('click', function (e) {
      if (e.target === overlay) { closeLightbox(); return; }
      var b = e.target.closest('button[data-lb]');
      if (!b) return;
      if (b.dataset.lb === 'in') lb.ctrl.zoomAt(1.4);
      else if (b.dataset.lb === 'out') lb.ctrl.zoomAt(1 / 1.4);
      else if (b.dataset.lb === 'reset') lb.ctrl.fit();
      else closeLightbox();
    });
    overlay.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') { closeLightbox(); return; }
      if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
        e.preventDefault();
        stepDiagram(e.key === 'ArrowRight' ? 1 : -1);
        return;
      }
      lb.ctrl.onKey(e);
    });
    // Scroll zooms freely here, anchored at the cursor; the overlay owns
    // the viewport while open.
    lb.stage.addEventListener('wheel', function (e) {
      e.preventDefault();
      lb.ctrl.zoomAt(Math.pow(1.002, -e.deltaY), e.clientX, e.clientY);
    }, { passive: false });
    return lb;
  }

  var figures = Array.prototype.slice.call(document.querySelectorAll('[data-diagram]'));
  var lightbox = null;
  var current = 0;

  function showDiagram(i) {
    current = (i + figures.length) % figures.length;
    var fig = figures[current];
    var src = fig.querySelector('img').getAttribute('src');
    var alt = fig.querySelector('img').getAttribute('alt') || '';
    if (lightbox.img.getAttribute('src') !== src) lightbox.img.setAttribute('src', src);
    lightbox.img.alt = alt;
    lightbox.count.textContent = figures.length > 1 ? (current + 1) + ' / ' + figures.length : '';
    lightbox.ctrl.fit();
    lightbox.stage.focus();
  }
  function stepDiagram(delta) {
    showDiagram(current + delta);
  }
  function openLightbox(fig) {
    ensureLightbox();
    lightbox = lb;
    lightbox.overlay.hidden = false;
    document.body.classList.add('lightbox-open');
    showDiagram(figures.indexOf(fig));
  }
  function closeLightbox() {
    if (!lightbox) return;
    lightbox.overlay.hidden = true;
    document.body.classList.remove('lightbox-open');
    lightbox = null;
  }

  figures.forEach(function (fig) {
    var stage = fig.querySelector('.diagram__stage');
    var img = stage && stage.querySelector('img');
    if (!img) return;
    var ctrl = panZoom(stage, img);
    var press = null;
    stage.addEventListener('pointerdown', function (e) {
      press = { x: e.clientX, y: e.clientY };
    });
    // A click opens the lightbox; a drag that traveled is a pan, not a click.
    stage.addEventListener('click', function (e) {
      if (press && Math.abs(e.clientX - press.x) + Math.abs(e.clientY - press.y) > 6) { press = null; return; }
      press = null;
      openLightbox(fig);
    });
    fig.addEventListener('click', function (e) {
      var b = e.target.closest('button[data-zoom]');
      if (!b) return;
      if (b.dataset.zoom === 'in') ctrl.zoomCentered(1.4);
      else if (b.dataset.zoom === 'out') ctrl.zoomCentered(1 / 1.4);
      else ctrl.fit();
    });
  });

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
