# In-game feature tracker

Living document. Update it in the same change that changes a feature. Last update: 2026-12-28.

It lists what Maple has in game, what Lunar Client and OneClient offer, how far each Maple feature was checked, and what comes next. How the UI is built is in [the architecture document](architecture/maple-architecture-consolidation.md).

## How to read it

| Status | Meaning |
| --- | --- |
| Done | Every visible control works and settings persist |
| Partial | Usable, with the listed gap |
| Missing | Not in Maple. If the mod list shows it, it is marked as planned there |
| On hold | Code exists but the feature is switched off |

| Check | Meaning |
| --- | --- |
| C | Compiled only |
| U | Unit tested |
| G | Driven by an automated GameTest inside Minecraft |
| R | Used in the real client, by script, with the result inspected |

No check here was made on Windows, macOS, a real graphics card or a multiplayer server.

## Sources and limits

- Lunar Client: [mod list by BisectHosting](https://www.bisecthosting.com/blog/lunar-client-mods-list), [community list of alternatives](https://alternatives.microcontrollers.dev/latest/lunar/), and the "getting started", "best HUD setup" and "top 10 underrated" articles on lunarclient.com.
- OneClient: [polyfrost.org/projects/oneclient](https://polyfrost.org/projects/oneclient) and our [Polyfrost study](polyfrost-ui-study/README.md).
- Neither client was run for this comparison. Statements about them come from public pages and may be out of date; animations and small interactions were not observed. No code, assets or layouts were taken from either.

## HUD

| Feature | Lunar | OneClient | Maple 1.21.11 | Maple 1.8.9 |
| --- | --- | --- | --- | --- |
| HUD editor: drag, snap, resize, nudge, lock, add, remove, search, reset, settings | Yes | Yes | Done (G) | Done (R) |
| Ready-made layouts (Default, Minimal, PvP, Exploration) with one undo | Not confirmed | Not confirmed | Done (U) | Done (U, R) |
| Widget positions follow the nearest screen corner | Yes | Yes | Done (U) | Done (U, R) |
| FPS, ping, CPS, coordinates, keystrokes, armour, potion effects | Yes | Yes | Done (U, G) | Done (R) |
| Direction, clock, playtime, day, speed | Yes | Partly | Done (U; in a world C) | Done (U, R) |
| Combo counter, reach display | Yes | Partly | Done (U; attack hook C) | Done (U, R against a zombie) |
| Server address, resource pack, memory | Yes | Partly | Done (U; in a world C) | Done (U; server address C) |
| Friends list | Yes | No | On hold | Missing |
| Saturation, item counter | Yes | Partly | Done (U; in a world C) | Done (U, R) |
| Scoreboard: move, resize, hide the numbers, the title or all of it | Yes | Mostly | Done (U, R) | Done (U, R) |
| Boss bar: move, resize, recolour, percentage, hide | Yes | Partly | Done (U, R) | Done (U, R; own colour and hiding U) |
| Stopwatch with start, pause and reset keys | Yes | Partly | Done (U; in a world C) | Done (U, R) |
| Cooldowns | Yes | Partly | Done (U; times checked against the game's cooldowns, not seen in a world) | Ender pearls only (U, R): the time is set by the player |
| TNT countdown | Yes | Partly | Done (U, R) | Done (U, R) |
| Team view | Yes | Partly | Set aside, see below | Set aside, see below |
| Linked widgets, "apply to all" | Yes | Partly | Done (U, G); not in the old Java editor | Done (U, R) |

The Scoreboard widget shows only what the game was stopped from drawing, so the sidebar never appears twice or gets lost when the hook cannot attach. While the widget is off, the game's own sidebar is untouched. Behind F3 the game draws it. The Boss Bar widget works the same way.

Minecraft 1.8.9 has no item cooldowns, so there the Cooldowns widget counts from the player's own ender pearl throw. A throw while it runs does not restart it, because a server with a cooldown refuses that one. It can't know when a server ends a cooldown early.

Widgets show their examples only in Maple's own screens. Behind the chat, the inventory or the death screen they show the real game.

Widgets are linked in the editor to whatever they were placed beside, up to 6 units away. They then move, stay on the screen and lock as one, until one is unlinked, removed or put back to its default place; a layout parts them all. Links are saved with the profile. "Apply to all" copies background, border, corners, text colours and shadow, and leaves sizes, formats and places alone. It can be undone until another option is changed or the editor is closed.

Known HUD limits:

- Linked widgets make room when one of them grows, away from the side of the screen they belong to, and return when it shrinks (U, G, R). Links made before this are left alone until they are made or moved again.
- Dragging the corner of a widget keeps its shape, as the "Size" option does. The outline used to follow the mouse to sizes the widget could not have.
- The Reach, Combo and damage widgets count a stab with a 1.21.11 spear (U; hook G, not yet used in a world). The game only tells the server that you stabbed, so Maple asks the game's own search what the spear went through. The charge with a held spear is not counted, because only the server knows whom it hits.
- Widgets make room for the scoreboard, boss bars, effects, action bar and hotbar, and hide behind the player list and the open chat, without changing the layout (U, R on both versions). See [GAME_AND_SERVER_HUD.md](fabric-ui/GAME_AND_SERVER_HUD.md).
- Every widget has its own default place, and one that is switched on in the menu, with its key or in the editor moves below whatever is already there (U). Widgets with a changing size, such as several boss bars at once, can still grow into another one.
- In 1.21.11, blurred panels end in the same rounded corners as the panel itself (U, G, inspected at interface scales 2 and 3).
- A widget that was removed leaves its place free. It used to take clicks and show an outline there, and the small toolbar then stayed away or beside another widget (U, R).

## Gameplay and visual mods

| Feature | Lunar | OneClient | Maple 1.21.11 | Maple 1.8.9 |
| --- | --- | --- | --- | --- |
| Zoom, toggle sprint and sneak, crosshair, hitboxes, low fire | Yes | Yes | Done (from earlier work, not rechecked here) | Done (U, R) |
| Hit colour, armour included | Yes | Yes | Done; the intensity slider worked backwards and is fixed (U; in a world C) | Done (U, R) |
| Your own nametag in third person, once also where the server draws names itself | Yes | Yes | Done (U, R) | Done (U, R) |
| The leaf in the colour of the role | Yes | Partly | Done (U, R with test roles) | Done (U, R with test roles) |
| Maple leaf beside players who use Maple right now, on any server, with a privacy switch | Own badge | Own badge | @@ | Done (U, R with two games on two local servers and test identities; never with official accounts) |
| Raw mouse input | Yes | Yes | Done (from earlier work, not rechecked here) | Windows only (U; R with a simulated mouse, not yet tried on Windows) |
| Fullbright, time and weather | Yes | Mostly | Done (U, R) | Done (U, R) |
| Free look (Perspective) | Yes | Yes | Done (U, R) | Done (U, R) |
| Chat tools: message times, click to copy, longer history | Yes | Mostly | Done (U, R) | Done (U, R; long history C) |
| Chat: hidden words, stacked repeats | Yes | Mostly | Done (U; checked in the running client's chat, not in a world) | Done (U, R) |
| Particles: more or fewer on hits, on every hit, and none for blocks, explosions or own effects | Yes | Mostly | Done (U; attached in the real client and hiding G, not seen in a world) | Done (U, R; only creative breaking tried for block pieces) |
| Damage indicator: how much each own melee hit took, floating beside the target | Yes | Mostly | Done (U; without a world G, not seen in a world) | Done (U, R) |
| Motion blur with adjustable strength | Yes | Mostly | Done (U; mixing the right colours G, not seen in a world) | Done (U, R) |
| Item physics: dropped items lie on the ground and tumble while falling | Yes | Mostly | Done (U; where lying items end up G, not seen in a world) | Done (U, R) |
| Classic PvP look: steady held item, swing while blocking, sword blocks instead of the shield | Yes | Mostly | Done (U, R) | Done (U, R): steady item and swing; the version has no shields |
| 3D skins: the outer layer stands out, with adjustable depth and distance | Yes | Mostly | Done (U; players drawn by the real client G, not seen in a world; own arm only attached) | Done (U, R) |
| Block outline: colour, opacity, width, filled sides, or hidden | Yes | Yes | Done (U; drawn through the real client's own method, not seen in a world) | Done (U, R) |
| Fog: thinned or removed in the distance, and in the Nether if asked | Yes | Mostly | Done (U, R) | Done (U, R) |
| Hurt camera: weaker or no shake | Yes | Yes | Done (U, R) | Done (U, R) |
| Field of view: steady while sprinting, drawing a bow or diving | Yes | Mostly | The game's own "FOV Effects" option | Done (U, R) |
| Titles: smaller, fitted to the screen, or hidden | Yes | Mostly | Done (U, G; not seen in a world) | Done (U, R) |
| Tab list: ping as a number, server text hidden | Yes | Mostly | Done (U; the ping G, the hidden text only attached) | Done (U; the ping R, the hidden text only attached) |
| Enchantment glint: colour, or hidden | Yes | Mostly | Done (U, G for items; worn armour takes the same path but was not seen) | Done (U, R; hiding C) |
| Colour saturation of the world | Yes | Mostly | Done (U, G; not seen in a world) | Done (U, R) |
| Shiny potions: shine, and their colour behind them in slots | Yes | Not confirmed | Done (U, G) | Done (U, R; taking the shine away C) |
| 2D items: dropped items face the player | Yes | Not confirmed | Done (G; not seen in a world) | Done (R) |
| Snaplook: see your character while a key is held | Yes | Not confirmed | Done (U; in a world C) | Done (U, R) |
| Scrollable tooltips | Yes | Mostly | Done (U, G) | Done (U, R) |
| Chunk borders | Yes | Mostly | The game's own F3 + G | Done (U, R) |
| Menu blur | Yes | Mostly | The game's own "Menu Background Blur" option | Done (U, R) |
| Block information: name, picture, id and position | Yes | Partly | Done (U; in a world C) | Done (U, R) |
| Auto text: five saved messages or commands on keys | Yes | Partly | Done (U; keys G, sending C) | Done (U, R) |
| Nick hider: chat, tab list, sidebar, name tag, Maple's menus | Yes | Partly | Done (U; chat, tab list and menus G; the sidebar only attached, the name tag C) | Done (U, R; the Scoreboard widget C) |
| Screenshot tools: copy, open the folder, delete | Yes | Partly | Done (U, G; opening the folder C) | Done (U, R; opening the folder C) |
| Waypoints: add, change, hide and delete; own list for each world and server; last death | Yes | Partly | Done (U; page without a world and the projection G, in a world C) | Done (U, R; multiplayer C) |
| Replay and clips | Yes | No | Missing, clips listed as planned | Missing |
| Sounds: 30 kinds of sound, each louder or quieter | Yes | Not confirmed | Done (U; the real sound engine G, not heard in a world) | Done (U, R: recorded and measured) |
| Item tracker: what just came into or left the inventory | Yes | Not confirmed | Done (U; real items G, not seen in a world) | Done (U, R) |
| Bigger Items: chosen dropped items drawn larger (UHC Overlay) | Yes | Not confirmed | Done (U, G; not seen in a world) | Done (U, R) |
| Fewer frames while the window is in the background | Yes | Not confirmed | Done (U, G) | Done (U, R) |
| Calm View: the world stands still while the hand sways (Minimal View Bobbing) | Yes | Not confirmed | Done (U; only attached) | Done (U, R) |
| Momentum: how fast you move | Yes | Yes | Done, as the Speed widget | Done, as the Speed widget |
| PvP info | Yes | Not confirmed | Missing: no public page says what it shows | Missing: the same |
| Less Clutter: arrows stuck in players, landed arrows and placed heads left out | Yes | Not confirmed | Done (U, G; arrows only attached) | Done (U, R) |
| Borderless Fullscreen | Yes | Not confirmed | Done (G; not on macOS) | Done (R; not on macOS) |
| Steady Inventory: potion effects no longer move the inventory | Yes | Not confirmed | The game does this itself | Done (U, R) |
| The chat stays open when a server closes menus (Chat Tools) | Yes | Not confirmed | Done (U; only attached) | Done (U, R) |
| Another server without leaving first (Server Switcher) | Yes | Not confirmed | Done: the Multiplayer tab of the pause menu (G; joining only attached) | Done: a button in the pause menu (R) |
| Messages slide into the chat (Chat Tools) | Yes | Not confirmed | Done (U, G) | Done (U, R) |
| Dropping a whole stack from the hotbar | Yes | Not confirmed | The game does this itself (Ctrl and the drop key) | The game does this itself |
| Crosshair shown or hidden in third person (Custom Crosshair) | Yes | Not confirmed | Done (U; only attached) | Done (U, R: hidden) |
| A second click before you leave a server (Smart Disconnect) | Yes | Not confirmed | Done (U, G for the button; the pause menu in a world only attached) | Done (U, R in a singleplayer world) |
| Keys that stay held after a menu closes (Modern Keybind Handling) | Yes | Not confirmed | The game does this itself | Done (R) |
| Sorting and searching resource packs, on the game's own screen | Yes, with folders | Not confirmed | Done (U, G; the game has its own search); no folders | Done (U, R); no folders |
| Mumble Link, WorldEdit selection, Hypixel mods | Yes | Not confirmed | Missing: they need another program, a server mod or one server | Missing |

Gameplay mod notes:

- Hidden words match anywhere in a message, the player's own messages too. In the old Java menu the words are typed in a small window; that was compiled but not used in game.
- Hit colour intensity is stored under a new name, because an old saved value meant the opposite. A player who had changed it starts again at the game's own 30%.
- On 1.8.9, toggled keys do nothing while a screen is open, and a new world starts with nothing held. The mods never change the game's own options.
- Fullbright leaves the Darkness effect as dark as the game makes it. Time and weather change only what is drawn; the Day widget keeps the real day. On 1.8.9 the clock item follows the chosen time.
- Fog in water, lava and powder snow, and that of blindness and darkness, always stays as the game makes it. The closer fog of places such as the Nether changes only with its own switch, off by default. Without distance fog, the edge of the loaded world shows as a hard border.
- On 1.8.9 the filled sides cover the block's whole box, as the game's own outline does, so stairs are tinted beyond their steps. On 1.21.11 they follow the shape.
- Colour Saturation uses the game's own screen effect and runs only while the mod is on and not at 100%. It takes steps of 25%, because 1.21.11 needs a prepared effect for each step. Its cost was not measured on a graphics card.
- Menu Blur uses the game's own blur effect, twice for a smooth look, and only while a menu is open over the world. Chat and the HUD editor stay sharp. Its cost was not measured on a graphics card; drawn by one processor core instead, a 1280×720 inventory fell from 18 to 6 frames per second.
- Screenshot Tools deletes only the picture of that message, after a second click. Minecraft 1.21.11 runs Java without a clipboard for pictures, so there Maple-UI copies it; without that library the copy options are left out. On macOS it uses the system's `osascript`.
- Waypoints are drawn with the HUD, so they show through walls and disappear with F1 and F3. Each world and server has its own list, saved as a small text file in `config/maple-client/waypoints`. A server that moves to another address starts a new list. The last death is marked while the mod is on, and the next death replaces it unless the player changed it. The old Java menu has the options but no list.
- TNT Countdown labels only TNT whose middle is in sight, at most 24 labels and 64 blocks away; TNT in one spot shares a label. Minecraft 1.21.11 knows each fuse. 1.8.9 does not, so there the time runs from when the TNT appears, with a fuse length the player can set, and TNT lit by another explosion shows "soon". TNT in minecarts has no label. The cost with a lot of TNT was not measured.
- Particles changes nothing but the picture, and only for this player. The amount goes in steps of 100% because the game adds hit particles in whole bursts. Hiding explosions leaves the puff of a dying mob, which is a different particle. "My potion bubbles" goes by place, so bubbles of someone standing in the same spot disappear too.
- Damage Indicator compares the health the server sends before and after a hit, with absorption, and counts only the first loss within a second. So a killing hit shows what was left, burning in that moment can be taken for the hit, arrows show nothing, and neither does a server that hides health. Numbers behind a wall are not drawn.
- Motion Blur mixes the last picture into the new one, after the hand and before the HUD, so the trail lasts as long at 60 as at 240 frames per second. Below about 30 frames per second single pictures become visible. It costs one pass over the screen and one copy for each frame, and two pictures of memory while it is on. That was not measured on a graphics card; drawn by one processor core instead, a 1280×720 world fell from 19 to 15 frames per second.
- Item Physics changes only the picture of dropped items; they are picked up as before. Flat items lie on their back or face, blocks stand on their bottom. Of a drawn heap of blocks the lowest one touches the ground, because the game spreads the others around the first.
- Classic PvP changes only the player's own hands in first person. The attack cooldown, damage and blocking stay the game's, and other players see the shield as before. The swing shows only when the item is used right after a hit, as in older versions; clicking while blocking does nothing in either version.
- 3D Skin Layers builds a shape from each skin's outer layer once and keeps the last 64. A detailed skin has about 280 sides and takes 0.1 ms to build after warm-up, the worst possible one 4,000 sides and 0.6 ms (Java 8, one processor core); drawing was not measured on a graphics card. Further away than the chosen distance, players keep the game's flat layer. So do invisible, spectating and, on 1.21.11, glowing players, skins larger than 64 × 64 pixels, and the jacket and trousers under leggings, which lie too close to the body.
- Team view is set aside. Lunar gets teammates' positions from servers that take part in its own programme; no server sends them to Maple. Drawing the players this client knows about anyway would show them through walls, which servers forbid. It needs a server plugin or the Maple services first.
- Scrollable Tooltips moves only tooltips that are taller than the screen; the menu behind still gets the mouse wheel too.
- Auto Text sends only when its key is pressed, once per press and at most one message a second. There are no timers or triggers.
- Nick Hider changes only what this screen shows. It does not reach titles, the line above the hotbar, signs, books, screens of other mods, or the text shown when pointing at a name in chat. The skin stays visible.
- Block Information names what the game itself has under the crosshair, so nothing out of reach and no fluids or fire. The position is off by default, because a stream would show it.
- Sounds goes by the names the game gives its sounds. Minecraft 1.8.9 has fewer of them, so attacks, shields, totems and the elytra have no slider there. Sounds that a server sends under names of its own are left alone. No sound gets louder than the sound library allows, so above 100% quiet and distant sounds gain the most.
- Item Tracker compares what the player carries from tick to tick, by name. The stack on the mouse and in the small crafting grid count as carried. The two seconds after joining, respawning or changing worlds are left out, because the server hands out the inventory then. Taking an item from the creative menu counts as getting it.
- Pack Organizer sorts only the packs that aren't chosen; the order of the chosen ones decides how the game looks. "Newest" goes by when the file was last changed. Signs and colour codes in front of a name are skipped, and "Pack 2" comes before "Pack 10".
- Bigger Items goes by the names items have in commands. Items stay as easy or hard to pick up as they were. The shadow keeps its size.
- Background FPS counts the window as in front when it has the keyboard. The world, sounds and the connection go on as usual.
- Calm View splits the game's own "View Bobbing", so it does nothing while that is off.
- Less Clutter only leaves things undrawn. Landed arrows can still be picked up, and hidden heads still block the way.
- Borderless Fullscreen was tried on Linux only. It always has the resolution of the desktop, and it isn't listed on macOS, where the menu bar would stay in front.
- Steady Inventory leaves the inventory to the game in a window too small to show the effects beside it.
- Minecraft 1.8.9 says "Can't connect to server" about working servers the first time its list opens: the threads that ask the servers need an object that the first of them creates, and the others don't wait for it. Maple creates it before they start, also for Minecraft's own list (R, before and after with the same servers).
- Switching servers leaves the world only when another server is joined. If that server can't be reached, the list is still there, but the old server has to be joined again.
- Leave Guard covers the pause menu. Closing the window or losing the connection is not asked about.
- Held Keys leaves mouse buttons out, as newer versions do.
- Block Outline leaves the colour of 1.21.11's high contrast outline alone. Hurt Camera leaves the tilt of dying.
- Perspective turns only the camera; what the player aims at does not move. Some servers forbid free look, so it is off by default.
- Raw mouse input on 1.8.9 reads the mouse through JInput, which this Minecraft version ships for Windows, because the game's window library has no raw mode. Linux and macOS would need extra rights, so the option is not listed there. If the mouse goes silent while the pointer moves, for example after plugging in another one, the game's own movement takes over and Maple looks for the mouse again, at most four times.
- On 1.8.9, hitboxes use the game's F3+B display, so invisible entities stay hidden.

## Screens

| Screen | Maple 1.21.11 | Maple 1.8.9 |
| --- | --- | --- |
| Dashboard | Done (G) | Done (U, R), with Waypoints and Profiles where 1.21.11 has Wardrobe and Friends |
| HUD editor | Shared Maple-UI tree, with a Java copy as fallback | Shared Maple-UI tree; needs the native library |
| Pause menu in Maple's look, or Minecraft's own | Done, with the bar of Maple's pages (G without a world; never opened in a real world here) | Done, with "Maple Client" in the row that Minecraft leaves empty (R) |
| Welcome page on the first start: Light or Dark, then the mods or the game | Done (U, G) | Done (U, R); one layout and one look for both versions |
| Title screen in Maple's look, or Minecraft's own with a Maple button | Done (G) | Done (R); one layout and one look for both versions |
| Maple's own moving title background, off by default | Done (G) | Done (R); also behind the welcome page |
| Mods list: search, categories, favourites, on/off | Done on the shared Maple-UI tree (U, G); the old Java menu is the fallback | Done on the shared Maple-UI tree (U, R; favourites and categories U) |
| Mod settings with preview, colour picker, reset; appearance | Done on the shared Maple-UI tree (U, G) | Done on the shared Maple-UI tree (U, R) |
| Profiles, key binds (every Maple key) | Done on the shared Maple-UI tree (U, G) | Done on the shared Maple-UI tree (U, R) |
| Waypoints | Done on the shared Maple-UI tree (U; without a world G) | Done on the shared Maple-UI tree (U, R) |
| Title and multiplayer | Done, Java only; the profile and notification menus work at every size, signed in or out (G, with made-up data). The server list and the pages behind it are Minecraft's own; see "The server list" below (U, G) | Title done, see above. The server list and the pages behind it are Minecraft's own; see "The server list" below (U, R) |
| Friends and wardrobe | Partial: need the Maple services. Cosmetics on the player are read by Maple-UI and drawn the right way round: the same cape picture gives the same pixels as Minecraft's own cape (U, G; see "Cosmetics on the player" below). Every section of the friends page works in small windows, "Block" asks for a second click, and the report form shows every reason and a text box with several lines (G, with made-up friends; no report was sent to the service) | Missing |
| Dark theme | Done | Dashboard, HUD editor and Mods checked (R) |
| Other themes | Every theme and text colour has at least 4.5:1 text contrast on its panel (U) | The same rule (U); Colorful and Midnight looked at (R) |

Escape leaves a page of the Mods screen to where it was opened from: the Dashboard, the HUD editor or the game. Before, it always went to the list of mods first (U, R).

Typed text in Maple's fields is in Maple's font on 1.21.11 too, and the caret, the selection and clicks between letters are measured with it (G). Before, it was the pixel font.

On 1.8.9, Maple's pages have Maple's backdrop while no world is open, as on 1.21.11, instead of Minecraft's dirt (R).

"Animations" works in every Maple menu on both versions (U, R): with it off, switches, lists, hover colours and scrolling change at once. The setting existed before, but nothing read it. HUD widgets have their own options. On 1.8.9 the Appearance page leaves out "Blur", because the Menu Blur mod does that there, for Maple's menus and the game's.

The Appearance page shows every theme as a small picture, in the player's own accent and text colour, on both versions (U, R). "Default" is left out there because it looks exactly like "Light"; a player who has it sees "Light" chosen. Cosmetics, chat and notifications were pages of the old menu too, and are still reached from Home and the HUD editor.

Profiles can be shared as a code through the clipboard. An account switcher, hosted worlds and a voice chat exist in Lunar and not in Maple in game.

### Icons and logo

- Maple draws its own 124 icons in one style, and every mod has one of its own. The source is `fabric-mod/tools/icons/icons.svg`; `fabric-mod/tools/README.md` says how to change it.
- The logo in game comes from the owner's `maple-leaf-editable.svg`. The game's copy has smooth curves between the same tips, and the vein sits inside the leaf. It keeps its own orange in every theme.
- The cards and settings pages of the mods show large icons drawn for that size, with lines in the text colour and details in the accent colour. The source is `fabric-mod/tools/icons/mod-icons.svg`.
- Reading and scaling a large icon takes about 3 ms, so it happens beside the game and an icon appears a frame or two after its card. Measured on 1.21.11 with software rendering: the first two frames of the Mods screen take 25 to 28 ms together (32 ms with the small icons, so no slower), and each later frame 0.23 ms (0.20 before).
- The texture that holds icons starts at 1024 by 1024 pixels and grows once to 2048 by 2048 when it is full, which only happens when somebody scrolls through all mods at GUI scale 3 or more. Above scale 4 it can fill again, and the icons then blink for a frame or two.
- Both versions average each image to its exact size on screen, so icons and logo have smooth edges at every GUI scale. On 1.21.11 they were jagged before, because the game scales GUI textures without smoothing.
- The small leaf before a player's name is a game font. It is drawn at nine sizes, and the game takes the one closest to the size on the screen (R). See [MAPLE_GLYPH.md](fabric-ui/MAPLE_GLYPH.md).
- Seen in the real game: every mod's icon in the light theme on 1.21.11 and in the dark theme on 1.8.9; the title screen, dashboard and HUD editor on 1.21.11 at GUI scales 1 to 4.

## What each frame costs

Minecraft 1.8.9 in a singleplayer world, software OpenGL, 1280×720, GUI scale 2. Medians of 200-frame windows after warm-up. Use these to compare changes, not as player frame times.

| 1.8.9 surface | First version | Settings kept until they change | HUD text batched (now) |
| --- | --- | --- | --- |
| HUD, default widgets | 0.41 ms, 32 KB, 61 draws | 0.35 ms, 5 KB, 61 draws | 0.14 ms, 5 KB, 1 draw |
| HUD, every widget on | 1.06 ms, 112 KB, 250 draws | 0.94 ms, 24 KB, 250 draws | 0.38 ms, 23 KB, 1 draw |
| HUD editor, every widget on | 1.41 ms, 87 KB, 322 draws | 1.32 ms, 26 KB, 322 draws | 0.74 ms, 26 KB, 2 draws |
| Mods list, 17 mods | | | 0.69 ms, 11 KB, 2 draws |

- 101 waypoints on the screen at once add 0.9 ms, 19 KB and 1 draw to the HUD on 1.8.9, compared with the mod switched off. That is about 0.01 ms for each.
- Each cell is CPU time, memory allocated and draw calls. Items and potion icons add draws of their own.
- Resolved settings and the theme are kept until a setting changes. That code is shared, so 1.21.11 uses it too; it was not measured there.
- Minecraft 1.8.9 draws text one character at a time. Maple now draws plain ASCII from a copy of the same font sheet, so it looks the same and joins the batch. Other scripts, formatting codes, the unicode font and font sheets wider than 512 pixels still use Minecraft's own drawing.
- On 1.21.11, panel blur blurs the screen once per frame and radius, and every panel shares it.
- A hidden HUD (F1 or F3) and a HUD with no widgets return before any drawing.
- Changed settings are written to disk together, a quarter of a second after the first change, on a background thread. Dragging a widget used to write the file on every movement.

Minecraft 1.21.11, software OpenGL, 1280×720, GUI scale 2, made-up friends and servers. Medians of 1500 frames of building one page on the render thread, which is Maple's part of the work; Minecraft draws the elements afterwards. Measured on the same machine before and after panels became one element each (`MAPLE_COST_CAPTURE=1` in the GameTest prints this table).

| 1.21.11 page | Before | After |
| --- | --- | --- |
| Title screen | 0.16 ms, 86 KB, 211 elements | 0.06 ms, 60 KB, 41 elements |
| Dashboard | 0.20 ms, 130 KB, 229 elements | 0.06 ms, 102 KB, 41 elements |
| Servers | 0.24 ms, 112 KB, 251 elements | 0.06 ms, 83 KB, 61 elements |
| Wardrobe | 0.66 ms, 182 KB, 444 elements | 0.09 ms, 125 KB, 79 elements |
| Friends | 2.15 ms, 383 KB, 701 elements | 0.22 ms, 274 KB, 108 elements |
| Mods | 0.60 ms, 189 KB, 404 elements | 0.10 ms, 132 KB, 90 elements |
| Appearance | 2.20 ms, 398 KB, 802 elements | 0.17 ms, 239 KB, 111 elements |
| HUD editor, with background blur | 23.7 ms, 224 KB, 316 elements | 5.3 ms, 179 KB, 44 elements |
| Minecraft's own options page, for comparison | 0.04 ms, 30 KB, 40 elements | the same |

- Minecraft compares the area of each new element with those already on the page, so the time grew with the square of their number. A rounded panel was seven elements or more; now it is one. 102 pictures of the pages from before and after differ only in moving parts, such as the frame counter, and by at most 8 of 255 steps of a colour elsewhere.
- The HUD editor spends nearly all of its time in the blur, which software OpenGL runs on the processor. The blur now reads the screen directly instead of a copy, and makes a picture of half the width and height. It was not measured on a graphics card.
Later, styled texts and their widths were kept while they are in use, hidden HUD widgets stopped being measured, and reading a setting stopped touching the file system. Same machine and method, warm, December 2026. The HUD is new in this table.

| 1.21.11 page | Before | After |
| --- | --- | --- |
| HUD, default widgets | 0.095 ms, 101 KB | 0.043 ms, 39 KB |
| Title screen | 0.20 ms, 70 KB | 0.18 ms, 37 KB |
| Dashboard | 0.17 ms, 99 KB | 0.13 ms, 46 KB |
| Wardrobe | 0.26 ms, 121 KB | 0.16 ms, 64 KB |
| Friends | 0.45 ms, 269 KB | 0.30 ms, 134 KB |
| Mods | 0.32 ms, 131 KB | 0.23 ms, 70 KB |
| Appearance | 0.46 ms, 272 KB | 0.31 ms, 152 KB |

Single runs: differences under about 0.03 ms are noise, the memory is steady. On 1.8.9 the HUD with 11 more widgets went from 0.39 to 0.34 ms and from 28.8 to 25.4 KB, still in one draw call. What Minecraft and the driver do afterwards is far larger on this machine and did not change.

- An element tells Minecraft every GUI unit it touches. Minecraft's own rounding can lose the last fraction of a unit, which used to hide the right edge of some outlines at GUI scale 3.

### The title background

A block world at sunset, drawn for Maple by `fabric-mod/tools/Scenery.java` and shipped as three pictures with transparency, 570 KB in all. In front of them move 50 small quads: leaves, lights and sparks.

- Minecraft's own background is the default, decided by the owner. "Title background" on the Appearance page switches to Maple's. With "Animations" off, or without the Maple-UI library, the picture stands still. If a picture can't be read, Minecraft's background stays.
- It is only on the title screen, and on 1.8.9 also behind the welcome page. Its textures, up to 25 MB, are loaded only when it is shown and freed when a world opens or it is switched off.
- A shader could draw the scene live, but it would have to work on the OpenGL 2 of 1.8.9 and would cost most on weak graphics cards, where a menu should be cheapest. Prepared layers look the same everywhere and cost four large textures.
- Only the parts of a layer that can be seen are drawn: the three cover the screen 1.5 times instead of 3.
- Time for one frame on software OpenGL at 1280×720, where the processor does the work of the graphics card. On 1.8.9 the background alone takes 22 ms, Minecraft's own 59 ms, because that one draws its view many times to blur it. On 1.21.11 the whole title screen takes 10 to 12 ms, and 9 to 10 ms over Minecraft's own. Not measured on a graphics card.

## What comes from the website

On both versions the title screen and the Dashboard read `GET https://mapleclient.net/api/v1/client/dashboard`, with the same Core code (`core/dashboard`): the store button, partner servers and announcements. The bell of the title screen lists up to three announcements; one with a link opens it through Minecraft's own question. On 1.21.11 they show signed in or not, below friend requests and messages. On 1.8.9 the bell has announcements only. With a store, its button takes the place of "HUD Editor" on the title screen; without the website there is no store button, and the last good answer is kept for the next start. (1.21.11: G, and the real website; 1.8.9: R, with the real website and with test data for featured servers.) See `docs/fabric-ui/DASHBOARD.md`.

## The server list

The list, "Add server", "Edit", "Delete", "Direct connection", connecting and refusals are Minecraft's own pages on every version, decided by the owner after Maple's versions of them had been tried (pull requests 81, 87 and 88). Kept from that work: on 1.8.9 the first check of the list no longer reports working servers as unreachable, and a server can be joined from inside a world. Partner servers are no longer put into the list by Maple; they stay on the title screen and the Dashboard.

Maple adds three things to a row. One Core package (`core/server`) decides them, and each version only draws (`ServerRowArt`, `LegacyServerRow`).

| Addition | Where it comes from | When it is missing |
| --- | --- | --- |
| Star after the name | Maple's website, `GET /api/v1/client/servers/partners`, once an hour while the list is used. The address is fixed in the code and the answer is not kept in a file, because a player could edit both. | Before the website answers, and without a connection |
| Banner behind the text | Chosen and uploaded by the Maple team, mostly for partners. The same answer: `bannerUrl` of a partner, or of an entry in `banners` for a server that is no partner: PNG or JPEG over https, at most 2 MB, 64 x 16 to 4096 x 2048. The middle is cut to the shape of the row and darkened to half its brightness for the text. Best size: 1220 x 128. | No, broken or refused picture: the row looks like any other |
| Flag before the name | The address is resolved like the game does, SRV record first, and looked up in a table inside the mod (IP to Country Lite by DB-IP, December 2026, CC BY 4.0). No other service hears about a player's servers. The hint says that the address can be a proxy. | Private, unknown, unresolved and IPv6 addresses |

Nothing here waits on the render thread: questions, files and pictures are handled by at most three low-priority threads that end when they are done. Countries are kept for a week and banner files for a day, in `config/maple-client/cache`. Banner textures are made once per size. A refresh asks for nothing again (G, R).

The table and the flags add about 0.6 MB to the mod. A lookup reads the table from the jar and keeps nothing in memory. `fabric-mod/tools/README.md` says how to update it.

Checked against the real website: 1.21.11 reads its answer, which held no partner and no banner yet. Not checked: a banner from the real website, 1.8.9 against the real website (a local test server with its own certificate took its place), Java 8 versions that are too old for the website's certificate, and a real proxy network.

## Cosmetics on the player

1.21.11 only. Maple-UI reads the files beside the game (Blockbench files of version 4 and 5, PNG capes, animated capes) and Java draws the result. The Maple-UI parser now accepts cube and mesh model elements.

- A Maple cape takes the place of Minecraft's own, moves like it, moves back for a chestplate, and is hidden by an elytra, by the cape option and for spectators.
- What a model names after a part of the body follows that part, on the side where Blockbench shows it. A model may use several pictures.
- A damaged or unsupported file is refused with its reason in the log, and the player looks as in Minecraft.
- Not supported: Blockbench keyframe animations and cosmetics on 1.8.9. Mesh support has unit-test coverage in Maple-UI source, but has not been verified in a live game with a rebuilt native library.

## Next

1. The mods of Lunar's list that are still missing above.
2. Friends and wardrobe on 1.8.9. Both need the Maple services, and cosmetics are on hold.

