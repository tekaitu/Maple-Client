# Third-party notices

The Fabric companion uses the standard Gradle Wrapper JAR and scripts, licensed under Apache-2.0. See https://github.com/gradle/gradle/blob/master/LICENSE.

The project depends on open-source packages installed from npm and crates.io at build time (including Tauri, React, Vite, Vitest, Testing Library, jsdom, and the Rust crates `sysinfo`, `serde`, `serde_json`, `reqwest`, `sha2`, `zip`, `keyring` and, for tests, `tempfile`). They are licensed by their respective authors, mostly under MIT or Apache-2.0. The exact dependency set and license texts will be listed here once lockfiles are committed and a license report can be generated (for example with `cargo about` and a JavaScript license checker).

Any launcher library adopted later must have its license verified first and its required notices added here before release. See [docs/LIBRARY-EVALUATION.md](docs/LIBRARY-EVALUATION.md).

"Minecraft" is a trademark of Mojang AB / Microsoft. Maple Client is not affiliated with or endorsed by Mojang or Microsoft.

## Java runtime downloaded by the app

When the person clicks "Install Java 21", Maple Client downloads **Eclipse Temurin 21** (GPLv2 with the Classpath Exception) from Adoptium and unpacks it into its own data folder. Maple Client does not bundle or redistribute it. See https://adoptium.net for the license and notices.

## Logo and icons

The Maple Client logo, wordmark and icons are artwork supplied by the project owner (see `docs/BRANDING.md`). They do not copy Minecraft, Mojang or other launcher branding.

Two official third-party brand marks are used unchanged, only to identify the services the launcher connects to:

- **Microsoft logo** (`src/assets/brand/microsoft.svg`): Microsoft Corporation's four-square logo, from Microsoft via Wikimedia Commons (`File:Microsoft_logo.svg`). It is simple geometry in the public domain; the unused neutral background panel was removed so it sits on a dark surface. Microsoft is a trademark of Microsoft Corporation.
- **Minecraft logo** (`src/assets/brand/minecraft.svg`): Mojang Studios' Minecraft wordmark, from `github.com/Mojang/web-theme-bootstrap` via Wikimedia Commons (`File:Minecraft_Logo-en.svg`). Minecraft is a trademark of Mojang AB / Microsoft.
- **Player capes and skins** are downloaded from Mojang's own texture host only when a signed-in player has them, and are shown as-is. No Mojang artwork is bundled with Maple Client.

## WalksyLib motion utilities

The client adapts ScrollGlide and MathUtils.approach from WalksyLib, Copyright (c) 2026 Walksy, under the MIT license. The full notice is included in [WalksyLib-MIT.txt](fabric-mod/src/main/resources/META-INF/licenses/WalksyLib-MIT.txt) and packaged in the mod. The source revision and adaptations are documented in [the source map](docs/source-ui/README.md).
