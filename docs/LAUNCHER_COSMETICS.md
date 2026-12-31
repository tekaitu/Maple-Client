# Cosmetics, wardrobes and icons in the launcher

How the launcher shows the player and every kind of cosmetic since December 2026. It replaces what older documents say about
`SkinModel.tsx`, `src/core/bbmodel.ts` and the CSS 3D figure.

## Two wardrobes

| Page | What it changes | Who sees it |
| --- | --- | --- |
| Capes (`pages/Capes.tsx`) | the cape of the Minecraft account, through Mojang (`show_cape`) | everybody |
| Closet (`pages/Closet.tsx`) | the authenticated Maple catalog and owned inventory; equip changes go through the Maple website | players who use Maple |

Skins has its own page. The three share `WardrobeStage` (the player on the left) and `PickCard` (one thing to choose), and
nothing else. When a Maple cloak covers the Minecraft cape, the Capes page says so.

## From file to picture

1. `src-tauri/src/cosmetic_assets.rs` downloads the file, checks it against the website's SHA-256, keeps it on disk under that
   checksum (64 MB at most) and hands it over. An animated GIF becomes one PNG sheet with its frame times.
2. `src/cosmetics/assets.ts` turns it into an actor and keeps the last ones read.
3. `src/cosmetics/kinds.ts` decides where it goes. A model drawn on the player stays exactly where the artist put it. A model
   drawn around the origin is seated where its kind belongs. A hat goes down until the head touches its inside,
   and is sized by its crown, the part the head goes into, not by its brim. A hat made as a Minecraft item is worn the way its own
   file says (`display.head`), unless that is not on the head at all.
4. `webgl.ts` draws it on Windows and macOS. `rasterizer.ts` draws it on Linux, where loading the graphics driver into the
   window costs about 95 MB, and wherever there is no graphics card. Both take their shapes from `scene.ts`, and the tests
   compare what the second one draws.

`model.ts` also corrects two things artists leave in a file. A grey player that a cosmetic was fitted on is left out, and a
model saved as a Minecraft block or item, whose middle is at 8, 8, is moved to the player's middle.

One WebGL context serves every preview on the page. A preview draws only while it is on screen, and again only when a frame of
its animation changes.

## Kinds

`KINDS` in `kinds.ts` is the only list: cloaks, wings, hats, back items, nametags, pets and other. To add a kind, add it there.
The closet's categories, the camera and the place on the player all follow.

## What moves

The player never moves. Capes with frames play them, and pets play their idle animation (or their first) with keyframes,
easing and the usual Molang numbers. Other models stand still. A pet without an animation hovers, as it does in the game.

## Icons

`fabric-mod/tools/icons` holds Maple's drawings, `java tools/IconSheet.java` draws them for each size the launcher needs, and
`components/Icon.tsx` shows them. See `fabric-mod/tools/README.md`. The official leaf and the marks of other companies are
image files of their own.

## Known limits

- Maple-UI's model reader supports cube and mesh geometry for the existing Java quad stream. The Minecraft client still does not
  play Blockbench keyframe animations; cape sprite frames and procedural cape, wing and pet motion continue to work.
- The Website now preserves bounded Blockbench animation data in stored models. The Website viewer and current in-game renderer
  still show static model geometry; the launcher preview can play supported model keyframes.
- The game draws a model exactly as it was saved. Remove a grey player, and move a block or item model to 0, 0, before
  publishing it.
- Mesh decoding has fixture coverage in Maple-UI. It has not been verified in a live Minecraft session with a rebuilt native
  library or a Website-connected catalog.
