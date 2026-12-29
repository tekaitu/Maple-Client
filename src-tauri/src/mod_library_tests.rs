use super::*;
use std::io::{BufRead, BufReader, Write};
use std::net::TcpListener;

/// A small stand-in for Modrinth on this computer: real requests, real files, real checksums.
struct Fake {
    site: Site,
    asked: Arc<Mutex<Vec<String>>>,
}

struct Mod<'a> {
    project: &'a str,
    version: &'a str,
    kind: &'a str,
    date: &'a str,
    jar: Vec<u8>,
    deps: Value,
    games: Value,
    /// Serve a broken file, so that its checksum does not match.
    broken: bool,
}

fn jar_with(json: Value, nested: &[(&str, Value)]) -> Vec<u8> {
    let mut json = json;
    if !nested.is_empty() {
        json["jars"] = nested.iter().map(|(f, _)| json!({ "file": f })).collect();
    }
    let mut zip = zip::ZipWriter::new(Cursor::new(Vec::new()));
    let opts = zip::write::SimpleFileOptions::default();
    zip.start_file("fabric.mod.json", opts).unwrap();
    zip.write_all(json.to_string().as_bytes()).unwrap();
    for (file, inner) in nested {
        zip.start_file(*file, opts).unwrap();
        zip.write_all(&jar_with(inner.clone(), &[])).unwrap();
    }
    zip.finish().unwrap().into_inner()
}

fn jar_of(id: &str, version: &str, extra: Value) -> Vec<u8> {
    let mut json = json!({ "schemaVersion": 1, "id": id, "name": id.to_uppercase(), "version": version });
    for (k, v) in extra.as_object().unwrap() {
        json[k] = v.clone();
    }
    jar_with(json, &[])
}

fn a_mod<'a>(project: &'a str, version: &'a str, jar: Vec<u8>, deps: Value) -> Mod<'a> {
    Mod { project, version, kind: "release", date: "2026-01-01T00:00:00Z", jar, deps, games: json!(["1.21.11"]), broken: false }
}

fn sum(bytes: &[u8]) -> String {
    hex(&Sha512::digest(bytes))
}

fn fake(mods: Vec<Mod<'_>>) -> Fake {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let base = format!("http://{}", listener.local_addr().unwrap());
    let mut files: HashMap<String, Vec<u8>> = HashMap::new();
    let mut versions: Vec<(String, Value)> = Vec::new();
    for m in &mods {
        let file = format!("{}-{}.jar", m.project, m.version);
        let hash = sum(&m.jar);
        files.insert(format!("/files/{file}"), if m.broken { b"PK broken".to_vec() } else { m.jar.clone() });
        versions.push((
            hash.clone(),
            json!({
                "id": m.version, "project_id": m.project, "version_number": m.version, "version_type": m.kind,
                "date_published": m.date, "game_versions": m.games, "loaders": ["fabric"], "dependencies": m.deps,
                "files": [{ "filename": file, "primary": true, "size": m.jar.len(), "url": format!("{base}/files/{file}"), "hashes": { "sha512": hash } }]
            }),
        ));
    }
    versions.sort_by_key(|(_, v)| std::cmp::Reverse(text(v, "date_published")));
    let asked = Arc::new(Mutex::new(Vec::new()));
    let log = asked.clone();
    std::thread::spawn(move || {
        for stream in listener.incoming() {
            let (Ok(mut stream), files, versions, log) = (stream, files.clone(), versions.clone(), log.clone()) else { return };
            std::thread::spawn(move || {
                let mut reader = BufReader::new(stream.try_clone().unwrap());
                let mut first = String::new();
                reader.read_line(&mut first).unwrap();
                let mut len = 0;
                loop {
                    let mut line = String::new();
                    reader.read_line(&mut line).unwrap();
                    if let Some(n) = line.to_lowercase().strip_prefix("content-length:") {
                        len = n.trim().parse().unwrap();
                    }
                    if line.trim().is_empty() {
                        break;
                    }
                }
                let mut body = vec![0; len];
                reader.read_exact(&mut body).unwrap();
                let path = first.split(' ').nth(1).unwrap_or("").to_string();
                log.lock().unwrap().push(path.clone());
                let url = Url::parse(&format!("http://x{path}")).unwrap();
                let body: Value = serde_json::from_slice(&body).unwrap_or(Value::Null);
                let (ok, bytes) = answer(url.path(), &url, &body, &files, &versions);
                let status = if ok { "200 OK" } else { "404 Not Found" };
                let _ = write!(stream, "HTTP/1.1 {status}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", bytes.len());
                let _ = stream.write_all(&bytes);
            });
        }
    });
    let client = reqwest::blocking::Client::builder().no_proxy().build().unwrap();
    Fake { site: Site { client, api: format!("{base}/v2") }, asked }
}

