//! Pictures from the Maple website and the mod sites, kept on disk.
//!
//! The window asks for `maple-picture://localhost/<address>?size=<pixels>` (see
//! `src/core/pictures.ts`). A picture we have is answered from disk at once, also
//! without a network. One that may be out of date is still answered from disk
//! and checked in the background, so the next view shows the new one.
//!
//! Only bytes that are a PNG, JPEG, WebP or GIF get in, whatever the server calls
//! them, and they are only ever handed out as that picture type. No account or
//! token is involved, and only the hosts in [`allowed_address`] are contacted.

use crate::maple_auth::is_trusted_maple_host;
use reqwest::blocking::Client;
use reqwest::header::{CACHE_CONTROL, ETAG, IF_NONE_MATCH};
use reqwest::Url;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet};
use std::fs;
use std::io::{Cursor, Read};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Condvar, Mutex, MutexGuard, OnceLock};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

pub const SCHEME: &str = "maple-picture";

const MAX_BYTES: u64 = 8 * 1024 * 1024;
const MAX_SIDE: u32 = 8192;
/// A larger one is not made smaller, because opening it would take too much memory.
const MAX_PIXELS_TO_SHRINK: u64 = 16_000_000;
const MAX_ON_DISK: u64 = 128 * 1024 * 1024;
/// Over the limit, pictures above this size go first: gallery pictures, not icons.
const LARGE: u64 = 512 * 1024;
const MAX_DOWNLOADS: usize = 6;
/// The site decides how long a picture stays fresh, within these bounds.
const FRESH_AT_LEAST: u64 = 60 * 60;
const FRESH_AT_MOST: u64 = 30 * 24 * 60 * 60;
const FRESH_BY_DEFAULT: u64 = 24 * 60 * 60;
const MISSING_FOR: Duration = Duration::from_secs(10 * 60);
const UNREACHABLE_FOR: Duration = Duration::from_secs(30);

#[derive(Debug, Clone, PartialEq)]
pub struct Picture {
    pub bytes: Vec<u8>,
    pub mime: &'static str,
}

/// The first line of a cached file. The picture's bytes follow it.
#[derive(Serialize, Deserialize, Clone)]
struct Label {
    url: String,
    etag: Option<String>,
    fresh_until: u64,
}

#[derive(Default)]
struct State {
    /// Being downloaded now, so that nobody downloads the same picture twice.
    busy: HashSet<String>,
    downloads: usize,
    /// Failed a moment ago.
    failed: HashMap<String, Instant>,
    /// Bytes on disk; `None` until they were counted.
    on_disk: Option<u64>,
}

pub struct PictureCache {
    dir: PathBuf,
    client: OnceLock<Option<Client>>,
    state: Mutex<State>,
    changed: Condvar,
    /// One at a time: opening a picture can take many times its size on disk.
    shrinking: Mutex<()>,
    max_on_disk: u64,
}

static SHARED: OnceLock<Arc<PictureCache>> = OnceLock::new();

/// The launcher's one cache. `None` before the start of the app, and in tests.
pub fn shared() -> Option<&'static Arc<PictureCache>> {
    SHARED.get()
}

pub fn set_shared(dir: PathBuf) {
    let _ = SHARED.set(Arc::new(PictureCache::new(dir)));
}

fn now() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |d| d.as_secs())
}

fn allowed_address(address: &str) -> Option<Url> {
    let mut url = Url::parse(address).ok()?;
    if !url.username().is_empty() || url.password().is_some() || url.fragment().is_some() {
        return None;
    }
    let host = url.host_str()?.to_ascii_lowercase();
    if cfg!(test) && host == "127.0.0.1" {
        return Some(url);
    }
    // Mojang still writes http in its answers.
    if host == "textures.minecraft.net" && url.scheme() == "http" {
        url.set_scheme("https").ok()?;
    }
    let known = is_trusted_maple_host(&host)
        || host == "cdn.modrinth.com"
        || host.ends_with(".forgecdn.net")
        || host == "textures.minecraft.net";
    (known && url.scheme() == "https" && url.port().is_none()).then_some(url)
}

