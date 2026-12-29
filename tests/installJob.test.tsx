// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { api } from "../src/api/client";
import { useInstallJob } from "../src/hooks/useInstallJob";
import { getNotifications, resetNotifications } from "../src/core/notifications";

vi.mock("../src/api/client", async () => {
  const { createApiMock, mockErrorMessage } = await import("./helpers/mockApi");
  return { api: createApiMock(), errorMessage: mockErrorMessage };
});

const mocked = vi.mocked(api);

function Harness() {
  const job = useInstallJob();
  return (
    <>
      <div role="status">{job.cancelling ? "Cancelling" : job.phase}</div>
      <button type="button" onClick={() => job.start("1.21.11", "fabric")}>Start</button>
      <button type="button" onClick={job.cancel} disabled={job.phase !== "running" || job.cancelling}>Cancel</button>
    </>
  );
}

describe("version install cancellation", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    resetNotifications();
    mocked.onGameProgress.mockResolvedValue(() => {});
  });

  afterEach(() => {
    cleanup();
    resetNotifications();
  });

  it("reports a rejected cancel request and makes the control available again", async () => {
    let resolveInstall!: (result: Awaited<ReturnType<typeof api.installGame>>) => void;
    mocked.installGame.mockImplementation(
      () => new Promise((resolve) => {
        resolveInstall = resolve;
      }),
    );
    mocked.cancelGameInstall.mockRejectedValue(new Error("installer unavailable"));
    render(<Harness />);

    fireEvent.click(screen.getByRole("button", { name: "Start" }));
    await waitFor(() => expect(mocked.installGame).toHaveBeenCalled());
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    await waitFor(() => {
      expect(getNotifications().some((notice) => notice.title === "Could not cancel the Minecraft download")).toBe(true);
    });
    expect(screen.getByRole("status").textContent).toBe("running");
    expect((screen.getByRole("button", { name: "Cancel" }) as HTMLButtonElement).disabled).toBe(false);

    await act(async () => {
      resolveInstall({ status: "cancelled", loader: "fabric", message: "Cancelled." });
    });
  });
});
