---
version: 1
slug: "esources-common-ui-custom-pages-helixcore-66481432"
primary_target: "src/main/resources/Common/UI/Custom/Pages/HelixCore"
related_targets: []
---

# HelixCore HUD and pages

Mode: operate. Real platform: Hytale `.ui` files drawn by the game client; the server sets texts and visibility.

## Direction contract

THESIS: the pixel-art kit of SupernaturalBloodlines, carried to Hytale. The owner replaced the earlier Card Table
pick with it on 2026-11-29 ("I liked how we've done in supernaturalbloodlines ... pixelarts like cobblemon UI").
It refuses flat vector panels: every frame, button, tab, slot and bar is a nine-slice sprite.

OWN-WORLD: three looks from the same sprites and layouts: Grimoire (leather cover, brass, parchment, wax; the
default), Blood Moon (dark cards, red), Tensura (blue window, teal). One texel is 3 UI pixels. Text colours are
picked per sprite by `tools/gen_ui.py` and fail the script under 4.5:1.

STORY: the player sees what is ready (a lit slot), what is done (a check), what is locked (a lock, with the reason
in words), and acts with the wax-red primary button on the card. No command is needed.

FIRST VIEWPORT: hub 1230 x 710 on the cover. Left rail 180 wide: six tabs, then Skill wheel, Accessories, Close.
The page: title 30 px, the one number 46 px right, bars in pills, one line for the answer to the last click, then
a scrolling grid of 284 x 160 cards, three to a row, each with its mark top left and its button bottom right.
HUD: bottom right, energy bars over six 84 px slots, each with a key badge and its name in a pill under it.

Signature move: a look is a folder. A content mod copies one, repaints the sprites and names it in `Theme`.
Motion: none; the server cannot animate, and a redraw is instant.

FORM: owner-pinned, seed: none (pinned) "I liked how we've done in supernaturalbloodlines, having a some taste and some pixelarts like cobblemon UI"

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
