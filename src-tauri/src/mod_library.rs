//! The Mod Library: which Modrinth project an installed file is, what a mod needs,
//! what does not go together, and installs that either finish completely or change nothing.
//!
//! A search result and a file in the mods folder have nothing in common but their
//! content, so files are recognised by their checksum. An install is planned first
//! (every required mod, every known conflict), downloaded next to the mods folder,
//! checked against what the mods say about themselves, and only then moved in.

use reqwest::Url;
use serde::Serialize;
use serde_json::{json, Value};
use sha2::{Digest, Sha512};
use std::collections::{HashMap, HashSet, VecDeque};
use std::fs::{self, File};
use std::io::{Cursor, Read, Seek};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::SystemTime;

use crate::maple_core::{is_core_file_name, is_core_mod_id};
use crate::mod_upload::{matches_range, range_of, split_version};
use crate::mods::{
    self, clean_mod_project, download_mod, get_json, hex, listed_name, modrinth_spec, parse_mod_versions, post_json,
    FileSpec, InstallReport, ModMeta, ModVersion, DISABLED_SUFFIX, MAX_INSTALLS, MODRINTH_API,
};

/// Names in `depends` that are not mods the player could install.
const PLATFORM_IDS: &[&str] = &["minecraft", "java", "fabricloader", "fabric-loader", "fabric_loader", "mixinextras"];
const MAX_NESTED: usize = 120;
const MAX_NESTED_BYTES: u64 = 24 * 1024 * 1024;
const MAX_BODY_CHARS: usize = 40_000;
/// Icons up to this size are kept, so listing the mods again does not open every file again.
const MAX_KEPT_ICON: usize = 64 * 1024;
const MAX_KEPT_JARS: usize = 600;

/// Where Modrinth is reached. Tests use a small server on this computer instead.
pub struct Site {
    client: reqwest::blocking::Client,
    api: String,
}

impl Site {
    pub fn modrinth() -> Result<Site, String> {
        Ok(Site { client: mods::client()?, api: MODRINTH_API.to_string() })
    }

    fn get(&self, path: &str, params: &[(&str, &str)]) -> Result<Value, String> {
        let address = format!("{}{path}", self.api);
        let url = if params.is_empty() { Url::parse(&address) } else { Url::parse_with_params(&address, params) };
        get_json(&self.client, url.map_err(|e| format!("Bad address: {e}"))?, None)
    }

    fn post(&self, path: &str, body: &Value) -> Result<Value, String> {
        let url = Url::parse(&format!("{}{path}", self.api)).map_err(|e| format!("Bad address: {e}"))?;
        post_json(&self.client, url, body)
    }

    fn project(&self, id: &str) -> Result<Value, String> {
        self.get(&format!("/project/{}", clean_mod_project(id)?), &[])
    }

    /// Versions for one Minecraft version, newest first; only Fabric ones unless `any_loader`.
    fn versions(&self, id: &str, mc: &str, any_loader: bool) -> Result<Value, String> {
        let games = json!([mc]).to_string();
        let path = format!("/project/{}/version", clean_mod_project(id)?);
        if any_loader {
            self.get(&path, &[("game_versions", games.as_str())])
        } else {
            self.get(&path, &[("game_versions", games.as_str()), ("loaders", "[\"fabric\"]")])
        }
    }

    /// Titles and icons of several projects in one request. Missing ones are left out.
    fn projects(&self, ids: &[String]) -> HashMap<String, Value> {
        if ids.is_empty() {
            return HashMap::new();
        }
        let list = json!(ids).to_string();
        self.get("/projects", &[("ids", list.as_str())])
            .ok()
            .and_then(|v| v.as_array().cloned())
            .unwrap_or_default()
            .into_iter()
            .filter_map(|p| Some((p.get("id")?.as_str()?.to_string(), p)))
            .collect()
    }
}

fn text(v: &Value, key: &str) -> Option<String> {
    v.get(key).and_then(Value::as_str).filter(|s| !s.is_empty()).map(str::to_string)
}

fn texts(v: &Value, key: &str) -> Vec<String> {
    v.get(key)
        .and_then(Value::as_array)
        .map(|l| l.iter().filter_map(Value::as_str).map(str::to_string).collect())
        .unwrap_or_default()
}

fn cdn_url(url: Option<String>) -> Option<String> {
    url.filter(|u| u.starts_with("https://cdn.modrinth.com/"))
}

// ------------------------------------------------------- files on disk

#[derive(Debug, Default, Clone)]
struct Links {
    provides: Vec<String>,
    depends: Vec<(String, String)>,
    breaks: Vec<(String, String)>,
}

/// What one jar says, kept for as long as the file does not change.
pub struct Jar {
    meta: ModMeta,
    icon_left_out: bool,
    links: Links,
    sha512: OnceLock<Option<String>>,
    nested: OnceLock<HashSet<String>>,
}

type KeptJars = HashMap<PathBuf, (u64, Option<SystemTime>, Arc<Jar>)>;

fn kept_jars() -> &'static Mutex<KeptJars> {
    static KEPT: OnceLock<Mutex<KeptJars>> = OnceLock::new();
    KEPT.get_or_init(Default::default)
}

fn entry<R: Read + Seek>(zip: &mut zip::ZipArchive<R>, name: &str, limit: u64) -> Option<Vec<u8>> {
    let file = zip.by_name(name).ok()?;
    let mut bytes = Vec::new();
    file.take(limit).read_to_end(&mut bytes).ok()?;
    Some(bytes)
}

fn fabric_json<R: Read + Seek>(zip: &mut zip::ZipArchive<R>) -> Option<Value> {
    let bytes = entry(zip, "fabric.mod.json", 512 * 1024)?;
    serde_json::from_str(String::from_utf8_lossy(&bytes).trim_start_matches('\u{feff}')).ok()
}

fn links_of(json: &Value) -> Links {
    let ranges = |key: &str| {
        json.get(key)
            .and_then(Value::as_object)
            .map(|m| m.iter().map(|(id, v)| (id.clone(), range_of(Some(v)).unwrap_or_else(|| "*".into()))).collect())
            .unwrap_or_default()
    };
    Links { provides: texts(json, "provides"), depends: ranges("depends"), breaks: ranges("breaks") }
}

