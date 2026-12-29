# Maple dashboard configuration (client side)

The main menu's partner strip, the bottom-right promotion banner and the STORE button are
driven by one JSON document (`MapleDashboard` / `DashboardRepository`).

## Where the data comes from

1. **Last good download**: `config/maple-client/dashboard-cache.json` (written atomically after a validated fetch; legacy `config/cirrus-client/` is migrated on startup).
2. **Bundled fallback**: `assets/maple_core/dashboard/default-dashboard.json` inside the mod. Its partners are clearly labelled
   samples (`*.example` addresses that never resolve) and the store is disabled until the dashboard provides a URL.

The game asks Maple's website once per session, in the background, when the title screen opens:
`https://mapleclient.net/api/v1/client/dashboard`. The website fills it with published partners, current announcements (as news) and
the store button. A failed refresh keeps the last good download. `dashboard.url` in the Maple config file or
`-Dmaple.dashboard.url=https://...` names another address (`https` only); an empty property switches the refresh off, which the game
tests do. Minecraft 1.8.9 does not read this document yet.

## Schema (version 1)

```json
{
  "schema": 1,
  "revision": 12,
  "store":   { "label": "STORE", "url": "https://...", "enabled": true },
  "partners": [
    { "id": "my-server", "name": "My Server", "address": "play.example.com[:port]", "tagline": "...",
      "color": "#1B8FFF", "iconUrl": "https://...png (reserved)", "featured": true, "order": 1 }
  ],
  "banners": [
    { "id": "launch", "title": "...", "subtitle": "...", "cta": "Learn more", "url": "https://...",
      "colorA": "#0B1E4A", "colorB": "#1B8FFF", "imageUrl": "https://... (reserved)", "order": 1 }
  ],
  "storePromos": [ { "id": "sale", "text": "20% off capes", "url": "https://...", "order": 1 } ]
}
```

Stars and banners in Minecraft's server list do not come from this document but from Maple's website; see "The server list" in `docs/FEATURE_PARITY.md`.

## Safety rules enforced by `DashboardParser`

* Document at most 128 KiB; wrong `schema`, non-JSON or non-object roots are rejected and the previous data is kept.
* Each entry is validated on its own, so one bad entry is dropped without losing the rest. Duplicate ids are dropped.
* Caps: 12 partners, 6 banners, 4 store promotions.
* Every URL must be `https` with a host and no embedded credentials; otherwise it becomes empty (an unusable store URL disables the button).
* Server addresses must be `host` or `host:port` (port 1-65535).
* Text is length-limited and stripped of control characters and Minecraft `§` formatting.
* Links open through the vanilla "Open link?" confirmation screen.

## What is not built yet

* `iconUrl` / `imageUrl` are parsed and validated but not downloaded; tiles show coloured monograms and banners are drawn from colours and text.
* No website dashboard or publishing endpoint exists; there is no authentication, analytics or tracking in the client.
* Partner status uses Minecraft's normal server-list ping against each partner address when the title screen opens.
