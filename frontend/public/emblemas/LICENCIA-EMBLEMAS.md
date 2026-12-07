# Emblemas de rango

## Origen

- Pack oficial "Ranked Emblems Latest" de Riot Games, publicado en el portal de desarrolladores
  (https://developer.riotgames.com/docs/lol, sección "Ranked Info" → "Icons and Emblems").
- Archivo: https://static.developer.riotgames.com/docs/lol/ranked-emblems-latest.zip
  (descargado el 2026-12-07, SHA-256 `055a79d26590f2016bc97bd09eea0459c7d29f3a68d850e9c33da006fdb8d72f`).
- Se usan los 10 `Rank=<Tier>.png` (1000 × 1000).

## Cambios

Solo técnicos, sin alterar el diseño: recorte al contenido, escalado a 128 × 128 y conversión a
WebP (calidad 0,9) sin metadatos. Nombres de archivo con la clave propia del tier (`oro.webp`…).
"Sin rango" usa el emblema de Hierro en gris por CSS (`filter`), no un archivo aparte.

## Términos

Los emblemas son propiedad de Riot Games. Se usan bajo la política "Legal Jibber Jabber"
(https://www.riotgames.com/en/legal): licencia limitada, revocable y no exclusiva para uso
comunitario y no comercial. GenLoL es gratuito.

- El sitio muestra el aviso legal de Riot (página Legal, sección "Riot Games"): GenLoL no está
  respaldado por Riot Games.
- No se usan logos ni marcas de Riot, ni se sugiere afiliación.
- Pendiente de confirmar: la política no menciona de forma expresa la redistribución de los
  archivos. Se sirven desde el propio sitio porque la CSP (`img-src 'self'`) no permite el host de
  Riot. Si Riot lo pide, se retiran.
