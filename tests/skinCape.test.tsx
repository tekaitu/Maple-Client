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

  it("exposes --skin-s scale variable and full AFK idle limb joints and foot shadows", () => {
    const { container } = render(
      <SkinFigure skin={CAPE} model="classic" view="front" pose="idle" scale={9} cape={CAPE} label="AFK character" />,
    );
    const stage = container.querySelector(".skin-stage.skin-pose-idle") as HTMLElement | null;
    expect(stage).toBeTruthy();
    expect(stage?.style.getPropertyValue("--skin-s")).toBe("9px");
    expect(container.querySelectorAll(".skin-limb-joint").length).toBe(6);
    expect(container.querySelector(".skin-floor-foot-r")).toBeTruthy();
    expect(container.querySelector(".skin-floor-foot-l")).toBeTruthy();
    expect(container.querySelector(".skin-cape-sway")).toBeTruthy();
  });

  it("attaches cape flush to the upper back with outward -Z face mapped to front cape artwork", () => {
    const { container } = render(
      <SkinFigure skin={CAPE} model="classic" view="back" scale={4} cape={CAPE} label="Attached cape" />,
    );
    const anchor = container.querySelector(".skin-cape-anchor") as HTMLElement | null;
    expect(anchor?.style.transform).toContain("-11px)");
    const faces = Array.from(container.querySelectorAll(".skin-cape")) as HTMLElement[];
    const outwardFace = faces.find((el) => el.style.transform.includes("rotateY(180deg)"));
    expect(outwardFace?.style.backgroundPosition).toBe("-4px -4px");
  });

  it("renders animated vertical and horizontal sprite sheets without squashing and blocks GIF capes", () => {
    const { container: vert } = render(
      <SkinFigure
        skin={CAPE}
        model="classic"
        view="back"
        scale={4}
        cape="https://cdn.mapleclient.net/capes/aurora.png"
        capeAnimation={{
          format: "sprite_sheet",
          layout: "vertical",
          frameWidth: 64,
          frameHeight: 32,
          frameCount: 4,
          fps: 10,
          playbackOrder: "forward",
          loop: true,
        }}
        label="Animated vertical cape"
      />,
    );
    const vertFaces = Array.from(vert.querySelectorAll(".skin-cape")) as HTMLElement[];
    expect(vertFaces.length).toBe(6);
    expect(vertFaces[0]?.style.backgroundSize).toBe("256px 512px");
    expect(vertFaces[0]?.getAttribute("data-cape-frame")).toBe("0");

    const { container: horiz } = render(
      <SkinFigure
        skin={CAPE}
        model="classic"
        view="back"
        scale={4}
        cape="https://cdn.mapleclient.net/capes/ember.png"
        capeAnimation={{
          format: "sprite_sheet",
          layout: "horizontal",
          frameWidth: 64,
          frameHeight: 32,
          frameCount: 4,
          fps: 8,
        }}
        label="Animated horizontal cape"
      />,
    );
    const horizFaces = Array.from(horiz.querySelectorAll(".skin-cape")) as HTMLElement[];
    expect(horizFaces[0]?.style.backgroundSize).toBe("1024px 128px");

    const { container: gif } = render(
      <SkinFigure
        skin={CAPE}
        model="classic"
        view="back"
        scale={4}
        cape="https://cdn.mapleclient.net/capes/bad.gif"
        label="GIF blocked"
      />,
    );
    expect(gif.querySelector(".skin-cape")).toBeNull();
  });
});