/// Reads a mod file, or returns what is already known about it. `None` when it is gone.
pub fn jar(path: &Path) -> Option<Arc<Jar>> {
    let info = fs::metadata(path).ok()?;
    let (len, changed) = (info.len(), info.modified().ok());
    // Switching a mod off only renames it, so both names share one entry.
    let key = match path.to_string_lossy().strip_suffix(DISABLED_SUFFIX) {
        Some(base) => PathBuf::from(base),
        None => path.to_path_buf(),
    };
    if let Some((l, c, jar)) = kept_jars().lock().unwrap_or_else(|e| e.into_inner()).get(&key) {
        if *l == len && *c == changed {
            return Some(jar.clone());
        }
    }
    let mut meta = mods::read_meta(path);
    let icon_left_out = meta.icon.as_ref().is_some_and(|i| i.len() > MAX_KEPT_ICON);
    if icon_left_out {
        meta.icon = None;
    }
    let links = File::open(path)
        .ok()
        .and_then(|f| zip::ZipArchive::new(f).ok())
        .and_then(|mut z| fabric_json(&mut z))
        .map(|j| links_of(&j))
        .unwrap_or_default();
    let jar = Arc::new(Jar { meta, icon_left_out, links, sha512: OnceLock::new(), nested: OnceLock::new() });
    let mut kept = kept_jars().lock().unwrap_or_else(|e| e.into_inner());
    if kept.len() >= MAX_KEPT_JARS {
        kept.clear();
    }
    kept.insert(key, (len, changed, jar.clone()));
    Some(jar)
}

impl Jar {
    pub fn meta(&self, path: &Path) -> ModMeta {
        if self.icon_left_out {
            return mods::read_meta(path);
        }
        self.meta.clone()
    }

    fn sha512(&self, path: &Path) -> Option<String> {
        self.sha512
            .get_or_init(|| {
                let mut file = File::open(path).ok()?;
                let mut hash = Sha512::new();
                let mut buf = vec![0u8; 256 * 1024];
                loop {
                    match file.read(&mut buf) {
                        Ok(0) => break,
                        Ok(n) => hash.update(&buf[..n]),
                        Err(_) => return None,
                    }
                }
                Some(hex(&hash.finalize()))
            })
            .clone()
    }

    /// Ids of the mods packed inside this one (Fabric API is about fifty small mods in one file).
    fn nested(&self, path: &Path) -> &HashSet<String> {
        self.nested.get_or_init(|| {
            let mut ids = HashSet::new();
            let Some(mut zip) = File::open(path).ok().and_then(|f| zip::ZipArchive::new(f).ok()) else { return ids };
            let Some(json) = fabric_json(&mut zip) else { return ids };
            let files: Vec<String> = json
                .get("jars")
                .and_then(Value::as_array)
                .map(|l| l.iter().filter_map(|j| text(j, "file")).take(MAX_NESTED).collect())
                .unwrap_or_default();
            for file in files {
                let Some(bytes) = entry(&mut zip, &file, MAX_NESTED_BYTES) else { continue };
                let Ok(mut inner) = zip::ZipArchive::new(Cursor::new(bytes)) else { continue };
                if let Some(json) = fabric_json(&mut inner) {
                    ids.extend(text(&json, "id"));
                    ids.extend(texts(&json, "provides"));
                }
            }
            ids
        })
    }

    fn is(&self, id: &str) -> bool {
        self.meta.id.as_deref() == Some(id) || self.links.provides.iter().any(|p| p == id)
    }

    fn name(&self) -> String {
        self.meta.name.clone().or_else(|| self.meta.id.clone()).unwrap_or_else(|| "A mod".to_string())
    }
}

/// One file in the mods folder, or one that is about to be put there.
#[derive(Clone)]
struct OnDisk {
    file: String,
    path: PathBuf,
    on: bool,
    core: bool,
    jar: Arc<Jar>,
    known: Option<Known>,
}

impl OnDisk {
    fn name(&self) -> String {
        if self.core {
            "Maple".to_string()
        } else if self.jar.meta.name.is_some() {
            self.jar.name()
        } else {
            self.file.trim_end_matches(DISABLED_SUFFIX).to_string()
        }
    }
}

fn scan(mods_dir: &Path) -> Vec<OnDisk> {
    let mut out: Vec<OnDisk> = fs::read_dir(mods_dir)
        .map(|rd| {
            rd.filter_map(Result::ok)
                .filter_map(|e| {
                    let file = e.file_name().to_string_lossy().to_string();
                    let lower = file.to_ascii_lowercase();
                    let on = lower.ends_with(".jar");
                    if !(on || lower.ends_with(".jar.disabled")) || !e.path().is_file() {
                        return None;
                    }
                    let jar = jar(&e.path())?;
                    let core = is_core_file_name(&file) || jar.meta.id.as_deref().is_some_and(is_core_mod_id);
                    Some(OnDisk { path: e.path(), file, on, core, jar, known: None })
                })
                .collect()
        })
        .unwrap_or_default();
    out.sort_by_key(|m| m.file.to_lowercase());
    out
}

/// `None` when either side is not a plain version, so nothing can be said for sure.
fn holds(range: &str, version: Option<&str>) -> Option<bool> {
    let range = range.trim();
    if range.is_empty() || range == "*" {
        return Some(true);
    }
    let version = version?;
    split_version(version)?;
    for token in range.replace("||", " ").split(|c: char| c == ',' || c.is_whitespace()).filter(|t| !t.is_empty()) {
        let plain = token.trim_start_matches(['>', '<', '=', '~', '^']);
        if !plain.contains(['x', 'X', '*']) && !plain.is_empty() {
            split_version(plain)?;
        }
    }
    Some(matches_range(range, version))
}

// --------------------------------------------------- what the site knows

/// The published version a file is, found by the file's checksum.
#[derive(Debug, Clone)]
struct Known {
    project: String,
    version: String,
    number: String,
    kind: String,
    published: String,
    incompatible: Vec<(Option<String>, Option<String>)>,
}

fn known_from(v: &Value) -> Option<Known> {
    Some(Known {
        project: text(v, "project_id")?,
        version: text(v, "id")?,
        number: text(v, "version_number").unwrap_or_default(),
        kind: text(v, "version_type").unwrap_or_else(|| "release".into()),
        published: text(v, "date_published").unwrap_or_default(),
        incompatible: dependencies(v, "incompatible"),
    })
}

/// (project, version) pairs of one kind of dependency.
fn dependencies(v: &Value, kind: &str) -> Vec<(Option<String>, Option<String>)> {
    v.get("dependencies")
        .and_then(Value::as_array)
        .map(|l| {
            l.iter()
                .filter(|d| d.get("dependency_type").and_then(Value::as_str) == Some(kind))
                .map(|d| (text(d, "project_id"), text(d, "version_id")))
                .filter(|(p, v)| p.is_some() || v.is_some())
                .collect()
        })
        .unwrap_or_default()
}