/// What the bytes really are, not what the server says. `None` for anything but the four types.
fn picture_type(bytes: &[u8]) -> Option<&'static str> {
    let mime = match bytes {
        [0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A, ..] => "image/png",
        [0xFF, 0xD8, 0xFF, ..] => "image/jpeg",
        [b'G', b'I', b'F', b'8', b'7' | b'9', b'a', ..] => "image/gif",
        [b'R', b'I', b'F', b'F', _, _, _, _, b'W', b'E', b'B', b'P', ..] => "image/webp",
        _ => return None,
    };
    let (w, h) = dimensions(bytes)?;
    (w > 0 && h > 0 && w <= MAX_SIDE && h <= MAX_SIDE).then_some(mime)
}

fn dimensions(bytes: &[u8]) -> Option<(u32, u32)> {
    image::ImageReader::new(Cursor::new(bytes)).with_guessed_format().ok()?.into_dimensions().ok()
}

/// A still copy with at most `size` pixels on its longer side. `None` if the original is better kept.
fn shrink(bytes: &[u8], size: u32) -> Option<Vec<u8>> {
    let (w, h) = dimensions(bytes)?;
    if w.max(h) <= size || u64::from(w) * u64::from(h) > MAX_PIXELS_TO_SHRINK {
        return None;
    }
    let small = image::ImageReader::new(Cursor::new(bytes)).with_guessed_format().ok()?.decode().ok()?.thumbnail(size, size);
    let mut out = Vec::new();
    small.write_to(&mut Cursor::new(&mut out), image::ImageFormat::Png).ok()?;
    (out.len() < bytes.len()).then_some(out)
}

fn fresh_for(cache_control: Option<&str>) -> u64 {
    let Some(text) = cache_control.map(str::to_ascii_lowercase) else { return FRESH_BY_DEFAULT };
    if text.contains("immutable") {
        return FRESH_AT_MOST;
    }
    text.split(',')
        .find_map(|part| part.trim().strip_prefix("max-age=")?.parse::<u64>().ok())
        .unwrap_or(FRESH_BY_DEFAULT)
        .clamp(FRESH_AT_LEAST, FRESH_AT_MOST)
}

enum Answer {
    Picture(Vec<u8>, Label),
    /// The website says our copy is still right.
    Same(u64),
    Missing,
    Unreachable,
}

/// Held while downloading. Dropping it lets the next one in.
struct Turn<'a>(&'a PictureCache, String);

impl Drop for Turn<'_> {
    fn drop(&mut self) {
        let mut state = self.0.lock();
        state.busy.remove(&self.1);
        state.downloads -= 1;
        self.0.changed.notify_all();
    }
}

impl PictureCache {
    pub fn new(dir: PathBuf) -> Self {
        PictureCache {
            dir,
            client: OnceLock::new(),
            state: Mutex::default(),
            changed: Condvar::new(),
            shrinking: Mutex::default(),
            max_on_disk: MAX_ON_DISK,
        }
    }

