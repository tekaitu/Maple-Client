// @vitest-environment jsdom
import { cleanup, render } from "@testing-library/react";
import { afterEach } from "vitest";
import { describe, expect, it } from "vitest";
import { SkinFigure } from "../src/components/SkinModel";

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
    // The cape hangs behind the body and keeps its own anchor for the sway.
    expect(container.querySelector(".skin-cape-box")).toBeTruthy();
    expect(container.querySelector(".skin-cape-sway")).toBeTruthy();
  });

  it("is left off when the account has no cape", () => {
    const { container } = render(
      <SkinFigure skin={CAPE} model="slim" view="front" scale={4} label="No cape" />,
    );
    expect(container.querySelector(".skin-cape")).toBeNull();
  });

  it("renders articulated 3D limbs and a grounded floor contact shadow without a terrain block", () => {
    const { container } = render(
      <SkinFigure skin={CAPE} model="classic" view="front" pose="walk" scale={5} label="Animated character" />,
    );
    expect(container.querySelectorAll(".skin-limb").length).toBe(6);
    expect(container.querySelector(".skin-pose-walk")).toBeTruthy();
    expect(container.querySelector(".skin-floor-shadow")).toBeTruthy();
    expect(container.querySelector(".skin-ground")).toBeNull();
  });
});
