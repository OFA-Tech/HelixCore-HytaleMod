# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

Note: the real platform is a game. Screens are Hytale `.ui` files drawn by the game client, sent and updated by
the server. "web" is recorded only because the schema has no game value; nothing here is HTML.

## Users

- **Players** on a Hytale server, usually in the middle of play: fighting, moving, in a group. They read the HUD
  at a glance while doing something else, and open pages between fights.
- **Content mod authors and pack writers**, who build a vampire mod, a hero pack or a Solo Leveling style
  "System" on HelixCore and need its screens to carry their theme without writing UI.
- **Server owners**, who install it and expect it to sit well next to the game's own UI and ControlCore.

## Product Purpose

HelixCore is a framework that gives players and NPCs powers: abilities, combos, races with genetics, forms,
levels, classes, quests, groups, summons and items with powers. It ships no content. Its screens are how a player
sees and uses whatever a content mod registered. Success: a player can use abilities and understand their
character without typing commands, on any content built on HelixCore.

## Positioning

One powers system that many different content mods share. The same HUD and pages must serve a vampire, a
superhero and a hunter with a levelling "System", so the screens are driven entirely by what is registered.

## Operating Context

- Combat HUD: six ability slots, cooldowns, energies, always on screen during play.
- Pages opened by a key or command: skill wheel, race picker, accessories; levels, classes, skill trees, quests,
  shop, summons and groups are chat commands today and need pages.
- Keys are bound through ControlCore; HUD elements can be hidden through it.

## Capabilities and Constraints

- The server only sees key presses, never releases or holds. No hover-driven logic on the server.
- A server cannot send new images to a client mid-session: every texture ships in the mod's asset pack.
- Pages are built from documents appended at runtime; values are set by id; lists are appended row by row.
- Text is the game's fonts. Translation keys may hold only letters, digits and dots.
- Nothing has been played yet: UI element behaviour (item grids, drag events) is unverified in game.

## Brand Commitments

- Name: HelixCore (the double helix: genetics is the root of the system).
- HelixCore has its own visual identity, and it is **themeable**: a content mod can recolour it (decided by the
  owner, 2026-11-29).
- Review of drafts happens in Figma (decided by the owner, 2026-11-29).

## Evidence on Hand

- Existing layouts: `src/main/resources/Common/UI/Custom/Pages/HelixCore/*.ui`.
- No content ships with HelixCore, and the demo mod was removed on 2026-11-29 at the owner's request: content
  will be a separate mod once the framework is ready. Mock-ups use made-up sample data and say so.
- No screenshots of HelixCore in game exist. Do not present mock-ups as screenshots.

## Product Principles

1. The HUD is read in a glance, mid-fight. Anything that needs reading belongs on a page.
2. Content decides, not HelixCore: every label, icon and colour of a power comes from what was registered.
3. One system, many themes: structure is fixed, colour and ornament belong to the content mod.
4. A page replaces a command, never adds a step to it.
5. Honest about state: a cooldown, a missing energy or a locked option is shown, not hidden.
