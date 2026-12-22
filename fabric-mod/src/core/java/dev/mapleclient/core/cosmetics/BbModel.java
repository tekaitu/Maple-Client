package dev.mapleclient.core.cosmetics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure Java 8 representation of a parsed Blockbench {@code .bbmodel} asset ready for entity rendering.
 *
 * <p>All coordinates follow Blockbench's standard player entity space (16 units = 1 block, Y-up from feet at
 * {@code y = 0}, neck pivot at {@code y = 24}, player front facing {@code -Z} / north).
 */
public final class BbModel {
    public enum BoneAnchor {
        HEAD(0f, 24f, 0f),
        BODY(0f, 24f, 0f),
        RIGHT_ARM(-5f, 22f, 0f),
        LEFT_ARM(5f, 22f, 0f),
        RIGHT_LEG(-1.9f, 12f, 0f),
        LEFT_LEG(1.9f, 12f, 0f),
        CAPE(0f, 24f, 2f),
        PET(0f, 24f, 0f),
        ROOT(0f, 24f, 0f);

        private final float pivotX;
        private final float pivotY;
        private final float pivotZ;

        BoneAnchor(float pivotX, float pivotY, float pivotZ) {
            this.pivotX = pivotX;
            this.pivotY = pivotY;
            this.pivotZ = pivotZ;
        }

        public float pivotX() { return pivotX; }
        public float pivotY() { return pivotY; }
        public float pivotZ() { return pivotZ; }

        public static BoneAnchor fromNameOrKind(String groupName, String cosmeticKind) {
            BoneAnchor explicit = matchGroupName(groupName);
            if (explicit != null) {
                return explicit;
            }
            return fromCosmeticKind(cosmeticKind);
        }

        public static BoneAnchor matchGroupName(String rawName) {
            if (rawName == null) return null;
            String n = rawName.trim().toLowerCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
            if (n.isEmpty()) return null;

            if (containsAny(n, "right_arm", "rightarm", "arm_right", "r_arm", "arm_r")) return RIGHT_ARM;
            if (containsAny(n, "left_arm", "leftarm", "arm_left", "l_arm", "arm_l")) return LEFT_ARM;
            if (containsAny(n, "right_leg", "rightleg", "leg_right", "r_leg", "leg_r", "right_boot", "right_shoe")) return RIGHT_LEG;
            if (containsAny(n, "left_leg", "leftleg", "leg_left", "l_leg", "leg_l", "left_boot", "left_shoe")) return LEFT_LEG;
            if (containsAny(n, "cape", "cloak")) return CAPE;
            if (containsAny(n, "head", "hat", "crown", "halo", "helmet", "helm", "glasses", "horns", "ears", "visor", "mask")) return HEAD;
            if (containsAny(n, "pet", "companion", "shoulder")) return PET;
            if (containsAny(n, "body", "torso", "chest", "back", "wing", "wings", "tail", "backpack", "waist", "spine")) return BODY;
            if ("root".equals(n)) return ROOT;
            return null;
        }

        public static BoneAnchor fromCosmeticKind(String cosmeticKind) {
            if (cosmeticKind == null) return BODY;
            String k = cosmeticKind.trim().toLowerCase(Locale.ROOT);
            if ("hat".equals(k) || "hats".equals(k) || "head".equals(k) || "helm".equals(k)) {
                return HEAD;
            }
            if ("cape".equals(k) || "capes".equals(k) || "cloak".equals(k) || "cloaks".equals(k)) {
                return CAPE;
            }
            if ("pet".equals(k) || "pets".equals(k) || "companion".equals(k)) {
                return PET;
            }
            if ("wings".equals(k) || "wing".equals(k) || "body".equals(k) || "backpack".equals(k)) {
                return BODY;
            }
            return BODY;
        }

        private static boolean containsAny(String haystack, String... needles) {
            for (int i = 0; i < needles.length; i++) {
                if (haystack.contains(needles[i])) {
                    return true;
                }
            }
            return false;
        }
    }

    public enum FaceDirection {
        NORTH("north", 0f, 0f, -1f),
        EAST("east", 1f, 0f, 0f),
        SOUTH("south", 0f, 0f, 1f),
        WEST("west", -1f, 0f, 0f),
        UP("up", 0f, -1f, 0f),
        DOWN("down", 0f, 1f, 0f);

        private final String key;
        private final float mcNormalX;
        private final float mcNormalY;
        private final float mcNormalZ;

