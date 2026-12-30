//! Models and textures of Maple cosmetics, for the previews the launcher draws.
//!
//! The window can't fetch these itself: its security policy allows no outside connections, and a
//! texture loaded as a picture from another address can't be read by the renderer. So the bytes
//! come through here. Each file is checked against the checksum the website gave with it, kept on
//! disk under that checksum, and checked again when it is read back.

use crate::{maple_auth, picture_cache};
use image::codecs::gif::GifDecoder;
use image::{AnimationDecoder, ImageDecoder};
use serde::Serialize;
use std::fs;
use std::io::Cursor;
use std::path::Path;

const MAX_ON_DISK: u64 = 64 * 1024 * 1024;
const MAX_GIF_FRAMES: usize = 128;
/// The longest sheet a window can still draw from.
const MAX_SHEET_HEIGHT: u32 = 16_384;

/// What stands in front of the bytes, so that the window knows how to read them.
#[derive(Serialize, Debug, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct About {
    /// `model` for a .bbmodel, `picture` for a PNG.
    pub kind: &'static str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub animation: Option<maple_auth::CapeAnimationSpec>,
}

#[derive(Debug)]
pub struct Asset {
    pub about: About,
    pub bytes: Vec<u8>,
}

impl Asset {
    /// The length of the description, the description, the file.
    pub fn packed(&self) -> Vec<u8> {
        let about = serde_json::to_vec(&self.about).unwrap_or_default();
        let mut out = Vec::with_capacity(4 + about.len() + self.bytes.len());
        out.extend_from_slice(&(about.len() as u32).to_le_bytes());
        out.extend_from_slice(&about);
        out.extend_from_slice(&self.bytes);
        out
    }
}

/// Reads a file that is already here, or downloads it. Blocks, so never call it on the window's thread.
pub fn get(dir: &Path, base: &str, token: Option<&str>, url: &str, sha256: Option<&str>) -> Result<Asset, String> {
    let Some(sha256) = sha256.and_then(maple_auth::normalize_sha256_hex) else {
        // Without a checksum only a picture may be shown, never a model.
        let picture = picture_cache::shared().and_then(|cache| cache.get(url, None));
        return picture.ok_or("The website gave no checksum for this file.".to_string()).and_then(|p| describe(p.bytes));
    };
    let file = dir.join(&sha256);
    if let Ok(bytes) = fs::read(&file) {
        if maple_auth::compute_sha256_hex(&bytes) == sha256 {
            return describe(bytes);
        }
        let _ = fs::remove_file(&file);
    }
    let bytes = download(base, token, url, &sha256)?;
    let asset = describe(bytes.clone())?;
    let part = dir.join(format!("{sha256}.part"));
    // A full or read-only disk only means that it is downloaded again next time.
    if fs::create_dir_all(dir).is_ok() && fs::write(&part, &bytes).is_ok() && fs::rename(&part, &file).is_ok() {
        picture_cache::make_room(dir, MAX_ON_DISK);
    }
    Ok(asset)
}

fn download(base: &str, token: Option<&str>, url: &str, sha256: &str) -> Result<Vec<u8>, String> {
    let fetch = |token| maple_auth::fetch_verified_cosmetic_asset(base, token, url, sha256, None, None);
    let host = |address: &str| reqwest::Url::parse(address).ok().and_then(|u| u.host_str().map(str::to_ascii_lowercase));
    let answer = match fetch(None) {
        // A cosmetic that isn't public is only given to its owner. The session is for the API and nobody else.
        Err(e) if matches!(e.status, Some(401 | 403 | 404)) && token.is_some() && host(url) == host(base) => fetch(token),
        other => other,
    };
    answer.map_err(String::from)?.map(|(bytes, _)| bytes).ok_or_else(|| "The website sent nothing.".to_string())
}

fn describe(bytes: Vec<u8>) -> Result<Asset, String> {
    if bytes.starts_with(b"\x89PNG\r\n\x1a\n") {
        return Ok(Asset { about: About { kind: "picture", animation: None }, bytes });
    }
    if bytes.starts_with(b"GIF8") {
        return sheet_from_gif(&bytes);
    }
    if bytes.iter().find(|b| !b.is_ascii_whitespace() && !matches!(b, 0xEF | 0xBB | 0xBF)) == Some(&b'{') {
        return Ok(Asset { about: About { kind: "model", animation: None }, bytes });
    }
    Err("This file is neither a model nor a picture Maple can draw.".to_string())
}

