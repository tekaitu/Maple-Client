# What the website tells the menus

The store button, the announcements under the bell of the title screen, and the featured servers of the Dashboard come from one JSON
document, on every version (`core/dashboard`: `MapleDashboard`, `DashboardRepository`, `DashboardParser`).

## Where the data comes from

The game asks Maple's website once per start, in the background, when the title screen opens:
`https://mapleclient.net/api/v1/client/dashboard`. The website fills it with published partners, current announcements (as news) and
the store button. The last good answer is kept in `config/maple-client/dashboard-cache.json` and shown until the next one arrives. After
a failed download it stays; without any answer there is no store button, no announcement and no featured server.

`dashboard.url` in the Maple config file or `-Dmaple.dashboard.url=https://...` names another address (`https` only); an empty property
switches the download off, which the game tests do.

## Schema (version 1)

```json
{
  "schema": 1,
  "revision": 12,
  "store":   { "label": "STORE", "url": "https://...", "enabled": true },
  "partners": [
    { "id": "my-server", "name": "My Server", "address": "play.example.com[:port]", "tagline": "...",
      "color": "#1B8FFF", "iconUrl": "https://...png (reserved)", "order": 1 }
  ],
  "news": [
    { "id": "beta", "title": "...", "body": "...", "url": "https://... (optional)", "order": 1 }
  ],
  "storePromos": [ { "id": "sale", "text": "20% off capes", "order": 1 } ]
}
```

Stars and banners in Minecraft's server list do not come from this document but from Maple's website; see "The server list" in `docs/FEATURE_PARITY.md`.

## Safety rules enforced by `DashboardParser`

* Document at most 128 KiB; wrong `schema`, non-JSON or non-object roots are rejected and the previous data is kept.
* Each entry is validated on its own, so one bad entry is dropped without losing the rest. Duplicate ids are dropped.
* At most 12 partners, 8 announcements and 4 store promotions. The first store promotion is shown while the pointer is on the store button.
* Every URL must be `https` with a host and no embedded credentials; otherwise it becomes empty (an unusable store URL disables the button).
* Server addresses must be `host` or `host:port` (port 1-65535).
* Text is length-limited and stripped of control characters and Minecraft `§` formatting.
* Links open through the vanilla "Open link?" confirmation screen.

## What is not built yet

* `iconUrl` and `color` of a partner are read and checked, but not shown.
* Unknown fields are ignored, so the website can add some without breaking older clients. Banners, giveaways, social links and update
  notices were once read by 1.21.11 but never shown anywhere, and are no longer read.
* The client sends nothing about the player: no sign-in, no analytics.
