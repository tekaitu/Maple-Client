# Playtime and shared pictures

The game never depends on the website for either of these. The mod isn't involved.

## Playtime

Code: `src-tauri/src/playtime_sync.rs`, card: `src/components/PlaytimeCard.tsx`. The website's side is described under "Playtime" in Maple-Website `docs/API_CONTRACT.md`.

- **Start:** the launcher writes a session with a random id to `play-sessions.json` in the game folder when Minecraft starts.
- **While playing:** the thread that watches the game adds the time between two looks. A pause of the computer is not counted. It saves every 20 seconds.
- **End:** when the game's process ends, for whatever reason. If the launcher was cut off, its next start closes the session with the last saved time, so at most 20 seconds are lost. Time played while the launcher is gone is not counted.
- **Sending:** after 60 seconds, every 5 minutes and at the end. Always the whole state of a session under its id, never a difference, so a repeated report changes nothing. One thread sends and sleeps in between. After a failure it waits 2, 4, 8 and up to 60 minutes. Sessions up to 59 days old are sent later.
- **Not sent:** sessions in offline mode, sessions under 60 seconds, addresses inside the player's home, and anything while "Send my playtime to my Maple profile" is off.
- **Website down:** the card shows the website's last answer with its date, and this PC's own time as always.

The totals per instance (`instance.rs`) stay what they were: time on this PC, including the years before this feature. The website only knows sessions that were sent to it. The card shows both, each with its name.

## Pictures

Code: `src-tauri/src/picture_cache.rs`. In the window, use `<WebPicture>` or `cachedPicture(url, size?)`.

- The window asks for `maple-picture://localhost/<address>`; the launcher answers from `pictures` in its local data folder, or downloads.
- Only https addresses on Maple's hosts, Modrinth's and CurseForge's CDNs and Mojang's texture host. No redirects. No account or key is sent.
- Only real PNG, JPEG, WebP and GIF files up to 8 MB and 8192 pixels, checked by content. No SVG.
- `size` gives a small still copy, for icons in long lists.
- **Out of date:** the site's `Cache-Control` decides, but never less than 1 hour or more than 30 days. After that the copy is still shown at once and checked in the background with its `ETag`. An address with a new version is a new picture. A picture the site removed is removed here too.
- **Limits:** 128 MB on disk (large pictures go first, then those not shown for longest), 6 downloads at once, one per picture. A missing picture is asked for again after 10 minutes, an unreachable site after 30 seconds.
- Minecraft skins and capes use the same store. A player's last known appearance is kept in `appearances`, so skins also show offline.
- Maple's logo and fonts stay part of the launcher, so it looks right on a first start without a network.
