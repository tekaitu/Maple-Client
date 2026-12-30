import { matchInstalled } from "../core/library";
import type { ModJobs } from "../hooks/useModJobs";
import type { ModLibrary } from "../hooks/useModLibrary";
import { Icon } from "./Icon";

/** Iris on Modrinth. A shader is only a zip file; this Fabric mod is what draws it. */
const IRIS = { id: "YL57xq9U", title: "Iris", pageUrl: "https://modrinth.com/mod/iris" };

export function ShaderNote({
  library,
  jobs,
  blocked,
  onNeedInstance,
}: {
  library: ModLibrary;
  jobs: ModJobs;
  blocked: string | null;
  /** Set when no instance is chosen: called instead of installing. */
  onNeedInstance?: (label: string) => void;
}) {
  const iris = matchInstalled(IRIS, library.installed, library.entries);
  const working = jobs.working.has(IRIS.id);
  const message = jobs.messages.get(IRIS.id);
  return (
    <div className="shader-note">
      <Icon name="sun" />
      <p>
        {iris ? (
          "Iris draws your shaders. Choose one in the game under Options, Video Settings, Shaders."
        ) : (
          <>
            Shaders need the mod <strong>Iris</strong>. A shader you install here waits in this instance until you choose it in
            the game.
          </>
        )}
        {message && (
          <span className="error-text" role="alert">
            {" "}
            {message.text}
          </span>
        )}
      </p>
      {iris ? (
        <span className="ml-here">
          <Icon name="check" /> {iris.mod.enabled === false ? "Iris is switched off" : "Iris is installed"}
        </span>
      ) : (
        <button
          type="button"
          className="btn btn-small"
          disabled={working || blocked !== null}
          title={blocked ?? undefined}
          onClick={() => (onNeedInstance ? onNeedInstance("Iris") : void jobs.install(IRIS))}
        >
          <Icon name="sparkles" />
          {working ? "Installing Iris…" : "Install Iris"}
        </button>
      )}
    </div>
  );
}
