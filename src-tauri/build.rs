use std::fs;
use std::io::Write;
use std::path::{Path, PathBuf};

/// The Maple Core Fabric mod is built first (see the Windows workflow) and embedded into the launcher.
/// Releases of the launcher embed `maple-core-bundle.zip`, which holds the mod files for all Minecraft releases; without it
/// the 1.21.11 mod alone is used. Set MAPLE_CORE_JAR (or legacy CIRRUS_MOD_JAR) to point at a specific jar or bundle;
/// otherwise fabric-mod/build/libs is searched.
/// A debug build works without a jar and has no mod to install. A release build without the mod would start
/// Minecraft without Maple, so it stops here unless MAPLE_ALLOW_MISSING_CORE=1 says that is intended.
fn main() {
    println!("cargo:rerun-if-env-changed=MAPLE_CORE_JAR");
    println!("cargo:rerun-if-env-changed=CIRRUS_MOD_JAR");
    println!("cargo:rerun-if-env-changed=MAPLE_ALLOW_MISSING_CORE");
    println!("cargo:rerun-if-changed=../fabric-mod/build/libs");
    println!("cargo:rerun-if-changed=../assets/maple-client/v1");
    let manifest = PathBuf::from(std::env::var("CARGO_MANIFEST_DIR").unwrap_or_default());
    let out_dir = PathBuf::from(std::env::var("OUT_DIR").expect("OUT_DIR"));
    let out = out_dir.join("maple-core.jar");
    let source = std::env::var("MAPLE_CORE_JAR")
        .ok()
        .or_else(|| std::env::var("CIRRUS_MOD_JAR").ok())
        .map(PathBuf::from)
        .or_else(|| find_in_libs(&manifest.join("../fabric-mod/build/libs")));
    let release = std::env::var("PROFILE").is_ok_and(|p| p == "release");
    let missing_allowed = std::env::var("MAPLE_ALLOW_MISSING_CORE").is_ok_and(|v| v == "1");
    match source {
        Some(path) => {
            let jar = fs::read(&path).unwrap_or_else(|e| panic!("Could not read the Maple mod {}: {e}", path.display()));
            assert!(
                is_fabric_mod(&jar) || is_bundle(&jar),
                "{} is not the Maple Fabric mod or its bundle (it lacks fabric.mod.json or the dev.mapleclient.core classes).",
                path.display()
            );
            println!("cargo:warning=Embedding Maple Core Fabric mod: {}", path.display());
            fs::write(&out, jar).expect("copy the Maple Core mod jar");
        }
        None if release && !missing_allowed => panic!(
            "The Maple Fabric mod is not built, so this launcher would start Minecraft without Maple. \
             Run \"gradlew build\" in fabric-mod first, or set MAPLE_CORE_JAR to the mod's jar."
        ),
        None => {
            println!("cargo:warning=No Maple Core Fabric mod jar found; this build has no Maple mod to install.");
            fs::write(&out, []).expect("write placeholder");
        }
    }

    let assets_dir = manifest.join("../assets/maple-client/v1");
    let assets_zip = out_dir.join("maple-assets-v1.zip");
    pack_maple_assets_zip(&assets_dir, &assets_zip).expect("package Maple v1 assets archive");

    println!("cargo:rerun-if-env-changed=MAPLE_INSTALLER_PAYLOAD");
    let payload_out = out_dir.join("maple-client-payload.exe");
    let payload_source = std::env::var("MAPLE_INSTALLER_PAYLOAD")
        .ok()
        .map(PathBuf::from);
    let installer_payload_requested = payload_source.is_some();
    if let Some(path) = payload_source.as_ref().filter(|path| path.is_file()) {
        println!("cargo:rerun-if-changed={}", path.display());
    }
    let standalone_installer = payload_source.as_ref().is_some_and(|path| path.is_file());
    if installer_payload_requested && !standalone_installer {
        panic!("MAPLE_INSTALLER_PAYLOAD does not name an existing launcher executable");
    }
    match payload_source {
        Some(path) if path.is_file() => {
            println!(
                "cargo:warning=Embedding Maple Client payload for standalone installer: {}",
                path.display()
            );
            fs::copy(&path, &payload_out).expect("copy installer payload executable");
        }
        _ => {
            fs::write(&payload_out, []).expect("write empty installer payload placeholder");
        }
    }

    println!("cargo:rerun-if-env-changed=MAPLE_UI_COSMETICS_LIBRARY");
    println!("cargo:rerun-if-env-changed=MAPLE_REQUIRE_UI_RUNTIME");
    let ui_out = out_dir.join("maple-ui-runtime.bin");
    let ui_source = std::env::var("MAPLE_UI_COSMETICS_LIBRARY")
        .ok()
        .map(PathBuf::from);
    if let Some(path) = ui_source.as_ref().filter(|path| path.is_file()) {
        println!("cargo:rerun-if-changed={}", path.display());
    }
    let runtime_required =
        std::env::var("MAPLE_REQUIRE_UI_RUNTIME").is_ok_and(|value| value == "1");
    if standalone_installer {
        let payload = std::env::var("MAPLE_INSTALLER_PAYLOAD")
            .map(PathBuf::from)
            .expect("installer payload was detected above");
        match ui_source {
            Some(path) if path.is_file() => {
                let runtime = fs::read(&path).unwrap_or_else(|error| {
                    panic!(
                        "Could not read Maple-UI cosmetics runtime {}: {error}",
                        path.display()
                    )
                });
                let launcher = fs::read(&payload).unwrap_or_else(|error| {
                    panic!(
                        "Could not read Maple Client installer payload {}: {error}",
                        payload.display()
                    )
                });
                assert!(
                    !runtime.is_empty() && contains_bytes(&launcher, &runtime),
                    "The embedded Maple Client payload does not contain the Maple-UI cosmetics runtime from {}.",
                    path.display()
                );
                println!("cargo:warning=Verified Maple-UI runtime in the embedded launcher payload; the installer will not duplicate the DLL.");
                fs::write(&ui_out, []).expect("write unused installer runtime placeholder");
            }
            _ if runtime_required => {
                panic!("MAPLE_REQUIRE_UI_RUNTIME=1 but the installer payload could not be checked against a built Maple-UI native library");
            }
            _ => {
                println!("cargo:warning=Installer payload runtime was not verified; this installer build is not release-ready.");
                fs::write(&ui_out, []).expect("write empty Maple-UI runtime placeholder");
            }
        }
    } else {
        match ui_source {
            Some(path) if path.is_file() => {
                println!(
                    "cargo:warning=Embedding Maple-UI cosmetics runtime: {}",
                    path.display()
                );
                fs::copy(&path, &ui_out).expect("copy the Maple-UI cosmetics runtime");
            }
            _ if runtime_required => {
                panic!("MAPLE_REQUIRE_UI_RUNTIME=1 but MAPLE_UI_COSMETICS_LIBRARY does not name a built native library");
            }
            _ => {
                println!("cargo:warning=No Maple-UI cosmetics runtime provided; launcher previews will require a local library.");
                fs::write(&ui_out, []).expect("write empty Maple-UI runtime placeholder");
            }
        }
    }
    tauri_build::build()
}

