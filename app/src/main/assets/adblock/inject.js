(function () {
  try {
    var P = "__RAND__";
    var d = document;
    var w = window;

    // Containers that are unambiguously ad slots. They are hidden, then a few of
    // them are given a placeholder box instead (see placeholder() below), so the
    // page's own detection sees a container with a real size.
    var adSelectors = [
      'ins.adsbygoogle', '[id^="google_ads"]', '[id*="div-gpt-ad"]', '[class*="gpt-ad"]',
      '[class*="advert"]', '[id*="advert"]', '[class*="adsbygoogle"]', '[class*="ad-slot"]',
      '[class*="ad_slot"]', '[class*="ad-container"]', '[class*="adContainer"]', '[class*="ad-wrapper"]',
      '[id*="taboola"]', '[class*="taboola"]', '[id*="outbrain"]', '[class*="outbrain"]',
      '[class*="mgid"]', '[id*="mgid"]', '[class*="zergnet"]', '[class*="revcontent"]',
      '[aria-label="Advertisement"]', '[data-ad]', '[data-ad-slot]', '[data-google-query-id]'
    ];
    var frameSelectors = [
      'iframe[src*="doubleclick"]', 'iframe[src*="googlesyndication"]', 'iframe[src*="adservice"]',
      'iframe[src*="adsterra"]', 'iframe[src*="propeller"]', 'iframe[src*="popads"]',
      'iframe[src*="onclickads"]', 'iframe[src*="mgid"]', 'iframe[src*="hilltopads"]'
    ];

    var css = adSelectors.concat(frameSelectors).join(',') +
      '{display:none !important;visibility:hidden !important;height:0 !important;min-height:0 !important;' +
      'margin:0 !important;padding:0 !important;border:0 !important;}';
    css += '[class~="' + P + 'p"]{display:block !important;visibility:visible !important;' +
      'opacity:1 !important;height:100px !important;min-height:100px !important;width:100% !important;' +
      'margin:8px 0 !important;padding:0 !important;background:transparent !important;}';
    css += '[class~="' + P + 'k"]{display:none !important;visibility:hidden !important;opacity:0 !important;' +
      'pointer-events:none !important;height:0 !important;width:0 !important;}';

    var style = d.createElement('style');
    style.setAttribute('type', 'text/css');
    style.setAttribute('data-' + P, '1');
    style.appendChild(d.createTextNode(css));
    (d.head || d.documentElement).appendChild(style);

    var stub = {
      closed: false, opener: null,
      focus: function () {}, blur: function () {}, close: function () {},
      postMessage: function () {}, moveTo: function () {}, resizeTo: function () {},
      location: { href: '', assign: function () {}, replace: function () {}, reload: function () {} }
    };
    try {
      var openFn = function () { return stub; };
      openFn.toString = function () { return 'function open() { [native code] }'; };
      w.open = openFn;
    } catch (e) {}

    function stripTargets() {
      var list = d.querySelectorAll ? d.querySelectorAll('a[target]') : [];
      for (var i = 0; i < list.length; i++) {
        var a = list[i];
        var t = (a.getAttribute('target') || '').toLowerCase();
        if (t === '_blank' || t === '_new' || t === '_top' || t === '_parent') {
          a.removeAttribute('target');
        }
      }
    }

    var baitNames = ['ad-banner', 'adsbox', 'ad-placeholder', 'banner_ad', 'adBanner', 'adsense'];
    function baits() {
      var host = d.body || d.documentElement;
      if (!host) return;
      for (var i = 0; i < baitNames.length; i++) {
        if (d.querySelector('.' + baitNames[i])) continue;
        var b = d.createElement('div');
        b.className = baitNames[i];
        b.setAttribute('aria-hidden', 'true');
        b.style.cssText = 'position:absolute;left:-9999px;top:0;width:10px;height:10px;';
        host.appendChild(b);
      }
    }

    /**
     * A few ad slots get a sized, empty box instead of vanishing. The page's own
     * check ("is there an ad container with a height?") then passes. Kept to five
     * boxes so a page never fills up with empty gaps.
     */
    var placed = 0;
    function placeholders() {
      if (placed >= 5 || !d.body) return;
      var slots = d.body.querySelectorAll('ins.adsbygoogle,[id*="div-gpt-ad"],[data-ad-slot],[class*="adsbygoogle"]');
      var max = Math.min(slots.length, 12);
      for (var i = 0; i < max && placed < 5; i++) {
        var el = slots[i];
        if (!el || el.classList.contains(P + 'p')) continue;
        el.classList.add(P + 'p');
        placed++;
      }
    }

    var promoWords = ['معرفة المزيد', 'إعلان', 'اعلان', 'محتوى مدعوم', 'برعاية', 'Sponsored', 'Advertisement', 'اشترك الآن'];

    /**
     * Hiding is the part that can break a page, so it is deliberately narrow:
     * nothing is hidden on a page with little text, nothing that holds a real share
     * of the page's text, and nothing that contains the article.
     */
    function killOverlays() {
      if (!d.body) return;
      var pageText = (d.body.innerText || '').replace(/\s+/g, ' ').trim().length;
      if (pageText < 800) return;
      var vw = w.innerWidth || 360;
      var vh = w.innerHeight || 640;
      var limit = vw * vh * 0.32;
      var nodes = d.body.querySelectorAll('div,aside,section,ins,iframe,video,object');
      var max = Math.min(nodes.length, 4000);
      for (var i = 0; i < max; i++) {
        var el = nodes[i];
        if (!el || el.classList.contains(P + 'k') || el.classList.contains(P + 'p')) continue;
        var tag = el.tagName;
        if (tag === 'ARTICLE' || tag === 'MAIN' || tag === 'BODY' || tag === 'HTML') continue;
        if (el.querySelector && el.querySelector('article,main')) continue;
        var cs = null;
        try { cs = w.getComputedStyle(el); } catch (e) { cs = null; }
        if (!cs) continue;
        var floating = cs.position === 'fixed' || cs.position === 'sticky';
        if (!floating) continue;
        var text = (el.innerText || '').replace(/\s+/g, ' ').trim();
        if (text.length > pageText * 0.12 || text.length > 400) continue;
        var rect = el.getBoundingClientRect();
        var area = rect.width * rect.height;
        var big = area > limit;
        var promo = false;
        for (var j = 0; j < promoWords.length; j++) {
          if (text.indexOf(promoWords[j]) !== -1) { promo = true; break; }
        }
        if (!big && !promo) continue;
        if (big) {
          var z = parseInt(cs.zIndex, 10);
          if (isNaN(z)) z = 0;
          if (z < 90 && tag !== 'IFRAME' && tag !== 'VIDEO') continue;
        }
        el.classList.add(P + 'k');
      }
    }

    function pass() {
      stripTargets();
      killOverlays();
      placeholders();
      baits();
    }

    if (d.readyState === 'loading') {
      d.addEventListener('DOMContentLoaded', pass, { once: true });
    } else {
      pass();
    }
    w.addEventListener('load', pass, { once: true });

    var timer = null;
    try {
      var mo = new MutationObserver(function () {
        if (timer) return;
        timer = setTimeout(function () { timer = null; pass(); }, 400);
      });
      mo.observe(d.documentElement, { childList: true, subtree: true });
      setTimeout(function () { try { mo.disconnect(); } catch (e) {} }, 15000);
    } catch (e) {}

    d.addEventListener('click', function (ev) {
      var t = ev.target;
      var a = t && t.closest ? t.closest('a') : null;
      if (a && (a.getAttribute('target') || '').toLowerCase() === '_blank') {
        ev.preventDefault();
      }
    }, true);
  } catch (e) {}
})();
