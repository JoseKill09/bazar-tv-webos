// Language and tabs
const root = document.documentElement, langs = [...document.querySelectorAll('[data-lang]')];
const titles = { en: document.title, es: 'Bazar TV: tienda de apps webOS para teles LG, sin root' };
function setLang(l, save) {
  document.title = titles[l];
  root.lang = l; for (const b of langs) b.setAttribute('aria-pressed', String(b.dataset.lang === l));
  if (save) try { localStorage.setItem('lang', l); } catch (e) { /* not available */ }
}
let first = new URLSearchParams(location.search).get('lang'); if (!first) try { first = localStorage.getItem('lang'); } catch (e) { /* not available */ }
setLang(first === 'es' || first === 'en' ? first : /^es/i.test(navigator.language) ? 'es' : 'en');
for (const b of langs) b.onclick = () => setLang(b.dataset.lang, true);
const tabs = [...document.querySelectorAll('[role=tab]')];
const pick = (t) => { for (const x of tabs) { const on = x === t; x.setAttribute('aria-selected', String(on)); x.tabIndex = on ? 0 : -1; document.getElementById(x.getAttribute('aria-controls')).hidden = !on; } };
for (const t of tabs) { t.onclick = () => pick(t); t.onkeydown = (e) => { const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (d) { const n = tabs[(tabs.indexOf(t) + d + tabs.length) % tabs.length]; pick(n); n.focus(); } }; }
pick(tabs[/android/i.test(navigator.userAgent) ? 0 : 1]);