/// Looks up files by checksum. A published file never changes, so answers are kept.
fn look_up(site: &Site, hashes: &[String]) -> Result<HashMap<String, Known>, String> {
    static KEPT: OnceLock<Mutex<HashMap<String, Known>>> = OnceLock::new();
    let kept = KEPT.get_or_init(Default::default);
    let mut found = HashMap::new();
    let mut ask = Vec::new();
    {
        let kept = kept.lock().unwrap_or_else(|e| e.into_inner());
        for hash in hashes {
            match kept.get(hash) {
                Some(k) => {
                    found.insert(hash.clone(), k.clone());
                }
                None => ask.push(hash.clone()),
            }
        }
    }
    if !ask.is_empty() {
        let answer = site.post("/version_files", &json!({ "hashes": ask, "algorithm": "sha512" }))?;
        let mut kept = kept.lock().unwrap_or_else(|e| e.into_inner());
        for (hash, version) in answer.as_object().into_iter().flatten() {
            if let Some(k) = known_from(version) {
                kept.insert(hash.to_lowercase(), k.clone());
                found.insert(hash.to_lowercase(), k);
            }
        }
    }
    Ok(found)
}

fn identify(site: &Site, mods: &mut [OnDisk]) -> Result<(), String> {
    // Files are read a few at a time: hashing is what takes long the first time.
    for part in mods.chunks(4) {
        std::thread::scope(|s| {
            for m in part.iter().filter(|m| !m.core) {
                s.spawn(|| m.jar.sha512(&m.path));
            }
        });
    }
    let hashes: Vec<String> = mods.iter().filter(|m| !m.core).filter_map(|m| m.jar.sha512(&m.path)).collect();
    let known = look_up(site, &hashes)?;
    for m in mods.iter_mut().filter(|m| !m.core) {
        m.known = m.jar.sha512(&m.path).and_then(|h| known.get(&h).cloned());
    }
    Ok(())
}

// ------------------------------------------------------ installed state

#[derive(Serialize, Debug, Clone, Default, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct LibraryEntry {
    pub file_name: String,
    pub project_id: Option<String>,
    pub version_id: Option<String>,
    pub version_name: Option<String>,
    pub update: Option<ModVersion>,
    /// Switched-on mods that stop working without this one.
    pub needed_by: Vec<String>,
    /// Why Minecraft would not start, or not work well, with this mod as things are.
    pub problems: Vec<String>,
}

#[derive(Serialize, Debug, Clone, Default, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct LibraryState {
    /// `false` when the site could not be asked; then projects and updates are unknown.
    pub online: bool,
    pub message: Option<String>,
    /// Whether newer versions were looked up this time.
    pub checked: bool,
    pub mods: Vec<LibraryEntry>,
}

/// Which switched-on mods offer `id`, directly or packed inside.
fn providers<'a>(mods: &'a [OnDisk], id: &str) -> Vec<&'a OnDisk> {
    let direct: Vec<&OnDisk> = mods.iter().filter(|m| m.on && m.jar.is(id)).collect();
    if !direct.is_empty() {
        return direct;
    }
    mods.iter().filter(|m| m.on && m.jar.nested(&m.path).contains(id)).collect()
}

fn needed_by(mods: &[OnDisk], target: &OnDisk) -> Vec<String> {
    mods.iter()
        .filter(|m| m.on && m.file != target.file)
        .filter(|m| {
            m.jar.links.depends.iter().filter(|(id, _)| !PLATFORM_IDS.contains(&id.as_str())).any(|(id, _)| {
                // Two mods that both offer it can stand in for each other.
                matches!(providers(mods, id).as_slice(), [only] if only.file == target.file)
            })
        })
        .map(OnDisk::name)
        .collect()
}

fn problems(mods: &[OnDisk], m: &OnDisk, mc: &str) -> Vec<String> {
    let mut out = Vec::new();
    if !m.on {
        return out;
    }
    if let Some(id) = m.jar.meta.id.as_deref() {
        if let Some(other) = mods.iter().find(|o| o.on && o.file != m.file && o.jar.meta.id.as_deref() == Some(id)) {
            out.push(format!("Installed twice, also as {}. Remove one of them.", other.file));
        }
    }
    for (id, range) in &m.jar.links.depends {
        if id == "minecraft" {
            if holds(range, Some(mc)) == Some(false) {
                out.push(format!("Made for Minecraft {range}, not {mc}."));
            }
        } else if !PLATFORM_IDS.contains(&id.as_str()) {
            match providers(mods, id).first() {
                None => {
                    let off = mods.iter().find(|o| !o.on && o.jar.is(id));
                    out.push(match off {
                        Some(o) => format!("Needs {}, which is switched off.", o.name()),
                        None => format!("Needs the mod “{id}”, which is not installed."),
                    });
                }
                Some(p) if p.jar.is(id) && holds(range, p.jar.meta.version.as_deref()) == Some(false) => {
                    out.push(format!(
                        "Needs {} {range}, but {} is installed.",
                        p.name(),
                        p.jar.meta.version.as_deref().unwrap_or("another version")
                    ));
                }
                Some(_) => {}
            }
        }
    }
    for (id, range) in &m.jar.links.breaks {
        for other in mods.iter().filter(|o| o.on && o.file != m.file && o.jar.meta.id.as_deref() == Some(id)) {
            if holds(range, other.jar.meta.version.as_deref()) == Some(true) {
                out.push(format!("Does not work together with {}.", other.name()));
            }
        }
    }
    if let Some(known) = &m.known {
        for other in mods.iter().filter(|o| o.on && o.file != m.file) {
            let text = format!("Does not work together with {}.", other.name());
            if other.known.as_ref().is_some_and(|o| listed_as_incompatible(&known.incompatible, o)) && !out.contains(&text) {
                out.push(text);
            }
        }
    }
    out
}

fn listed_as_incompatible(list: &[(Option<String>, Option<String>)], other: &Known) -> bool {
    list.iter().any(|(project, version)| match version {
        Some(v) => *v == other.version,
        None => project.as_deref() == Some(other.project.as_str()),
    })
}

