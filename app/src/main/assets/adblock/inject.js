(function () {
  try {
    var P = "__RAND__";
    var d = document;
    var w = window;

    var selectors = [
      'ins.adsbygoogle', '[id^="google_ads"]', '[id*="div-gpt-ad"]', '[class*="gpt-ad"]',
      '[class*="advert"]', '[id*="advert"]', '[class*="adsbygoogle"]', '[class*="ad-slot"]',
      '[class*="ad_slot"]', '[class*="ad-container"]', '[class*="adContainer"]', '[class*="ad-wrapper"]',
      '[id*="taboola"]', '[class*="taboola"]', '[id*="outbrain"]', '[class*="outbrain"]',
      '[class*="mgid"]', '[id*="mgid"]', '[class*="zergnet"]', '[class*="revcontent"]',
      '[class*="sponsored"]', '[class*="Sponsored"]', '[aria-label="Advertisement"]',
      '[data-ad]', '[data-ad-slot]', '[data-google-query-id]',
      'iframe[src*="doubleclick"]', 'iframe[src*="googlesyndication"]', 'iframe[src*="adservice"]',
      'iframe[src*="adsterra"]', 'iframe[src*="propeller"]', 'iframe[src*="popads"]',
      'iframe[src*="onclickads"]', 'iframe[src*="mgid"]'
    ];
    var css = selectors.join(',') + '{display:none !important;visibility:hidden !important;height:0 !important;min-height:0 !important;margin:0 !important;padding:0 !important;}';
    css += '.' + P + 'k{display:none !important;visibility:hidden !important;opacity:0 !important;pointer-events:none !important;height:0 !important;width:0 !important;}';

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

    var promoWords = ['معرفة المزيد', 'إعلان', 'اعلان', 'محتوى مدعوم', 'برعاية', 'Sponsored', 'Advertisement', 'اشترك الآن'];
    function killOverlays() {
      if (!d.body) return;
      var vw = w.innerWidth || 360;
      var vh = w.innerHeight || 640;
      var limit = vw * vh * 0.32;
      var nodes = d.body.querySelectorAll('div,aside,section,ins,iframe,video,object');
      var max = Math.min(nodes.length, 4000);
      for (var i = 0; i < max; i++) {
        var el = nodes[i];
        if (!el || el.classList.contains(P + 'k')) continue;
        var tag = el.tagName;
        if (tag === 'ARTICLE' || tag === 'MAIN') continue;
        var rect = el.getBoundingClientRect();
        var area = rect.width * rect.height;
        var big = area > limit;
        var text = '';
        if (!big) {
          if (tag !== 'DIV' && tag !== 'ASIDE' && tag !== 'SECTION') continue;
          text = (el.innerText || '').trim();
          if (text.length === 0 || text.length > 400) continue;
          var promo = false;
          for (var j = 0; j < promoWords.length; j++) {
            if (text.indexOf(promoWords[j]) !== -1) { promo = true; break; }
          }
          if (!promo) continue;
        }
        var cs = null;
        try { cs = w.getComputedStyle(el); } catch (e) { cs = null; }
        if (!cs) continue;
        var floating = cs.position === 'fixed' || cs.position === 'sticky';
        if (!floating) continue;
        var z = parseInt(cs.zIndex, 10);
        if (isNaN(z)) z = 0;
        if (big) {
          var prose = el.querySelector ? el.querySelector('p,h1,h2,article') : null;
          var body = (el.innerText || '').trim();
          if (prose && body.length > 600) continue;
          if (z < 90 && tag !== 'IFRAME' && tag !== 'VIDEO') continue;
        }
        el.classList.add(P + 'k');
      }
    }

    function pass() {
      stripTargets();
      killOverlays();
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
