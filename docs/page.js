// Language and copy buttons
const root = document.documentElement, langs = [...document.querySelectorAll('[data-lang]')];
const titles = { en: document.title, es: root.dataset.titleEs };
function setLang(l, save) {
  document.title = titles[l];
  root.lang = l; for (const b of langs) b.setAttribute('aria-pressed', String(b.dataset.lang === l));
  if (save) try { localStorage.setItem('lang', l); } catch (e) { /* not available */ }
}
const asked = new URLSearchParams(location.search).get('lang'); let first = asked; if (!first) try { first = localStorage.getItem('lang'); } catch (e) { /* not available */ }
setLang(first === 'es' || first === 'en' ? first : /^es/i.test(navigator.language) ? 'es' : 'en', !!asked);
for (const b of langs) b.onclick = () => setLang(b.dataset.lang, true);
for (const b of document.querySelectorAll('[data-copy]')) b.onclick = async () => {
  const c = b.previousElementSibling, own = c.querySelector(`[lang=${root.lang}]`), before = b.innerHTML;
  try { await navigator.clipboard.writeText((own || c).textContent.trim()); b.textContent = root.lang === 'es' ? 'Copiado' : 'Copied'; }
  catch (e) { getSelection().selectAllChildren(own || c); return; }
  b.disabled = true; setTimeout(() => { b.innerHTML = before; b.disabled = false; }, 1500);
};
