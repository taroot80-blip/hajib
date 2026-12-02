/* حاجب — منطق الواجهة. H = جسر أندرويد (وفي المتصفح نسخة تجريبية). */
(function () {
  'use strict';
  var $ = function (s) { return document.querySelector(s); };
  var H = window.H || mock();
  var st = {}, apps = null, busy = false;

  function buzz(ms) { try { H.buzz(ms || 10); } catch (e) {} }
  function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return '&#' + c.charCodeAt(0) + ';'; }); }
  function fmt(n) { return Number(n || 0).toLocaleString('en-US'); }

  /* العدّاد الدوّار */
  function odo(el, n) {
    var s = fmt(n);
    if (el.dataset.v === s) return;
    el.dataset.v = s;
    var cols = el.querySelectorAll('.d');
    if (cols.length !== s.length) {
      el.innerHTML = s.split('').map(function (ch) {
        if (!/\d/.test(ch)) return '<span class="d">' + ch + '</span>';
        var h = '';
        for (var i = 0; i < 10; i++) h += '<span>' + i + '</span>';
        return '<span class="d"><span class="col">' + h + '</span></span>';
      }).join('');
      cols = el.querySelectorAll('.d');
    }
    s.split('').forEach(function (ch, i) {
      var c = cols[i].querySelector('.col');
      if (c) c.style.transform = 'translateY(' + (-44 * +ch) + 'px)';
    });
  }

  function render() {
    try { st = JSON.parse(H.state()); } catch (e) { return; }
    var p = $('#power'), on = !!st.on;
    if (!busy) {
      p.classList.toggle('on', on);
      p.setAttribute('aria-pressed', on);
      var t = on ? 'الحماية تعمل' : 'الحماية متوقفة';
      if ($('#status').textContent !== t) {
        $('#status').textContent = t;
        $('#status').classList.remove('flip'); void $('#status').offsetWidth; $('#status').classList.add('flip');
      }
      $('#hint').textContent = on ? 'الإعلانات تُحجب الآن في كل التطبيقات' : 'اضغط الدرع لبدء الحجب';
      $('#pill').textContent = on ? 'يعمل' : 'متوقف';
      $('#pill').classList.toggle('on', on);
    }
    $('#pdns').hidden = st.pdns !== 'hostname';
    odo($('#today'), st.today);
    odo($('#total'), st.total);
    var up = st.updated ? 'حُدّثت ' + new Date(st.updated).toLocaleDateString('ar-KW') : 'المرفقة مع التطبيق';
    $('#lists').textContent = st.count ? fmt(st.count) + ' نطاق · ' + up : 'تُحمَّل عند أول تشغيل';
    renderRecent();
    renderChips();
  }

  function renderRecent() {
    var ul = $('#recent'), r = st.recent || [], key = r.join(',');
    if (ul.dataset.k === key) return;
    ul.dataset.k = key;
    if (!r.length) { ul.innerHTML = '<li class="empty">لا شيء بعد — شغّل الحماية وتصفّح</li>'; return; }
    var allow = st.allow || [];
    ul.innerHTML = r.slice(0, 15).map(function (d, i) {
      var ok = allow.indexOf(d) >= 0;
      return '<li style="--n:' + i + '"><span class="dom">' + esc(d) + '</span>' +
        '<button class="allow' + (ok ? ' ok' : '') + '" data-d="' + esc(d) + '"><span><i>اسمح</i><i>سُمح ✓</i></span></button></li>';
    }).join('');
  }

  function renderChips() {
    var a = st.allow || [], box = $('#chips'), key = a.join(',');
    if (box.dataset.k === key) return;
    box.dataset.k = key;
    box.innerHTML = a.length ? a.map(function (d) {
      return '<span class="chip">' + esc(d) + '<button data-d="' + esc(d) + '" aria-label="إلغاء السماح"><svg viewBox="0 0 24 24"><path d="M6 6l12 12M18 6L6 18"/></svg></button></span>';
    }).join('') : '<span class="sub">لا توجد — اسمح لنطاق من «آخر المحجوب»</span>';
  }

  function renderApps() {
    var q = $('#q').value.trim().toLowerCase(), ul = $('#apps');
    if (!apps) return;
    var l = apps.filter(function (a) { return !q || a.n.toLowerCase().indexOf(q) >= 0; });
    l.sort(function (x, y) { return (y.s - x.s); });
    ul.innerHTML = l.length ? l.map(function (a, i) {
      return '<li style="--n:' + Math.min(i, 12) + '"><img loading="lazy" src="https://icon.hajib/' + esc(a.p) + '" alt="">' +
        '<span class="nm">' + esc(a.n) + '</span><button class="sw' + (a.s ? ' on' : '') + '" role="switch" aria-checked="' + a.s +
        '" data-p="' + esc(a.p) + '" aria-label="' + esc(a.n) + '"></button></li>';
    }).join('') : '<li class="empty">لا نتائج</li>';
  }

  /* الأحداث */
  $('#power').addEventListener('click', function () {
    if (busy) return;
    var want = !st.on;
    buzz(want ? 25 : 12);
    var p = $('#power');
    p.classList.toggle('on', want);
    if (want) { busy = true; p.classList.add('busy'); setTimeout(function () { busy = false; p.classList.remove('busy'); render(); }, 2500); }
    H.toggle(want);
    if (!want) setTimeout(render, 250);
  });
  window.onVpn = function (ok) {
    busy = false; $('#power').classList.remove('busy');
    if (!ok) $('#hint').textContent = 'يلزم قبول طلب الاتصال ليعمل الحجب';
    setTimeout(render, 400);
  };

  $('#dl').addEventListener('click', function () {
    var b = $('#dl');
    if (b.classList.contains('run')) return;
    buzz(); b.className = 'dl run'; H.update();
  });
  window.onUpdate = function (n) {
    var b = $('#dl');
    if (n > 0) { b.className = 'dl done'; buzz(20); render(); setTimeout(function () { b.className = 'dl'; }, 1800); }
    else { b.className = 'dl fail'; $('#lists').textContent = 'تعذّر التحديث — تحقق من الإنترنت'; setTimeout(function () { b.className = 'dl'; }, 500); }
  };

  $('#recent').addEventListener('click', function (e) {
    var b = e.target.closest('.allow'); if (!b) return;
    var on = !b.classList.contains('ok');
    b.classList.toggle('ok', on); buzz();
    H.allow(b.dataset.d, on);
    setTimeout(render, 450);
  });
  $('#chips').addEventListener('click', function (e) {
    var b = e.target.closest('button'); if (!b) return;
    buzz(); b.parentNode.classList.add('out');
    H.allow(b.dataset.d, false);
    setTimeout(render, 260);
  });
  $('#apps').addEventListener('click', function (e) {
    var b = e.target.closest('.sw'); if (!b) return;
    var on = !b.classList.contains('on');
    b.classList.toggle('on', on); b.setAttribute('aria-checked', on); buzz();
    apps.forEach(function (a) { if (a.p === b.dataset.p) a.s = on; });
    H.skip(b.dataset.p, on);
  });
  $('#q').addEventListener('input', renderApps);
  $('#pdnsGo').addEventListener('click', function () { H.dnsSettings(); });

  function show(v) {
    document.querySelectorAll('.view').forEach(function (s) { s.classList.toggle('on', s.id === v); });
    document.querySelectorAll('.tab').forEach(function (t) { t.classList.toggle('on', t.dataset.v === v); });
    window.scrollTo(0, 0);
    if (v === 'ex' && !apps) setTimeout(function () { apps = JSON.parse(H.apps()); renderApps(); }, 30);
  }
  document.querySelectorAll('.tab').forEach(function (t) {
    t.addEventListener('click', function () { buzz(8); show(t.dataset.v); });
  });
  window.back = function () { if ($('#home').classList.contains('on')) return false; show('home'); return true; };
  window.refresh = render;

  render();
  setInterval(function () { if (!document.hidden) render(); }, 1500);

  /* نسخة تجريبية للمتصفح */
  function mock() {
    var s = { on: false, today: 0, total: 1840, count: 128734, updated: 0, recent: [], allow: ['example-cdn.com'], pdns: 'off' };
    var ad = ['googleads.g.doubleclick.net', 'graph.facebook.com', 'ads.unity3d.com', 'app-measurement.com', 'adservice.google.com', 'an.facebook.com'];
    setInterval(function () {
      if (!s.on) return;
      s.today++; s.total++;
      var d = ad[Math.floor(Math.random() * ad.length)];
      s.recent = [d].concat(s.recent.filter(function (x) { return x !== d; })).slice(0, 20);
    }, 1200);
    return {
      state: function () { return JSON.stringify(s); },
      toggle: function (on) { setTimeout(function () { s.on = on; if (on) window.onVpn(true); }, 600); },
      apps: function () { return JSON.stringify([{ p: 'a', n: 'البنك الوطني', s: true }, { p: 'b', n: 'Chrome', s: false }, { p: 'c', n: 'واتساب', s: false }]); },
      skip: function () {}, buzz: function () {}, dnsSettings: function () {},
      allow: function (d, on) { s.allow = s.allow.filter(function (x) { return x !== d; }); if (on) s.allow.push(d); },
      update: function () { setTimeout(function () { s.updated = Date.now(); window.onUpdate(131020); s.count = 131020; }, 1500); }
    };
  }
})();
