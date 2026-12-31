# Custom CSS

Panel > Settings > Public site > Theme > Custom CSS, owner only. At most 1 MiB, audited. modl serves it at `/v1/public/theme.css` (`text/css`, cached per content revision) and loads it only on the public pages, after the theme. It is not layered, so its rules win over the built-in styles and the theme without `!important`.

Turn off "Use custom CSS" to show the public pages without it. The text stays saved, so you can turn it back on later.

## Examples

Open "Examples" above the text box and click a picture to put its CSS there. Nothing changes for visitors until you save, and you can edit everything. If the box already has CSS, modl asks before replacing it.

| Example | Look |
|---|---|
| Split | server name, address, and search stay on the left, and the cards run down the right side |
| Tiles | a wide banner on top, and the cards as big square tiles |
| Plain list | a big server name, and the cards as simple lines without boxes |
| Minecraft | a pixel world for every public page: grass, dirt, and stone with ores, stone buttons, bookshelves for the knowledgebase, and articles as book pages. Light mode is day, and dark mode is night |

Split, Tiles, and Plain list change the homepage and keep the colors, font, and background of the Theme tab. Minecraft brings its own. Its pictures and fonts are inside the CSS, so nothing loads from another server. The pictures were drawn for modl, and nothing is taken from Minecraft. A saved example is your own copy, and updates don't change it.

## What it can do

| Goal | How |
|---|---|
| Style any public element | Select it by its `data-modl` attribute, the [styling hooks](Customizing-the-Public-Pages#styling-hooks). Class names and markup change between releases; hooks are renamed or removed only in a major release. |
| Style one page | Scope rules with the `page` element's `data-modl-page`, for example `[data-modl-page="appeal"] [data-modl="form-card"]`. |
| Style messages by sender | Use `data-modl-sender` (`player`, `staff`, or `system`) on every `message`. |
| Reuse the theme colors | Use the theme's variables, for example `hsl(var(--primary))`: `--primary`, `--primary-foreground`, `--accent`, `--background`, `--foreground`, `--card`, `--muted-foreground`, `--border`; plus `--radius` and `--font-sans`. |
| Use your own font | `@font-face` with a `data:` URL or an `https:` address, then set `font-family`. |
| Use images | `url()` with an `https:` address, an image on this server, or a `data:` URL. |
| Animate | `@keyframes` and transitions. For visitors who turn motion off, the pages finish every animation and transition at once, yours included. |

## Refused

Saving is refused when the CSS contains:

| Content (also when written with CSS escapes or split by comments) | Error code |
|---|---|
| `@import` | `CUSTOM_CSS_IMPORT` |
| `</style` | `CUSTOM_CSS_MARKUP` |
| `javascript:` or `vbscript:` URLs, `expression(`, `behavior:`, `-moz-binding` | `CUSTOM_CSS_SCRIPT` |
| NUL characters | `CUSTOM_CSS_INVALID_CHARACTER` |
| more than 1 MiB (UTF-8) | `CUSTOM_CSS_TOO_LARGE` |

These checks are a backstop; the Content Security Policy is the boundary, and custom CSS does not change it. Images in `url()` load from this server, the storage backend, `data:` URLs, and `https:` addresses. Fonts load from this server, `data:` URLs, and `https:` addresses (with `@font-face`, since `@import` is refused).

## Tips for pixel art and textures

- Draw textures as small SVGs embedded in `data:` URLs: they scale without blurring and need no extra request.
- Add `image-rendering: pixelated` to raster images and canvases so they stay sharp when scaled up.
- Size tiled backgrounds in whole multiples of the texture (`background-size: 64px 64px` for a 16 pixel texture shown at four times), so the edges line up.
- Keep text readable on busy textures with a solid or semi-transparent panel behind it, and check both the light and dark color schemes.

## Safe mode

Open a public page with `?nocss` at the end of its address (for example `https://panel.example.com/?nocss`) to see it without custom CSS until the tab is reloaded without it. The staff panel never loads custom CSS, so the editor always works.
