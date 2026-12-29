import { lazy, Suspense, useCallback, useEffect, useRef, useState } from "react";
import { AccountDrawer } from "./components/AccountDrawer";
import { ChristmasFrost } from "./components/ChristmasFrost";
import { DownloadCenter } from "./components/DownloadCenter";
import { HomeLayoutEditor } from "./components/HomeLayoutEditor";
import { CommandPalette } from "./components/CommandPalette";
import { LogoMark } from "./components/Logo";
import { LicenseDialog } from "./components/LicenseDialog";
import { SignInDialog } from "./components/SignInDialog";
import { SetupWizard } from "./components/SetupWizard";
import { GameDialog } from "./components/GameDialog";
import { Header, Sidebar, type PageId } from "./components/Navigation";
import { resetSetupState, shouldAutoOpenSetup } from "./core/setup";
import { LICENSE_VERSION } from "./content/license";
import { api, errorMessage } from "./api/client";
import { useAppData, type AppData } from "./hooks/useAppData";
import { useTheme } from "./hooks/useTheme";
import type { UpdateCheck } from "./api/types";
import { HomePage } from "./pages/Home";
import { ServersPage } from "./pages/Servers";
import { UpdateNotice } from "./components/UpdateNotice";
import { pageForShortcut } from "./core/shortcuts";
import { readDiscordEnabled, writeDiscordEnabled } from "./core/discord";
import { useDiscordPresence } from "./hooks/useDiscordPresence";
import { notify, type NotificationTarget } from "./core/notifications";
import { Toasts } from "./components/Toasts";
import { writeRecent } from "./core/recent";
import {
  defaultServerResolver,
  initialCanonicalServerState,
  resolveCanonicalServerTransition,
  type CanonicalServerState,
} from "./core/serverRecognition";
import { usePlayAs } from "./hooks/usePlayAs";
import { useSocial } from "./hooks/useSocial";
import { markReleaseSeen, readAutoUpdateCheck, readLastSeenRelease } from "./core/updates";
import { recordDownloadJob } from "./core/downloads";
import { recordGamingSession } from "./core/insights";
import { I18nProvider, LANGUAGE_STORAGE_KEY, normalizeLanguage, translate, useTranslation, type AppLanguage } from "./i18n";

const COMPACT_KEY = "maple.sidebarCompact";

const AboutPage = lazy(() => import("./pages/About").then((module) => ({ default: module.AboutPage })));
const AccountsPage = lazy(() => import("./pages/Accounts").then((module) => ({ default: module.AccountsPage })));
const DiagnosticsPage = lazy(() => import("./pages/Diagnostics").then((module) => ({ default: module.DiagnosticsPage })));
const FriendsPage = lazy(() => import("./pages/Friends").then((module) => ({ default: module.FriendsPage })));
const ModsPage = lazy(() => import("./pages/Mods").then((module) => ({ default: module.ModsPage })));
const SettingsPage = lazy(() => import("./pages/Settings").then((module) => ({ default: module.SettingsPage })));
const SkinsPage = lazy(() => import("./pages/Skins").then((module) => ({ default: module.SkinsPage })));
const VersionsPage = lazy(() => import("./pages/Versions").then((module) => ({ default: module.VersionsPage })));
const NewsPage = lazy(() => import("./pages/News").then((module) => ({ default: module.NewsPage })));

function PageLoading() {
  return (
    <div className="page-loading" role="status" aria-label="Loading page">
      <span className="page-loading__spinner" aria-hidden="true" />
    </div>
  );
}

function readCompact(): boolean {
  try {
    return window.localStorage.getItem(COMPACT_KEY) === "1";
  } catch {
    return false;
  }
}

