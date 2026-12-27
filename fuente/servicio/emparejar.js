// Emparejar un teléfono: código largo (el del QR) o PIN de 6 cifras. Caducan juntos, sirven una vez y admiten 5 intentos.
const crypto = require('crypto');
const hash = (t) => crypto.createHash('sha256').update(String(t)).digest('hex');
const igual = (a, b) => crypto.timingSafeEqual(Buffer.from(hash(a)), Buffer.from(hash(b)));
const VIDA = 5 * 60000, MAX = 10, CADUCA = 90 * 864e5;
// base64url a mano: el codificado «base64url» de Buffer no existe en Node 12
const aleatorio = (n) => crypto.randomBytes(n).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
module.exports = class Emparejador {
  static aleatorio(n) { return aleatorio(n); }
  constructor(telefonos, guarda, ahora = Date.now) { this.lista = telefonos; this.guarda = guarda; this.ahora = ahora; this.abierto = null; }
  abre() {
    this.abierto = { codigo: aleatorio(12), pin: String(crypto.randomInt(0, 1e6)).padStart(6, '0'), caduca: this.ahora() + VIDA, intentos: 5 };
    return this.abierto;
  }
  cierra() { this.abierto = null; }
  vigente() { if (this.abierto && this.ahora() > this.abierto.caduca) this.abierto = null; return this.abierto; }
  vincula({ codigo, pin, nombre }) {
    const a = this.vigente();
    if (!a) return { error: 'El código ha caducado. Vuelve a «Conectar un teléfono» en la tele.' };
    const ok = typeof codigo === 'string' && codigo ? igual(codigo, a.codigo) : igual(String(pin || '').replace(/\D/g, ''), a.pin);
    if (!ok) {
      if (--a.intentos <= 0) { this.abierto = null; return { error: 'Demasiados intentos. Genera otro código en la tele.' }; }
      return { error: 'Código incorrecto. Intentos restantes: ' + a.intentos + '.' };
    }
    if (this.lista.length >= MAX) return { error: 'Ya hay ' + MAX + ' teléfonos conectados. Quita uno en Ajustes → Teléfono y vuelve a intentarlo.' }; // el código sigue vigente
    this.abierto = null;
    const token = aleatorio(32);
    this.lista.push({ id: crypto.randomBytes(6).toString('hex'), nombre: String(nombre || '').replace(/[^\p{L}\p{N} ._()-]/gu, '').trim().slice(0, 40) || 'Teléfono', hash: hash(token), alta: this.ahora(), visto: this.ahora() });
    this.guarda();
    return { token };
  }
  busca(token) {
    if (!token) return null;
    const h = hash(token), t = this.lista.find((x) => x.hash === h);
    if (t && this.ahora() - t.visto > CADUCA) { this.quita(t.id); return null; } // 90 días sin usarse: hay que volver a emparejar
    if (t && this.ahora() - t.visto > 3600e3) { t.visto = this.ahora(); this.guarda(); }
    return t || null;
  }
  // Prueba de que esta tele conoce el token de un teléfono, sin pedírselo ni enviarlo: la app comprueba el resultado antes de mandar el token.
  // t = primeros 16 de sha256('id:' + sha256(token)); la prueba es HMAC-SHA256 con clave sha256(token) (como texto) sobre 'bazar-tv\n' + r. No cuenta como uso.
  quien(r, t) {
    if (!/^[0-9a-f]{32}$/.test(r || '') || !/^[0-9a-f]{16}$/.test(t || '')) return null;
    let hallado = null;
    for (const x of this.lista) { const e = hash('id:' + x.hash).slice(0, 16); if (e.length === t.length && crypto.timingSafeEqual(Buffer.from(e), Buffer.from(t))) hallado = x; }
    return hallado ? crypto.createHmac('sha256', hallado.hash).update('bazar-tv\n' + r).digest('hex') : null;
  }
  quita(id) { const i = this.lista.findIndex((x) => x.id === id); if (i >= 0) { this.lista.splice(i, 1); this.guarda(); } return i >= 0; }
  publica() { return this.lista.map(({ id, nombre, alta, visto }) => ({ id, nombre, alta, visto })); }
};
