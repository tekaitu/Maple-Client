import React from "react";
import ReactDOM from "react-dom/client";
import "@fontsource-variable/plus-jakarta-sans";
import "@fontsource/inter/400.css";
import "@fontsource/inter/500.css";
import "@fontsource/inter/600.css";
import "@fontsource/inter/700.css";
import "@fontsource-variable/jetbrains-mono";
import "@fontsource-variable/noto-sans-arabic";
import App from "./App";
import { ErrorBoundary } from "./components/ErrorBoundary";
import { InstallerApp } from "./installer/InstallerApp";
import { initTheme } from "./core/theme";
import { initWindowFrame } from "./core/windowFrame";
import "./styles/legacy.css";
import "./styles/tokens.css";
import "./styles/base.css";
import "./styles/shell.css";
import "./styles/pages.css";
import "./styles/effects.css";
import "./styles/studio.css";
import "./styles/ui.css";
import "./styles/classic.css";
import "./styles/buttons.css";
import "./styles/maple.css";
import "./styles/ember.css";
import "./styles/versions.css";
import "./styles/obsidian.css";
import "./styles/front-design.css";
import "./styles/setup.css";
import "./styles/friends.css";
import "./styles/rtl.css";
import "./styles/maple-identity.css";
import "./styles/launcher-system.css";
import "./styles/maple-launcher.css";
import "./styles/maple-kit.css";
import "./styles/maple-rail.css";
import "./styles/maple-home.css";
import "./styles/maple-glass.css";

initTheme();
initWindowFrame();

const isInstallerMode =
  typeof window !== "undefined" &&
  (new URLSearchParams(window.location.search).get("mode") === "installer" ||
    window.location.hash === "#installer");

ReactDOM.createRoot(document.getElementById("root") as HTMLElement).render(
  <React.StrictMode>
    <ErrorBoundary>{isInstallerMode ? <InstallerApp /> : <App />}</ErrorBoundary>
  </React.StrictMode>,
);
