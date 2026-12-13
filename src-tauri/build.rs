use std::path::{Path, PathBuf};

/// The Maple Client Fabric mod is built first (see the Windows workflow) and embedded into the launcher.
/// Set MAPLE_CORE_JAR (or legacy CIRRUS_MOD_JAR) to point at a specific jar; otherwise fabric-mod/build/libs is searched.
/// Without a jar the launcher still builds (development), and simply has no mod to install.
fn main() {
    println!("cargo:rerun-if-env-changed=MAPLE_CORE_JAR");
    println!("cargo:rerun-if-env-changed=CIRRUS_MOD_JAR");
    println!("cargo:rerun-if-changed=../fabric-mod/build/libs");
    let manifest = PathBuf::from(std::env::var("CARGO_MANIFEST_DIR").unwrap_or_default());
    let out_dir = PathBuf::from(std::env::var("OUT_DIR").expect("OUT_DIR"));
    let out = out_dir.join("maple-core.jar");
    let source = std::env::var("MAPLE_CORE_JAR")
        .ok()
        .or_else(|| std::env::var("CIRRUS_MOD_JAR").ok())
        .map(PathBuf::from)
        .or_else(|| find_in_libs(&manifest.join("../fabric-mod/build/libs")));
    match source {
        Some(path) if path.is_file() => {
            println!("cargo:warning=Embedding Maple Core Fabric mod: {}", path.display());
            std::fs::copy(&path, &out).expect("copy the Maple Core mod jar");
        }
        _ => {
            println!("cargo:warning=No Maple Core Fabric mod jar found; this build will rely on cached/downloaded Core or placeholder.");
            std::fs::write(&out, []).expect("write placeholder");
        }
    }

    println!("cargo:rerun-if-env-changed=MAPLE_INSTALLER_PAYLOAD");
    let payload_out = out_dir.join("maple-client-payload.exe");
    let payload_source = std::env::var("MAPLE_INSTALLER_PAYLOAD").ok().map(PathBuf::from);
    match payload_source {
        Some(path) if path.is_file() => {
            println!(
                "cargo:warning=Embedding Maple Client payload for standalone installer: {}",
                path.display()
            );
            std::fs::copy(&path, &payload_out).expect("copy installer payload executable");
        }
        _ => {
            std::fs::write(&payload_out, []).expect("write empty installer payload placeholder");
        }
    }
    tauri_build::build()
}

fn find_in_libs(dir: &Path) -> Option<PathBuf> {
    let mut jars: Vec<PathBuf> = std::fs::read_dir(dir)
        .ok()?
        .flatten()
        .map(|e| e.path())
        .filter(|p| {
            let name = p.file_name().and_then(|n| n.to_str()).unwrap_or("");
            (name.starts_with("maple-core-")
                || name.starts_with("maple-client-fabric-")
                || name.starts_with("cirrus-fabric-"))
                && name.ends_with(".jar")
                && !name.contains("-sources")
                && !name.contains("-dev")
        })
        .collect();
    jars.sort();
    jars.pop()
}