/// The newest released version of each project whose newest version is a test version.
/// The answer is kept per test version: a newer release gets another newest version and is asked for anew.
fn released(site: &Site, wanted: &[(String, String)], mc: &str) -> HashMap<String, Value> {
    type Kept = HashMap<(String, String, String), Option<Value>>;
    static KEPT: OnceLock<Mutex<Kept>> = OnceLock::new();
    let kept = KEPT.get_or_init(Default::default);
    let key = |test: &str| (site.api.clone(), mc.to_string(), test.to_string());
    let missing: Vec<&(String, String)> = {
        let kept = kept.lock().unwrap_or_else(|e| e.into_inner());
        wanted.iter().filter(|(_, test)| !kept.contains_key(&key(test))).collect()
    };
    for part in missing.chunks(6) {
        std::thread::scope(|s| {
            for (project, test) in part {
                s.spawn(|| {
                    let Ok(list) = site.versions(project, mc, false) else { return };
                    let found = list
                        .as_array()
                        .and_then(|l| l.iter().find(|v| text(v, "version_type").as_deref() == Some("release")).cloned());
                    kept.lock().unwrap_or_else(|e| e.into_inner()).insert(key(test), found);
                });
            }
        });
    }
    let kept = kept.lock().unwrap_or_else(|e| e.into_inner());
    wanted.iter().filter_map(|(_, test)| Some((test.clone(), kept.get(&key(test))?.clone()?))).collect()
}

/// Newer versions for identified mods. A released mod is only offered released versions.
fn newer(site: &Site, mods: &[OnDisk], mc: &str) -> Result<HashMap<String, ModVersion>, String> {
    let by_hash: HashMap<String, &Known> =
        mods.iter().filter_map(|m| Some((m.jar.sha512(&m.path)?, m.known.as_ref()?))).collect();
    let mut out = HashMap::new();
    if by_hash.is_empty() {
        return Ok(out);
    }
    let hashes: Vec<&String> = by_hash.keys().collect();
    let answer = site.post(
        "/version_files/update",
        &json!({ "hashes": hashes, "algorithm": "sha512", "loaders": ["fabric"], "game_versions": [mc] }),
    )?;
    let needs_released = |now: &Known, latest: &Value| now.kind == "release" && text(latest, "version_type").as_deref() != Some("release");
    let tests: Vec<(String, String)> = answer
        .as_object()
        .into_iter()
        .flatten()
        .filter_map(|(hash, latest)| {
            let now = by_hash.get(&hash.to_lowercase())?;
            needs_released(now, latest).then_some((now.project.clone(), text(latest, "id")?))
        })
        .collect();
    let releases = released(site, &tests, mc);
    for (hash, latest) in answer.as_object().into_iter().flatten() {
        let hash = hash.to_lowercase();
        let Some(now) = by_hash.get(&hash) else { continue };
        let mut latest = latest.clone();
        if needs_released(now, &latest) {
            // The newest one is a test version; offer the newest released one instead.
            match text(&latest, "id").and_then(|id| releases.get(&id)) {
                Some(v) => latest = v.clone(),
                None => continue,
            }
        }
        let newer = text(&latest, "id").is_some_and(|id| id != now.version)
            && text(&latest, "date_published").is_some_and(|d| d > now.published);
        if newer {
            if let Some(v) = parse_mod_versions(&Value::Array(vec![latest])).pop() {
                out.insert(hash, v);
            }
        }
    }
    Ok(out)
}

/// Everything the library knows about the installed mods of one instance.
pub fn state(site: Result<Site, String>, mods_dir: &Path, mc: &str, check_updates: bool) -> LibraryState {
    let mut mods = scan(mods_dir);
    let mut out = LibraryState::default();
    let mut updates = HashMap::new();
    if mods.iter().all(|m| m.core) {
        out.online = true;
        out.checked = check_updates;
    } else {
        let asked = site.and_then(|site| {
            identify(&site, &mut mods)?;
            if check_updates {
                updates = newer(&site, &mods, mc)?;
                out.checked = true;
            }
            Ok(())
        });
        out.online = asked.is_ok();
        out.message = asked.err();
    }
    out.mods = mods
        .iter()
        .filter(|m| !m.core)
        .map(|m| LibraryEntry {
            file_name: m.file.clone(),
            project_id: m.known.as_ref().map(|k| k.project.clone()),
            version_id: m.known.as_ref().map(|k| k.version.clone()),
            version_name: m.known.as_ref().map(|k| k.number.clone()),
            update: m.jar.sha512.get().and_then(|h| h.as_ref()).and_then(|h| updates.get(h).cloned()),
            needed_by: if m.on { needed_by(&mods, m) } else { Vec::new() },
            problems: problems(&mods, m, mc),
        })
        .collect();
    out
}

/// A shader or resource pack zip and the project it came from, if the site knows it.
#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct LibraryFile {
    pub file_name: String,
    pub size: u64,
    pub project_id: Option<String>,
    pub version_name: Option<String>,
}

pub fn files(site: Result<Site, String>, dir: &Path) -> Vec<LibraryFile> {
    let mut found: Vec<(LibraryFile, Option<String>)> = fs::read_dir(dir)
        .map(|rd| {
            rd.filter_map(Result::ok)
                .filter_map(|e| {
                    let file_name = e.file_name().to_string_lossy().to_string();
                    let info = e.metadata().ok()?;
                    if !info.is_file() || !file_name.to_ascii_lowercase().ends_with(".zip") {
                        return None;
                    }
                    let hash = jar(&e.path()).and_then(|j| j.sha512(&e.path()));
                    Some((LibraryFile { file_name, size: info.len(), project_id: None, version_name: None }, hash))
                })
                .collect()
        })
        .unwrap_or_default();
    let hashes: Vec<String> = found.iter().filter_map(|(_, h)| h.clone()).collect();
    if let Ok(known) = site.and_then(|s| look_up(&s, &hashes)) {
        for (file, hash) in &mut found {
            if let Some(k) = hash.as_ref().and_then(|h| known.get(h)) {
                file.project_id = Some(k.project.clone());
                file.version_name = Some(k.number.clone());
            }
        }
    }
    let mut out: Vec<LibraryFile> = found.into_iter().map(|(f, _)| f).collect();
    out.sort_by_key(|f| f.file_name.to_lowercase());
    out
}

