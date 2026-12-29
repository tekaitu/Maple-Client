//! The store link and the announcements that the Maple team publishes on the website.
//!
//! `GET {base}/client/dashboard` is the same document the in-game menus read (`docs/fabric-ui/DASHBOARD.md`)
//! and needs no sign-in. Entries are checked one by one, and only links on Maple's own hosts are kept.

use crate::maple_auth::{is_trusted_maple_host, send_get_without_account, validate_api_url, MapleApiError};
use reqwest::Url;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

const MAX_NEWS: usize = 8;

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Announcement {
    pub id: String,
    pub title: String,
    pub body: String,
    pub url: Option<String>,
    pub date: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MapleDashboard {
    pub store_url: Option<String>,
    pub news: Vec<Announcement>,
}

#[derive(Deserialize)]
struct Wire {
    schema: u32,
    store: Option<WireStore>,
    #[serde(default)]
    news: Vec<serde_json::Value>,
}

#[derive(Deserialize)]
struct WireStore {
    url: Option<String>,
    #[serde(default)]
    enabled: bool,
}

#[derive(Deserialize)]
struct WireNews {
    id: String,
    title: String,
    #[serde(default)]
    body: String,
    url: Option<String>,
    date: Option<String>,
}

fn clean_text(raw: &str, max_chars: usize) -> String {
    let words: Vec<&str> = raw
        .split(|c: char| c.is_whitespace() || c.is_control())
        .filter(|word| !word.is_empty())
        .collect();
    words.join(" ").chars().take(max_chars).collect()
}

/// A page on Maple's website that the launcher may open in the browser.
pub fn maple_page(raw: &str) -> Option<String> {
    let url = Url::parse(raw.trim()).ok()?;
    let trusted = url.scheme() == "https"
        && url.username().is_empty()
        && url.password().is_none()
        && url.port().is_none()
        && url.host_str().is_some_and(is_trusted_maple_host);
    trusted.then(|| url.to_string())
}

fn normalize(wire: Wire) -> MapleDashboard {
    let mut seen = HashSet::new();
    MapleDashboard {
        store_url: wire
            .store
            .filter(|store| store.enabled)
            .and_then(|store| maple_page(store.url.as_deref()?)),
        news: wire
            .news
            .into_iter()
            .filter_map(|item| serde_json::from_value::<WireNews>(item).ok())
            .filter_map(|item| {
                let title = clean_text(&item.title, 120);
                if title.is_empty() || !seen.insert(item.id.clone()) {
                    return None;
                }
                Some(Announcement {
                    id: item.id,
                    title,
                    body: clean_text(&item.body, 1200),
                    url: item.url.as_deref().and_then(maple_page),
                    date: item.date.map(|date| clean_text(&date, 40)),
                })
            })
            .take(MAX_NEWS)
            .collect(),
    }
}

pub fn fetch(base: &str) -> Result<MapleDashboard, MapleApiError> {
    let url = validate_api_url(&format!("{base}/client/dashboard"))?;
    let wire: Wire = send_get_without_account(&url, "Could not load Maple's news")?;
    if wire.schema != 1 {
        return Ok(MapleDashboard { store_url: None, news: Vec::new() });
    }
    Ok(normalize(wire))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn read(value: serde_json::Value) -> MapleDashboard {
        normalize(serde_json::from_value(value).unwrap())
    }

    #[test]
    fn keeps_good_news_and_drops_the_rest() {
        let found = read(json!({
            "schema": 1,
            "store": {"label": "STORE", "url": "https://store.mapleclient.net/", "enabled": true},
            "news": [
                {"id": "a", "title": " Beta\nopen ", "body": "Text", "url": "https://support.mapleclient.net/articles/x", "date": "2026-12-26T21:22:53.643Z", "order": 0},
                {"id": "a", "title": "Twice"},
                {"id": "b", "title": ""},
                {"title": "No id"},
                "text",
                {"id": "c", "title": "Elsewhere", "url": "https://example.com/"}
            ]
        }));
        assert_eq!(found.store_url.as_deref(), Some("https://store.mapleclient.net/"));
        let titles: Vec<&str> = found.news.iter().map(|n| n.title.as_str()).collect();
        assert_eq!(titles, ["Beta open", "Elsewhere"]);
        assert!(found.news[0].url.is_some());
        assert_eq!(found.news[1].url, None);
    }

    #[test]
    fn a_switched_off_store_has_no_link() {
        let found = read(json!({"schema": 1, "store": {"url": "https://store.mapleclient.net/", "enabled": false}}));
        assert_eq!(found.store_url, None);
        assert!(found.news.is_empty());
    }

    #[test]
    fn opens_only_maple_pages() {
        assert!(maple_page("https://mapleclient.net/news").is_some());
        for refused in [
            "",
            "http://mapleclient.net/",
            "https://mapleclient.net.example/",
            "https://user@mapleclient.net/",
            "https://mapleclient.net:8443/",
            "file:///C:/Windows/system32/calc.exe",
            "javascript:alert(1)",
        ] {
            assert_eq!(maple_page(refused), None, "{refused}");
        }
    }
}
