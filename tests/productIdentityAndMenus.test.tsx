// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { ContextMenu, type ContextMenuItem } from "../src/components/ContextMenu";
import { CustomSelect } from "../src/components/FrontPrimitives";
import { InstanceCard } from "../src/components/InstanceCard";
import { Select } from "../src/components/Select";
import {
  announceFloatingLayer,
  computeContextMenuPosition,
  computeFloatingPosition,
  subscribeFloatingLayer,
} from "../src/core/floating";
import { resolveMapleIdentityPresentation, sanitizeHexColor } from "../src/core/mapleIdentity";
import type { InstanceView } from "../src/api/types";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("floating positioning & single-active layer coordination", () => {
  it("flips and clamps popovers inside viewport boundaries", () => {
    const posRight = computeFloatingPosition({
      anchor: { left: 1180, top: 760, width: 120, right: 1300, bottom: 794 },
      menuWidth: 260,
      estimatedHeight: 220,
      viewportWidth: 1280,
      viewportHeight: 800,
      align: "start",
      gap: 6,
      margin: 10,
    });
    expect(posRight.left + 260).toBeLessThanOrEqual(1270);
    expect(posRight.top + 220).toBeLessThanOrEqual(790);
    expect(posRight.placement).toBe("top");

    const ctxEdge = computeContextMenuPosition({
      x: 1265,
      y: 788,
      menuWidth: 220,
      menuHeight: 190,
      viewportWidth: 1280,
      viewportHeight: 800,
      margin: 8,
    });
    expect(ctxEdge.left).toBe(1045);
    expect(ctxEdge.top).toBe(598);
    expect(ctxEdge.placement).toBe("top");
  });

  it("notifies previous floating layers when a newer layer opens", () => {
    const closeA = vi.fn();
    const closeB = vi.fn();
    const unsubA = subscribeFloatingLayer((opened) => {
      if (opened !== "layer-a") closeA();
    });
    const unsubB = subscribeFloatingLayer((opened) => {
      if (opened !== "layer-b") closeB();
    });

    announceFloatingLayer("layer-b");
    expect(closeA).toHaveBeenCalledTimes(1);
    expect(closeB).not.toHaveBeenCalled();

    announceFloatingLayer("layer-a");
    expect(closeB).toHaveBeenCalledTimes(1);

    unsubA();
    unsubB();
  });
});

describe("Maple player identity presentation rules", () => {
  it("derives primary-role leaf color, suppresses role text, and allows at most one post-name non-role equipped badge", () => {
    const creator = resolveMapleIdentityPresentation({
      minecraftUuid: "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      username: "Aurora",
      skinUrl: null,
      skinVariant: "classic",
      mapleVerified: true,
      rank: null,
      primaryRole: {
        id: "creator",
        slug: "creator_partner",
        name: "Creator Partner",
        iconColorHex: "#a855f7",
        iconColorName: "purple",
        displayOrder: 60,
        isStaffRole: false,
      },
      mapleIcon: {
        permanent: true,
        unequippable: false,
        colorHex: "#ff641f",
        colorName: "orange",
        source: "role",
      },
      maplePlusActive: true,
      equippedBadgeId: "maple_plus",
      equippedBadge: {
        id: "maple_plus",
        name: "Maple+",
        label: "Maple+",
        category: "subscription",
        colorHex: "#e25303",
        colorToken: "orange",
        iconKey: "leaf",
        priority: 80,
        equipped: true,
      },
    });
    expect(creator.iconColorHex).toBe("#ff641f");
    expect(creator.equippedBadge?.label).toBe("Maple+");

    // Role-category badges must not leak as post-name equipped badges.
    const staffOnly = resolveMapleIdentityPresentation({
      minecraftUuid: "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
      username: "AdminUser",
      skinUrl: null,
      skinVariant: "classic",
      mapleVerified: true,
      rank: null,
      primaryRole: {
        id: "admin",
        slug: "admin",
        name: "Admin",
        iconColorHex: "#ef4444",
        iconColorName: "red",
        displayOrder: 10,
        isStaffRole: true,
      },
      mapleIcon: {
        permanent: true,
        unequippable: false,
        colorHex: "#ef4444",
        colorName: "red",
        source: "role",
      },
      maplePlusActive: false,
      equippedBadgeId: "admin",
      equippedBadge: {
        id: "admin",
        name: "Admin",
        label: "Admin",
        category: "role",
        colorHex: "#ef4444",
        colorToken: "red",
        iconKey: "shield",
        priority: 10,
        equipped: true,
      },
    });
    expect(staffOnly.iconColorHex).toBe("#ef4444");
    expect(staffOnly.equippedBadge).toBeNull();
    expect(sanitizeHexColor("not-a-color", "#e25303")).toBe("#e25303");

    const partnerWithPlus = resolveMapleIdentityPresentation({
      minecraftUuid: "cccccccccccccccccccccccccccccccc",
      username: "PartnerUser",
      skinUrl: null,
      skinVariant: "classic",
      mapleVerified: true,
      rank: null,
      primaryRole: {
        id: "role_partner_id",
        slug: "partner",
        name: "Partner",
        iconColorHex: "#7A00B6",
        iconColorName: "purple",
        displayOrder: 70,
        isStaffRole: false,
      },
      mapleIcon: {
        permanent: true,
        unequippable: true,
        colorHex: "#7A00B6",
        colorName: "purple",
        source: "primary_role",
      },
      maplePlusActive: true,
      equippedBadgeId: null,
      equippedBadge: null,
    });
    expect(partnerWithPlus.iconColorHex).toBe("#7A00B6");
    expect(partnerWithPlus.equippedBadge).toBeNull();
  });
});

