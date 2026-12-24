# Contributing

Bug reports from other TV models are the most useful contribution: tell us the model, the webOS version
(**Settings → Your TV** shows it) and what happened.

For code changes:

- Keep it dependency-free: plain HTML, CSS and JavaScript for the app, Node.js built-ins for the service.
- Remember how slow TV hardware is: avoid blur, large shadows and gradients.
- User-facing text is written in Spanish inside `tr('…')`, with its English, Italian and French translations in
  `fuente/comun/idiomas.js`.
- Run `python3 tests/servicio/ejecutar.py` and `tests/ui/lanzar.sh prueba_ui.py` before opening a pull request.
- Do not use real movie, series or game titles in tests or screenshots.

By contributing you agree that your work is published under the GPL-3.0.
