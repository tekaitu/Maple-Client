import { useState } from "react";
import { BrandIcon } from "./BrandIcon";
import { Button } from "./Button";
import { UserIcon } from "./Icons";
import { usernameError } from "../core/game";
import { usePlayAs } from "../hooks/usePlayAs";
import type { Account } from "../hooks/useAuth";

/** Where the first-launch prompt is up to: the two ways in, or naming the guest. */
type Step = "choice" | "guest";

/**
 * The first thing a new install asks: play with the Microsoft account that owns
 * Minecraft, or continue as a guest. A guest has to pick the offline name the
 * game will start as, because Minecraft refuses to launch without one.
 *
 * Nothing here talks to a server on its own: the Microsoft button starts the
 * normal sign-in flow, and the guest name is written by the same hook the rest
 * of the launcher uses, so Play already knows the answer once this closes.
 */
export function FirstRun({ account, onDone }: { account: Account; onDone: () => void }) {
  const playAs = usePlayAs();
  const [step, setStep] = useState<Step>("choice");
  const [name, setName] = useState(() => playAs.name);
  const [touched, setTouched] = useState(false);

  const problem = usernameError(name);
  const shownProblem = touched || name.length > 0 ? problem : null;

  const useGuest = () => {
    setTouched(true);
    if (problem) return;
    playAs.useOffline(name.trim());
    onDone();
  };

  return (
    <div className="modal-backdrop firstrun-layer">
      <div className="modal firstrun" role="dialog" aria-modal="true" aria-labelledby="firstrun-title">
        <header className="firstrun-head">
          <p className="eyebrow">Welcome to Maple Client</p>
          <h2 id="firstrun-title">{step === "choice" ? "How do you want to play?" : "Choose your offline name"}</h2>
          <p className="muted small">
            {step === "choice"
              ? "Minecraft: Java Edition can sign in with the Microsoft account that owns the game, or start without an account. You can change this at any time."
              : "This name is what the game starts as. It is not checked against Mojang, so it works for singleplayer and offline-mode servers only."}
          </p>
        </header>

        {step === "choice" ? (
          <div className="firstrun-options">
            <button type="button" className="firstrun-option" onClick={() => { onDone(); account.signIn(); }}>
              <span className="firstrun-option-icon firstrun-option-ms" aria-hidden="true">
                <BrandIcon name="microsoft" size={26} />
              </span>
              <span className="firstrun-option-text">
                <strong>Sign in with Microsoft</strong>
                <small>Online play, your own skin and cape, and servers that check accounts.</small>
              </span>
              <span className="firstrun-option-go" aria-hidden="true">
                →
              </span>
            </button>

            <button type="button" className="firstrun-option" onClick={() => setStep("guest")}>
              <span className="firstrun-option-icon" aria-hidden="true">
                <UserIcon />
              </span>
              <span className="firstrun-option-text">
                <strong>Continue as a guest</strong>
                <small>Pick an offline name. Singleplayer and offline servers; no account skin.</small>
              </span>
              <span className="firstrun-option-go" aria-hidden="true">
                →
              </span>
            </button>
          </div>
        ) : (
          <form
            className="firstrun-guest"
            onSubmit={(event) => {
              event.preventDefault();
              useGuest();
            }}
          >
            <label htmlFor="firstrun-name">Offline username</label>
            <input
              id="firstrun-name"
              type="text"
              value={name}
              maxLength={16}
              autoComplete="off"
              spellCheck={false}
              placeholder="Steve"
              autoFocus
              aria-invalid={shownProblem ? true : undefined}
              aria-describedby="firstrun-name-help"
              onChange={(event) => {
                setName(event.target.value);
                setTouched(true);
              }}
            />
            <p id="firstrun-name-help" className={shownProblem ? "error-text" : "muted small"}>
              {shownProblem ?? "3 to 16 letters, numbers or underscores."}
            </p>
            <div className="firstrun-actions">
              <Button variant="ghost" onClick={() => setStep("choice")}>
                Back
              </Button>
              <Button type="submit" variant="primary" disabled={Boolean(problem)}>
                Continue as {name.trim() || "guest"}
              </Button>
            </div>
          </form>
        )}

        <footer className="firstrun-foot">
          <button type="button" className="link-inline" onClick={() => { onDone(); account.signIn("code"); }}>
            Sign in with a code instead
          </button>
          <span className="muted small">You can switch later from the account button in the title bar.</span>
        </footer>
      </div>
    </div>
  );
}
