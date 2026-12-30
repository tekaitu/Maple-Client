//! The Minecraft releases Maple supports. `fabric-mod/versions/releases.json` is the one list: the mod's
//! builds are checked against it, the launcher installs what it names, and the interface reads it too.
//! A new release needs an entry there, not a change here.

use serde::Deserialize;
use std::sync::OnceLock;

#[derive(Deserialize, Debug, Clone, PartialEq)]
#[serde(rename_all = "camelCase")]
pub struct Release {
    pub minecraft: String,
    /// Which of the bundled mod files this release gets.
    pub build: String,
    /// The Java that Maple's mod file needs. It can be newer than what plain Minecraft asks for (1.14 to 1.16.5).
    pub java: u32,
    /// `"fabric"`, or `"legacy-fabric"` for releases that Fabric itself has no names for.
    pub loader: String,
    /// The names Legacy Fabric gives this release, as a Maven coordinate.
    #[serde(default)]
    pub intermediary: Option<String>,
}

impl Release {
    /// Releases before 1.14 have no Fabric API, and Maple's mod file for them does not need it.
    pub fn needs_fabric_api(&self) -> bool {
        self.loader == "fabric"
    }
}

/// Every supported release, newest first.
pub fn all() -> &'static [Release] {
    #[derive(Deserialize)]
    struct File {
        releases: Vec<Release>,
    }
    static LIST: OnceLock<Vec<Release>> = OnceLock::new();
    LIST.get_or_init(|| {
        serde_json::from_str::<File>(include_str!("../../fabric-mod/versions/releases.json"))
            .expect("releases.json is checked by the tests")
            .releases
    })
}

pub fn find(minecraft: &str) -> Option<&'static Release> {
    all().iter().find(|r| r.minecraft == minecraft)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_list_runs_from_the_newest_release_to_1_8_9() {
        assert_eq!(all().last().unwrap().minecraft, "1.8.9");
        let numbers = |r: &Release| r.minecraft.split('.').map(|p| p.parse::<u32>().unwrap()).collect::<Vec<_>>();
        assert!(all().windows(2).all(|w| numbers(&w[0]) > numbers(&w[1])), "newest first, and none twice");
        assert!(find("1.13").is_some() && find("1.8.8").is_none() && find("25w01a").is_none());
    }

    #[test]
    fn every_entry_can_be_installed() {
        for r in all() {
            assert!(crate::game::supported_release(&r.minecraft), "{}", r.minecraft);
            assert!(crate::runtime::supported_major(r.java), "{}", r.minecraft);
            assert_eq!(r.intermediary.is_some(), r.loader == "legacy-fabric", "{}", r.minecraft);
        }
    }
}
