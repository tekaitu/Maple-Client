# In-game UI and client architecture overhaul

## Goal

Improve the Maple in-game experience as a connected product: Maple screens and themes share a clear visual system; cosmetics browsing reads real account inventory; HUD elements remain transparent by default; friend presence is independently configurable; player identity is readable alongside server formatting; and Fabric-specific rendering stays in the Minecraft client while shared account, inventory, and persistence services stay in Rust.

## Existing system audit

- The Fabric module targets Minecraft 1.21.11 / Java 21 and separates Java 8-compatible core logic from client rendering. Screens, widgets, HUD rendering, cosmetic layers, and mixins live in `fabric-mod/src/client`; configuration and HUD models live in `fabric-mod/src/core`.
- Maple already has a shared `MapleTheme`, a custom UI font, original Maple mark/icon assets, theme-aware buttons/panels, seven appearance palettes, and a substantial HUD editor. Theme changes are read live from config. HUD background defaults are already off for the normal and simple widget styles; keep the HUD independent from menu transparency and theme.
- The wardrobe uses Minecraft's player skin model and supports Minecraft/OptiFine cape preview, but its Maple list reads only equipped cosmetics from the bridge. The wide empty card is a symptom of a missing inventory contract, not just a layout issue.
- Rust already owns account sessions, full cosmetic inventory fetch and equip endpoints, verified asset metadata, and an authenticated loopback IPC server. The loopback payload currently passes only equipped cosmetics. Extend this existing path instead of adding HTTP/auth logic to Java.
- Maple's rank glyph is currently prefixed only for account-verified players. The same decorated component is touched by both `EntityRenderer` and `AvatarRenderer`; the operation is idempotent. Tab and nametag formatting come from Minecraft/server components and must remain intact.
- `FriendsListMod` is registered but held back because of an obsolete “social source not online” status. The Fabric social client and `SocialData` source now exist, so the hold prevents a working, independent HUD feature from being available.
- Boolean controls use `Setting.toggle`; multi-value appearances and display styles use `Setting.choice`. Preserve that distinction and check actual setting declarations before changing controls.

## Reference review and implementation boundaries

- **Lunar Client:** its private cosmetic module is not a public implementation source; Apollo is primarily a server integration API. Use the public integration boundary as a reference, not as evidence that client internals are open.
- **LabyMod:** its public HUD widget docs describe categorized registration and an in-game drag/resize editor. Its public GitHub server API is not the client implementation.
- **Essential:** its repository shows polished componentized wardrobe and preview patterns, but its source-available license prohibits derivative works. Do not reuse its code or art.
- **NoRisk Client:** the requested public repository is a GPL-3.0 Tauri/React/Rust launcher, not its Minecraft client. Its skin-preview and Rust command boundaries are reference patterns only; do not import its code or assets.
- **WalksyLib:** its MIT library has HUD placement/editing APIs and a custom glass renderer. Its separation of anchors, offsets, sizing, and editing informed this audit; implement Maple-owned code and effects rather than copying library code.

The implementation will follow the existing codebase and contracts, avoid new dependencies, and keep rendering, game objects, and Fabric hooks in Java. Rust will remain authoritative for account-backed inventory and mutations, with only the necessary serialized state crossing the authenticated local bridge.

## Implementation sequence

1. **Bridge contract:** pass both the equipped list needed by remote-player rendering and the owned inventory needed by the local wardrobe, retaining item IDs, category, display name, preview metadata, and equipped state. Keep fail-closed sign-out and asset host/hash validation.
2. **Wardrobe:** replace the narrow category-and-empty-card layout with a responsive preview-and-collection workspace. Add inventory counts, real search/filter/category selection, readable equipped/owned states, loading/error/empty/sign-in states, and actions wired to the existing Rust equip service. Preserve account capes, skin data, and no-inventory-is-invented behavior.
3. **Shared appearance:** improve the Maple base palette, glass material tokens, depth/rims and readable selected/hover states across all Maple screens. Keep effects to existing vanilla backdrop blur plus small clipped surface highlights; no custom full-screen per-frame blur or copied shader pipeline. Preserve live theme/accent changes and all existing appearances.
4. **HUD and settings:** enable the already-backed Friends List HUD with independent enablement and compact rows; preserve per-widget moves/scales, editor previews, and transparent defaults. Correct only genuinely binary settings that were modeled as choices.
5. **Player identity:** use the bundled high-resolution Maple mark for the local Maple client identity in nametags and Tab, retaining full server components and rank/badge rendering for verified accounts where that separate service data applies. Avoid claiming remote Maple-client presence when the client cannot observe it.
6. **Client brand:** use the Minecraft client brand payload source and Fabric metadata version to append Maple's name/version while retaining the Fabric brand and any compatible existing brand fragments.
7. **Assets and documentation:** keep artwork Maple-owned, bundled, alpha-backed, and crisp at its target UI size. Document new bridge and brand/identity contracts.

## Compatibility risks to verify

- Bridge clients may still send legacy payloads without owned inventory. The parser should treat those as a valid equipped-only session.
- Account sign-out, expired tokens, stale inventory refreshes, and failed equip calls must not grant cosmetics or leave an optimistic, incorrect equipped state.
- Screen layout must survive small GUI sizes and Minecraft GUI-scale changes without clipped actions or unmeasured tab text.
- Nametag and tab hooks must append the Maple mark without flattening styles, team prefixes/suffixes, server rank components, or vanilla ordering; avoid duplicate marks across renderer hooks.
- Client brand is visible to servers and can affect server-specific integrations. Append Maple and the real build version without removing Fabric or changing protocol behavior.
- Menu glass must preserve readable contrast and use Minecraft's configured menu blur. Ordinary HUD backgrounds remain transparent under every menu theme.

## Verification

- Run focused Java and Rust tests for bridge parsing/serialization, cosmetic inventory/equip state, HUD availability/settings, and identity-component behavior.
- Run the Fabric CI build and Rust CI checks.
- Capture the actual Minecraft client screenshots for wardrobe and dashboard; include multiple GUI scales and resolutions. Run the in-world game-test mode for live HUD, Tab, and nametag coverage.
- Exercise Maple, Glass, Light, and at least one alternate accent live, then confirm the HUD stays transparent and the GUI remains readable.
- Record which backend-dependent interactions cannot be exercised without a signed-in Maple account or server session.

## Public references

- [LabyMod HUD widgets](https://dev.labymod.net/pages/addon/features/hud-widgets/)
- [Lunar Apollo](https://github.com/LunarClient/Apollo) and [private cosmetic module documentation](https://lunarclient.dev/apollo/developers/private-modules/cosmetic)
- [Essential source license](https://github.com/SparkUniverse/Essential-Mod/blob/main/LICENSE)
- [NoRisk Client launcher](https://github.com/NoRiskClient/noriskclient-launcher)
- [WalksyLib](https://github.com/Walksy/WalksyLib)