// -------------------------------------------------------------- details

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct DependencyInfo {
    pub project_id: String,
    pub title: String,
    pub icon_url: Option<String>,
    /// `required`, `optional`, `incompatible` or `embedded`.
    pub kind: String,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Picture {
    pub url: String,
    pub title: Option<String>,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct ModDetails {
    pub id: String,
    pub title: String,
    pub description: String,
    /// The project's own page text, in Markdown.
    pub body: String,
    pub author: String,
    pub downloads: u64,
    pub followers: u64,
    pub icon_url: Option<String>,
    pub page_url: Option<String>,
    pub updated: Option<String>,
    pub published: Option<String>,
    pub license: Option<String>,
    pub categories: Vec<String>,
    pub client_side: Option<String>,
    pub server_side: Option<String>,
    pub gallery: Vec<Picture>,
    pub game_versions: Vec<String>,
    pub loaders: Vec<String>,
    /// The version an install would take now; `None` means there is none for this Minecraft version.
    pub latest: Option<ModVersion>,
    pub file_name: Option<String>,
    pub file_size: Option<u64>,
    pub dependencies: Vec<DependencyInfo>,
}

/// The version an install takes: the newest release, or the newest one when nothing was released yet.
fn best_version(list: &Value) -> Option<&Value> {
    let list = list.as_array()?;
    list.iter().find(|v| text(v, "version_type").as_deref() == Some("release")).or_else(|| list.first())
}

fn primary_file(version: &Value) -> Option<&Value> {
    let files = version.get("files")?.as_array()?;
    files.iter().find(|f| f.get("primary").and_then(Value::as_bool) == Some(true)).or_else(|| files.first())
}

pub fn details(site: &Site, id: &str, mc: &str, shader: bool) -> Result<ModDetails, String> {
    let id = clean_mod_project(id)?;
    let (project, versions, members) = std::thread::scope(|s| {
        let versions = s.spawn(|| site.versions(id, mc, shader));
        let members = s.spawn(|| site.get(&format!("/project/{id}/members"), &[]));
        let project = site.project(id);
        (project, versions.join(), members.join())
    });
    let project = project?;
    let versions = versions.map_err(|_| "The request stopped unexpectedly.".to_string())??;
    let author = members
        .ok()
        .and_then(Result::ok)
        .and_then(|m| {
            let list = m.as_array()?.clone();
            let owner = list.iter().find(|x| x.get("is_owner").and_then(Value::as_bool) == Some(true) || text(x, "role").as_deref() == Some("Owner"));
            text(owner.or(list.first())?.get("user")?, "username")
        })
        .unwrap_or_default();
    let latest = best_version(&versions);
    let file = latest.and_then(primary_file);
    let mut wanted: Vec<(String, String)> = Vec::new();
    if let Some(v) = latest {
        for kind in ["required", "optional", "incompatible", "embedded"] {
            for (p, _) in dependencies(v, kind) {
                if let Some(p) = p.filter(|p| wanted.len() < 24 && !wanted.iter().any(|(w, _)| w == p)) {
                    wanted.push((p, kind.to_string()));
                }
            }
        }
    }
    let info = site.projects(&wanted.iter().map(|(p, _)| p.clone()).collect::<Vec<_>>());
    let page = if shader { "shader" } else { "mod" };
    Ok(ModDetails {
        id: text(&project, "id").unwrap_or_else(|| id.to_string()),
        title: text(&project, "title").unwrap_or_default(),
        description: text(&project, "description").unwrap_or_default(),
        body: text(&project, "body").unwrap_or_default().chars().take(MAX_BODY_CHARS).collect(),
        author,
        downloads: project.get("downloads").and_then(Value::as_u64).unwrap_or(0),
        followers: project.get("followers").and_then(Value::as_u64).unwrap_or(0),
        icon_url: cdn_url(text(&project, "icon_url")),
        page_url: text(&project, "slug").map(|s| format!("https://modrinth.com/{page}/{s}")),
        updated: text(&project, "updated"),
        published: text(&project, "published"),
        license: project.get("license").and_then(|l| text(l, "name").or_else(|| text(l, "id"))),
        categories: mods::known_categories(&project),
        client_side: mods::side(&project, "client_side"),
        server_side: mods::side(&project, "server_side"),
        gallery: project
            .get("gallery")
            .and_then(Value::as_array)
            .map(|l| {
                l.iter()
                    .filter_map(|g| Some(Picture { url: cdn_url(text(g, "url"))?, title: text(g, "title") }))
                    .take(8)
                    .collect()
            })
            .unwrap_or_default(),
        game_versions: texts(&project, "game_versions"),
        loaders: texts(&project, "loaders"),
        file_name: file.and_then(|f| text(f, "filename")),
        file_size: file.and_then(|f| f.get("size")).and_then(Value::as_u64),
        latest: latest.and_then(|v| parse_mod_versions(&Value::Array(vec![v.clone()])).pop()),
        dependencies: wanted
            .into_iter()
            .filter_map(|(project_id, kind)| {
                let p = info.get(&project_id)?;
                Some(DependencyInfo {
                    title: text(p, "title")?,
                    icon_url: cdn_url(text(p, "icon_url")),
                    project_id,
                    kind,
                })
            })
            .collect(),
    })
}

/// The project's page on Modrinth. Only that site, only a plain id.
pub fn page_address(kind: &str, id: &str) -> Result<String, String> {
    if !matches!(kind, "mod" | "shader" | "resourcepack") {
        return Err("That page cannot be opened from here.".to_string());
    }
    Ok(format!("https://modrinth.com/{kind}/{}", clean_mod_project(id)?))
}

// ----------------------------------------------------------- installing

struct Item {
    project: String,
    title: Option<String>,
    number: String,
    spec: FileSpec,
    size: Option<u64>,
    /// The project that needs this one; `None` for what the player chose.
    required_by: Option<String>,
    known: Known,
    /// (project, version) of everything it requires.
    needs: Vec<(Option<String>, Option<String>)>,
    /// Files in the mods folder this one takes the place of.
    replaces: Vec<String>,
    keep_off: bool,
}

#[derive(Default)]
struct Plan {
    items: Vec<Item>,
    present: Vec<String>,
    enable: Vec<String>,
}

#[derive(Serialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct PlanItem {
    pub project_id: String,
    pub title: String,
    pub version_name: String,
    pub size: Option<u64>,
    pub required: bool,
    pub replaces: Vec<String>,
}

/// What an install would do, shown before it is done.
#[derive(Serialize, Debug, Clone, PartialEq, Default)]
#[serde(rename_all = "camelCase")]
pub struct PlanPreview {
    pub items: Vec<PlanItem>,
    pub present: Vec<String>,
    pub enable: Vec<String>,
    /// Reasons it cannot be installed as things are.
    pub conflicts: Vec<String>,
}

fn title_of(site: &Site, id: &str) -> String {
    site.project(id).ok().and_then(|p| text(&p, "title")).unwrap_or_else(|| id.to_string())
}

/// Picks the version to install. `Err` says in plain words why there is none.
fn choose(site: &Site, project: &str, version: Option<&str>, mc: &str) -> Result<Option<Value>, String> {
    if let Some(v) = version {
        let v = clean_mod_project(v).map_err(|_| "That mod version looks wrong.".to_string())?;
        return site.get(&format!("/project/{}/version/{v}", clean_mod_project(project)?), &[]).map(Some);
    }
    Ok(best_version(&site.versions(project, mc, false)?).cloned())
}

fn make_item(site: &Site, plan: &Plan, project: &str, version: Option<&str>, mc: &str, required_by: Option<&str>) -> Result<Item, String> {
    let Some(chosen) = choose(site, project, version, mc)? else {
        return Err(match required_by {
            Some(parent) => {
                let parent = plan.items.iter().find(|i| i.project == parent).map(|i| title_of(site, &i.project));
                format!(
                    "{} needs {}, which has no version for Minecraft {mc} yet. Nothing was installed.",
                    parent.unwrap_or_else(|| "This mod".into()),
                    title_of(site, project)
                )
            }
            None => format!("No version of this mod is available for Minecraft {mc} with Fabric."),
        });
    };
    let games = texts(&chosen, "game_versions");
    let loaders = texts(&chosen, "loaders");
    if !games.is_empty() && !games.iter().any(|g| g == mc) {
        return Err(format!("This version was not made for Minecraft {mc}, so it was not installed."));
    }
    if !loaders.is_empty() && !loaders.iter().any(|l| l == "fabric") {
        return Err("This version was not made for Fabric, so it was not installed.".to_string());
    }
    let size = primary_file(&chosen).and_then(|f| f.get("size")).and_then(Value::as_u64);
    let (spec, _) = modrinth_spec(&Value::Array(vec![chosen.clone()]))?;
    let known = known_from(&chosen).unwrap_or(Known {
        project: project.to_string(),
        version: text(&chosen, "id").unwrap_or_default(),
        number: text(&chosen, "version_number").unwrap_or_default(),
        kind: "release".into(),
        published: String::new(),
        incompatible: dependencies(&chosen, "incompatible"),
    });
    Ok(Item {
        project: known.project.clone(),
        title: None,
        number: known.number.clone(),
        spec,
        size,
        required_by: required_by.map(str::to_string),
        known,
        needs: dependencies(&chosen, "required"),
        replaces: Vec::new(),
        keep_off: false,
    })
}

/// Works out everything an install has to do, without changing anything.
fn resolve(
    site: &Site,
    project: &str,
    version: Option<&str>,
    mc: &str,
    installed: &[OnDisk],
    replace: &[String],
) -> Result<Plan, String> {
    let mut plan = Plan::default();
    let mut queue: VecDeque<(String, Option<String>)> = VecDeque::from([(project.to_string(), None)]);
    let mut seen: HashSet<String> = HashSet::new();
    while let Some((id, parent)) = queue.pop_front() {
        if !seen.insert(id.clone()) || plan.items.iter().any(|i| i.project == id) {
            continue;
        }
        if plan.items.len() >= MAX_INSTALLS {
            return Err("This mod needs too many other mods, so nothing was installed.".to_string());
        }
        let root = parent.is_none();
        let mine = |p: &str| -> Vec<&OnDisk> {
            installed.iter().filter(|m| m.known.as_ref().is_some_and(|k| k.project == p)).collect()
        };
        if !root {
            if let Some(there) = mine(&id).first() {
                note_present(&mut plan, there);
                continue;
            }
        }
        let mut item = make_item(site, &plan, &id, if root { version } else { None }, mc, parent.as_deref())?;
        seen.insert(item.project.clone());
        let same = mine(&item.project);
        let base = |m: &OnDisk| listed_name(&m.file).map(|(b, _)| b).unwrap_or_default();
        let exact = same.iter().find(|m| m.known.as_ref().is_some_and(|k| k.version == item.known.version));
        // Asked for in general, any installed version counts; asked for exactly, only that one does.
        if let Some(there) = exact.or(if version.is_none() || !root { same.first() } else { None }) {
            if replace.iter().all(|r| *r == there.file) {
                note_present(&mut plan, there);
                // The mod itself stays as it is, but something it needs may have been removed since.
                if root && exact.is_some() {
                    for dep in required_projects(site, &item) {
                        queue.push_back((dep, Some(item.project.clone())));
                    }
                }
                continue;
            }
        }
        if root {
            let named = installed.iter().filter(|m| !m.core && replace.iter().any(|r| listed_name(r).is_ok_and(|(b, _)| b == base(m))));
            let mut old: Vec<&OnDisk> = named.collect();
            for m in same {
                if !old.iter().any(|o| o.file == m.file) {
                    old.push(m);
                }
            }
            item.keep_off = !old.is_empty() && old.iter().all(|m| !m.on);
            item.replaces = old.iter().map(|m| m.file.clone()).collect();
        }
        if let Some(there) = installed.iter().find(|m| base(m).eq_ignore_ascii_case(&item.spec.name) && !item.replaces.contains(&m.file)) {
            note_present(&mut plan, there);
            continue;
        }
        // What a switched-off mod needs can wait until it is switched on.
        if !item.keep_off {
            for dep in required_projects(site, &item) {
                queue.push_back((dep, Some(item.project.clone())));
            }
        }
        plan.items.push(item);
    }
    let titles = site.projects(&plan.items.iter().map(|i| i.project.clone()).collect::<Vec<_>>());
    for item in &mut plan.items {
        item.title = titles.get(&item.project).and_then(|p| text(p, "title"));
    }
    Ok(plan)
}

fn note_present(plan: &mut Plan, there: &OnDisk) {
    let list = if there.on { &mut plan.present } else { &mut plan.enable };
    if !list.contains(&there.file) {
        list.push(there.file.clone());
    }
}

/// The projects a mod requires. Some authors only name a version, so its project is looked up.
fn required_projects(site: &Site, item: &Item) -> Vec<String> {
    let mut out: Vec<String> = Vec::new();
    for (project, version) in &item.needs {
        let id = project.clone().or_else(|| {
            let v = clean_mod_project(version.as_deref()?).ok()?;
            text(&site.get(&format!("/version/{v}"), &[]).ok()?, "project_id")
        });
        if let Some(id) = id.filter(|id| *id != item.project && !out.contains(id)) {
            out.push(id);
        }
    }
    out
}

fn label(item: &Item) -> String {
    item.title.clone().unwrap_or_else(|| item.spec.name.trim_end_matches(".jar").to_string())
}

/// Pairs that the authors say do not go together, among what stays and what is new.
fn declared_conflicts(plan: &Plan, installed: &[OnDisk]) -> Vec<String> {
    let mut out = Vec::new();
    let gone: Vec<&String> = plan.items.iter().flat_map(|i| &i.replaces).collect();
    for item in plan.items.iter().filter(|i| !i.keep_off) {
        for m in installed.iter().filter(|m| m.on && !gone.contains(&&m.file)) {
            let Some(k) = &m.known else { continue };
            if listed_as_incompatible(&item.known.incompatible, k) || listed_as_incompatible(&k.incompatible, &item.known) {
                out.push(format!(
                    "{} does not work together with {}, which is installed. Switch {} off or remove it first.",
                    label(item),
                    m.name(),
                    m.name()
                ));
            }
        }
        for other in plan.items.iter().filter(|o| o.project != item.project) {
            if listed_as_incompatible(&item.known.incompatible, &other.known) {
                out.push(format!("{} and {} do not work together.", label(item), label(other)));
            }
        }
    }
    out
}

/// What would happen, for the details view.
pub fn preview(site: &Site, project: &str, version: Option<&str>, mc: &str, mods_dir: &Path, replace: &[String]) -> Result<PlanPreview, String> {
    let mut installed = scan(mods_dir);
    identify(site, &mut installed)?;
    let plan = resolve(site, project, version, mc, &installed, replace)?;
    let name = |f: &String| installed.iter().find(|m| m.file == *f).map(OnDisk::name).unwrap_or_else(|| f.clone());
    Ok(PlanPreview {
        conflicts: declared_conflicts(&plan, &installed),
        present: plan.present.iter().map(name).collect(),
        enable: plan.enable.iter().map(name).collect(),
        items: plan
            .items
            .iter()
            .map(|i| PlanItem {
                project_id: i.project.clone(),
                title: label(i),
                version_name: i.number.clone(),
                size: i.size,
                required: i.required_by.is_some(),
                replaces: i.replaces.clone(),
            })
            .collect(),
    })
}

/// A folder next to the mods folder for files that are not checked yet; gone when dropped.
struct Staging(PathBuf);

impl Staging {
    fn beside(mods_dir: &Path) -> Result<Staging, String> {
        static NEXT: AtomicU64 = AtomicU64::new(0);
        let parent = mods_dir.parent().ok_or("The instance folder could not be found.")?;
        let dir = parent.join(format!(".maple-install-{}-{}", std::process::id(), NEXT.fetch_add(1, Ordering::Relaxed)));
        fs::create_dir_all(dir.join("old")).map_err(|e| format!("Could not prepare the download: {e}"))?;
        Ok(Staging(dir))
    }
}

impl Drop for Staging {
    fn drop(&mut self) {
        // A file that could not be put back must not be deleted with the folder.
        let old_left = fs::read_dir(self.0.join("old")).is_ok_and(|mut d| d.next().is_some());
        if !old_left {
            let _ = fs::remove_dir_all(&self.0);
        }
    }
}

fn fetch(site: &Site, items: &[Item], staging: &Path) -> Result<(), String> {
    for part in items.chunks(4) {
        let results: Vec<Result<(), String>> = std::thread::scope(|s| {
            let running: Vec<_> = part
                .iter()
                .filter(|i| !staging.join(&i.spec.name).is_file())
                .map(|i| {
                    s.spawn(move || {
                        download_mod(&site.client, &i.spec, &staging.join(&i.spec.name))
                            .map_err(|e| format!("{}: {e} Nothing was changed.", label(i)))
                    })
                })
                .collect();
            running
                .into_iter()
                .map(|r| r.join().unwrap_or_else(|_| Err("The download stopped unexpectedly.".to_string())))
                .collect()
        });
        results.into_iter().collect::<Result<Vec<_>, _>>()?;
    }
    Ok(())
}

/// The mods folder as it would be after the install.
fn afterwards(plan: &Plan, installed: &[OnDisk], staging: &Path) -> Result<Vec<OnDisk>, String> {
    let gone: Vec<&String> = plan.items.iter().flat_map(|i| &i.replaces).collect();
    let mut out: Vec<OnDisk> = installed.iter().filter(|m| !gone.contains(&&m.file)).cloned().collect();
    for m in &mut out {
        m.on = m.on || plan.enable.contains(&m.file);
    }
    for item in &plan.items {
        let path = staging.join(&item.spec.name);
        let jar = jar(&path).ok_or("A downloaded mod could not be read.")?;
        out.push(OnDisk { file: item.spec.name.clone(), path, on: !item.keep_off, core: false, jar, known: Some(item.known.clone()) });
    }
    Ok(out)
}

enum Verdict {
    Fine(Vec<String>),
    /// A mod that is installed has to be updated too: its project and file.
    Update(String, String),
}

/// Compares what the downloaded mods say about themselves with everything that will be there.
fn verify(plan: &Plan, installed: &[OnDisk], after: &[OnDisk], mc: &str) -> Result<Verdict, String> {
    let is_new = |m: &OnDisk| plan.items.iter().any(|i| i.spec.name == m.file);
    let mut warnings = Vec::new();
    for m in after.iter().filter(|m| m.on && is_new(m)) {
        if let Some(id) = m.jar.meta.id.as_deref() {
            if is_core_mod_id(id) {
                return Err("Maple's own mod is part of the launcher and cannot be installed from here.".to_string());
            }
            if let Some(other) = after.iter().find(|o| o.on && o.file != m.file && o.jar.meta.id.as_deref() == Some(id)) {
                return Err(format!(
                    "{} is already installed as {}, from somewhere else. Remove that file first. Nothing was changed.",
                    m.name(),
                    other.file
                ));
            }
        }
        for (id, range) in &m.jar.links.depends {
            if id == "minecraft" {
                if holds(range, Some(mc)) == Some(false) {
                    return Err(format!("{} says it needs Minecraft {range}, not {mc}. Nothing was changed.", m.name()));
                }
                continue;
            }
            if PLATFORM_IDS.contains(&id.as_str()) {
                continue;
            }
            match providers(after, id).first() {
                None => warnings.push(format!("{} also needs the mod “{id}”, which could not be found automatically.", m.name())),
                Some(p) if p.jar.is(id) && holds(range, p.jar.meta.version.as_deref()) == Some(false) => {
                    if let (false, Some(k)) = (is_new(p), &p.known) {
                        return Ok(Verdict::Update(k.project.clone(), p.file.clone()));
                    }
                    return Err(format!(
                        "{} needs {} {range}, but {} is there. Nothing was changed.",
                        m.name(),
                        p.name(),
                        p.jar.meta.version.as_deref().unwrap_or("another version")
                    ));
                }
                Some(_) => {}
            }
        }
    }
    for m in after.iter().filter(|m| m.on) {
        for (id, range) in &m.jar.links.breaks {
            for other in after.iter().filter(|o| o.on && o.file != m.file && o.jar.meta.id.as_deref() == Some(id)) {
                if (is_new(m) || is_new(other)) && holds(range, other.jar.meta.version.as_deref()) == Some(true) {
                    return Err(format!("{} does not work together with {} {}. Nothing was changed.", m.name(), other.name(), other.jar.meta.version.as_deref().unwrap_or("")).replace(" . Nothing", ". Nothing"));
                }
            }
        }
        if is_new(m) {
            continue;
        }
        // A new version may be too new for a mod that stays. A mismatch that was there before does not count.
        for (id, range) in &m.jar.links.depends {
            for p in after.iter().filter(|p| p.on && is_new(p) && p.jar.is(id)) {
                let was_fine = installed.iter().find(|o| o.on && o.jar.is(id)).is_none_or(|o| holds(range, o.jar.meta.version.as_deref()) != Some(false));
                if was_fine && holds(range, p.jar.meta.version.as_deref()) == Some(false) {
                    return Err(format!(
                        "{} needs {} {range}, so it would stop working with version {}. Nothing was changed.",
                        m.name(),
                        p.name(),
                        p.jar.meta.version.as_deref().unwrap_or("?")
                    ));
                }
            }
        }
    }
    warnings.dedup();
    Ok(Verdict::Fine(warnings))
}

/// Moves everything into place, or puts everything back when one step fails.
fn apply(plan: &Plan, mods_dir: &Path, staging: &Path) -> Result<InstallReport, String> {
    let mut report = InstallReport { present: plan.present.clone(), ..Default::default() };
    let mut undo: Vec<(PathBuf, PathBuf)> = Vec::new();
    let step = |from: PathBuf, to: PathBuf, undo: &mut Vec<(PathBuf, PathBuf)>| -> Result<(), String> {
        if to.exists() {
            return Err(format!("{} is already there.", to.file_name().unwrap_or_default().to_string_lossy()));
        }
        fs::rename(&from, &to).map_err(|e| {
            format!("{} could not be moved: {e}. If Minecraft is running, close it first.", from.file_name().unwrap_or_default().to_string_lossy())
        })?;
        undo.push((to, from));
        Ok(())
    };
    let done = (|| -> Result<(), String> {
        for old in plan.items.iter().flat_map(|i| &i.replaces) {
            step(mods_dir.join(old), staging.join("old").join(old), &mut undo)?;
            report.removed.push(old.trim_end_matches(DISABLED_SUFFIX).to_string());
        }
        for item in &plan.items {
            let name = if item.keep_off { format!("{}{DISABLED_SUFFIX}", item.spec.name) } else { item.spec.name.clone() };
            step(staging.join(&item.spec.name), mods_dir.join(&name), &mut undo)?;
            report.installed.push(name);
        }
        for off in &plan.enable {
            let on = off.trim_end_matches(DISABLED_SUFFIX).to_string();
            step(mods_dir.join(off), mods_dir.join(&on), &mut undo)?;
            report.enabled.push(on);
        }
        Ok(())
    })();
    if let Err(e) = done {
        for (now, before) in undo.into_iter().rev() {
            let _ = fs::rename(now, before);
        }
        return Err(format!("{e} Nothing was changed."));
    }
    let _ = fs::remove_dir_all(staging.join("old"));
    Ok(report)
}

/// Installs a mod with everything it requires. Either all of it is in place afterwards, or nothing changed.
pub fn install(
    site: &Site,
    project: &str,
    version: Option<&str>,
    mc: &str,
    mods_dir: &Path,
    replace: &[String],
) -> Result<InstallReport, String> {
    // Two installs at once could both bring the same required mod.
    static ONE_AT_A_TIME: Mutex<()> = Mutex::new(());
    let _turn = ONE_AT_A_TIME.lock().unwrap_or_else(|e| e.into_inner());
    clean_mod_project(project)?;
    fs::create_dir_all(mods_dir).map_err(|e| format!("Could not create the mods folder: {e}"))?;
    let mut installed = scan(mods_dir);
    identify(site, &mut installed)?;
    let mut plan = resolve(site, project, version, mc, &installed, replace)?;
    if let Some(conflict) = declared_conflicts(&plan, &installed).into_iter().next() {
        return Err(conflict);
    }
    if plan.items.is_empty() && plan.enable.is_empty() {
        return Ok(InstallReport { present: plan.present, ..Default::default() });
    }
    let staging = Staging::beside(mods_dir)?;
    let mut warnings = Vec::new();
    for round in 0.. {
        fetch(site, &plan.items, &staging.0)?;
        let after = afterwards(&plan, &installed, &staging.0)?;
        match verify(&plan, &installed, &after, mc)? {
            Verdict::Fine(w) => {
                warnings = w;
                break;
            }
            Verdict::Update(..) if round >= 4 => {
                return Err("The mods this one needs could not be brought to matching versions. Nothing was changed.".to_string())
            }
            Verdict::Update(project, file) => {
                let mut item = make_item(site, &plan, &project, None, mc, Some(&project))?;
                if installed.iter().any(|m| m.file == file && m.known.as_ref().is_some_and(|k| k.version == item.known.version)) {
                    return Err(format!("This mod needs another version of {}, and there is no newer one yet. Nothing was changed.", title_of(site, &project)));
                }
                item.replaces = vec![file.clone()];
                plan.present.retain(|p| *p != file);
                plan.enable.retain(|p| *p != file);
                plan.items.push(item);
            }
        }
    }
    let mut report = apply(&plan, mods_dir, &staging.0)?;
    report.warnings = warnings;
    Ok(report)
}

#[cfg(test)]
#[path = "mod_library_tests.rs"]
mod tests;
