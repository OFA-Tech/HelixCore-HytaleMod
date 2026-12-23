# HelixCore UI design

The pages and HUD are pixel art in three looks. A server picks one look with `HelixCoreApi.theme(...)` or
`/hx-theme`; every page and HUD follows it.

- **Design file**: https://www.figma.com/design/dK6Vpc6MK2zYmEl6dC2uyD ("HelixCore - UI"). Eight screens in each
  look, built from shared components and one colour collection with a mode for each look.
- **Game layouts**: `src/main/resources/Common/UI/Custom/Pages/HelixCore/<Look>/`. They are written by
  `tools/gen_ui.py`; change the layouts there and run it, never edit the `.ui` files by hand.
- **Sprites**: the nine-slice panels, buttons, slots and icons come from the SupernaturalBloodlines kit (MIT, our
  own). One sprite texel is 3 UI pixels.

The Figma file is ahead of the game in places: it is where a layout is tried before it is ported.

## The three looks

| Look | Folder | Feel | Cover | Panel | Accent |
|---|---|---|---|---|---|
| Grimoire (default) | `Grimoire` | An old book: oxblood leather, parchment pages, gold trim | `#4A1717` | `#E9DDB8` | `#7A1218` |
| Blood Moon | `BloodMoon` | Night cinema: near-black wine, ember red, moon gold | `#19060C` | `#1D0B13` | `#FFD36B` |
| Tensura | `Tensura` | A status window: deep navy glass, cyan light | `#0D2035` | `#12293F` | `#3FD0D6` |

## Rules

- **Layers**: the *cover* is the page's outer frame, *panels* sit on it and hold reading text, *insets* are wells
  inside a panel. Text colours are picked for the layer they sit on (`@OnCover`, `@Ink`, `@InkInset`), and
  `gen_ui.py` refuses to write a look whose text falls under 4.5:1 against its layer.
- **Type**: in the game the font is Hytale's own. Titles are 22 bold, body 14 to 16, small labels 13. In Figma,
  Jersey 10 stands in for titles and numerals and Pixelify Sans for everything else.
- **One primary action a page**: the filled button (`@PrimaryStyle`) is the thing the page is for, such as Buy,
  Strike or Become. Everything else is the plain button.
- **State before kind**: a card or cell shows done, locked or live first, and what kind of thing it is second.
- **Nothing permanent in one click**: a race, a forked node and a danger button each ask once more.
- **No motion the server cannot send cheaply**: pages redraw on a click; only the drill redraws on a timer.

## Screens

Character hub, skill wheel, skill tree, training drill (timing and key sequence), race picker, accessories, and
the in-play HUD (ability slots, energy bars, the combo bar, notices).