        FaceDirection(String key, float mcNormalX, float mcNormalY, float mcNormalZ) {
            this.key = key;
            this.mcNormalX = mcNormalX;
            this.mcNormalY = mcNormalY;
            this.mcNormalZ = mcNormalZ;
        }

        public String key() { return key; }
        public float mcNormalX() { return mcNormalX; }
        public float mcNormalY() { return mcNormalY; }
        public float mcNormalZ() { return mcNormalZ; }
    }

    public static final class FaceUv {
        private final float u0;
        private final float v0;
        private final float u1;
        private final float v1;
        private final int rotationDeg;
        private final boolean enabled;

        public FaceUv(float u0, float v0, float u1, float v1, int rotationDeg, boolean enabled) {
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
            int normRot = ((rotationDeg % 360) + 360) % 360;
            this.rotationDeg = (normRot / 90) * 90;
            this.enabled = enabled;
        }

        public float u0() { return u0; }
        public float v0() { return v0; }
        public float u1() { return u1; }
        public float v1() { return v1; }
        public int rotationDeg() { return rotationDeg; }
        public boolean enabled() { return enabled; }

        /**
         * Returns the texture {@code u} coordinate for face corner index {@code 0..3}
         * (0=top-left, 1=top-right, 2=bottom-right, 3=bottom-left) after applying face UV rotation.
         */
        public float cornerU(int cornerIndex) {
            int idx = shiftedCorner(cornerIndex);
            return (idx == 0 || idx == 3) ? u0 : u1;
        }

        public float cornerV(int cornerIndex) {
            int idx = shiftedCorner(cornerIndex);
            return (idx == 0 || idx == 1) ? v0 : v1;
        }

        private int shiftedCorner(int cornerIndex) {
            int steps = rotationDeg / 90;
            return (cornerIndex - steps + 4) & 3;
        }
    }

    public static final class CubeQuad {
        private final FaceDirection direction;
        private final float[] mcX;
        private final float[] mcY;
        private final float[] mcZ;
        private final float[] u;
        private final float[] v;

        CubeQuad(FaceDirection direction, float[] mcX, float[] mcY, float[] mcZ, float[] u, float[] v) {
            this.direction = direction;
            this.mcX = mcX;
            this.mcY = mcY;
            this.mcZ = mcZ;
            this.u = u;
            this.v = v;
        }

        public FaceDirection direction() { return direction; }
        public float x(int i) { return mcX[i]; }
        public float y(int i) { return mcY[i]; }
        public float z(int i) { return mcZ[i]; }
        public float u(int i) { return u[i]; }
        public float v(int i) { return v[i]; }
        public float normalX() { return direction.mcNormalX(); }
        public float normalY() { return direction.mcNormalY(); }
        public float normalZ() { return direction.mcNormalZ(); }
    }

    public static final class Cube {
        private final String uuid;
        private final String name;
        private final float fromX, fromY, fromZ;
        private final float toX, toY, toZ;
        private final float inflate;
        private final float originX, originY, originZ;
        private final float rotXDeg, rotYDeg, rotZDeg;
        private final boolean visible;
        private final List<CubeQuad> quads;

        public Cube(
            String uuid,
            String name,
            float fromX, float fromY, float fromZ,
            float toX, float toY, float toZ,
            float inflate,
            float originX, float originY, float originZ,
            float rotXDeg, float rotYDeg, float rotZDeg,
            boolean visible,
            Map<FaceDirection, FaceUv> faces
        ) {
            this.uuid = uuid;
            this.name = name;
            this.fromX = fromX;
            this.fromY = fromY;
            this.fromZ = fromZ;
            this.toX = toX;
            this.toY = toY;
            this.toZ = toZ;
            this.inflate = inflate;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.rotXDeg = rotXDeg;
            this.rotYDeg = rotYDeg;
            this.rotZDeg = rotZDeg;
            this.visible = visible;
            this.quads = visible ? buildQuads(faces) : Collections.<CubeQuad>emptyList();
        }

        public String uuid() { return uuid; }
        public String name() { return name; }
        public float fromX() { return fromX; }
        public float fromY() { return fromY; }
        public float fromZ() { return fromZ; }
        public float toX() { return toX; }
        public float toY() { return toY; }
        public float toZ() { return toZ; }
        public float inflate() { return inflate; }
        public float originX() { return originX; }
        public float originY() { return originY; }
        public float originZ() { return originZ; }
        public float rotXDeg() { return rotXDeg; }
        public float rotYDeg() { return rotYDeg; }
        public float rotZDeg() { return rotZDeg; }
        public boolean visible() { return visible; }
        public List<CubeQuad> quads() { return quads; }

