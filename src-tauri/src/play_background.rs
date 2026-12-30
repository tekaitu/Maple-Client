//! The player's own picture behind the Play area.
//!
//! The window sends it already redrawn as a JPEG of at most 2560 pixels (see src/core/playBackground.ts). It is kept in the
//! launcher's own folder, so it survives updates and does not depend on the original file.

use std::path::Path;

const FILE: &str = "play-background.jpg";
const PREFIX: &str = "data:image/jpeg;base64,";
const MAX_BYTES: usize = 8 * 1024 * 1024;

fn is_jpeg(bytes: &[u8]) -> bool {
    bytes.starts_with(&[0xFF, 0xD8, 0xFF])
}

pub fn save(dir: &Path, picture: Option<&str>) -> Result<(), String> {
    let file = dir.join(FILE);
    let Some(picture) = picture else {
        return match std::fs::remove_file(&file) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => Err(format!("The picture could not be removed: {e}")),
            _ => Ok(()),
        };
    };
    let text = picture.strip_prefix(PREFIX).ok_or("The picture could not be prepared.")?;
    if text.len() > MAX_BYTES / 3 * 4 + 4 {
        return Err("This picture is too large.".to_string());
    }
    let bytes = crate::base64::decode(text)?;
    if !is_jpeg(&bytes) {
        return Err("The picture could not be prepared.".to_string());
    }
    let failed = |e: std::io::Error| format!("The picture could not be saved: {e}");
    std::fs::create_dir_all(dir).map_err(failed)?;
    let part = file.with_extension("part");
    std::fs::write(&part, &bytes).map_err(failed)?;
    std::fs::rename(&part, &file).map_err(failed)
}

/// The saved picture as an address the window may show, or nothing when it is gone or damaged.
pub fn read(dir: &Path) -> Option<String> {
    let file = dir.join(FILE);
    if std::fs::metadata(&file).ok()?.len() > MAX_BYTES as u64 {
        return None;
    }
    let bytes = std::fs::read(file).ok()?;
    is_jpeg(&bytes).then(|| format!("{PREFIX}{}", crate::skins::b64_encode(&bytes)))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_picture_survives_and_damaged_files_are_ignored() {
        let dir = std::env::temp_dir().join(format!("maple-background-{}", std::process::id()));
        assert_eq!(read(&dir), None);
        assert!(save(&dir, None).is_ok(), "nothing to remove is fine");
        let picture = format!("{PREFIX}{}", crate::skins::b64_encode(&[0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3]));
        save(&dir, Some(&picture)).unwrap();
        assert_eq!(read(&dir).as_deref(), Some(picture.as_str()));
        assert!(save(&dir, Some("data:image/png;base64,AAAA")).is_err());
        assert!(save(&dir, Some(&format!("{PREFIX}AAAA"))).is_err(), "not a JPEG");
        assert_eq!(read(&dir).as_deref(), Some(picture.as_str()), "a refused picture leaves the old one");
        std::fs::write(dir.join(FILE), b"broken").unwrap();
        assert_eq!(read(&dir), None);
        save(&dir, None).unwrap();
        assert!(!dir.join(FILE).exists());
        let _ = std::fs::remove_dir_all(&dir);
    }
}