fn answer(path: &str, url: &Url, body: &Value, files: &HashMap<String, Vec<u8>>, versions: &[(String, Value)]) -> (bool, Vec<u8>) {
    if let Some(f) = files.get(path) {
        return (true, f.clone());
    }
    let query: HashMap<String, String> = url.query_pairs().into_owned().collect();
    let project = |id: &str| json!({ "id": id, "slug": id, "title": format!("{} mod", id.to_uppercase()), "body": "# Hi", "downloads": 5, "followers": 7, "game_versions": ["1.21.11"], "gallery": [{ "url": "https://evil.example/x.png" }, { "url": "https://cdn.modrinth.com/x.png", "title": "One" }] });
    let parts: Vec<&str> = path.trim_start_matches("/v2/").split('/').collect();
    let json = match parts.as_slice() {
        ["project", id] => project(id),
        ["project", _, "members"] => json!([{ "role": "Dev", "user": { "username": "b" } }, { "role": "Owner", "user": { "username": "a" } }]),
        ["project", id, "version"] => {
            let games: Vec<String> = serde_json::from_str(&query["game_versions"]).unwrap();
            versions
                .iter()
                .map(|(_, v)| v)
                .filter(|v| v["project_id"] == *id && texts(v, "game_versions").contains(&games[0]))
                .cloned()
                .collect()
        }
        ["project", _, "version", v] | ["version", v] => match versions.iter().find(|(_, x)| x["id"] == *v) {
            Some((_, v)) => v.clone(),
            None => return (false, b"{}".to_vec()),
        },
        ["projects"] => serde_json::from_str::<Vec<String>>(&query["ids"]).unwrap().iter().map(|i| project(i)).collect(),
        ["version_files"] => versions.iter().filter(|(h, _)| body["hashes"].as_array().unwrap().contains(&json!(h))).map(|(h, v)| (h.clone(), v.clone())).collect::<serde_json::Map<_, _>>().into(),
        ["version_files", "update"] => {
            let mut out = serde_json::Map::new();
            for (h, v) in versions.iter().filter(|(h, _)| body["hashes"].as_array().unwrap().contains(&json!(h))) {
                let newest = versions.iter().find(|(_, n)| n["project_id"] == v["project_id"]).unwrap();
                out.insert(h.clone(), newest.1.clone());
            }
            out.into()
        }
        _ => return (false, b"{}".to_vec()),
    };
    (true, json.to_string().into_bytes())
}

struct Folder {
    root: tempfile::TempDir,
    mods: PathBuf,
}

fn folder(files: &[(&str, &[u8])]) -> Folder {
    let root = tempfile::tempdir().unwrap();
    let mods = root.path().join("mods");
    fs::create_dir_all(&mods).unwrap();
    for (name, bytes) in files {
        fs::write(mods.join(name), bytes).unwrap();
    }
    Folder { root, mods }
}

impl Folder {
    fn names(&self) -> Vec<String> {
        let mut n: Vec<String> = fs::read_dir(&self.mods).unwrap().map(|e| e.unwrap().file_name().to_string_lossy().into()).collect();
        n.sort();
        n
    }
    /// Nothing but the mods folder may be left.
    fn is_clean(&self) -> bool {
        fs::read_dir(self.root.path()).unwrap().count() == 1
    }
}

