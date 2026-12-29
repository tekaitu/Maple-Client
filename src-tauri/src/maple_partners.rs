//! The partner servers that the Maple team publishes on the website.
//!
//! `GET {base}/client/servers/partners` needs no sign-in. Players see this list
//! as Maple's own, so nothing here is trusted blindly: an entry without a real
//! address is dropped, and pictures are only taken from Maple's own hosts.

use crate::maple_auth::{
    is_trusted_maple_host, send_get_without_account, validate_api_url, website_base_from_api,
    MapleApiError,
};
use crate::servers::valid_address;
use reqwest::Url;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

const MAX_PARTNERS: usize = 100;

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PartnerServer {
    pub id: String,
    pub name: String,
    pub address: String,
    pub description: String,
    pub banner: Option<String>,
    pub icon: Option<String>,
    pub tags: Vec<String>,
    pub featured: bool,
}

#[derive(Deserialize)]
struct WireList {
    /// Read one by one, so that a single bad entry can't empty the list.
    servers: Vec<serde_json::Value>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WirePartner {
    id: String,
    name: String,
    address: String,
    description: Option<String>,
    banner_url: Option<String>,
    logo_url: Option<String>,
    tags: Option<Vec<String>>,
    featured: Option<bool>,
}

fn clean_text(raw: &str, max_chars: usize) -> String {
    let words: Vec<&str> = raw
        .split(|c: char| c.is_whitespace() || c.is_control())
        .filter(|word| !word.is_empty())
        .collect();
    words.join(" ").chars().take(max_chars).collect()
}

/// The website may send a path on itself. Other hosts are refused, as the launcher could not show their pictures.
fn picture_url(raw: Option<&str>, website: &Url) -> Option<String> {
    let raw = raw.map(str::trim).filter(|text| !text.is_empty())?;
    let url = website.join(raw).ok()?;
    let trusted = url.scheme() == "https"
        && url.username().is_empty()
        && url.password().is_none()
        && url.host_str().is_some_and(is_trusted_maple_host);
    trusted.then(|| url.to_string())
}

fn normalize(list: Vec<serde_json::Value>, website: &Url) -> Vec<PartnerServer> {
    let mut seen = HashSet::new();
    list.into_iter()
        .filter_map(|item| serde_json::from_value::<WirePartner>(item).ok())
        .filter_map(|wire| {
            let address = wire.address.trim().to_string();
            let name = clean_text(&wire.name, 80);
            if name.is_empty() || !valid_address(&address) || !seen.insert(wire.id.clone()) {
                return None;
            }
            Some(PartnerServer {
                id: wire.id,
                name,
                address,
                description: clean_text(wire.description.as_deref().unwrap_or_default(), 600),
                banner: picture_url(wire.banner_url.as_deref(), website),
                icon: picture_url(wire.logo_url.as_deref(), website),
                tags: wire
                    .tags
                    .unwrap_or_default()
                    .iter()
                    .map(|tag| clean_text(tag, 40))
                    .filter(|tag| !tag.is_empty())
                    .take(8)
                    .collect(),
                featured: wire.featured.unwrap_or(false),
            })
        })
        .take(MAX_PARTNERS)
        .collect()
}

/// In the order the website gives, which the team sets in its panel.
pub fn fetch_partner_servers(base: &str) -> Result<Vec<PartnerServer>, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/servers/partners"))?;
    let website = validate_api_url(&website_base_from_api(base))?;
    let list: WireList = send_get_without_account(&url, "Could not load partner servers")?;
    Ok(normalize(list.servers, &website))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::io::{Read, Write};
    use std::net::TcpListener;

    fn website() -> Url {
        Url::parse("https://mapleclient.net").unwrap()
    }

    #[test]
    fn keeps_order_and_drops_unusable_entries() {
        let found = normalize(
            vec![
                json!({"id": "b", "name": " Second\nline ", "address": "play.b.example:25566", "tags": ["SMP", " "], "featured": true, "minecraftAddress": "ignored"}),
                json!({"id": "x", "name": "No address", "address": "https://x.example"}),
                json!({"id": "y", "name": "", "address": "y.example"}),
                json!({"id": "z"}),
                json!("text"),
                json!({"id": "b", "name": "Twice", "address": "twice.example"}),
                json!({"id": "a", "name": "First", "address": "a.example", "description": null, "bannerUrl": null, "logoUrl": null}),
            ],
            &website(),
        );
        let ids: Vec<&str> = found.iter().map(|server| server.id.as_str()).collect();
        assert_eq!(ids, ["b", "a"]);
        assert_eq!(found[0].name, "Second line");
        assert_eq!(found[0].tags, ["SMP"]);
        assert!(found[0].featured && !found[1].featured);
    }

    #[test]
    fn takes_pictures_only_from_maple() {
        let picture = |raw: &str| picture_url(Some(raw), &website());
        assert_eq!(
            picture("/logos/a.png").as_deref(),
            Some("https://mapleclient.net/logos/a.png")
        );
        assert_eq!(
            picture("https://assets.mapleclient.net/a.png").as_deref(),
            Some("https://assets.mapleclient.net/a.png")
        );
        for refused in [
            "",
            "http://mapleclient.net/a.png",
            "https://pictures.example/a.png",
            "//pictures.example/a.png",
            "https://user@mapleclient.net/a.png",
            "data:image/png;base64,AAAA",
        ] {
            assert_eq!(picture(refused), None, "{refused}");
        }
    }

    #[test]
    fn asks_without_an_account() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let base = format!("http://{}/api/v1", listener.local_addr().unwrap());
        let server = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut buffer = [0u8; 4096];
            let read = stream.read(&mut buffer).unwrap();
            let body = r#"{"authenticated":false,"servers":[{"id":"a","name":"A","address":"a.example"}],"banners":[]}"#;
            write!(
                stream,
                "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            )
            .unwrap();
            String::from_utf8_lossy(&buffer[..read]).to_lowercase()
        });
        let found = fetch_partner_servers(&base).unwrap();
        let request = server.join().unwrap();
        assert_eq!(found.len(), 1);
        assert!(request.starts_with("get /api/v1/client/servers/partners "));
        assert!(!request.contains("authorization"));
    }
}
