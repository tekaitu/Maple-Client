import { BrandIcon } from "./BrandIcon";
import { useEffect, useState } from "react";
import type { Account } from "../hooks/useAuth";
import { Banner, Card, Skeleton } from "./ui";
import { useTranslation } from "../i18n";

/** QR code of the Microsoft link with the code already filled in. Quietly shows nothing if it cannot be drawn. */
export function CodeQr({ code }: { code: string }) {
  const [src, setSrc] = useState<string | null>(null);
  useEffect(() => {
    let alive = true;
    void import("qrcode")
      .then((m) => (m.default ?? m).toDataURL(`https://www.microsoft.com/link?otc=${encodeURIComponent(code)}`, { margin: 1, width: 132 }))
      .then((url) => alive && setSrc(url))
      .catch(() => alive && setSrc(null));
    return () => {
      alive = false;
    };
  }, [code]);
  if (!src) return null;
  return (
    <div className="code-qr">
      <img src={src} width={76} height={76} alt="QR code that opens the Microsoft page with your code filled in" />
      <div>
        <strong>Scan the code</strong>
        <small>Opens the page with the code already filled in.</small>
      </div>
    </div>
  );
}

/** How to sign in, for a player who is not. Every state comes from the backend. */
export function AccountPanel({ account }: { account: Account }) {
  const { t } = useTranslation();
  const { state } = account;

  return (
    <Card title={t("header.account")} icon={<BrandIcon name="microsoft" size={18} />} className="account-card">
      {state.phase === "checking" && <Skeleton label={t("play.checkingAccount")} lines={2} />}

      {state.phase === "notConfigured" && (
        <>
          <div className="account-hero">
            <div className="account-hero-brand">
              <BrandIcon name="minecraft" size={24} />
            </div>
            <p className="muted small">Sign-in is not available in this build.</p>
          </div>
        </>
      )}

      {state.phase === "signedOut" && (
        <>
          <div className="account-hero">
            <div className="account-hero-brand">
              <BrandIcon name="minecraft" size={26} />
            </div>
            <p className="account-name">Not signed in</p>
            <p className="muted small">Use the Microsoft account that owns Minecraft: Java Edition.</p>
          </div>
          {state.message && (
            <p className="error-text" role="alert">
              {state.message}
            </p>
          )}
          <button
            type="button"
            className="btn btn-signin btn-block"
            aria-label={t("accountDrawer.signInWithMicrosoft")}
            onClick={() => account.signIn()}
          >
            <span className="signin-icons" aria-hidden="true">
              <BrandIcon name="microsoft" size={22} />
            </span>
            <span className="signin-text">
              <strong>{t("accountDrawer.signInWithMicrosoft")}</strong>
              <small>Minecraft: Java Edition</small>
            </span>
          </button>
          <button type="button" className="btn btn-quiet btn-block" onClick={() => account.signIn("code")}>
            Sign in with a code instead
          </button>
        </>
      )}

      {/* "starting" and "waiting" are shown by SignInDialog, a window in the middle of the screen */}

      {state.phase === "error" && (
        <Banner
          tone="bad"
          title={t("accounts.signInProblem")}
          actions={
            <button type="button" className="btn" onClick={() => account.signIn()}>
              {t("common.tryAgain")}
            </button>
          }
        >
          {state.message}
        </Banner>
      )}
    </Card>
  );
}