        private List<CubeQuad> buildQuads(Map<FaceDirection, FaceUv> faces) {
            if (faces == null || faces.isEmpty()) {
                return Collections.<CubeQuad>emptyList();
            }
            float minBx = Math.min(fromX, toX) - inflate;
            float maxBx = Math.max(fromX, toX) + inflate;
            float minBy = Math.min(fromY, toY) - inflate;
            float maxBy = Math.max(fromY, toY) + inflate;
            float minBz = Math.min(fromZ, toZ) - inflate;
            float maxBz = Math.max(fromZ, toZ) + inflate;

            // Local cube-origin Minecraft coordinates (1/16 block units, Y-down).
            float x0 = (minBx - originX) / 16f;
            float x1 = (maxBx - originX) / 16f;
            float y0 = -(maxBy - originY) / 16f; // top in MC (-Y is up)
            float y1 = -(minBy - originY) / 16f; // bottom in MC
            float z0 = (minBz - originZ) / 16f;  // north (-Z)
            float z1 = (maxBz - originZ) / 16f;  // south (+Z)

            boolean degenerateX = Math.abs(x1 - x0) < 1e-5f;
            boolean degenerateY = Math.abs(y1 - y0) < 1e-5f;
            boolean degenerateZ = Math.abs(z1 - z0) < 1e-5f;

            List<CubeQuad> out = new ArrayList<CubeQuad>(6);
            addFace(out, faces.get(FaceDirection.NORTH), FaceDirection.NORTH, degenerateX || degenerateY,
                x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
            addFace(out, faces.get(FaceDirection.SOUTH), FaceDirection.SOUTH, degenerateX || degenerateY,
                x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            addFace(out, faces.get(FaceDirection.EAST), FaceDirection.EAST, degenerateZ || degenerateY,
                x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
            addFace(out, faces.get(FaceDirection.WEST), FaceDirection.WEST, degenerateZ || degenerateY,
                x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            addFace(out, faces.get(FaceDirection.UP), FaceDirection.UP, degenerateX || degenerateZ,
                x1, y0, z1, x0, y0, z1, x0, y0, z0, x1, y0, z0);
            addFace(out, faces.get(FaceDirection.DOWN), FaceDirection.DOWN, degenerateX || degenerateZ,
                x1, y1, z0, x0, y1, z0, x0, y1, z1, x1, y1, z1);
            return Collections.unmodifiableList(out);
        }

        private static void addFace(
            List<CubeQuad> out,
            FaceUv uv,
            FaceDirection dir,
            boolean zeroArea,
            float ax, float ay, float az,
            float bx, float by, float bz,
            float cx, float cy, float cz,
            float dx, float dy, float dz
        ) {
            if (zeroArea || uv == null || !uv.enabled()) {
                return;
            }
            float[] xs = new float[] { ax, bx, cx, dx };
            float[] ys = new float[] { ay, by, cy, dy };
            float[] zs = new float[] { az, bz, cz, dz };
            float[] us = new float[] { uv.cornerU(0), uv.cornerU(1), uv.cornerU(2), uv.cornerU(3) };
            float[] vs = new float[] { uv.cornerV(0), uv.cornerV(1), uv.cornerV(2), uv.cornerV(3) };
            out.add(new CubeQuad(dir, xs, ys, zs, us, vs));
        }
    }

    public static final class Group {
        private final String uuid;
        private final String name;
        private final BoneAnchor anchor;
        private final boolean explicitAnchor;
        private final float originX, originY, originZ;
        private final float rotXDeg, rotYDeg, rotZDeg;
        private final boolean visible;
        private final List<Cube> cubes;
        private final List<Group> children;

        public Group(
            String uuid,
            String name,
            BoneAnchor anchor,
            boolean explicitAnchor,
            float originX, float originY, float originZ,
            float rotXDeg, float rotYDeg, float rotZDeg,
            boolean visible,
            List<Cube> cubes,
            List<Group> children
        ) {
            this.uuid = uuid;
            this.name = name;
            this.anchor = anchor == null ? BoneAnchor.BODY : anchor;
            this.explicitAnchor = explicitAnchor;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.rotXDeg = rotXDeg;
            this.rotYDeg = rotYDeg;
            this.rotZDeg = rotZDeg;
            this.visible = visible;
            this.cubes = cubes == null ? Collections.<Cube>emptyList() : Collections.unmodifiableList(new ArrayList<Cube>(cubes));
            this.children = children == null ? Collections.<Group>emptyList() : Collections.unmodifiableList(new ArrayList<Group>(children));
        }

        public String uuid() { return uuid; }
        public String name() { return name; }
        public BoneAnchor anchor() { return anchor; }
        public boolean explicitAnchor() { return explicitAnchor; }
        public float originX() { return originX; }
        public float originY() { return originY; }
        public float originZ() { return originZ; }
        public float rotXDeg() { return rotXDeg; }
        public float rotYDeg() { return rotYDeg; }
        public float rotZDeg() { return rotZDeg; }
        public boolean visible() { return visible; }
        public List<Cube> cubes() { return cubes; }
        public List<Group> children() { return children; }
    }

    private final String name;
    private final int resolutionWidth;
    private final int resolutionHeight;
    private final boolean boxUv;
    private final List<Group> rootGroups;
    private final int totalCubes;
    private final byte[] embeddedPng;

    public BbModel(
        String name,
        int resolutionWidth,
        int resolutionHeight,
        boolean boxUv,
        List<Group> rootGroups,
        int totalCubes,
        byte[] embeddedPng
    ) {
        this.name = name;
        this.resolutionWidth = resolutionWidth;
        this.resolutionHeight = resolutionHeight;
        this.boxUv = boxUv;
        this.rootGroups = rootGroups == null ? Collections.<Group>emptyList() : Collections.unmodifiableList(new ArrayList<Group>(rootGroups));
        this.totalCubes = totalCubes;
        this.embeddedPng = embeddedPng;
    }

    /**
     * Builds a standard Minecraft {@code 10 x 16 x 1} standalone cape mesh anchored at {@link BoneAnchor#CAPE}
     * using Mojang's normalized logical {@code 64 x 32} UV layout (scaling automatically to HD 2:1 PNGs and
     * sprite-sheet UV windows).
     */
    public static BbModel createStandaloneCape(String name) {
        Map<FaceDirection, FaceUv> faces = new EnumMap<FaceDirection, FaceUv>(FaceDirection.class);
        faces.put(FaceDirection.SOUTH, new FaceUv(1f / 64f, 1f / 32f, 11f / 64f, 17f / 32f, 0, true));
        faces.put(FaceDirection.NORTH, new FaceUv(12f / 64f, 1f / 32f, 22f / 64f, 17f / 32f, 0, true));
        faces.put(FaceDirection.WEST, new FaceUv(0f / 64f, 1f / 32f, 1f / 64f, 17f / 32f, 0, true));
        faces.put(FaceDirection.EAST, new FaceUv(11f / 64f, 1f / 32f, 12f / 64f, 17f / 32f, 0, true));
        faces.put(FaceDirection.UP, new FaceUv(1f / 64f, 0f / 32f, 11f / 64f, 1f / 32f, 0, true));
        faces.put(FaceDirection.DOWN, new FaceUv(11f / 64f, 0f / 32f, 21f / 64f, 1f / 32f, 0, true));

        Cube capeCube = new Cube(
            "maple-standalone-cape-cube",
            "cape",
            -5f, 8f, 2f,
            5f, 24f, 3f,
            0f,
            0f, 24f, 2f,
            0f, 0f, 0f,
            true,
            faces
        );
        Group capeGroup = new Group(
            "maple-standalone-cape-group",
            "cape",
            BoneAnchor.CAPE,
            true,
            0f, 24f, 2f,
            0f, 0f, 0f,
            true,
            Collections.singletonList(capeCube),
            Collections.<Group>emptyList()
        );
        return new BbModel(
            name == null ? "Maple Cape" : name,
            64,
            32,
            false,
            Collections.singletonList(capeGroup),
            1,
            null
        );
    }

    public String name() { return name; }
    public int resolutionWidth() { return resolutionWidth; }
    public int resolutionHeight() { return resolutionHeight; }
    public boolean boxUv() { return boxUv; }
    public List<Group> rootGroups() { return rootGroups; }
    public int totalCubes() { return totalCubes; }
    public byte[] embeddedPng() { return embeddedPng; }
}
