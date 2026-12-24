'use strict';
// Puntos de enganche para añadidos de una compilación propia; en la normal no hacen nada.
const Extra = { ambiente() {}, paneles: () => [], tapa: () => [0, 0] };
// Tamaño del texto: se aplica antes del primer pintado y se recuerda en la tele.
const Letra = {
  ESCALAS: [1, 1.12, 1.25],
  puesta: 0,
  pon(i, guarda) {
    this.puesta = this.ESCALAS[i] ? i : 0; document.documentElement.style.setProperty('--letra', this.ESCALAS[this.puesta]);
    document.documentElement.classList.toggle('letra-grande', this.puesta > 0);
    if (guarda) try { localStorage.setItem('bazar.letra', String(this.puesta)); } catch (e) { /* sin memoria: vale para esta sesión */ }
  }
};
try { Letra.pon(Number(localStorage.getItem('bazar.letra')) || 0); } catch (e) { /* tamaño normal */ }
