//! Operating-system process lifecycle helpers used by the Tauri launch command.
//!
//! Minecraft command construction stays in `game`; this module owns the
//! fallible process boundary and the child-exit poll contract.

use std::process::{Child, Command};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub(crate) struct GameProcessExit {
    pub(crate) code: Option<i32>,
    pub(crate) stopped: bool,
}

/// Spawn the prepared Minecraft command and return a user-facing failure.
pub(crate) fn spawn_game(command: &mut Command) -> Result<Child, String> {
    command
        .spawn()
        .map_err(|error| format!("Minecraft could not be started: {error}"))
}

/// Poll a tracked process. `None` means the child is still running; `Some`
/// means it exited, was stopped, or could no longer be observed.
pub(crate) fn poll_child(
    child: &Mutex<Option<Child>>,
    stopped: &AtomicBool,
) -> Option<GameProcessExit> {
    let mut child = match child.lock() {
        Ok(child) => child,
        Err(_) => {
            return Some(GameProcessExit {
                code: None,
                stopped: stopped.load(Ordering::SeqCst),
            });
        }
    };

    let code = match child.as_mut() {
        Some(process) => match process.try_wait() {
            Ok(None) => return None,
            Ok(Some(status)) => status.code(),
            Err(_) => None,
        },
        None => None,
    };
    *child = None;
    Some(GameProcessExit {
        code,
        stopped: stopped.load(Ordering::SeqCst),
    })
}

#[cfg(test)]
mod tests {
    use super::{poll_child, spawn_game};
    use std::process::Command;
    use std::sync::atomic::AtomicBool;
    use std::sync::Mutex;
    use std::thread;
    use std::time::{Duration, Instant};

    const FIXTURE_ENV: &str = "MAPLE_GAME_PROCESS_TEST_FIXTURE";

    // Cargo's test executable acts as a portable, local child process fixture.
    #[test]
    fn process_fixture() {
        if let Ok("sleep") = std::env::var(FIXTURE_ENV).as_deref() {
            thread::sleep(Duration::from_secs(10));
        }
    }

    fn fixture_command(mode: &str) -> Command {
        let mut command = Command::new(std::env::current_exe().expect("test executable path"));
        command
            .arg("--exact")
            .arg("game_process::tests::process_fixture")
            .arg("--nocapture")
            .env(FIXTURE_ENV, mode);
        command
    }

    fn wait_for_exit(
        child: &Mutex<Option<std::process::Child>>,
        stopped: &AtomicBool,
    ) -> super::GameProcessExit {
        let deadline = Instant::now() + Duration::from_secs(5);
        loop {
            if let Some(exit) = poll_child(child, stopped) {
                return exit;
            }
            assert!(
                Instant::now() < deadline,
                "child process did not exit in time"
            );
            thread::sleep(Duration::from_millis(10));
        }
    }

    #[test]
    fn missing_java_reports_a_start_failure() {
        let mut command = Command::new(std::env::temp_dir().join("maple-java-does-not-exist.exe"));
        let error = spawn_game(&mut command).unwrap_err();
        assert!(error.starts_with("Minecraft could not be started:"));
    }

    #[test]
    fn process_exit_is_reported_and_removes_the_tracked_child() {
        let child = spawn_game(&mut fixture_command("exit")).expect("fixture process starts");
        let slot = Mutex::new(Some(child));
        let stopped = AtomicBool::new(false);
        let exit = wait_for_exit(&slot, &stopped);

        assert_eq!(exit.code, Some(0));
        assert!(!exit.stopped);
        assert!(slot.lock().unwrap().is_none());
    }

    #[test]
    fn requested_stop_is_preserved_when_the_child_exits() {
        let child = spawn_game(&mut fixture_command("sleep")).expect("fixture process starts");
        let slot = Mutex::new(Some(child));
        let stopped = AtomicBool::new(true);
        slot.lock().unwrap().as_mut().unwrap().kill().unwrap();
        let exit = wait_for_exit(&slot, &stopped);

        assert!(exit.stopped);
        assert!(slot.lock().unwrap().is_none());
    }
}
