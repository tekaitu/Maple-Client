# Recognizing Maple players on any server

A small Maple leaf is drawn before the name of a player who is **using Maple right now**, in the tab list and on their nametag. It
works on every server: the server needs no plugin, and nobody needs a Maple website account. The official Minecraft account is enough.

## How it works

1. The launcher signs in to the website with the player's Minecraft access token. The website asks Mojang whose token that is, so the
   UUID is never taken from what a client claims (`POST /api/v1/client/auth/exchange`).
2. While the game runs and the player allows it, the game tells the launcher `POST /v1/presence {visible}`. The launcher
   (`src-tauri/src/maple_presence.rs`) reports to the website about every 40 seconds with the 15-minute mod token. The website stores the
   UUID of that token, a random session id and when the report expires (100 s). No server address, no name, no history.
3. When names are shown, the game asks for those UUIDs (`POST /v1/verified-players`), at most 50 at a time. The website answers with
   `activeUuids`: those with a report that has not expired. Only these get a leaf.

A normal exit removes the report at once; after a crash it expires. Each game has its own session id, so closing one of two games, or an
old game ending after a new one started, doesn't hide the player.

## In the game

| Piece | Where |
|---|---|
| Who gets a leaf | Core `identity/PlayerRecognition`, shared by all versions: batches, cache, pauses after failures, own presence |
| Connection to the launcher | 1.21.11: `MapleBridgeClient`. 1.8.9: Core `identity/LauncherRecognition` |
| Leaf on 1.21.11 | `client/glyph/MapleGlyph`, fonts `maple_glyph` and `maple_brand`, `PlayerTabOverlayMixin`, `EntityRendererMixin`, `AvatarRendererMixin` |
| Leaf on 1.8.9 | `ui/LegacyLeaf`, drawn by `TextRendererMixin` like a letter; `PlayerListHudMixin`, `LivingEntityRendererMixin` |
| Privacy | Nametag mod, "Let Maple players recognize me" (on by default) |

## Rules the code enforces

* Rendering only reads the cache. All requests happen on their own thread.
* A player nobody has answered for yet has no leaf. An answer stops counting after 90 seconds, so an outage hides leaves instead of
  leaving old ones. After failures the game waits 10 seconds, then longer, up to 5 minutes.
* UUIDs of version 2 and 3 (many server NPCs, offline players) are never asked for and never marked.
* A failed question is not an answer: the launcher sends `activeUuids: null`, and the game keeps what it knew until that runs out.
* You always see the leaf at your own name. It says nothing about whether others see it.
* A server's resource pack can draw any picture, also a leaf. Maple can't prevent that, but the 1.8.9 leaf can't be made with plain text.