export default function App() {
  const data = useAppData();
  const savedLanguage: AppLanguage | null =
    data.settings.status === "ready" && data.settings.data.settings.language
      ? normalizeLanguage(data.settings.data.settings.language)
      : null;

  const syncedLanguage = data.maple?.snapshot?.syncedSettings?.language
    ? normalizeLanguage(data.maple.snapshot.syncedSettings.language)
    : null;

  const storedLanguage: AppLanguage | null = (() => {
    try {
      const raw = window.localStorage.getItem(LANGUAGE_STORAGE_KEY);
      return raw ? normalizeLanguage(raw) : null;
    } catch {
      return null;
    }
  })();

  const effectiveInitialLanguage = storedLanguage ?? savedLanguage ?? syncedLanguage;

  const handleLanguageChange = useCallback(
    (next: AppLanguage) => {
      if (data.settings.status !== "ready") return;
      const cur = data.settings.data.settings;
      if (normalizeLanguage(cur.language) === next) return;
      void api
        .updateSettings({ language: next })
        .then((outcome) => {
          if (outcome.ok && outcome.state) {
            data.applySettings(outcome.state);
            return;
          }
          notify({
            title: translate(next, "settings.general.languageSaveFailedTitle"),
            body: outcome.errors[0]?.message ?? translate(next, "settings.general.languageSaveFailed"),
            tone: "bad",
            importance: "important",
            dedupeKey: "settings:language-save",
            target: { page: "settings", section: "general" },
          });
        })
        .catch((error: unknown) => {
          notify({
            title: translate(next, "settings.general.languageSaveFailedTitle"),
            body: errorMessage(error),
            tone: "bad",
            importance: "important",
            dedupeKey: "settings:language-save",
            target: { page: "settings", section: "general" },
          });
        });
    },
    [data],
  );

  return (
    <I18nProvider initialLanguage={effectiveInitialLanguage} onLanguageChange={handleLanguageChange}>
      <AppWorkspace data={data} />
    </I18nProvider>
  );
}

