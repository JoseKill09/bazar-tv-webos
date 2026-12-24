// Categorías inteligentes. Orden: tu corrección > lista revisada (categorias.json) > reglas seguras > repositorio > reglas > «otras».
const LISTA = ['herramientas', 'multimedia', 'streaming', 'juegos', 'servidor', 'lanzadores', 'personalizacion', 'sistema', 'otras'];
const ANTIGUAS = { __proto__: null, utilidades: 'herramientas', luces: 'personalizacion', salvapantallas: 'personalizacion' };
// Palabras completas, sin acentos, en inglés y español. Las de título o identificador pesan el triple.
const REGLAS = {
  juegos: 'game games juego juegos arcade puzzle chess ajedrez snake tetris doom quake solitaire solitario sudoku emulator emulador retroarch emulation pong racing platformer roguelike trivia minesweeper buscaminas tres raya laberinto maze flappy breakout pacman 2048',
  streaming: 'youtube twitch iptv streaming stream tv television channel channels canal canales vod live directo m3u stremio anime movies series peliculas vimeo tiktok kick radio podcast podcasts netflix prime disney spotify crunchyroll',
  multimedia: 'player reproductor video videos music musica audio media photo photos foto fotos gallery galeria image viewer visor karaoke subtitle subtitles codec vlc kodi dlna lyrics camera camara',
  servidor: 'jellyfin plex emby server servidor nas smb nfs ftp sftp webdav mqtt homeassistant domotica homebridge nextcloud immich sonarr radarr transmission torrent adguard pihole vpn tailscale wireguard zerotier docker sunshine moonlight ssh vnc remote remoto',
  lanzadores: 'launcher lanzador home dock dashboard inicio desktop escritorio homescreen',
  personalizacion: 'screensaver salvapantallas wallpaper fondo fondos theme themes tema temas ambilight amblight hyperion led leds splash clock reloj icons iconos cursor boot animation aurora',
  sistema: 'system sistema root rooted settings ajustes firmware service servicio daemon telemetry adblock dns network red hbchannel homebrew installer instalador developer devmode picture calibration calibracion hdmi cec keyboard teclado mando input button buttons remap autostart inputhook update updates',
  herramientas: 'tool tools utility utilities herramienta herramientas browser navegador calculator calculadora weather tiempo calendar calendario notes notas timer temporizador translator traductor speedtest monitor info test clipboard qr converter file files archivos manager gestor terminal'
};
const PALABRAS = new Map();
for (const [c, t] of Object.entries(REGLAS)) for (const p of t.split(' ')) PALABRAS.set(p, c);
const palabras = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
function puntua(ficha) {
  const n = {}, fuerte = new Set(palabras(ficha.titulo + ' ' + String(ficha.id).split('.').slice(1).join(' '))), flojo = new Set(palabras(ficha.resumen + ' ' + String(ficha.larga2 || '').slice(0, 600)));
  for (const p of fuerte) if (PALABRAS.has(p)) n[PALABRAS.get(p)] = (n[PALABRAS.get(p)] || 0) + 3;
  for (const p of flojo) if (PALABRAS.has(p) && !fuerte.has(p)) n[PALABRAS.get(p)] = (n[PALABRAS.get(p)] || 0) + 1;
  const l = Object.entries(n).sort((a, b) => b[1] - a[1]);
  if (!l.length || l[0][1] < 2 || (l[1] && l[1][1] === l[0][1])) return null; // poca señal o empate
  return { cat: l[0][0], puntos: l[0][1] };
}
const vale = (c) => LISTA.includes(c);
function clasifica(ficha, correccion, tabla) {
  if (vale(correccion)) return { cat: correccion, motivo: 'usuario' };
  const id = String(ficha.id);
  if (tabla && Object.prototype.hasOwnProperty.call(tabla, id) && vale(tabla[id])) return { cat: tabla[id], motivo: 'lista' };
  const repo = ANTIGUAS[ficha.cat] || ficha.cat, r = puntua(ficha);
  // «herramientas» es el cajón de sastre de muchos repositorios: una señal fuerte lo corrige
  if (vale(repo) && repo !== 'otras' && !(repo === 'herramientas' && r && r.puntos >= 4)) return { cat: repo, motivo: 'repositorio' };
  if (r) return { cat: r.cat, motivo: 'reglas' };
  return { cat: 'otras', motivo: 'sin datos' };
}
module.exports = { clasifica, puntua, LISTA };