const MC: &str = "1.21.11";
fn needs(project: &str) -> Value {
    json!([{ "project_id": project, "dependency_type": "required" }])
}

#[test]
fn installs_a_mod_with_everything_it_requires() {
    let f = fake(vec![
        a_mod("a", "a1", jar_of("a", "1.0.0", json!({ "depends": { "b": ">=1.0", "minecraft": "~1.21.11" } })), needs("b")),
        a_mod("b", "b1", jar_of("b", "1.2.0", json!({})), json!([{ "version_id": "c1", "dependency_type": "required" }, { "project_id": "z", "dependency_type": "optional" }])),
        a_mod("c", "c1", jar_of("c", "1.0.0", json!({})), json!([])),
    ]);
    let d = folder(&[]);
    let report = install(&f.site, "a", None, MC, &d.mods, &[]).unwrap();
    assert_eq!(d.names(), ["a-a1.jar", "b-b1.jar", "c-c1.jar"]);
    assert_eq!(report.installed.len(), 3);
    assert!(report.warnings.is_empty(), "{:?}", report.warnings);
    assert!(d.is_clean());
    // Asking again changes nothing and downloads nothing.
    f.asked.lock().unwrap().clear();
    let again = install(&f.site, "a", None, MC, &d.mods, &[]).unwrap();
    assert!(again.installed.is_empty());
    assert_eq!(again.present, ["a-a1.jar", "b-b1.jar"]);
    assert!(!f.asked.lock().unwrap().iter().any(|p| p.starts_with("/files")));
}

#[test]
fn a_required_mod_without_a_version_stops_the_install_before_any_file() {
    let f = fake(vec![a_mod("a", "a2", jar_of("a", "1.0.1", json!({})), needs("nothere"))]);
    let d = folder(&[]);
    let e = install(&f.site, "a", None, MC, &d.mods, &[]).unwrap_err();
    assert!(e.contains("A mod needs NOTHERE mod") && e.contains(MC), "{e}");
    assert!(d.names().is_empty() && d.is_clean());
}

#[test]
fn a_damaged_download_leaves_the_folder_as_it_was() {
    let mut bad = a_mod("b", "b3", jar_of("b", "3.0.0", json!({})), json!([]));
    bad.broken = true;
    let f = fake(vec![a_mod("a", "a3", jar_of("a", "3.0.0", json!({})), needs("b")), bad]);
    let d = folder(&[("own.jar", b"mine")]);
    let e = install(&f.site, "a", None, MC, &d.mods, &[]).unwrap_err();
    assert!(e.contains("checksum"), "{e}");
    assert_eq!(d.names(), ["own.jar"]);
    assert!(d.is_clean());
}

#[test]
fn mods_that_do_not_go_together_are_refused_both_ways() {
    let old = jar_of("optifab", "1.0", json!({}));
    let f = fake(vec![
        a_mod("sod", "s1", jar_of("sod", "0.6", json!({})), json!([{ "project_id": "optifab", "dependency_type": "incompatible" }])),
        a_mod("optifab", "o1", old.clone(), json!([])),
        a_mod("breaker", "k1", jar_of("breaker", "1", json!({ "breaks": { "optifab": "<2" } })), json!([])),
    ]);
    let d = folder(&[("optifab-o1.jar", &old)]);
    let e = install(&f.site, "sod", None, MC, &d.mods, &[]).unwrap_err();
    assert!(e.contains("SOD mod does not work together with OPTIFAB"), "{e}");
    let shown = preview(&f.site, "sod", None, MC, &d.mods, &[]).unwrap();
    assert_eq!(shown.conflicts.len(), 1);
    // Said only inside the file itself: found after the download, before anything is moved.
    let e = install(&f.site, "breaker", None, MC, &d.mods, &[]).unwrap_err();
    assert!(e.contains("does not work together"), "{e}");
    assert_eq!(d.names(), ["optifab-o1.jar"]);
    assert!(d.is_clean());
    // Switched off, it is not in the way.
    fs::rename(d.mods.join("optifab-o1.jar"), d.mods.join("optifab-o1.jar.disabled")).unwrap();
    install(&f.site, "sod", None, MC, &d.mods, &[]).unwrap();
    assert_eq!(d.names(), ["optifab-o1.jar.disabled", "sod-s1.jar"]);
}

