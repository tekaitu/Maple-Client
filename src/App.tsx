import { useEffect, useRef, useState } from "react";
import { AccountDrawer } from "./components/AccountDrawer";
import { ChristmasFrost } from "./components/ChristmasFrost";
import { CommandPalette } from "./components/CommandPalette";
import { LogoMark } from "./components/Logo";
import { LicenseDialog } from "./components/LicenseDialog";
import { SignInDialog } from "./components/SignInDialog";
import { SetupWizard } from "./components/SetupWizard";
import { GameDialog } from "./components/GameDialog";
import { FooterBar } from "./components/FooterBar";
import { Header, Sidebar, type PageId } from "./components/Navigation";
import { resetSetupState, shouldAutoOpenSetup } from "./core/setup";
import { LICENSE_VERSION } from "./content/license";
import { api } from "./api/client";
import { useAppData } from "./hooks/useAppData";
import { useTheme } from "./hooks/useTheme";
import { DiagnosticsPage } from "./pages/Diagnostics";
import { HomePage } from "./pages/Home";
import { AboutPage } from "./pages/About";
import { AccountsPage } from "./pages/Accounts";
import { ModsPage } from "./pages/Mods";
import { SkinsPage } from "./pages/Skins";
import { ServersPage } from "./pages/Servers";
import { SocialPage } from "./pages/Social";
import { VersionsPage } from "./pages/Versions";
import { UpdateNotice } from "./components/UpdateNotice";
import { SettingsPage } from "./pages/Settings";
import { pageForShortcut } from "./core/shortcuts";
import { readDiscordEnabled, writeDiscordEnabled } from "./core/discord";
import { useDiscordPresence } from "./hooks/useDiscordPresence";
import { useMapleSocial } from "./hooks/useMapleSocial";
import { notify } from "./core/notifications";
import { Toasts } from "./components/Toasts";
import { requiredJava } from "./core/instances";
import { writeRecent } from "./core/recent";
import { usePlayAs } from "./hooks/usePlayAs";

const COMPACT_KEY = "maple.sidebarCompact";

function readCompact(): boolean {
  try {
    return window.localStorage.getItem(COMPACT_KEY) === "1";
  } catch {
    return false;
  }
}

