# Maple Client architecture

## Scope and current implementation

Maple Client is a desktop launcher and Minecraft companion repository. The source has several execution environments; keep their responsibilities distinct.

| Area | Owns | Key locations |
| --- | --- | --- |
| Launcher UI | React screens, presentation state, frontend tests | src, src/core, src/components |
| Desktop boundary | Tauri 2 commands and app lifecycle | src-tauri/src, src-tauri/capabilities |
| Launcher native code | Settings, Java/runtime discovery, account flow, package verification and installer | src-tauri/src |
| Minecraft mod | Client screens, rendering, hooks, version adapters and game integration | fabric-mod/src/client, fabric-mod/src/fabric, fabric-mod/versions |
| Host-independent mod logic | Java-compatible game logic and service code | fabric-mod/src/compatApi, fabric-mod/src/core, fabric-mod/src/services |
| Cross-repo UI runtime | Optional Maple-UI native runtime and its Java adapter | Maple-UI workspace; fabric-mod/src/client/java/dev/mapleclient/client/nativeui |

The launcher frontend calls Tauri commands through the narrow invoke boundary. Native code owns filesystem, process, credential, and network operations. The mod is a separate artifact and runs inside Minecraft; it communicates with Maple Website API services through its Java client.

The Minecraft source sets intentionally isolate compatibility code, shared core behavior, service code, the current Minecraft/Fabric adapter, and GameTests. Treat source-set and version-port boundaries as compatibility contracts.

## Identity and data boundaries

Microsoft device authorization, Xbox/XSTS exchange, and Minecraft profile verification are implemented in the native launcher auth module. Passwords do not pass through Maple. Windows refresh tokens use Windows Credential Manager. Do not claim equivalent secure persistence on other operating systems without inspecting and verifying their implementation.

Maple Website is authoritative for Maple account sessions, launcher/mod bearer tokens, roles, entitlements, store ownership, and staff authorization. Client or mod supplied player identifiers are not authorization evidence. Client code may display a decision; the Website service must enforce it.

Maple-UI accepts validated runtime-package bytes but does not own network access, account identity, entitlements, player state, or Minecraft lifecycle.

## Build and verification boundaries

The root package uses React, TypeScript, Vite and Vitest. The launcher is a Rust/Tauri 2 workspace. The Fabric mod uses the Gradle wrapper, Loom, Java, and Minecraft/Fabric dependencies. CI currently covers frontend typecheck/tests/build, native Rust checks, Windows launcher and installer packaging, mod builds, bytecode isolation, and Minecraft GameTests. Consult TESTING-STANDARDS.md for commands and limits.

The production native Maple-UI library is optional at runtime, with Java fallback paths in the Minecraft adapter. CI and installer checks verify packaging; that does not prove every operating system, Minecraft version, or clean player machine is supported.

## Decisions and unresolved items

- Website owns the shared token source. The generator updates only marked shared-token regions in Website CSS, Client CSS/Java, and Maple-UI Rust outputs, preserving declarations outside those markers. Run the cross-repository token check after shared-token changes; it proves source synchronization, not visual parity across hosts.
- Launcher and Minecraft surfaces have different viewport, input, typography, and lifecycle constraints. Share semantic values where practical; keep platform geometry explicit.
- Follow the Java and Minecraft release matrix in fabric-mod/versions. A port is supported only when its build and runtime checks pass.
- Older documents in docs/ describe earlier plans and audits. Verify every claim against current source and workflows before relying on it.

## Architecture change checklist

Before changing a boundary, identify the caller, owner, serialization format, failure behavior, and compatibility consumer. Keep Minecraft and graphics APIs out of shared host-neutral crates. Keep authorization on the Website. Use the integration skill for changes spanning repositories.