#[test]
fn a_file_that_says_it_is_for_another_minecraft_is_refused() {
    let f = fake(vec![a_mod("w", "w1", jar_of("w", "1", json!({ "depends": { "minecraft": "~1.20.1" } })), json!([]))]);
    let d = folder(&[]);
    assert!(install(&f.site, "w", None, MC, &d.mods, &[]).unwrap_err().contains("1.20.1"));
    let mut other = a_mod("x", "x1", jar_of("x", "1", json!({})), json!([]));
    other.games = json!(["1.20.1"]);
    let f = fake(vec![other]);
    assert!(install(&f.site, "x", None, MC, &d.mods, &[]).unwrap_err().contains("No version"));
    assert!(install(&f.site, "x", Some("x1"), MC, &d.mods, &[]).unwrap_err().contains("not made for"));
    assert!(d.names().is_empty() && d.is_clean());
}

#[test]
fn an_installed_requirement_is_switched_on_or_updated_when_needed() {
    let old = jar_of("lib", "1.0.0", json!({}));
    let mut lib2 = a_mod("lib", "l2", jar_of("lib", "2.0.0", json!({})), json!([]));
    lib2.date = "2026-05-01T00:00:00Z";
    let f = fake(vec![
        a_mod("lib", "l1", old.clone(), json!([])),
        lib2,
        a_mod("plain", "p1", jar_of("plain", "1", json!({ "depends": { "lib": ">=1" } })), needs("lib")),
        a_mod("modern", "m1", jar_of("modern", "1", json!({ "depends": { "lib": ">=2.0" } })), needs("lib")),
    ]);
    let d = folder(&[("lib-l1.jar.disabled", &old)]);
    let r = install(&f.site, "plain", None, MC, &d.mods, &[]).unwrap();
    assert_eq!(r.enabled, ["lib-l1.jar"]);
    assert_eq!(d.names(), ["lib-l1.jar", "plain-p1.jar"]);
    let r = install(&f.site, "modern", None, MC, &d.mods, &[]).unwrap();
    assert_eq!(r.removed, ["lib-l1.jar"]);
    assert_eq!(d.names(), ["lib-l2.jar", "modern-m1.jar", "plain-p1.jar"]);
    assert!(d.is_clean());
}

#[test]
fn the_released_version_behind_a_test_version_is_looked_up_once() {
    let one = jar_of("pre", "1", json!({}));
    let mut two = a_mod("pre", "pre2", jar_of("pre", "2", json!({})), json!([]));
    two.date = "2026-03-01T00:00:00Z";
    let mut beta = a_mod("pre", "pre3b", jar_of("pre", "3-beta", json!({})), json!([]));
    beta.date = "2026-04-01T00:00:00Z";
    beta.kind = "beta";
    let f = fake(vec![a_mod("pre", "pre1", one.clone(), json!([])), two, beta]);
    let d = folder(&[("pre-pre1.jar", &one)]);
    let ask = || state(Ok(Site { client: f.site.client.clone(), api: f.site.api.clone() }), &d.mods, MC, true);
    for _ in 0..3 {
        assert_eq!(ask().mods[0].update.as_ref().unwrap().id, "pre2");
    }
    let lists = f.asked.lock().unwrap().iter().filter(|p| p.starts_with("/v2/project/pre/version")).count();
    assert_eq!(lists, 1);
}

