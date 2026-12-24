// Doble mínimo de la biblioteca de la tele: las llamadas llegan por IPC desde el test.
module.exports = class { constructor() { this.m = {}; this.activityManager = { create: (n, f) => f({}) }; process.on('message', ({ n, metodo, app }) => this.m[metodo]({ payload: {}, ls2Message: { applicationID: () => app }, respond: (r) => process.send({ n, r }) })); } register(n, f) { this.m[n] = f; } };
