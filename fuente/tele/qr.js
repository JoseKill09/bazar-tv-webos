'use strict';
// Generador de códigos QR propio: modo byte, corrección M, versiones 1 a 6 (hasta 106 bytes). Devuelve una matriz de booleanos.
const QR = (() => {
  const BLOQUES = [null, [1, 16, 10], [1, 28, 16], [1, 44, 26], [2, 32, 18], [2, 43, 24], [4, 27, 16]]; // [bloques, datos, corrección] por bloque
  const EXP = [], LOG = [];
  for (let i = 0, x = 1; i < 255; i++) { EXP[i] = x; LOG[x] = i; x <<= 1; if (x > 255) x ^= 0x11d; }
  const por = (a, b) => (a && b ? EXP[(LOG[a] + LOG[b]) % 255] : 0);
  function correccion(datos, n) {
    let gen = [1];
    for (let i = 0; i < n; i++) { const s = new Array(gen.length + 1).fill(0); gen.forEach((c, j) => { s[j] ^= c; s[j + 1] ^= por(c, EXP[i]); }); gen = s; }
    const resto = new Array(n).fill(0);
    for (const d of datos) { const f = d ^ resto.shift(); resto.push(0); for (let j = 0; j < n; j++) resto[j] ^= por(gen[j + 1], f); }
    return resto;
  }
  return function (texto) {
    const bytes = [...new TextEncoder().encode(texto)];
    const v = BLOQUES.findIndex((b) => b && b[0] * b[1] >= bytes.length + 2);
    if (v < 0) throw new Error('texto demasiado largo para el código');
    const [nb, nd, nc] = BLOQUES[v], bits = [];
    const mete = (n, l) => { for (let i = l - 1; i >= 0; i--) bits.push((n >> i) & 1); };
    mete(4, 4); mete(bytes.length, 8); bytes.forEach((b) => mete(b, 8)); mete(0, Math.min(4, nb * nd * 8 - bits.length));
    while (bits.length % 8) bits.push(0);
    const datos = []; for (let i = 0; i < bits.length; i += 8) datos.push(parseInt(bits.slice(i, i + 8).join(''), 2));
    for (let i = 0; datos.length < nb * nd; i++) datos.push(i % 2 ? 0x11 : 0xec);
    const bloques = Array.from({ length: nb }, (_, i) => datos.slice(i * nd, (i + 1) * nd)), ecc = bloques.map((b) => correccion(b, nc)), final = [];
    for (let i = 0; i < nd; i++) bloques.forEach((b) => final.push(b[i]));
    for (let i = 0; i < nc; i++) ecc.forEach((b) => final.push(b[i]));

    const n = 17 + 4 * v, m = Array.from({ length: n }, () => new Array(n).fill(null));
    const pon = (x, y, val) => { if (x >= 0 && y >= 0 && x < n && y < n) m[y][x] = val; };
    for (const [ox, oy] of [[0, 0], [n - 7, 0], [0, n - 7]]) for (let y = -1; y < 8; y++) for (let x = -1; x < 8; x++) {
      const d = Math.max(Math.abs(x - 3), Math.abs(y - 3)); pon(ox + x, oy + y, d !== 2 && d !== 4);
    }
    if (v > 1) { const c = 4 * v + 10; for (let y = -2; y <= 2; y++) for (let x = -2; x <= 2; x++) pon(c + x, c + y, Math.max(Math.abs(x), Math.abs(y)) !== 1); }
    for (let i = 8; i < n - 8; i++) { m[6][i] = i % 2 === 0; m[i][6] = i % 2 === 0; }
    // Información de formato (corrección M = 00, máscara 0)
    let f = 0; { const d = 0; let r = d; for (let i = 0; i < 10; i++) r = (r << 1) ^ ((r >> 9) * 0x537); f = ((d << 10) | r) ^ 0x5412; }
    const bit = (i) => ((f >> i) & 1) === 1;
    for (let i = 0; i <= 5; i++) pon(8, i, bit(i));
    pon(8, 7, bit(6)); pon(8, 8, bit(7)); pon(7, 8, bit(8));
    for (let i = 9; i < 15; i++) pon(14 - i, 8, bit(i));
    for (let i = 0; i < 8; i++) pon(n - 1 - i, 8, bit(i));
    for (let i = 8; i < 15; i++) pon(8, n - 15 + i, bit(i));
    pon(8, n - 8, true);
    // Datos en zigzag, con la máscara 0
    let k = 0, sube = true;
    for (let x = n - 1; x > 0; x -= 2) {
      if (x === 6) x--;
      for (let i = 0; i < n; i++) {
        const y = sube ? n - 1 - i : i;
        for (const c of [x, x - 1]) if (m[y][c] === null) { const b = k < final.length * 8 ? (final[k >> 3] >> (7 - (k & 7))) & 1 : 0; k++; m[y][c] = (b ^ ((c + y) % 2 === 0 ? 1 : 0)) === 1; }
      }
      sube = !sube;
    }
    return m;
  };
})();
if (typeof module !== 'undefined') module.exports = QR;