/// Lays the frames of a GIF cape under each other as one PNG, the way the website does it, with
/// the time each frame stays.
fn sheet_from_gif(bytes: &[u8]) -> Result<Asset, String> {
    let broken = |_| "This GIF is damaged.".to_string();
    let decoder = GifDecoder::new(Cursor::new(bytes)).map_err(broken)?;
    let (width, height) = decoder.dimensions();
    if !maple_auth::is_known_cape_frame(width, height) {
        return Err(format!("A cape can't be {width} by {height} pixels."));
    }
    let mut sheet: Vec<u8> = Vec::new();
    let mut delays = Vec::new();
    for frame in decoder.into_frames() {
        if delays.len() == MAX_GIF_FRAMES || height * (delays.len() as u32 + 1) > MAX_SHEET_HEIGHT {
            return Err("This GIF has too many frames.".to_string());
        }
        let frame = frame.map_err(broken)?;
        let (numerator, denominator) = frame.delay().numer_denom_ms();
        let delay = f64::from(numerator) / f64::from(denominator.max(1));
        // Browsers show a frame without a time for a tenth of a second, so artists expect that.
        delays.push(if delay <= 10.0 { 100.0 } else { delay });
        sheet.extend_from_slice(frame.into_buffer().as_raw());
    }
    let count = delays.len() as u32;
    let sheet = image::RgbaImage::from_raw(width, height * count, sheet).filter(|_| count > 0).ok_or("This GIF is damaged.")?;
    let mut png = Vec::new();
    sheet.write_to(&mut Cursor::new(&mut png), image::ImageFormat::Png).map_err(broken)?;
    let animation = maple_auth::CapeAnimationSpec {
        format: Some("sprite_sheet".to_string()),
        layout: Some("vertical".to_string()),
        frame_width: Some(width),
        frame_height: Some(height),
        frame_count: Some(count),
        frame_delays_ms: Some(delays),
        loop_anim: Some(true),
        animated: Some(count > 1),
        ..Default::default()
    };
    Ok(Asset { about: About { kind: "picture", animation: Some(animation) }, bytes: png })
}

#[cfg(test)]
mod tests {
    use super::*;
    use image::codecs::gif::GifEncoder;
    use image::{Delay, Frame, Rgba, RgbaImage};
    use std::io::{Read, Write};
    use std::net::TcpListener;

    fn gif(width: u32, height: u32, delays: &[u32]) -> Vec<u8> {
        let mut out = Vec::new();
        {
            let mut encoder = GifEncoder::new(&mut out);
            for (i, ms) in delays.iter().enumerate() {
                let mut picture = RgbaImage::from_pixel(width, height, Rgba([40 * i as u8, 90, 200, 255]));
                picture.put_pixel(0, 0, Rgba([0, 0, 0, 0]));
                encoder.encode_frame(Frame::from_parts(picture, 0, 0, Delay::from_numer_denom_ms(*ms, 1))).unwrap();
            }
        }
        out
    }

    #[test]
    fn a_gif_cape_becomes_a_sheet_with_the_time_of_each_frame() {
        let asset = describe(gif(64, 32, &[50, 200, 0])).unwrap();
        let animation = asset.about.animation.clone().unwrap();
        assert_eq!(animation.frame_count, Some(3));
        assert_eq!(animation.frame_delays_ms, Some(vec![50.0, 200.0, 100.0]));
        let sheet = image::load_from_memory(&asset.bytes).unwrap().to_rgba8();
        assert_eq!(sheet.dimensions(), (64, 96));
        assert_eq!(sheet.get_pixel(5, 5).0, [0, 90, 200, 255]);
        assert_eq!(sheet.get_pixel(5, 69).0, [80, 90, 200, 255]);
        assert_eq!(sheet.get_pixel(0, 0).0[3], 0, "see-through parts stay see-through");
        assert!(describe(gif(50, 50, &[50])).is_ok());
        assert!(describe(gif(64, 20, &[50])).unwrap_err().contains("64 by 20"));
        assert!(describe(b"GIF89a....".to_vec()).is_err());
    }

    #[test]
    fn only_models_and_pictures_get_in() {
        assert_eq!(describe(b" {\"meta\":{}}".to_vec()).unwrap().about.kind, "model");
        assert!(describe(b"<html>".to_vec()).is_err());
        assert!(describe(Vec::new()).is_err());
        let packed = describe(b"{}".to_vec()).unwrap().packed();
        let length = u32::from_le_bytes(packed[..4].try_into().unwrap()) as usize;
        assert_eq!(&packed[4..4 + length], br#"{"kind":"model"}"#);
        assert_eq!(&packed[4 + length..], b"{}");
    }

    #[test]
    fn a_file_is_downloaded_once_and_checked_again_from_disk() {
        let dir = tempfile::tempdir().unwrap();
        let body = br#"{"elements":[]}"#;
        let sha = maple_auth::compute_sha256_hex(body);
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}", listener.local_addr().unwrap());
        let server = std::thread::spawn(move || {
            // First without the session, which the site refuses, then with it.
            let mut seen = Vec::new();
            for _ in 0..3 {
                let (mut stream, _) = listener.accept().unwrap();
                let mut request = [0u8; 4096];
                let n = stream.read(&mut request).unwrap();
                let request = String::from_utf8_lossy(&request[..n]).to_ascii_lowercase();
                let signed_in = request.contains("authorization: bearer secret");
                seen.push(signed_in);
                let answer = if signed_in {
                    format!("HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}", body.len(), String::from_utf8_lossy(body))
                } else {
                    "HTTP/1.1 404 Not Found\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}".to_string()
                };
                stream.write_all(answer.as_bytes()).unwrap();
            }
            seen
        });
        let url = format!("{base}/client/cosmetics/a/model");
        assert_eq!(get(dir.path(), &base, Some("secret"), &url, Some(&sha)).unwrap().bytes, body);
        // No connection this time.
        assert_eq!(get(dir.path(), &base, None, &url, Some(&sha)).unwrap().bytes, body);
        // A changed file on disk is not trusted.
        fs::write(dir.path().join(&sha), b"{\"other\":1}").unwrap();
        assert!(get(dir.path(), &base, None, &url, Some(&sha)).is_err());
        assert!(!dir.path().join(&sha).exists());
        assert_eq!(server.join().unwrap(), [false, true, false]);
        assert!(get(dir.path(), "https://mapleclient.net", Some("secret"), "https://evil.example/m", Some(&sha)).is_err());
    }
}