fn contains_bytes(haystack: &[u8], needle: &[u8]) -> bool {
    !needle.is_empty()
        && haystack
            .windows(needle.len())
            .any(|window| window == needle)
}

/// File names sit uncompressed in a jar's directory, so no zip reader is needed here.
/// A mod file without Maple's Core classes stops Minecraft at start, so it does not count either.
fn is_fabric_mod(jar: &[u8]) -> bool {
    let has = |entry: &[u8]| jar.windows(entry.len()).any(|part| part == entry);
    jar.starts_with(b"PK") && has(b"fabric.mod.json") && has(b"dev/mapleclient/core/")
}

fn is_bundle(zip: &[u8]) -> bool {
    let list = b"builds.json";
    zip.starts_with(b"PK") && zip.windows(list.len()).any(|part| part == list)
}

/// The same folder also receives `maple-core-<version>-java8.jar`, the class library of the older
/// Minecraft adapters. That one is not a mod, so only the mod's own file names count.
fn find_in_libs(dir: &Path) -> Option<PathBuf> {
    let bundle = dir.join("maple-core-bundle.zip");
    if bundle.is_file() {
        return Some(bundle);
    }
    let mut jars: Vec<PathBuf> = fs::read_dir(dir)
        .ok()?
        .flatten()
        .map(|e| e.path())
        .filter(|p| {
            let name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
            (name.starts_with("maple-client-fabric-") || name.starts_with("cirrus-fabric-"))
                && name.ends_with(".jar")
                && !name.contains("-sources")
                && !name.contains("-dev")
        })
        .collect();
    jars.sort();
    jars.pop()
}