export default function App() {
  const data = useAppData();
  const playAs = usePlayAs();
  const theme = useTheme();
  const dark = theme !== "light";
  const [page, setPage] = useState<PageId>("home");
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settingsSection, setSettingsSection] = useState<string | undefined>(undefined);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(readCompact);

  const toggleCollapsed = () => {
    setCollapsed((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(COMPACT_KEY, next ? "1" : "0");
      } catch {
        /* local preference only */
      }
      return next;
    });
  };

  // First launch runs the unified 7-step Setup Wizard and resumes incomplete runs cleanly.
  const [setupOpen, setSetupOpen] = useState(() => shouldAutoOpenSetup());
  const [setupRerun, setSetupRerun] = useState(false);
  const [accountOpen, setAccountOpen] = useState(false);
  const [licenseOpen, setLicenseOpen] = useState(false);
  const [accepted, setAccepted] = useState(() => {
    try {
      return window.localStorage.getItem("unlimited.license") === LICENSE_VERSION;
    } catch {
      return false;
    }
  });
  const accept = () => {
    try {
      window.localStorage.setItem("unlimited.license", LICENSE_VERSION);
    } catch {
      /* it will be asked again next time */
    }
    setAccepted(true);
  };

  const reduceMotion = data.settings.status === "ready" && data.settings.data.settings.reduceMotion;
  useEffect(() => {
    document.documentElement.dataset.reduceMotion = reduceMotion ? "true" : "false";
  }, [reduceMotion]);

  // The startup screen: the logo on theme background until settings are in, plus a short beat so it never flashes.
  const booted = data.settings.status !== "loading";
  const [booting, setBooting] = useState(true);
  useEffect(() => {
    if (!booted) return;
    const timer = window.setTimeout(() => setBooting(false), 700);
    return () => window.clearTimeout(timer);
  }, [booted]);

  const navigate = (next: PageId, nextSection?: string) => {
    setAccountOpen(false);
    if (next === "settings") {
      setSettingsSection(nextSection);
      setSettingsOpen(true);
      return;
    }
    setSettingsOpen(false);
    setPage(next);
  };

  const openAccount = () => setAccountOpen(true);
  // The Accounts page already shows the account, so the account button does not also open the panel there.
  const toggleAccount = () => (page === "accounts" ? undefined : setAccountOpen((v) => !v));

  const accountState = data.account.state;
  const microsoftName = accountState.phase === "signedIn" ? accountState.profile : null;
  const offlineMode = playAs.mode === "offline";
  const offlineName = offlineMode ? playAs.name.trim() : "";
  const identity = offlineMode
    ? { name: offlineName || "Choose a name", id: null, offline: true }
    : microsoftName
      ? { name: microsoftName.name, id: microsoftName.id }
      : null;

  useEffect(() => {
    document.documentElement.dataset.playMode = playAs.mode;
  }, [playAs.mode]);

  const accountPhase = data.account.state.phase;
  useEffect(() => {
    if (accountPhase === "signedIn") playAs.useMicrosoft();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [accountPhase]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && !e.altKey && e.key.toLowerCase() === "k") {
        e.preventDefault();
        setPaletteOpen((v) => !v);
        return;
      }
      if (e.key === "Escape" && !e.defaultPrevented && !paletteOpen && settingsOpen) {
        e.preventDefault();
        setSettingsOpen(false);
        return;
      }
      if (paletteOpen) return;
      const target = pageForShortcut(e);
      if (!target) return;
      e.preventDefault();
      navigate(target);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [settingsOpen, paletteOpen]);

  const prevAccount = useRef(accountPhase);
  useEffect(() => {
    const was = prevAccount.current;
    prevAccount.current = accountPhase;
    const state = data.account.state;
    if (state.phase === "signedIn" && (was === "starting" || was === "waiting")) {
      notify({ title: "Signed in to Minecraft", body: state.profile.name, tone: "good" });
    } else if (state.phase === "signedOut" && was !== "signedOut" && state.message?.trim()) {
      notify({ title: "Microsoft sign-in expired", body: state.message, tone: "warn" });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [accountPhase]);

  const javaMissing =
    data.java.status === "ready" && !data.java.data.selected && data.installer.state.phase !== "running";
  const saidJavaMissing = useRef(false);
  useEffect(() => {
    if (!javaMissing) {
      saidJavaMissing.current = false;
      return;
    }
    if (saidJavaMissing.current) return;
    saidJavaMissing.current = true;
    notify({
      title: `Java ${requiredJava(data.selection.version)} is needed`,
      body: "Set up & play can install it for you, or pick a Java in Settings.",
      tone: "warn",
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [javaMissing]);

  const runPhase = data.game.run.phase;

  const prevRun = useRef(runPhase);
  const runState = data.game.run;
  useEffect(() => {
    if (prevRun.current === runPhase) return;
    prevRun.current = runPhase;
    if (runPhase === "running") {
      notify({ title: "Minecraft started", body: `Minecraft ${data.selection.version}`, tone: "good" });
      writeRecent({
        version: data.selection.version,
        loader: data.selection.loader,
        profile: null,
        at: Date.now(),
      });
    } else if (runPhase === "ended") {
      if (runState.phase === "ended" && runState.crash)
        notify({ title: "Minecraft crashed", body: "Open the crash report from Home or Versions.", tone: "bad" });
      else if (runState.phase === "ended") notify({ title: "Minecraft closed", tone: "info" });
    } else if (runPhase === "error" && runState.phase === "error")
      notify({ title: "Minecraft could not start", body: runState.message, tone: "bad" });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [runPhase]);

  const instPhase = data.game.installer.phase;
  const prevInst = useRef(instPhase);
  useEffect(() => {
    if (prevInst.current === instPhase) return;
    const was = prevInst.current;
    prevInst.current = instPhase;
    if (was === "running" && instPhase === "idle")
      notify({ title: "Game files are ready", body: `Minecraft ${data.selection.version}`, tone: "good" });
    else if (instPhase === "error") notify({ title: "Game files could not be downloaded", tone: "bad" });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [instPhase]);

  const [discordOn, setDiscordOn] = useState(readDiscordEnabled);
  const toggleDiscord = () =>
    setDiscordOn((v) => {
      writeDiscordEnabled(!v);
      return !v;
    });
  const launched = data.game.launched;
  const activeVersion = launched?.version ?? data.selection.version;
  const activeLoader = launched?.loader ?? data.selection.loader;
  const activeInstanceName = launched?.instanceName ?? data.selection.instance?.name ?? null;
  const activePlayerName =
    launched?.playerName ??
    (offlineMode ? offlineName || null : microsoftName?.name ?? null);
  const activePlayerUuid =
    launched?.mode === "offline" || offlineMode ? null : microsoftName?.id ?? null;

  useDiscordPresence({
    enabled: discordOn,
    page,
    running: runPhase === "running",
    version: activeVersion,
    loader: activeLoader,
    instanceName: activeInstanceName,
    playerName: activePlayerName,
    playerUuid: activePlayerUuid,
    serverAddress: launched?.serverAddress ?? null,
  });

  const social = useMapleSocial({
    signedIn: Boolean(data.maple.snapshot?.signedIn),
    selfUuid: data.maple.snapshot?.minecraftUuid ?? null,
    activeServer: runPhase === "running" ? (launched?.serverAddress ?? null) : null,
    onSocialPage: page === "social" && !settingsOpen,
  });

  const appVersion = data.app.status === "ready" ? data.app.data.version : null;

  return (
    <main className={`app-shell layout ${dark ? "theme-dark" : ""}`.trim()}>
      <div className={`launcher ${collapsed ? "launcher--collapsed" : ""}`.trim()}>
        <Sidebar
          page={page}
          section={settingsSection}
          settingsOpen={settingsOpen}
          collapsed={collapsed}
          onToggleCollapse={toggleCollapsed}
          onNavigate={navigate}
          appVersion={appVersion}
          maple={data.maple}
        />

        <section className="workspace">
          <Header
            page={page}
            onOpenAccount={openAccount}
            onAccountToggle={toggleAccount}
            accountOpen={accountOpen}
            player={identity}
            maple={data.maple}
            unreadSocialCount={social.unreadCount}
            pendingRequestCount={social.incomingRequestCount}
            onOpenSocial={() => navigate("social")}
          />
          <div className="workspace-col">
            <div className="content">
              <div key={page} className="page-enter">
                {page === "home" && <HomePage data={data} onNavigate={navigate} onOpenAccount={openAccount} />}
                {(page === "versions" || page === "library") && (
                  <VersionsPage data={data} onNavigate={navigate} onOpenAccount={openAccount} />
                )}
                {page === "browse" && <ModsPage data={data} mode="browse" onNavigate={navigate} />}
                {(page === "mods" || page === "modpacks") && <ModsPage data={data} mode="manage" onNavigate={navigate} />}
                {page === "skins" && <SkinsPage data={data} onNavigate={navigate} />}
                {page === "servers" && <ServersPage data={data} onNavigate={navigate} onOpenAccount={openAccount} />}
                {page === "social" && (
                  <SocialPage
                    maple={data.maple}
                    social={social}
                    activeServer={runPhase === "running" ? (launched?.serverAddress ?? null) : null}
                    onNavigate={navigate}
                  />
                )}
                {page === "accounts" && <AccountsPage data={data} onNavigate={navigate} />}
                {page === "about" && <AboutPage data={data} onLicense={() => setLicenseOpen(true)} onNavigate={navigate} />}
                {page === "diagnostics" && <DiagnosticsPage data={data} />}
              </div>
            </div>
            <UpdateNotice />
            <FooterBar data={data} onNavigate={navigate} />
          </div>
        </section>
      </div>

      {settingsOpen && (
        <div
          className="modal-backdrop settings-modal-backdrop"
          onClick={(e) => {
            if (e.target === e.currentTarget) setSettingsOpen(false);
          }}
        >
          <div className="settings-modal" role="dialog" aria-modal="true" aria-label="Settings">
            <SettingsPage
              data={data}
              section={settingsSection}
              onNavigate={navigate}
              onClose={() => setSettingsOpen(false)}
              onOpenSetup={() => {
                resetSetupState();
                setSetupRerun(true);
                setSettingsOpen(false);
                setSetupOpen(true);
              }}
              discord={{ enabled: discordOn, onToggle: toggleDiscord }}
            />
          </div>
        </div>
      )}

      {!accepted && (
        <LicenseDialog mode="gate" onAccept={accept} onDecline={() => void api.quitApp().catch(() => {})} />
      )}
      {accepted && setupOpen && (
        <SetupWizard
          data={data}
          allowDismiss={setupRerun}
          onDismiss={() => {
            setSetupOpen(false);
            setSetupRerun(false);
          }}
          onComplete={(destination) => {
            setSetupOpen(false);
            setSetupRerun(false);
            if (destination === "settings") {
              setSettingsOpen(true);
            } else {
              setSettingsOpen(false);
              setPage("home");
            }
          }}
        />
      )}
      {accepted && <SignInDialog account={data.account} />}
      {accepted && <GameDialog data={data} onNavigate={navigate} />}
      {accepted && licenseOpen && <LicenseDialog mode="view" onClose={() => setLicenseOpen(false)} />}
      <Toasts />
      <AccountDrawer
        open={accountOpen}
        account={data.account}
        onClose={() => setAccountOpen(false)}
        onManage={() => navigate("accounts")}
      />
      <CommandPalette
        open={paletteOpen}
        onClose={() => setPaletteOpen(false)}
        onNavigate={navigate}
        data={data}
      />
      {booting && (
        <div className="boot" role="status" aria-live="polite" aria-label="Loading Maple Client">
          <LogoMark size={76} />
          <span className="boot-spinner" aria-hidden="true" />
          <p className="boot-text">Starting Maple Client…</p>
        </div>
      )}
      <ChristmasFrost />
    </main>
  );
}