describe("Custom ContextMenu & Select components", () => {
  it("keeps repair actions in the version dropdown and invokes them without selecting an option", () => {
    const onRepairGame = vi.fn();
    const onRepairJava = vi.fn();
    const onChange = vi.fn();
    render(
      <CustomSelect
        label="Version"
        value="1.21.11"
        options={[{ value: "1.21.11", label: "Minecraft 1.21.11 · Fabric" }]}
        onChange={onChange}
        footerActions={[
          { label: "Verify game & Fabric files", onClick: onRepairGame },
          { label: "Check / repair Java 21 runtime", onClick: onRepairJava },
        ]}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Version" }));
    expect(screen.getByRole("listbox", { name: "Version" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Verify game & Fabric files" }));
    expect(onRepairGame).toHaveBeenCalledOnce();
    expect(onRepairJava).not.toHaveBeenCalled();
    expect(onChange).not.toHaveBeenCalled();
    expect(screen.queryByRole("listbox", { name: "Version" })).toBeNull();
  });

  it("supports keyboard navigation and invokes action items cleanly", () => {
    const onPlay = vi.fn();
    const onDelete = vi.fn();
    const onClose = vi.fn();
    const items: ContextMenuItem[] = [
      { label: "Play instance", onSelect: onPlay },
      { label: "Delete", tone: "danger", dividerBefore: true, onSelect: onDelete },
    ];
    render(<ContextMenu x={120} y={140} items={items} onClose={onClose} />);
    const menu = screen.getByRole("menu");
    fireEvent.keyDown(menu, { key: "ArrowDown" });
    fireEvent.keyDown(menu, { key: "Enter" });
    expect(onDelete).toHaveBeenCalledTimes(1);
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it("triggers onContextMenu on InstanceCard right-click", () => {
    const inst: InstanceView = {
      id: "inst-1",
      minecraft: "1.21.11",
      loader: "fabric",
      loaderVersion: "0.17.0",
      name: "Survival SMP",
      icon: 0,
      javaPath: null,
      memoryMb: null,
      gameDir: "C:\\game",
      customGameDir: false,
      jvmArgs: "",
      lastPlayed: 0,
      modCount: 3,
      javaMajor: 21,
      clonedFrom: null,
      optifine: null,
    };
    const onContextMenu = vi.fn();
    render(
      <InstanceCard
        instance={inst}
        selected={false}
        onSelect={vi.fn()}
        onLaunch={vi.fn()}
        onMods={vi.fn()}
        onFolder={vi.fn()}
        onSettings={vi.fn()}
        onContextMenu={onContextMenu}
      />,
    );
    const card = screen.getByRole("article", { name: "Survival SMP" });
    fireEvent.contextMenu(card, { clientX: 200, clientY: 220 });
    expect(onContextMenu).toHaveBeenCalledTimes(1);
  });

  it("renders custom Maple Select without any native <select> element", () => {
    const onChange = vi.fn();
    render(
      <Select
        ariaLabel="Friend requests"
        label="Friend requests"
        value="everyone"
        options={[
          { value: "everyone", label: "Everyone" },
          { value: "nobody", label: "Nobody" },
        ]}
        onChange={onChange}
      />,
    );
    expect(document.querySelectorAll("select")).toHaveLength(0);
    fireEvent.click(screen.getByRole("button", { name: "Friend requests" }));
    fireEvent.click(screen.getByRole("option", { name: "Nobody" }));
    expect(onChange).toHaveBeenCalledWith("nobody");
  });
});