    fn lock(&self) -> MutexGuard<'_, State> {
        self.state.lock().unwrap_or_else(|e| e.into_inner())
    }

    /// Blocks while downloading, so never call it on the window's thread.
    pub fn get(self: &Arc<Self>, address: &str, size: Option<u32>) -> Option<Picture> {
        let url = allowed_address(address)?;
        let size = size.map(|s| s.clamp(16, 1024));
        let key = key(&url, size);
        if let Some((picture, label)) = self.read(&key) {
            if label.fresh_until <= now() {
                self.renew_in_background(url, size, key);
            }
            return Some(picture);
        }
        let turn = self.wait_for_turn(&key)?;
        // Someone else may have brought it while we waited.
        if let Some((picture, _)) = self.read(&key) {
            return Some(picture);
        }
        let picture = self.fetch(&url, size, &key, None);
        drop(turn);
        picture
    }

    fn renew_in_background(self: &Arc<Self>, url: Url, size: Option<u32>, key: String) {
        {
            let state = self.lock();
            if state.busy.contains(&key) || recently_failed(&state, &key) {
                return;
            }
        }
        let cache = self.clone();
        let _ = std::thread::Builder::new().name("picture".into()).spawn(move || {
            let Some(_turn) = cache.wait_for_turn(&key) else { return };
            // Reads again: another request may have renewed it meanwhile.
            if let Some((picture, label)) = cache.read(&key) {
                if label.fresh_until <= now() {
                    cache.fetch(&url, size, &key, Some((picture, label)));
                }
            }
        });
    }

    /// `None` if this picture failed a moment ago.
    fn wait_for_turn(&self, key: &str) -> Option<Turn<'_>> {
        let mut state = self.lock();
        while state.busy.contains(key) || state.downloads >= MAX_DOWNLOADS {
            state = self.changed.wait(state).unwrap_or_else(|e| e.into_inner());
        }
        if recently_failed(&state, key) {
            return None;
        }
        state.busy.insert(key.to_string());
        state.downloads += 1;
        Some(Turn(self, key.to_string()))
    }

    fn fetch(&self, url: &Url, size: Option<u32>, key: &str, known: Option<(Picture, Label)>) -> Option<Picture> {
        let etag = known.as_ref().and_then(|(_, label)| label.etag.clone());
        match self.download(url, etag.as_deref()) {
            Answer::Same(fresh) => {
                let (picture, label) = known?;
                self.write(key, &Label { fresh_until: now() + fresh, ..label }, &picture.bytes);
                Some(picture)
            }
            Answer::Picture(mut bytes, label) => {
                let mut mime = picture_type(&bytes)?;
                if let Some(size) = size {
                    let _one = self.shrinking.lock().unwrap_or_else(|e| e.into_inner());
                    if let Some(small) = shrink(&bytes, size) {
                        bytes = small;
                        mime = "image/png";
                    }
                }
                self.write(key, &label, &bytes);
                Some(Picture { bytes, mime })
            }
            Answer::Missing => {
                self.remember_failure(key, MISSING_FOR);
                // The team took the picture down, so our copy goes too.
                if known.is_some() {
                    let _ = fs::remove_file(self.dir.join(key));
                }
                None
            }
            Answer::Unreachable => {
                self.remember_failure(key, UNREACHABLE_FOR);
                None
            }
        }
    }

    fn remember_failure(&self, key: &str, time: Duration) {
        let mut state = self.lock();
        let now = Instant::now();
        state.failed.retain(|_, until| *until > now);
        state.failed.insert(key.to_string(), now + time);
    }

    fn client(&self) -> Option<&Client> {
        self.client
            .get_or_init(|| {
                Client::builder()
                    // Another host would get past `allowed_address`.
                    .redirect(reqwest::redirect::Policy::none())
                    .connect_timeout(Duration::from_secs(10))
                    .timeout(Duration::from_secs(30))
                    .user_agent(concat!("MapleClient/", env!("CARGO_PKG_VERSION")))
                    .build()
                    .ok()
            })
            .as_ref()
    }

    fn download(&self, url: &Url, etag: Option<&str>) -> Answer {
        let Some(client) = self.client() else { return Answer::Unreachable };
        let mut request = client.get(url.clone());
        if let Some(etag) = etag {
            request = request.header(IF_NONE_MATCH, etag);
        }
        let Ok(answer) = request.send() else { return Answer::Unreachable };
        let header = |name| answer.headers().get(name).and_then(|v| v.to_str().ok()).map(str::to_string);
        let fresh = fresh_for(header(CACHE_CONTROL).as_deref());
        match answer.status().as_u16() {
            200 => {}
            304 if etag.is_some() => return Answer::Same(fresh),
            400..=428 | 430..=499 => return Answer::Missing,
            _ => return Answer::Unreachable,
        }
        let label = Label {
            url: url.to_string(),
            etag: header(ETAG).filter(|e| e.len() <= 200),
            fresh_until: now() + fresh,
        };
        let mut bytes = Vec::new();
        if answer.take(MAX_BYTES + 1).read_to_end(&mut bytes).is_err() {
            return Answer::Unreachable;
        }
        if bytes.len() as u64 > MAX_BYTES || picture_type(&bytes).is_none() {
            return Answer::Missing;
        }
        Answer::Picture(bytes, label)
    }

    /// A damaged file is removed, so that the picture is downloaded again.
    fn read(&self, key: &str) -> Option<(Picture, Label)> {
        let path = self.dir.join(key);
        let file = fs::read(&path).ok()?;
        let read = file.iter().position(|b| *b == b'\n').and_then(|end| {
            let label: Label = serde_json::from_slice(&file[..end]).ok()?;
            let bytes = file[end + 1..].to_vec();
            let mime = picture_type(&bytes)?;
            Some((Picture { bytes, mime }, label))
        });
        match read {
            Some(_) => touch(&path),
            None => drop(fs::remove_file(&path)),
        }
        read
    }

    /// A full or read-only disk only means that the picture is downloaded again next time.
    fn write(&self, key: &str, label: &Label, bytes: &[u8]) {
        let Ok(mut file) = serde_json::to_vec(label) else { return };
        file.push(b'\n');
        file.extend_from_slice(bytes);
        let part = self.dir.join(format!("{key}.part"));
        if fs::create_dir_all(&self.dir).is_err() || fs::write(&part, &file).is_err() || fs::rename(&part, self.dir.join(key)).is_err() {
            let _ = fs::remove_file(&part);
            return;
        }
        let mut state = self.lock();
        let total = state.on_disk.map(|t| t + file.len() as u64).unwrap_or(u64::MAX);
        state.on_disk = Some(if total > self.max_on_disk { make_room(&self.dir, self.max_on_disk) } else { total });
    }
}

