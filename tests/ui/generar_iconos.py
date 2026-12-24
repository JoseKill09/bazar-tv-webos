"""Genera los PNG de la app a partir del logo SVG de base.js."""
import shutil
from playwright.sync_api import sync_playwright
T = "/bazar/fuente/tele/"
shutil.copytree(T, "/tmp/tele"); shutil.copy("/bazar/fuente/comun/Exo2.ttf", "/tmp/tele")
with sync_playwright() as p:
    n = p.chromium.launch(); g = n.new_context(bypass_csp=True).new_page()
    def pon(an, al, html, f):
        g.set_viewport_size(dict(width=an, height=al)); g.goto(f"file:///tmp/tele/index.html")
        g.evaluate("""async ([h]) => { const l = logo().outerHTML; document.head.querySelectorAll('meta').forEach(m=>m.remove()); document.body.innerHTML = h.replace('LOGO', l); document.body.style.cssText='margin:0;overflow:hidden;background:transparent'; await document.fonts.ready; }""", [html])
        g.wait_for_timeout(300); g.screenshot(path=T + f, omit_background=True)
    for t in (80, 130):
        pon(t, t, f'<div style="width:{t}px;height:{t}px;border-radius:{t//5}px;background:radial-gradient(circle at 30% 15%,#1c3a34,#0b1220 70%);display:grid;place-items:center"><style>.logo{{width:{t*.8}px!important;height:{t*.8}px!important}}</style>LOGO</div>', f"icono-{t}.png")
    pon(1920, 1080, '<style>.logo{width:260px!important;height:260px!important}</style><div style="width:1920px;height:1080px;background:radial-gradient(circle at 50% 42%,#12261f,#05070d 55%);display:flex;flex-direction:column;gap:28px;align-items:center;justify-content:center">LOGO<b style="font-size:84px;letter-spacing:2px;color:#eef2f8">Bazar TV</b></div>', "splash.png")
    n.close()
