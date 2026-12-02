// @vitest-environment jsdom
import { cleanup, fireEvent, render } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { CapeThumb, SkinFigure } from "../src/components/SkinModel";

const CAPE = "data:image/png;base64,AAAA";

afterEach(cleanup);

describe("cape", () => {
  it("is drawn as a six-faced box, not a single sheet", () => {
    const { container } = render(
      <SkinFigure skin={CAPE} model="classic" view="front" scale={4} cape={CAPE} label="Cape test" />,
    );
    const faces = container.querySelectorAll(".skin-cape");
    expect(faces.length).toBe(6);
    for (const face of Array.from(faces)) {
      expect((face as HTMLElement).style.backgroundImage).toContain(CAPE);
    }
    // Outer cape artwork at (1,1) must face backward (-Z via rotateY(180deg)) so it faces away from the player's torso.
    const outer = faces[0] as HTMLElement;
    expect(outer.style.transform).toContain("rotateY(180deg)");
    expect(outer.style.backgroundPosition).toBe("-4px -4px");
    // The cape hangs behind the body and keeps its own anchor for the sway.
    expect(container.querySelector(".skin-cape-box")).toBeTruthy();
    expect(container.querySelector(".skin-cape-sway")).toBeTruthy();
  });

  it("crops the 10x16 front face for cape thumbnail cards", () => {
    const { container } = render(<CapeThumb texture={CAPE} />);
    const thumb = container.querySelector(".cape-thumb") as HTMLElement;
    expect(thumb).toBeTruthy();
    expect(thumb.style.backgroundImage).toContain(CAPE);
    expect(thumb.style.backgroundSize).toBe("640% 200%");
  });

  it("triggers click callback and limb-grouped 3D animation on click without drag", () => {
    const onClick = vi.fn();
    const { container } = render(
      <SkinFigure skin={CAPE} model="slim" view="front" scale={4} interactive onClick={onClick} label="Click test" />,
    );
    expect(container.querySelectorAll(".skin-limb").length).toBe(6);
    const stage = container.querySelector(".skin-stage") as HTMLElement;
    fireEvent.pointerDown(stage, { clientX: 50, clientY: 50, pointerId: 1 });
    fireEvent.pointerUp(stage, { clientX: 50, clientY: 50, pointerId: 1 });
    expect(onClick).toHaveBeenCalledTimes(1);
  });

  it("is left off when the account has no cape", () => {
    const { container } = render(
      <SkinFigure skin={CAPE} model="slim" view="front" scale={4} label="No cape" />,
    );
    expect(container.querySelector(".skin-cape")).toBeNull();
  });
});