#[test]
fn installing_the_same_version_again_brings_what_is_missing() {
    let user = jar_of("user", "1", json!({ "depends": { "lib": "*" } }));
    let f = fake(vec![a_mod("user", "u1", user.clone(), needs("lib")), a_mod("lib", "l1", jar_of("lib", "1.0.0", json!({})), json!([]))]);
    let d = folder(&[("user-u1.jar", &user)]);
    let before = state(Ok(Site { client: f.site.client.clone(), api: f.site.api.clone() }), &d.mods, MC, false);
    assert_eq!(before.mods[0].problems.len(), 1);
    install(&f.site, "user", Some("u1"), MC, &d.mods, &["user-u1.jar".into()]).unwrap();
    assert_eq!(d.names(), ["lib-l1.jar", "user-u1.jar"]);
    let after = state(Ok(Site { client: f.site.client.clone(), api: f.site.api.clone() }), &d.mods, MC, false);
    assert!(after.mods.iter().all(|m| m.problems.is_empty()));
    assert!(d.is_clean());
}

#[test]
fn a_new_version_that_another_mod_cannot_use_is_refused() {
    let one = jar_of("core", "1.5.0", json!({}));
    let addon = jar_of("addon", "1", json!({ "depends": { "core": "<2" } }));
    let mut two = a_mod("core", "c2", jar_of("core", "2.0.0", json!({})), json!([]));
    two.date = "2026-06-01T00:00:00Z";
    let f = fake(vec![a_mod("core", "c15", one.clone(), json!([])), two]);
    let d = folder(&[("core-c15.jar", &one), ("addon.jar", &addon)]);
    let e = install(&f.site, "core", Some("c2"), MC, &d.mods, &["core-c15.jar".into()]).unwrap_err();
    assert!(e.contains("ADDON needs CORE <2"), "{e}");
    assert_eq!(d.names(), ["addon.jar", "core-c15.jar"]);
    assert!(d.is_clean());
}

#[test]
fn an_update_takes_the_old_place_and_keeps_a_mod_switched_off() {
    let one = jar_of("up", "1", json!({}));
    let mut two = a_mod("up", "u2", jar_of("up", "2", json!({})), json!([]));
    two.date = "2026-06-01T00:00:00Z";
    let f = fake(vec![a_mod("up", "u1", one.clone(), json!([])), two]);
    let d = folder(&[("renamed by me.jar.disabled", &one)]);
    let s = state(Ok(Site { client: f.site.client.clone(), api: f.site.api.clone() }), &d.mods, MC, true);
    assert!(s.online && s.checked);
    assert_eq!(s.mods[0].project_id.as_deref(), Some("up"));
    assert_eq!(s.mods[0].update.as_ref().unwrap().id, "u2");
    let r = install(&f.site, "up", Some("u2"), MC, &d.mods, &["renamed by me.jar.disabled".into()]).unwrap();
    assert_eq!(d.names(), ["up-u2.jar.disabled"]);
    assert_eq!(r.removed, ["renamed by me.jar"]);
}

#[test]
fn a_released_mod_is_not_offered_a_test_version() {
    let one = jar_of("rel", "1", json!({}));
    let mut two = a_mod("rel", "r2", jar_of("rel", "2", json!({})), json!([]));
    two.date = "2026-02-01T00:00:00Z";
    let mut beta = a_mod("rel", "r3", jar_of("rel", "3-beta", json!({})), json!([]));
    (beta.date, beta.kind) = ("2026-03-01T00:00:00Z", "beta");
    let f = fake(vec![a_mod("rel", "r1", one.clone(), json!([])), two, beta]);
    let d = folder(&[("rel.jar", &one)]);
    let s = state(Ok(f.site), &d.mods, MC, true);
    assert_eq!(s.mods[0].update.as_ref().unwrap().id, "r2");
}