fn pack_maple_assets_zip(assets_dir: &Path, dest: &Path) -> std::io::Result<()> {
    let mut entries: Vec<(String, Vec<u8>)> = Vec::new();
    let manifest_path = assets_dir.join("manifest.json");
    if manifest_path.is_file() {
        let mut collected = Vec::new();
        collect_asset_files(assets_dir, assets_dir, &mut collected)?;
        collected.sort_by(|a, b| a.0.cmp(&b.0));
        entries = collected;
    }

    let mut out = fs::File::create(dest)?;
    let mut cd: Vec<u8> = Vec::new();
    let mut offset: u32 = 0;

    for (name, data) in &entries {
        let crc = crc32(data);
        let name_bytes = name.as_bytes();
        let name_len = name_bytes.len() as u16;
        let size = data.len() as u32;

        // Local file header (STORE, no compression)
        out.write_all(&0x0403_4B50u32.to_le_bytes())?;
        out.write_all(&20u16.to_le_bytes())?; // version needed
        out.write_all(&0u16.to_le_bytes())?; // flags
        out.write_all(&0u16.to_le_bytes())?; // compression = STORE
        out.write_all(&0u16.to_le_bytes())?; // mod time
        out.write_all(&0u16.to_le_bytes())?; // mod date
        out.write_all(&crc.to_le_bytes())?;
        out.write_all(&size.to_le_bytes())?;
        out.write_all(&size.to_le_bytes())?;
        out.write_all(&name_len.to_le_bytes())?;
        out.write_all(&0u16.to_le_bytes())?; // extra len
        out.write_all(name_bytes)?;
        out.write_all(data)?;

        // Central directory header
        cd.extend_from_slice(&0x0201_4B50u32.to_le_bytes());
        cd.extend_from_slice(&20u16.to_le_bytes()); // version made by
        cd.extend_from_slice(&20u16.to_le_bytes()); // version needed
        cd.extend_from_slice(&0u16.to_le_bytes()); // flags
        cd.extend_from_slice(&0u16.to_le_bytes()); // compression = STORE
        cd.extend_from_slice(&0u16.to_le_bytes()); // mod time
        cd.extend_from_slice(&0u16.to_le_bytes()); // mod date
        cd.extend_from_slice(&crc.to_le_bytes());
        cd.extend_from_slice(&size.to_le_bytes());
        cd.extend_from_slice(&size.to_le_bytes());
        cd.extend_from_slice(&name_len.to_le_bytes());
        cd.extend_from_slice(&0u16.to_le_bytes()); // extra len
        cd.extend_from_slice(&0u16.to_le_bytes()); // comment len
        cd.extend_from_slice(&0u16.to_le_bytes()); // disk start
        cd.extend_from_slice(&0u16.to_le_bytes()); // internal attrs
        cd.extend_from_slice(&0u32.to_le_bytes()); // external attrs
        cd.extend_from_slice(&offset.to_le_bytes());
        cd.extend_from_slice(name_bytes);

        offset = offset
            .checked_add(30 + name_bytes.len() as u32 + size)
            .expect("asset bundle exceeds ZIP32 bounds");
    }

    let cd_size = cd.len() as u32;
    let count = entries.len() as u16;
    out.write_all(&cd)?;
    out.write_all(&0x0605_4B50u32.to_le_bytes())?;
    out.write_all(&0u16.to_le_bytes())?; // disk
    out.write_all(&0u16.to_le_bytes())?; // cd disk
    out.write_all(&count.to_le_bytes())?;
    out.write_all(&count.to_le_bytes())?;
    out.write_all(&cd_size.to_le_bytes())?;
    out.write_all(&offset.to_le_bytes())?;
    out.write_all(&0u16.to_le_bytes())?; // comment len
    Ok(())
}

fn collect_asset_files(
    base: &Path,
    dir: &Path,
    out: &mut Vec<(String, Vec<u8>)>,
) -> std::io::Result<()> {
    for entry in fs::read_dir(dir)? {
        let entry = entry?;
        let path = entry.path();
        if path.is_dir() {
            collect_asset_files(base, &path, out)?;
        } else if path.is_file() {
            let rel = path
                .strip_prefix(base)
                .map(|p| p.to_string_lossy().replace('\\', "/"))
                .unwrap_or_default();
            let lower = rel.to_ascii_lowercase();
            let keep = lower == "manifest.json"
                || lower.ends_with(".png")
                || lower.ends_with(".webp")
                || lower.ends_with(".ttf")
                || lower.ends_with(".otf")
                || lower.ends_with(".json");
            if keep {
                out.push((rel, fs::read(&path)?));
            }
        }
    }
    Ok(())
}

fn crc32(data: &[u8]) -> u32 {
    let mut crc = 0xFFFF_FFFFu32;
    for &b in data {
        crc ^= b as u32;
        for _ in 0..8 {
            let mask = (crc & 1).wrapping_neg();
            crc = (crc >> 1) ^ (0xEDB8_8320 & mask);
        }
    }
    !crc
}
