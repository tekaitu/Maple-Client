//! The connection check on the Diagnostics page.
//!
//! It runs here because the launcher's window may only talk to the launcher itself.
//! The page names a service and never an address, so it can't make the launcher call anything else.

use std::time::Instant;

fn service_url(service: &str) -> Option<&'static str> {
    match service {
        "mojang" => Some("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"),
        "modrinth" => Some("https://api.modrinth.com/v2/tag/loader"),
        "maple" => Some("https://mapleclient.net"),
        _ => None,
    }
}

/// How long the service took to answer, in milliseconds. Any answer counts, as the question is whether it can be reached.
pub fn check(service: &str) -> Result<u64, String> {
    let url = service_url(service).ok_or("Unknown service.")?;
    let client = crate::maple_auth::shared_http_client().map_err(String::from)?;
    let started = Instant::now();
    client
        .head(url)
        .send()
        .map_err(|e| String::from(crate::maple_auth::classify_reqwest_error("No answer", &e)))?;
    Ok(started.elapsed().as_millis() as u64)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_knows_its_own_services() {
        for service in ["mojang", "modrinth", "maple"] {
            assert!(service_url(service).unwrap().starts_with("https://"));
        }
        assert!(check("https://example.com").is_err());
    }
}
