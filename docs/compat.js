// Compatibility checker: everything runs in the page, nothing is sent anywhere
(() => {
  const sec = document.getElementById('versions'); if (!sec) return;
  const t = (en, es) => `<span lang="en">${en}</span><span lang="es">${es}</span>`;
  const box = document.createElement('form'); box.className = 'compat'; box.noValidate = true;
  box.innerHTML = `<h3>${t('Check your TV', 'Comprueba tu tele')}</h3>
    <div class="fields">
      <div><label for="cv">${t('webOS version', 'Versión de webOS')}</label><input id="cv" autocomplete="off" maxlength="40" aria-describedby="cvh"><p id="cvh">${t('For example: 26, 23 or 8.3.0', 'Por ejemplo: 26, 23 u 8.3.0')}</p></div>
      <div><label for="cm">${t('TV model (if you don’t know the version)', 'Modelo de la tele (si no sabes la versión)')}</label><input id="cm" autocomplete="off" autocapitalize="characters" maxlength="40" aria-describedby="cmh"><p id="cmh">${t('The full code, as on the label on the back', 'El código completo, como en la etiqueta de detrás')}</p></div>
    </div>
    <button class="btn">${t('Check', 'Comprobar')}</button><div class="res" role="status"></div>`;
  sec.querySelector('h2').after(box);
  const res = box.querySelector('.res');
  const say = (kind, title, text) => { res.className = 'res ' + kind; res.innerHTML = `<strong>${title}</strong><p>${text}</p>`; };
  const where = t('Look in the TV’s settings, in the TV information section, for “webOS TV version”.', 'Mira en los ajustes de la tele, en el apartado de información del televisor, la «versión de webOS TV».');

  // Commercial name from what the TV shows: webOS 22 to 26 are 7 to 11 inside
  function version(s) {
    s = s.toLowerCase().replace(/webos|tv|version|versión|\s/g, '').replace(/^v/, '');
    if (/^\d\d\.\d\d\.\d\d/.test(s)) return 'firmware';
    const m = /^(\d{1,2})(?![\d])/.exec(s); if (!m) return null;
    const n = +m[1]; return n >= 7 && n <= 11 ? n + 15 : n >= 1 && n <= 6 || n >= 22 && n <= 40 ? n : null;
  }
  // Model year. The 6 in OLED is both 2016 and 2026
  const LET = { H: 2016, J: 2017, K: 2018, M: 2019, N: 2020, P: 2021, Q: 2022, R: 2023, T: 2024, A: 2025, B: 2026 };
  function year(s) {
    s = s.toUpperCase().replace(/[^A-Z0-9]/g, '').replace(/^LG/, ''); let m;
    if ((m = /^(?:OLED)?(?:\d\d)?(?:OLED)?[ABCEGMRTWZ]([1-9X])(?!\d)/.exec(s))) return { 6: 0, 7: 2017, 8: 2018, 9: 2019, X: 2020 }[m[1]] ?? 2020 + +m[1];
    if ((m = /(?:NANO|QNED)\d\d(.*)/.exec(s))) { const r = m[1], x = /^[ABT](?=[U\d])/.exec(r) || /^.?([MNPQR])/.exec(r); return x ? LET[x[1] || x[0]] : null; }
    if ((m = /^\d\d[US]([HJKMNPQRTAB])\d/.exec(s))) return LET[m[1]];
    return null;
  }
  const born = y => y >= 2022 ? String(y - 2000) : { 2021: '6', 2020: '5', 2019: '4', 2018: '4', 2017: '3', 2016: '3' }[y];

  box.onsubmit = e => {
    e.preventDefault();
    const a = box.querySelector('#cv').value.trim(), b = box.querySelector('#cm').value.trim();
    if (a) {
      const v = version(a);
      if (v === 'firmware') return say('meh', t('That looks like the software version', 'Eso parece la versión del software'), t('It is a different number from the webOS version. ', 'Es un número distinto de la versión de webOS. ') + where);
      if (!v) return say('meh', t('We don’t recognise that version', 'No reconocemos esa versión'), where);
      if (v === 26) return say('yes', t('Compatible: webOS 26', 'Compatible: webOS 26'), t('Bazar TV works on this version. We have tested it on an LG 43NANO81, not on every model.', 'Bazar TV funciona en esta versión. La hemos probado en una LG 43NANO81, no en todos los modelos.'));
      if (v > 26) return say('meh', t(`Not tested: webOS ${v}`, `Sin probar: webOS ${v}`), t('It is newer than the version we have tested.', 'Es más nueva que la versión que hemos probado.'));
      if (v >= 22) return say('no', t(`Not compatible at the moment: webOS ${v}`, `No compatible por ahora: webOS ${v}`), t('Bazar TV needs webOS 26. If your TV offers an update to webOS 26, it will meet that requirement once updated. Meanwhile, the <a href="install.html#android">Android app</a> in <strong>Phone only</strong> mode should work, although we have not confirmed it on this version yet.', 'Bazar TV necesita webOS 26. Si tu tele ofrece actualizarse a webOS 26, cumplirá ese requisito cuando la actualices. Mientras tanto, la <a href="install.html#android">app de Android</a> en modo <strong>Solo el móvil</strong> debería funcionar, aunque aún no lo hemos confirmado en esta versión.'));
      return say('no', t(`Not compatible: webOS ${v}`, `No compatible: webOS ${v}`), t('Bazar TV needs webOS 26.', 'Bazar TV necesita webOS 26.'));
    }
    if (!b) return say('meh', t('Type the version or the model', 'Escribe la versión o el modelo'), where);
    const y = year(b);
    if (y === 0) return say('meh', t('It could be from 2016 or 2026', 'Puede ser de 2016 o de 2026'), t('LG used the same code in both years. The 2026 ones come with webOS 26, which is compatible. ', 'LG usó el mismo código los dos años. Las de 2026 vienen con webOS 26, que es compatible. ') + where);
    if (!y) return say('meh', t('We can’t tell from that model', 'Con ese modelo no podemos saberlo'), t('Check that the code is complete, or use the webOS version. ', 'Comprueba que el código esté completo o usa la versión de webOS. ') + where);
    if (y === 2026) return say('yes', t('Probably compatible', 'Probablemente compatible'), t('It looks like a 2026 model, and those come with webOS 26. To be sure, check the version. ', 'Parece un modelo de 2026, y esos vienen con webOS 26. Para asegurarte, comprueba la versión. ') + where);
    say('meh', t('It depends on the version it has now', 'Depende de la versión que tenga ahora'), t(`It looks like a ${y} model, which came with webOS ${born(y)}. It is only compatible if it has since been updated to webOS 26. `, `Parece un modelo de ${y}, que salió con webOS ${born(y)}. Solo es compatible si después se ha actualizado a webOS 26. `) + where);
  };
})();