fn recently_failed(state: &State, key: &str) -> bool {
    state.failed.get(key).is_some_and(|until| *until > Instant::now())
}

fn key(url: &Url, size: Option<u32>) -> String {
    let text = format!("{url} {}", size.unwrap_or(0));
    Sha256::digest(text.as_bytes()).iter().map(|b| format!("{b:02x}")).collect()
}

/// The file's time says when the picture was last shown, to the day.
fn touch(path: &Path) {
    let old = fs::metadata(path)
        .and_then(|m| m.modified())
        .is_ok_and(|at| at.elapsed().is_ok_and(|age| age > Duration::from_secs(24 * 60 * 60)));
    if old {
        if let Ok(file) = fs::File::options().write(true).open(path) {
            let _ = file.set_modified(SystemTime::now());
        }
    }
}

/// Counts the files and, over the limit, removes large ones first and then those not shown for longest.
pub(crate) fn make_room(dir: &Path, limit: u64) -> u64 {
    let mut files: Vec<(bool, SystemTime, u64, PathBuf)> = fs::read_dir(dir)
        .into_iter()
        .flatten()
        .flatten()
        .filter_map(|entry| {
            let data = entry.metadata().ok().filter(|m| m.is_file())?;
            Some((data.len() <= LARGE, data.modified().ok()?, data.len(), entry.path()))
        })
        .collect();
    let mut total: u64 = files.iter().map(|f| f.2).sum();
    if total <= limit {
        return total;
    }
    files.sort();
    for (_, _, size, path) in files {
        if total <= limit / 5 * 4 {
            break;
        }
        if fs::remove_file(path).is_ok() {
            total -= size;
        }
    }
    total
}

