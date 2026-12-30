import { describe, expect, it } from "vitest";
import releases from "../fabric-mod/versions/releases.json";
import { familyOf, requiredJava, supportsFabric } from "../src/core/instances";
import { canJoinDirectly } from "../src/core/servers";

describe("the list of Minecraft releases", () => {
  it("offers Maple on every listed release and on nothing else", () => {
    for (const { minecraft } of releases.releases) expect(supportsFabric(minecraft), minecraft).toBe(true);
    for (const id of ["1.8.8", "1.7.10", "25w45a", "26.4-pre1", "1.99"]) expect(supportsFabric(id), id).toBe(false);
  });

  it("asks for the Java that Maple's build needs, and for Minecraft's own without Maple", () => {
    expect(requiredJava("1.16.5")).toBe(8);
    expect(requiredJava("1.16.5", "fabric")).toBe(17);
    expect(requiredJava("1.12.2", "fabric")).toBe(8);
    expect(requiredJava("1.17.1", "vanilla")).toBe(17);
    expect(requiredJava("1.20.6")).toBe(21);
    expect(requiredJava("26.4.1")).toBe(25);
    expect(requiredJava("26.4.1", "fabric")).toBe(25);
  });

  it("keeps releases numbered by year together, apart from 1.x", () => {
    for (const id of ["26.1", "26.1.2", "26.4.1", "26.8"]) expect(familyOf(id).key, id).toBe("year");
    expect(familyOf("1.8.9").key).toBe("1.8");
    expect(familyOf("1.13.2").key).toBe("other");
  });

  it("joins servers directly from 1.20 on, also in releases numbered by year", () => {
    for (const id of ["1.20", "1.21.11", "26.1"]) expect(canJoinDirectly(id), id).toBe(true);
    for (const id of ["1.19.4", "1.8.9", "unknown"]) expect(canJoinDirectly(id), id).toBe(false);
  });
});
