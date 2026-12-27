// Lo común a las tres páginas: preguntas animadas, color de la barra y, en presentación y compatibilidad, el toldo y las formas de uso.
// Sin este archivo todo el contenido se ve entero, de arriba abajo.
(() => {
  const $$ = (s, r = document) => [...r.querySelectorAll(s)];
  const ancla = () => { try { return decodeURIComponent(location.hash.slice(1)); } catch (e) { return ''; } };

  // Preguntas: se despliegan y se recogen con suavidad
  const quieto = matchMedia('(prefers-reduced-motion: reduce)');
  for (const d of $$('details')) {
    let fin = 0;
    d.firstElementChild.addEventListener('click', (e) => {
      e.preventDefault(); clearTimeout(fin);
      if (d.classList.contains('abierta')) { d.classList.remove('abierta'); fin = setTimeout(() => { fin = 0; d.open = false; }, quieto.matches ? 0 : 420); }
      else { fin = 0; d.open = true; void d.offsetHeight; d.classList.add('abierta'); }
    });
    d.addEventListener('toggle', () => { if (d.open && !fin) d.classList.add('abierta'); else if (!d.open) d.classList.remove('abierta'); }); // si la abre el navegador (buscar en la página)
  }

  // La barra de arriba, del color de la zona que tiene debajo
  const barra = document.querySelector('.barra'), verdes = $$('.puesto');
  const tinta = () => { const b = barra.offsetHeight; barra.classList.toggle('verde', verdes.some((z) => { const r = z.getBoundingClientRect(); return r.top <= b + 1 && r.bottom > b; })); };
  addEventListener('scroll', tinta, { passive: true }); addEventListener('resize', tinta); tinta();

  // El toldo como pestañas (la guía lleva las suyas en guia.js)
  const tiras = $$('.tiras[data-suelto] .tira');
  const panel = (x) => document.getElementById(x.getAttribute('aria-controls'));
  function abre(x) { for (const y of tiras) { const si = x === y; y.setAttribute('aria-selected', String(si)); y.tabIndex = si ? 0 : -1; panel(y).hidden = !si; } }
  tiras.forEach((x, i) => {
    x.addEventListener('click', (e) => { e.preventDefault(); abre(x); });
    x.addEventListener('keydown', (e) => {
      const n = tiras.length, a = { ArrowRight: (i + 1) % n, ArrowLeft: (i + n - 1) % n, Home: 0, End: n - 1, ' ': i }[e.key];
      if (a !== undefined) { e.preventDefault(); abre(tiras[a]); tiras[a].focus(); }
    });
  });
  document.addEventListener('tira', (e) => { const x = tiras.find((y) => y.id === e.detail); if (x) abre(x); });

  // Formas de uso: una a la vez, y su columna resaltada en la tabla
  const formas = $$('input[name=forma]');
  function forma(v) { for (const i of formas) { i.checked = i.value === v; document.getElementById(i.value).hidden = i.value !== v; } document.documentElement.dataset.forma = v; }
  for (const i of formas) i.onchange = () => forma(i.value);

  // Un enlace con # abre la pestaña que lo contiene
  function salta() {
    const id = ancla(), e = id && document.getElementById(id); if (!e) return;
    const x = tiras.find((y) => panel(y).contains(e)); if (x) abre(x);
    if (formas.some((i) => i.value === id)) forma(id);
    if (x || formas.length) e.scrollIntoView();
  }
  if (tiras.length) abre(tiras[0]); if (formas.length) forma(formas[0].value);
  if (tiras.length || formas.length) { addEventListener('hashchange', salta); salta(); }
})();