/// Answers one request of the window. `uri` is `<scheme>://localhost/<address, escaped>?size=96`.
pub fn answer(cache: Option<&Arc<PictureCache>>, uri: &str) -> tauri::http::Response<Vec<u8>> {
    let picture = cache.and_then(|cache| {
        let (address, size) = asked(uri)?;
        cache.get(&address, size)
    });
    let builder = tauri::http::Response::builder().header("X-Content-Type-Options", "nosniff");
    let answer = match picture {
        // The window needn't keep a second copy on disk.
        Some(p) => builder.header("Content-Type", p.mime).header("Cache-Control", "no-store").body(p.bytes),
        None => builder.status(404).body(Vec::new()),
    };
    answer.unwrap_or_default()
}

fn asked(uri: &str) -> Option<(String, Option<u32>)> {
    let url = Url::parse(uri).ok()?;
    // `Url` can undo the escaping of a query, so the path is read as one.
    let address = Url::parse(&format!("http://x/?a={}", url.path().strip_prefix('/')?)).ok()?;
    let address = address.query_pairs().next()?.1.into_owned();
    let size = url.query_pairs().find(|(name, _)| name == "size").and_then(|(_, v)| v.parse().ok());
    Some((address, size))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::net::TcpListener;
    use std::sync::atomic::{AtomicUsize, Ordering};

    fn png(side: u32) -> Vec<u8> {
        // Noise, so that a smaller copy really is smaller.
        let mut n = 7u32;
        let picture = image::RgbaImage::from_fn(side, side, |_, _| {
            n = n.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            image::Rgba([(n >> 24) as u8, (n >> 16) as u8, (n >> 8) as u8, 255])
        });
        let mut out = Vec::new();
        picture.write_to(&mut Cursor::new(&mut out), image::ImageFormat::Png).unwrap();
        out
    }

    /// A website that answers everything with `reply(number of the request, its text)`.
    fn website(reply: impl Fn(usize, &str) -> (&'static str, Vec<u8>) + Send + 'static) -> (String, Arc<AtomicUsize>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}", listener.local_addr().unwrap());
        let count = Arc::new(AtomicUsize::new(0));
        let counter = count.clone();
        std::thread::spawn(move || {
            for stream in listener.incoming() {
                let mut stream = stream.unwrap();
                let mut asked = Vec::new();
                let mut buffer = [0u8; 2048];
                while !asked.ends_with(b"\r\n\r\n") {
                    let n = stream.read(&mut buffer).unwrap();
                    asked.extend_from_slice(&buffer[..n]);
                }
                let (head, body) = reply(counter.fetch_add(1, Ordering::SeqCst), &String::from_utf8_lossy(&asked));
                let _ = write!(stream, "HTTP/1.1 {head}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n", body.len());
                let _ = stream.write_all(&body);
            }
        });
        (base, count)
    }

    fn cache(dir: &Path) -> Arc<PictureCache> {
        Arc::new(PictureCache::new(dir.join("pictures")))
    }

    /// Makes every copy on disk look out of date.
    fn grow_old(cache: &PictureCache) {
        for entry in fs::read_dir(&cache.dir).unwrap().flatten() {
            let file = fs::read(entry.path()).unwrap();
            let end = file.iter().position(|b| *b == b'\n').unwrap();
            let label: Label = serde_json::from_slice(&file[..end]).unwrap();
            cache.write(&entry.file_name().to_string_lossy(), &Label { fresh_until: 0, ..label }, &file[end + 1..]);
        }
    }

    fn wait_until(what: impl Fn() -> bool) {
        for _ in 0..200 {
            if what() {
                return;
            }
            std::thread::sleep(Duration::from_millis(20));
        }
        panic!("did not happen");
    }

    #[test]
    fn only_known_hosts_over_https() {
        for good in [
            "https://mapleclient.net/a.png",
            "https://assets.mapleclient.net/a.png?v=2",
            "https://cdn.modrinth.com/data/a/icon.webp",
            "https://media.forgecdn.net/a.png",
        ] {
            assert!(allowed_address(good).is_some(), "{good}");
        }
        assert_eq!(allowed_address("http://textures.minecraft.net/texture/ab").unwrap().as_str(), "https://textures.minecraft.net/texture/ab");
        for bad in [
            "http://mapleclient.net/a.png",
            "https://mapleclient.net.evil.example/a.png",
            "https://user@mapleclient.net/a.png",
            "https://mapleclient.net:8443/a.png",
            "https://evilforgecdn.net/a.png",
            "https://192.168.0.1/a.png",
            "file:///etc/passwd",
            "",
        ] {
            assert!(allowed_address(bad).is_none(), "{bad}");
        }
    }

    #[test]
    fn downloads_once_and_survives_a_restart_without_network() {
        let dir = tempfile::tempdir().unwrap();
        let body = png(32);
        let served = body.clone();
        let (base, count) = website(move |_, _| ("200 OK", served.clone()));
        let address = format!("{base}/logo.png");
        let first = cache(dir.path());
        let many: Vec<_> = (0..12)
            .map(|_| {
                let (cache, address) = (first.clone(), address.clone());
                std::thread::spawn(move || cache.get(&address, None).unwrap())
            })
            .collect();
        for one in many {
            assert_eq!(one.join().unwrap(), Picture { bytes: body.clone(), mime: "image/png" });
        }
        assert!(cache(dir.path()).get(&address, None).is_some());
        assert_eq!(count.load(Ordering::SeqCst), 1);
    }

    #[test]
    fn an_old_copy_is_shown_and_renewed_behind_it() {
        let dir = tempfile::tempdir().unwrap();
        let (old, new) = (png(16), png(24));
        let bodies = (old.clone(), new.clone());
        let (base, count) = website(move |n, asked| match n {
            0 => ("200 OK\r\nETag: \"one\"", bodies.0.clone()),
            1 if asked.to_lowercase().contains("if-none-match: \"one\"") => ("304 Not Modified\r\nETag: \"one\"", vec![]),
            _ => ("200 OK\r\nETag: \"two\"", bodies.1.clone()),
        });
        let address = format!("{base}/banner.png");
        let cache = cache(dir.path());
        assert_eq!(cache.get(&address, None).unwrap().bytes, old);
        let key = key(&Url::parse(&address).unwrap(), None);
        let fresh = |c: &PictureCache| c.read(&key).unwrap().1.fresh_until > now();

        grow_old(&cache);
        assert_eq!(cache.get(&address, None).unwrap().bytes, old);
        wait_until(|| fresh(&cache));
        assert_eq!(cache.read(&key).unwrap().0.bytes, old, "304 keeps the copy");

        grow_old(&cache);
        assert_eq!(cache.get(&address, None).unwrap().bytes, old, "never waits for the website");
        wait_until(|| cache.read(&key).unwrap().0.bytes == new);
        assert_eq!(count.load(Ordering::SeqCst), 3);
    }

    #[test]
    fn an_outage_keeps_the_old_copy() {
        let dir = tempfile::tempdir().unwrap();
        let body = png(16);
        let served = body.clone();
        let (base, count) = website(move |n, _| if n == 0 { ("200 OK", served.clone()) } else { ("503 Down", vec![]) });
        let address = format!("{base}/a.png");
        let cache = cache(dir.path());
        cache.get(&address, None).unwrap();
        grow_old(&cache);
        cache.get(&address, None).unwrap();
        wait_until(|| count.load(Ordering::SeqCst) == 2 && cache.lock().downloads == 0);
        for _ in 0..5 {
            assert_eq!(cache.get(&address, None).unwrap().bytes, body);
        }
        assert_eq!(count.load(Ordering::SeqCst), 2, "no request for every view during an outage");
    }

    #[test]
    fn refuses_what_is_not_a_picture_and_does_not_ask_again() {
        let dir = tempfile::tempdir().unwrap();
        for (head, body) in [
            ("200 OK\r\nContent-Type: image/png", b"<svg onload=alert(1)></svg>".to_vec()),
            ("200 OK\r\nContent-Type: image/png", b"MZ\x90\x00 program".to_vec()),
            ("200 OK", [&png(8)[..12], b"cut off"].concat()),
            ("404 Not Found", vec![]),
            ("302 Found\r\nLocation: https://mapleclient.net/x.png", vec![]),
        ] {
            let (base, count) = website(move |_, _| (head, body.clone()));
            let cache = cache(dir.path());
            for _ in 0..3 {
                assert!(cache.get(&format!("{base}/x.png"), None).is_none(), "{head}");
            }
            assert_eq!(count.load(Ordering::SeqCst), 1, "{head}");
        }
        assert_eq!(fs::read_dir(dir.path().join("pictures")).map_or(0, |d| d.count()), 0);
    }

    #[test]
    fn a_damaged_copy_is_downloaded_again() {
        let dir = tempfile::tempdir().unwrap();
        let body = png(16);
        let served = body.clone();
        let (base, _) = website(move |_, _| ("200 OK", served.clone()));
        let address = format!("{base}/a.png");
        let cache = cache(dir.path());
        cache.get(&address, None).unwrap();
        let file = fs::read_dir(&cache.dir).unwrap().next().unwrap().unwrap().path();
        fs::write(&file, b"half a fi").unwrap();
        assert_eq!(cache.get(&address, None).unwrap().bytes, body);
    }

    #[test]
    fn small_copies_are_still_and_small() {
        let gif = {
            let mut out = Vec::new();
            let mut encoder = image::codecs::gif::GifEncoder::new(&mut out);
            for shade in [0u8, 255] {
                encoder.encode_frame(image::Frame::new(image::RgbaImage::from_pixel(300, 200, image::Rgba([shade, 0, 0, 255])))).unwrap();
            }
            drop(encoder);
            out
        };
        assert_eq!(picture_type(&gif), Some("image/gif"));
        let large = png(256);
        let small = shrink(&large, 96).unwrap();
        assert_eq!(dimensions(&small), Some((96, 96)));
        assert!(small.len() * 4 < large.len());
        assert!(shrink(&png(64), 96).is_none(), "never made larger");
        // An animated picture must not fail, whether it stays as it is or becomes a still one.
        let still = shrink(&gif, 96).unwrap_or(gif);
        assert!(picture_type(&still).is_some());
    }

    #[test]
    fn stays_under_its_limit_and_drops_large_pictures_first() {
        let dir = tempfile::tempdir().unwrap();
        let folder = dir.path().join("pictures");
        let mut cache = PictureCache::new(folder.clone());
        cache.max_on_disk = 1_500_000;
        let label = Label { url: String::new(), etag: None, fresh_until: 0 };
        cache.write("icon", &label, &vec![0; 100_000]);
        cache.write("gallery1", &label, &vec![0; 700_000]);
        cache.write("gallery2", &label, &vec![0; 750_000]);
        assert!(folder.join("icon").exists());
        assert!(!folder.join("gallery1").exists());
        assert!(cache.lock().on_disk.unwrap() <= 1_200_000);
    }

    #[test]
    fn reads_the_windows_request() {
        assert_eq!(
            asked("maple-picture://localhost/https%3A%2F%2Fmapleclient.net%2Fa%2520b.png%3Fv%3D1%26w%3D2?size=96"),
            Some(("https://mapleclient.net/a%20b.png?v=1&w=2".into(), Some(96)))
        );
        assert_eq!(asked("http://maple-picture.localhost/https%3A%2F%2Fa.b%2Fc%2Bd.png"), Some(("https://a.b/c+d.png".into(), None)));
        assert_eq!(answer(None, "maple-picture://localhost/x").status(), 404);
    }

    #[test]
    fn freshness_follows_the_site_within_bounds() {
        assert_eq!(fresh_for(None), FRESH_BY_DEFAULT);
        assert_eq!(fresh_for(Some("public, max-age=0, must-revalidate")), FRESH_AT_LEAST);
        assert_eq!(fresh_for(Some("public, max-age=31536000, immutable")), FRESH_AT_MOST);
        assert_eq!(fresh_for(Some("max-age=7200")), 7200);
    }
}