function AppWorkspace({ data }: { data: AppData }) {
  const { t, dir } = useTranslation();
  const playAs = usePlayAs();
  const theme = useTheme();
  const dark = theme !== "light";
  const [page, setPage] = useState<PageId>("home");
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settingsSection, setSettingsSection] = useState<string | undefined>(undefined);
  const [socialTarget, setSocialTarget] = useState<Extract<NotificationTarget, { page: "friends" }> | null>(null);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(readCompact);
  const [updateCheck, setUpdateCheck] = useState<UpdateCheck | null>(null);
  const [updateCheckError, setUpdateCheckError] = useState<string | null>(null);
  const [updateChecking, setUpdateChecking] = useState(false);
  const [seenRelease, setSeenRelease] = useState(readLastSeenRelease);

  const checkUpdates = useCallback(async () => {
    setUpdateChecking(true);
    setUpdateCheckError(null);
    try {
      const result = await api.checkForUpdates();
      setUpdateCheck(result);
      return result;
    } catch (error) {
      setUpdateCheckError(errorMessage(error));
      return null;
    } finally {
      setUpdateChecking(false);
    }
  }, []);

  useEffect(() => {
    if (!readAutoUpdateCheck()) return;
    const timer = window.setTimeout(() => void checkUpdates(), 4000);
    return () => window.clearTimeout(timer);
  }, [checkUpdates]);

  useEffect(() => {
    if (page !== "news" || !updateCheck?.latest) return;
    markReleaseSeen(updateCheck.latest);
    setSeenRelease(updateCheck.latest);
  }, [page, updateCheck]);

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
  const [downloadsOpen, setDownloadsOpen] = useState(false);
  const [layoutOpen, setLayoutOpen] = useState(false);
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

  const handleNotificationTarget = (target: NotificationTarget) => {
    if (target.page === "friends") {
      setSocialTarget(target);
      navigate("friends");
      return;
    }
    navigate(target.page, target.section);
  };

  const accountButtonRef = useRef<HTMLButtonElement>(null);
  const openAccount = () => setAccountOpen(true);
  // The Accounts page already shows the account, so the account button does not also open the panel there.
  const toggleAccount = () => (page === "accounts" ? undefined : setAccountOpen((v) => !v));

  const accountState = data.account.state;
  const microsoftName = accountState.phase === "signedIn" ? accountState.profile : null;
  const offlineMode = playAs.mode === "offline";
  const offlineName = offlineMode ? playAs.name.trim() : "";
  const identity = offlineMode
    ? { name: offlineName || t("header.chooseName"), id: null, offline: true }
    : microsoftName
      ? { name: microsoftName.name, id: microsoftName.id }
      : null;

  useEffect(() => {
    document.documentElement.dataset.playMode = playAs.mode;
  }, [playAs.mode]);

  const accountPhase = data.account.state.phase;
  // Signing in by hand means playing with that account. A login restored at startup
  // must not replace a saved offline choice.
  const signingIn = useRef(false);
  useEffect(() => {
    if (accountPhase === "starting" || accountPhase === "waiting") {
      signingIn.current = true;
      return;
    }
    if (accountPhase === "signedIn" && signingIn.current) playAs.useMicrosoft();
    signingIn.current = false;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [accountPhase]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && !e.altKey && e.key.toLowerCase() === "k") {
        e.preventDefault();
        setPaletteOpen((v) => !v);
        return;
      }
      if (e.key === "Escape" && !e.defaultPrevented) {
        if (paletteOpen) {
          e.preventDefault();
          setPaletteOpen(false);
          return;
        }
        if (accountOpen) {
          e.preventDefault();
          setAccountOpen(false);
          return;
        }
        if (settingsOpen) {
          e.preventDefault();
          setSettingsOpen(false);
          return;
        }
      }
      if (paletteOpen) return;
      const target = pageForShortcut(e);
      if (!target) return;
      e.preventDefault();
      navigate(target);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [settingsOpen, paletteOpen, accountOpen]);

  const prevAccount = useRef(accountPhase);
  useEffect(() => {
    const was = prevAccount.current;
    prevAccount.current = accountPhase;
    const state = data.account.state;
    if (state.phase === "signedOut" && was !== "signedOut" && state.message?.trim()) {
      notify({
        title: t("notifications.msAuthExpiredTitle"),
        body: state.message,
        tone: "warn",
        importance: "important",
        dedupeKey: "ms-auth-expired",
        target: { page: "accounts" },
      });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [accountPhase]);

  const runPhase = data.game.run.phase;

  const prevRun = useRef(runPhase);
  const sessionStartRef = useRef<{ at: number; instanceId: string | null; instanceName: string; minecraft: string; loader: string } | null>(null);
  const runState = data.game.run;
  useEffect(() => {
    if (prevRun.current === runPhase) return;
    const wasRunning = prevRun.current === "running";
    prevRun.current = runPhase;
    if (runPhase === "running") {
      const startedAt = Date.now();
      sessionStartRef.current = {
        at: startedAt,
        instanceId: data.selection.instance?.id ?? null,
        instanceName: data.game.launched?.instanceName ?? data.selection.instance?.name ?? data.selection.version,
        minecraft: data.game.launched?.version ?? data.selection.version,
        loader: data.game.launched?.loader ?? data.selection.loader,
      };
      writeRecent({
        version: data.selection.version,
        loader: data.selection.loader,
        profile: null,
        at: startedAt,
      });
    } else if (runPhase === "ended") {
      if (wasRunning && sessionStartRef.current) {
        const s = sessionStartRef.current;
        sessionStartRef.current = null;
        recordGamingSession({
          instanceId: s.instanceId,
          instanceName: s.instanceName,
          minecraft: s.minecraft,
          loader: s.loader,
          startedAt: s.at,
          endedAt: Date.now(),
        });
      }
      if (runState.phase === "ended" && runState.crash) {
        notify({
          title: t("notifications.crashedTitle"),
          body: t("notifications.crashedBody"),
          tone: "bad",
          importance: "important",
          dedupeKey: "mc-crashed",
          target: { page: "versions" },
        });
      }
    } else if (runPhase === "error" && runState.phase === "error") {
      sessionStartRef.current = null;
      notify({
        title: t("notifications.launchErrorTitle"),
        body: runState.message,
        tone: "bad",
        importance: "important",
        dedupeKey: "mc-launch-error",
        target: { page: "versions" },
      });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [runPhase]);

  const instPhase = data.game.installer.phase;
  const prevInst = useRef(instPhase);
  const gameInstallStartRef = useRef<number>(0);
  useEffect(() => {
    if (prevInst.current === instPhase) return;
    const prev = prevInst.current;
    prevInst.current = instPhase;
    if (instPhase === "running") {
      gameInstallStartRef.current = Date.now();
    } else if (prev === "running") {
      const startedAt = gameInstallStartRef.current || Date.now();
      const label = `Minecraft ${data.selection.version} (${data.selection.loader})`;
      if (instPhase === "error") {
        const errMsg = data.game.installer.phase === "error" ? data.game.installer.message : null;
        recordDownloadJob({
          kind: "game",
          title: label,
          detail: "Game files installation",
          status: "failed",
          percent: null,
          error: errMsg,
          startedAt,
          finishedAt: Date.now(),
        });
        notify({
          title: t("notifications.installErrorTitle"),
          tone: "bad",
          importance: "important",
          dedupeKey: "mc-install-error",
          target: { page: "versions" },
        });
      } else if (instPhase === "cancelled") {
        recordDownloadJob({
          kind: "game",
          title: label,
          detail: "Cancelled by user",
          status: "cancelled",
          percent: null,
          startedAt,
          finishedAt: Date.now(),
        });
      } else if (instPhase === "idle") {
        recordDownloadJob({
          kind: "game",
          title: label,
          detail: "Verified & installed",
          status: "done",
          percent: 100,
          startedAt,
          finishedAt: Date.now(),
        });
      }
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [instPhase]);

  const javaInstPhase = data.installer.state.phase;
  const prevJavaInst = useRef(javaInstPhase);
  const javaInstallStartRef = useRef<number>(0);
  useEffect(() => {
    if (prevJavaInst.current === javaInstPhase) return;
    const prev = prevJavaInst.current;
    prevJavaInst.current = javaInstPhase;
    if (javaInstPhase === "running") {
      javaInstallStartRef.current = Date.now();
    } else if (prev === "running") {
      const startedAt = javaInstallStartRef.current || Date.now();
      if (javaInstPhase === "error") {
        const errMsg = data.installer.state.phase === "error" ? data.installer.state.message : null;
        recordDownloadJob({
          kind: "java",
          title: "Java Runtime",
          detail: "Runtime installation",
          status: "failed",
          percent: null,
          error: errMsg,
          startedAt,
          finishedAt: Date.now(),
        });
      } else if (javaInstPhase === "cancelled") {
        recordDownloadJob({
          kind: "java",
          title: "Java Runtime",
          detail: "Cancelled by user",
          status: "cancelled",
          percent: null,
          startedAt,
          finishedAt: Date.now(),
        });
      } else if (javaInstPhase === "done") {
        recordDownloadJob({
          kind: "java",
          title: "Java Runtime",
          detail: "Verified & installed",
          status: "done",
          percent: 100,
          startedAt,
          finishedAt: Date.now(),
        });
      }
    }
  }, [javaInstPhase, data.installer.state]);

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

  const rawServerAddress = runPhase === "running" ? launched?.serverAddress ?? null : null;
  const [canonicalServer, setCanonicalServer] = useState<CanonicalServerState>(initialCanonicalServerState);

  useEffect(() => {
    const running = runPhase === "running";
    if (!running || !rawServerAddress) {
      setCanonicalServer(initialCanonicalServerState());
      return;
    }

    const cached = defaultServerResolver.getCached(rawServerAddress);
    setCanonicalServer((prev) => resolveCanonicalServerTransition(prev, rawServerAddress, true, cached));

    let cancelled = false;
    if (typeof api.resolveServerIdentity === "function") {
      void Promise.resolve(api.resolveServerIdentity(rawServerAddress))
        .then((identity) => {
          if (cancelled || !identity) return;
          setCanonicalServer((prev) => resolveCanonicalServerTransition(prev, rawServerAddress, true, identity));
        })
        .catch(() => {});
    }

    return () => {
      cancelled = true;
    };
  }, [runPhase, rawServerAddress]);

  const effectiveServerAddress =
    runPhase === "running" ? canonicalServer.canonicalAddress ?? rawServerAddress : null;

  useDiscordPresence({
    enabled: discordOn,
    page,
    running: runPhase === "running",
    version: activeVersion,
    loader: activeLoader,
    instanceName: activeInstanceName,
    playerName: activePlayerName,
    playerUuid: activePlayerUuid,
    serverAddress: effectiveServerAddress,
    serverIdentity: canonicalServer.canonicalIdentity,
  });

  const social = useSocial({
    mapleSnapshot: data.maple.snapshot,
    activeOnFriendsPage: page === "friends",
    gameRunning: runPhase === "running",
    serverAddress: effectiveServerAddress,
  });

  const appVersion = data.app.status === "ready" ? data.app.data.version : null;

  return (
    <main className={`app-shell layout ${dark ? "theme-dark" : ""}`.trim()} dir={dir}>
      <div className={`launcher ${collapsed ? "launcher--collapsed" : ""}`.trim()}>
        <Sidebar
          page={page}
          section={settingsSection}
          settingsOpen={settingsOpen}
          collapsed={collapsed}
          onToggleCollapse={toggleCollapsed}
          onNavigate={navigate}
          appVersion={appVersion}
          updateAvailable={updateCheck ? updateCheck.available : null}
          maple={data.maple}
          socialBadgeCount={social.pendingIncomingCount}
          newsUnread={Boolean(updateCheck?.latest && updateCheck.latest !== seenRelease)}
        />

        <section className="workspace">
          <Header
            page={page}
            onOpenSearch={() => setPaletteOpen(true)}
            onOpenDownloads={() => setDownloadsOpen(true)}
            onCustomize={() => setLayoutOpen(true)}
            activeDownloads={(instPhase === "running" ? 1 : 0) + (javaInstPhase === "running" ? 1 : 0)}
            onOpenAccount={openAccount}
            onAccountToggle={toggleAccount}
            onNotificationTarget={handleNotificationTarget}
            accountOpen={accountOpen}
            accountButtonRef={accountButtonRef}
            player={identity}
          />
          <div className="workspace-col">
            <div className="content">
              <div key={page} className="page-enter">
                <Suspense fallback={<PageLoading />}>
                  {page === "home" && (
                    <HomePage
                      data={data}
                      onNavigate={navigate}
                      onOpenAccount={openAccount}
                      onOpenDownloads={() => setDownloadsOpen(true)}
                      friends={social.friends}
                      friendsLoading={social.loading}
                      friendsEligible={social.eligible}
                      pendingRequestCount={social.pendingIncomingCount}
                      onOpenFriends={() => navigate("friends")}
                      onAddFriend={() => handleNotificationTarget({ page: "friends", tab: "find" })}
                      updateCheck={updateCheck}
                    />
                  )}
                  {(page === "versions" || page === "library") && (
                    <VersionsPage data={data} onNavigate={navigate} onOpenAccount={openAccount} />
                  )}
                  {page === "browse" && <ModsPage data={data} mode="browse" onNavigate={navigate} />}
                  {(page === "mods" || page === "modpacks") && <ModsPage data={data} mode="manage" onNavigate={navigate} />}
                  {page === "skins" && <SkinsPage data={data} onNavigate={navigate} />}
                  {page === "servers" && <ServersPage data={data} onNavigate={navigate} onOpenAccount={openAccount} />}
                  {page === "news" && (
                    <NewsPage
                      check={updateCheck}
                      version={data.selection.version}
                      checking={updateChecking}
                      error={updateCheckError}
                      onCheck={() => void checkUpdates()}
                    />
                  )}
                  {page === "friends" && (
                    <FriendsPage
                      social={social}
                      maple={data.maple}
                      account={data.account}
                      pendingTarget={socialTarget}
                      onConsumeTarget={() => setSocialTarget(null)}
                      onNavigate={navigate}
                    />
                  )}
                  {page === "accounts" && <AccountsPage data={data} onNavigate={navigate} />}
                  {page === "about" && <AboutPage data={data} onLicense={() => setLicenseOpen(true)} onNavigate={navigate} />}
                  {page === "diagnostics" && <DiagnosticsPage data={data} />}
                </Suspense>
              </div>
            </div>
            <UpdateNotice sharedCheck={updateCheck} />
          </div>
        </section>
      </div>

      {settingsOpen && (
        <div
          className="modal-backdrop settings-modal-backdrop"
          dir={dir}
          onClick={(e) => {
            if (e.target === e.currentTarget) setSettingsOpen(false);
          }}
        >
          <div className="settings-modal" role="dialog" aria-modal="true" aria-label={t("settings.title")}>
            <Suspense fallback={<PageLoading />}>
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
            </Suspense>
          </div>
        </div>
      )}

      {!accepted && (
        <LicenseDialog
          mode="gate"
          onAccept={accept}
          onDecline={() =>
            void api.quitApp().catch((error: unknown) =>
              notify({ title: "Could not close Maple Client", body: errorMessage(error), tone: "bad", category: "system" }),
            )
          }
        />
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
      <HomeLayoutEditor open={layoutOpen} onClose={() => setLayoutOpen(false)} />
      <DownloadCenter open={downloadsOpen} onClose={() => setDownloadsOpen(false)} data={data} />
      <Toasts />
      <AccountDrawer
        open={accountOpen}
        account={data.account}
        anchorRef={accountButtonRef}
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
        <div className="boot" role="status" aria-live="polite" aria-label={t("common.loadingAppAria")}>
          <LogoMark size={76} />
          <span className="boot-spinner" aria-hidden="true" />
          <p className="boot-text">{t("common.startingApp")}</p>
        </div>
      )}
      <ChristmasFrost />
    </main>
  );
}