#[test]
fn the_state_names_what_is_needed_and_what_is_wrong() {
    let api = jar_with(json!({ "id": "fabric-api", "name": "Fabric API", "version": "0.141" }), &[("META-INF/jars/n.jar", json!({ "id": "fabric-events-v0", "version": "1" }))]);
    let user = jar_of("user", "1", json!({ "depends": { "fabric-events-v0": "*", "fabricloader": ">=0.15" } }));
    let lost = jar_of("lost", "1", json!({ "depends": { "gone": "*", "minecraft": ">=1.22" } }));
    let d = folder(&[("api.jar", &api), ("user.jar", &user), ("lost.jar", &lost), ("maple-core.jar", &jar_of("maple_core", "1", json!({ "depends": { "fabric-api": "*" } })))]);
    let s = state(Err("offline".into()), &d.mods, MC, true);
    assert!(!s.online && !s.checked);
    assert_eq!(s.message.as_deref(), Some("offline"));
    let of = |n: &str| s.mods.iter().find(|m| m.file_name == n).unwrap();
    assert_eq!(of("api.jar").needed_by, ["Maple", "USER"]);
    assert!(of("user.jar").problems.is_empty(), "{:?}", of("user.jar").problems);
    assert_eq!(of("lost.jar").problems.len(), 2);
    assert!(!s.mods.iter().any(|m| m.file_name.contains("maple-core")));
}

#[test]
fn a_blocked_file_puts_everything_back() {
    let one = jar_of("bk", "1", json!({}));
    let d = folder(&[("bk1.jar", &one), ("taken.jar", b"other")]);
    let staging = Staging::beside(&d.mods).unwrap();
    fs::write(staging.0.join("taken.jar"), &one).unwrap();
    let known = Known { project: "bk".into(), version: "2".into(), number: "2".into(), kind: "release".into(), published: String::new(), incompatible: vec![] };
    let spec = FileSpec { name: "taken.jar".into(), url: String::new(), sha1: None, sha512: None };
    let item = Item { project: "bk".into(), title: None, number: "2".into(), spec, size: None, required_by: None, known, needs: vec![], replaces: vec!["bk1.jar".into()], keep_off: false };
    let plan = Plan { items: vec![item], ..Default::default() };
    assert!(apply(&plan, &d.mods, &staging.0).unwrap_err().contains("Nothing was changed"));
    drop(staging);
    assert_eq!(d.names(), ["bk1.jar", "taken.jar"]);
    assert_eq!(fs::read(d.mods.join("bk1.jar")).unwrap(), one);
    assert!(d.is_clean());
}

#[test]
fn details_read_what_the_page_needs_and_only_known_pictures() {
    let f = fake(vec![a_mod("a", "a9", jar_of("a", "9", json!({})), needs("b"))]);
    let d = details(&f.site, "a", MC, false).unwrap();
    assert_eq!((d.author.as_str(), d.followers), ("a", 7));
    assert_eq!(d.gallery.len(), 1);
    assert_eq!(d.dependencies[0].title, "B mod");
    assert_eq!(d.latest.unwrap().id, "a9");
    assert_eq!(details(&f.site, "a", "1.20.1", false).unwrap().latest, None);
    assert!(details(&f.site, "../a", MC, false).is_err());
    assert!(page_address("mod", "a/../../x").is_err());
    assert_eq!(page_address("shader", "bsl").unwrap(), "https://modrinth.com/shader/bsl");
}

#[test]
fn a_changed_file_is_read_again_and_an_unknown_range_blocks_nothing() {
    let d = folder(&[("a.jar", &jar_of("a", "1", json!({})))]);
    assert_eq!(jar(&d.mods.join("a.jar")).unwrap().meta.version.as_deref(), Some("1"));
    fs::write(d.mods.join("a.jar"), jar_of("a", "2.0.0-longer", json!({}))).unwrap();
    assert_eq!(jar(&d.mods.join("a.jar")).unwrap().meta.version.as_deref(), Some("2.0.0-longer"));
    assert_eq!(holds(">=1.2", Some("${version}")), None);
    assert_eq!(holds("mc-any", Some("1.0")), None);
    assert_eq!(holds(">=0.5 <0.7 || 1.x", Some("0.6.11+mc1.21.11")), Some(true));
    assert_eq!(holds("<0.6", Some("0.6.1")), Some(false));
}
