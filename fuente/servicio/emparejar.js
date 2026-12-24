// Emparejar un teléfono: código largo (el del QR) o PIN de 6 cifras. Caducan juntos, sirven una vez y admiten 5 intentos.
const crypto = require('crypto');
const hash = (t) => crypto.createHash('sha256').update(String(t)).digest('hex');
const igual = (a, b) => crypto.timingSafeEqual(Buffer.from(hash(a)), Buffer.from(hash(b)));
const VIDA = 5 * 60000;
module.exports = class Emparejador {
  constructor(telefonos, guarda, ahora = Date.now) { this.lista = telefonos; this.guarda = guarda; this.ahora = ahora; this.abierto = null; }
  abre() {
    this.abierto = { codigo: crypto.randomBytes(12).toString('base64url'), pin: String(crypto.randomInt(0, 1e6)).padStart(6, '0'), caduca: this.ahora() + VIDA, intentos: 5 };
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
    this.abierto = null;
    const token = crypto.randomBytes(32).toString('base64url');
    this.lista.push({ id: crypto.randomBytes(6).toString('hex'), nombre: String(nombre || '').replace(/[^\p{L}\p{N} ._()-]/gu, '').trim().slice(0, 40) || 'Teléfono', hash: hash(token), alta: this.ahora(), visto: this.ahora() });
    while (this.lista.length > 10) this.lista.shift();
    this.guarda();
    return { token };
  }
  busca(token) {
    if (!token) return null;
    const h = hash(token), t = this.lista.find((x) => x.hash === h);
    if (t && this.ahora() - t.visto > 3600e3) { t.visto = this.ahora(); this.guarda(); }
    return t || null;
  }
  quita(id) { const i = this.lista.findIndex((x) => x.id === id); if (i >= 0) { this.lista.splice(i, 1); this.guarda(); } return i >= 0; }
  publica() { return this.lista.map(({ id, nombre, alta, visto }) => ({ id, nombre, alta, visto })); }
};
