import { isMicrosoftLink, minutesLeft } from "../core/auth";
import { copyText } from "../core/clipboard";
import { notify } from "../core/notifications";
import { errorMessage } from "../api/client";
import type { Account } from "../hooks/useAuth";
import { useTranslation } from "../i18n";
import { CodeQr } from "./AccountPanel";

/**
 * Microsoft sign-in as a window in the middle of the screen:
 * "Microsoft sign-in" while the Microsoft window is open, "Sign in with a code" for the code flow.
 */
export function SignInDialog({ account }: { account: Account }) {
  const { t, dir } = useTranslation();
  const { state } = account;
  if (state.phase !== "starting" && state.phase !== "waiting") return null;

  return (
    <div className="modal-backdrop" dir={dir}>
      <div className="modal signin-modal" role="dialog" aria-modal="true" aria-label={t("dialogs.signInTitle")}>
        {state.phase === "starting" && (
          <div className="code-card" role="status" aria-live="polite">
            <h3 className="code-title">{t("dialogs.signInTitle")}</h3>
            <span className="signin-spinner" aria-hidden="true" />
            <p className="muted small account-name">
              {state.method === "window" ? t("dialogs.signInWindowHint") : t("dialogs.contactingMicrosoft")}
            </p>
            <button type="button" className="btn btn-block" onClick={account.cancel}>
              {t("common.cancel")}
            </button>
          </div>
        )}

        {state.phase === "waiting" && (
          <div className="code-card" role="status" aria-live="polite">
            <h3 className="code-title">{t("dialogs.signInCodeTitle")}</h3>
            <div className="code-row">
              <p className="device-code" aria-label={`Sign-in code ${state.code.userCode}`}>
                {state.code.userCode}
              </p>
              <button
                type="button"
                className="btn btn-primary"
                onClick={() =>
                  void copyText(state.code.userCode).then(
                    () => notify({ title: "Sign-in code copied", tone: "good", category: "system" }),
                    (error: unknown) => notify({ title: "Could not copy sign-in code", body: errorMessage(error), tone: "bad", category: "system" }),
                  )
                }
              >
                {t("common.copy")}
              </button>
            </div>
            <p className="muted small">
              Open the Microsoft page on any device and enter the code above. It works for about{" "}
              {minutesLeft(state.code.expiresIn)} minutes. Maple Client never sees your password.
            </p>
            {isMicrosoftLink(state.code.verificationUri) && (
              <button type="button" className="btn btn-block" onClick={() => account.openLink(state.code.verificationUri)}>
                {t("dialogs.openMicrosoftPage")}
              </button>
            )}
            {state.code.verificationUri.startsWith("https://www.microsoft.com/link") && (
              <CodeQr code={state.code.userCode} />
            )}
            {!isMicrosoftLink(state.code.verificationUri) && (
              <p className="error-text" role="alert">
                Microsoft returned an unexpected address, so no button is offered. Do not enter the code anywhere
                except a microsoft.com page.
              </p>
            )}
            <p className="muted small path">{state.code.verificationUri}</p>
            {account.linkError && (
              <p className="error-text" role="alert">
                {account.linkError}
              </p>
            )}
            <p className="code-wait">
              <span className="mini-spinner" aria-hidden="true" /> {t("dialogs.signInWaiting")}
            </p>
            <button type="button" className="btn btn-block" onClick={account.cancel}>
              {t("common.cancel")}
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
