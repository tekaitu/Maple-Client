# Maple beside what the game and the server draw

Servers fill the screen too: scoreboards, boss bars, action bars, tab lists and their own nametags. Maple's elements make room for them.
Nothing of the server is hidden, moved or changed unless the player asks for it, with one exception: the player list opens below the boss
bars, and that can be switched off.

## One set of rules (`core/compose`)

| Piece | What it does |
|---|---|
| `GameArea` | The parts of the game's HUD that Maple respects, and how long each is remembered after it was last drawn, so that a scoreboard whose text changes every second doesn't make widgets twitch |
| `GameHud` | Where those parts are. The adapter reports the very rectangles the game draws; nothing is guessed from the contents |
| `HudStage` | Where each Maple widget goes in this frame: its own place, the nearest free place, or nowhere |
| `GameGuides` | The faint outlines of those parts in the HUD editor |

`HudStage` never writes to the player's layout. When the scoreboard goes, the widget glides back. Linked widgets move together.

An area is only recorded when the game really draws it. When a Maple widget replaces the game's element (Scoreboard, Boss Bar), the game
draws nothing, so there is no area and no second element. If a hook can't attach, the game keeps drawing its own.

To support another element: add it to `GameArea` and report its rectangle from the version's hook. To support another version: call
`GameHud.LIVE.beginFrame` before the game's HUD and `drawn` from the places that draw it, and draw Maple's widgets below them.

| Hook | 1.21.11 | 1.8.9 |
|---|---|---|
| Start of a frame, scoreboard, effects, action bar | `GuiMixin` | `InGameHudMixin` |
| Hotbar and chat | `GameHudHook` | `LegacyGameHud` |
| Boss bars | `BossHealthOverlayMixin` | `InGameHudMixin` |
| Player list | `PlayerTabOverlayMixin` | `PlayerListHudMixin` |

## Nametags (`core/player/ServerNames`)

Many servers hide Minecraft's nametag and let an armor stand or a floating text follow the player. Every 4 ticks Maple looks for such texts near the players that matter: yourself in third person, and players with a Maple mark. A
text belongs to a player when it hovers at the player and contains the player's name as a whole word.

* Your own nametag is not added when the server draws your name, or hides it from everybody.
* The leaf goes onto the server's text, before the line with the name. The rest of the text is not touched.

## What players can choose

| Setting | Where | Default |
|---|---|---|
| Widgets beside the game's own: Move aside, Hide, Stay | Appearance, Game and server elements | Move aside |
| Hide widgets behind lists | same | On |
| Player list below boss bars | same | On |
| When the server shows names itself: Only the server's, Both | Nametag mod | Only the server's |
| Maple mark on server nametags | Nametag mod | On |

## Limits

* A server that draws names with something other than an armor stand or a text display, or without the player's exact name, isn't
  recognized. Maple then behaves as before.
* New chat messages are drawn over widgets while they fade; only the open chat hides what is behind it.
* 1.8.9 has no text displays, so only armor stands count there.
