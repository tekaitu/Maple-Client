package dev.mapleclient.core.cosmetics;

import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validates and parses Blockbench {@code .bbmodel} JSON payloads into {@link BbModel} geometry trees.
 * Enforces strict element/group bounds, finite coordinates, safe PNG magic headers, and Java 8 compatibility.
 */
public final class BbModelParser {
    public static final int MAX_ELEMENTS = 512;
    public static final int MAX_GROUPS = 128;
    public static final int MAX_EMBEDDED_PNG_BYTES = 2 * 1024 * 1024;
    private static final float MAX_COORD_ABS = 256f;
    private static final float MAX_INFLATE_ABS = 16f;
    private static final byte[] PNG_MAGIC = new byte[] {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private BbModelParser() { }

    public static BbModel parse(byte[] jsonBytes, String cosmeticKindHint) {
        Object parsed = MiniJson.parse(jsonBytes);
        return parseRoot(parsed, cosmeticKindHint);
    }

    public static BbModel parse(String jsonText, String cosmeticKindHint) {
        Object parsed = MiniJson.parse(jsonText);
        return parseRoot(parsed, cosmeticKindHint);
    }

    @SuppressWarnings("unchecked")
    private static BbModel parseRoot(Object rootObj, String cosmeticKindHint) {
        if (!(rootObj instanceof Map)) {
            throw new IllegalArgumentException("Expected .bbmodel root JSON object");
        }
        Map<String, Object> root = (Map<String, Object>) rootObj;
        String name = asString(root.get("name"));

        boolean defaultBoxUv = false;
        Object metaObj = root.get("meta");
        if (metaObj instanceof Map) {
            Map<String, Object> meta = (Map<String, Object>) metaObj;
            defaultBoxUv = asBoolean(meta.get("box_uv"), false);
        }

        int resW = 64;
        int resH = 64;
        Object resObj = root.get("resolution");
        if (resObj instanceof Map) {
            Map<String, Object> res = (Map<String, Object>) resObj;
            int w = asPositiveInt(res.get("width"), 64);
            int h = asPositiveInt(res.get("height"), 64);
            resW = clampResolution(w);
            resH = clampResolution(h);
        }

        Map<String, BbModel.Cube> cubesById = new LinkedHashMap<String, BbModel.Cube>();
        List<BbModel.Cube> allCubes = new ArrayList<BbModel.Cube>();
        Object elementsObj = root.get("elements");
        if (elementsObj != null) {
            if (!(elementsObj instanceof List)) {
                throw new IllegalArgumentException("Expected .bbmodel elements array");
            }
            List<Object> elements = (List<Object>) elementsObj;
            if (elements.size() > MAX_ELEMENTS) {
                throw new IllegalArgumentException("Too many cubes in .bbmodel (" + elements.size() + ")");
            }
            for (int i = 0; i < elements.size(); i++) {
                Object el = elements.get(i);
                if (!(el instanceof Map)) {
                    throw new IllegalArgumentException("Invalid element at index " + i);
                }
                Map<String, Object> map = (Map<String, Object>) el;
                String type = asString(map.get("type"));
                if (type != null && !"cube".equalsIgnoreCase(type)) {
                    continue; // ignore non-cube annotations such as locators or null objects
                }
                BbModel.Cube cube = parseCube(map, i, resW, resH, defaultBoxUv);
                cubesById.put(cube.uuid(), cube);
                allCubes.add(cube);
            }
        }

        List<BbModel.Group> rootGroups = new ArrayList<BbModel.Group>();
        Set<String> assignedCubeIds = new HashSet<String>();
        int[] groupCounter = new int[] { 0 };

        Object outlinerObj = root.get("outliner");
        if (outlinerObj != null) {
            if (!(outlinerObj instanceof List)) {
                throw new IllegalArgumentException("Expected .bbmodel outliner array");
            }
            BbModel.BoneAnchor defaultAnchor = BbModel.BoneAnchor.fromCosmeticKind(cosmeticKindHint);
            List<BbModel.Cube> looseRootCubes = new ArrayList<BbModel.Cube>();
            List<Object> outliner = (List<Object>) outlinerObj;
            for (int i = 0; i < outliner.size(); i++) {
                Object node = outliner.get(i);
                if (node instanceof String) {
                    String refId = ((String) node).trim();
                    BbModel.Cube cube = cubesById.get(refId);
                    if (cube != null && assignedCubeIds.add(refId)) {
                        looseRootCubes.add(cube);
                    }
                } else if (node instanceof Map) {
                    BbModel.Group grp = parseGroup(
                        (Map<String, Object>) node,
                        defaultAnchor,
                        cubesById,
                        assignedCubeIds,
                        groupCounter,
                        0
                    );
                    rootGroups.add(grp);
                }
            }
            if (!looseRootCubes.isEmpty()) {
                rootGroups.add(new BbModel.Group(
                    "root-loose",
                    "root",
                    defaultAnchor,
                    false,
                    defaultAnchor.pivotX(),
                    defaultAnchor.pivotY(),
                    defaultAnchor.pivotZ(),
                    0f, 0f, 0f,
                    true,
                    looseRootCubes,
                    null
                ));
            }
        }

        // Include any elements not referenced by outliner under the kind-appropriate anchor.
        List<BbModel.Cube> ungrouped = new ArrayList<BbModel.Cube>();
        for (int i = 0; i < allCubes.size(); i++) {
            BbModel.Cube c = allCubes.get(i);
            if (!assignedCubeIds.contains(c.uuid())) {
                ungrouped.add(c);
            }
        }
        if (!ungrouped.isEmpty()) {
            BbModel.BoneAnchor defaultAnchor = BbModel.BoneAnchor.fromCosmeticKind(cosmeticKindHint);
            rootGroups.add(new BbModel.Group(
                "root-ungrouped",
                cosmeticKindHint == null ? "root" : cosmeticKindHint,
                defaultAnchor,
                false,
                defaultAnchor.pivotX(),
                defaultAnchor.pivotY(),
                defaultAnchor.pivotZ(),
                0f, 0f, 0f,
                true,
                ungrouped,
                null
            ));
        }

        byte[] embeddedPng = parseEmbeddedPng(root.get("textures"));
        return new BbModel(name, resW, resH, defaultBoxUv, rootGroups, allCubes.size(), embeddedPng);
    }

    @SuppressWarnings("unchecked")
    private static BbModel.Group parseGroup(
        Map<String, Object> node,
        BbModel.BoneAnchor inheritedAnchor,
        Map<String, BbModel.Cube> cubesById,
        Set<String> assignedCubeIds,
        int[] groupCounter,
        int depth
    ) {
        if (depth > 24) {
            throw new IllegalArgumentException("Outliner group nesting exceeds maximum depth");
        }
        groupCounter[0]++;
        if (groupCounter[0] > MAX_GROUPS) {
            throw new IllegalArgumentException("Too many groups in .bbmodel");
        }
        String gName = asString(node.get("name"));
        String gUuid = asString(node.get("uuid"));
        if (gUuid == null || gUuid.isEmpty()) {
            gUuid = "group-" + groupCounter[0];
        }
        BbModel.BoneAnchor matched = BbModel.BoneAnchor.matchGroupName(gName);
        BbModel.BoneAnchor effectiveAnchor = matched != null ? matched : inheritedAnchor;
        boolean explicitAnchor = matched != null;

        float[] origin = readVec3(node.get("origin"), 0f, 0f, 0f);
        float[] rot = readVec3(node.get("rotation"), 0f, 0f, 0f);
        boolean visible = asBoolean(node.get("visibility"), true) && asBoolean(node.get("export"), true);

        List<BbModel.Cube> cubes = new ArrayList<BbModel.Cube>();
        List<BbModel.Group> children = new ArrayList<BbModel.Group>();
        Object childrenObj = node.get("children");
        if (childrenObj instanceof List) {
            List<Object> list = (List<Object>) childrenObj;
            for (int i = 0; i < list.size(); i++) {
                Object child = list.get(i);
                if (child instanceof String) {
                    String refId = ((String) child).trim();
                    BbModel.Cube cube = cubesById.get(refId);
                    if (cube != null && assignedCubeIds.add(refId)) {
                        cubes.add(cube);
                    }
                } else if (child instanceof Map) {
                    children.add(parseGroup(
                        (Map<String, Object>) child,
                        effectiveAnchor,
                        cubesById,
                        assignedCubeIds,
                        groupCounter,
                        depth + 1
                    ));
                }
            }
        }
        return new BbModel.Group(
            gUuid,
            gName,
            effectiveAnchor,
            explicitAnchor,
            origin[0], origin[1], origin[2],
            rot[0], rot[1], rot[2],
            visible,
            cubes,
            children
        );
    }

    @SuppressWarnings("unchecked")
    private static BbModel.Cube parseCube(
        Map<String, Object> el,
        int index,
        int resW,
        int resH,
        boolean defaultBoxUv
    ) {
        String uuid = asString(el.get("uuid"));
        if (uuid == null || uuid.isEmpty()) {
            uuid = "cube-" + index;
        }
        String name = asString(el.get("name"));
        float[] from = readVec3(el.get("from"), 0f, 0f, 0f);
        float[] to = readVec3(el.get("to"), 0f, 0f, 0f);
        float inflate = clampRange(asFloat(el.get("inflate"), 0f), -MAX_INFLATE_ABS, MAX_INFLATE_ABS, "inflate");
        float[] origin = readVec3(el.get("origin"), 0f, 0f, 0f);
        float[] rot = readVec3(el.get("rotation"), 0f, 0f, 0f);
        boolean visible = asBoolean(el.get("visibility"), true) && asBoolean(el.get("export"), true);
        boolean boxUv = asBoolean(el.get("box_uv"), defaultBoxUv);
        boolean mirrorUv = asBoolean(el.get("mirror_uv"), false);

        Map<BbModel.FaceDirection, BbModel.FaceUv> faces = new EnumMap<BbModel.FaceDirection, BbModel.FaceUv>(BbModel.FaceDirection.class);
        Object facesObj = el.get("faces");
        boolean parsedAnyPerFace = false;
        if (facesObj instanceof Map && !boxUv) {
            Map<String, Object> facesMap = (Map<String, Object>) facesObj;
            for (BbModel.FaceDirection dir : BbModel.FaceDirection.values()) {
                Object faceVal = facesMap.get(dir.key());
                if (faceVal instanceof Map) {
                    Map<String, Object> faceObj = (Map<String, Object>) faceVal;
                    boolean texEnabled = !faceObj.containsKey("texture") || faceObj.get("texture") != null;
                    float[] uvRect = readUv4(faceObj.get("uv"));
                    if (uvRect != null) {
                        int rotDeg = Math.round(asFloat(faceObj.get("rotation"), 0f));
                        faces.put(dir, new BbModel.FaceUv(
                            uvRect[0] / resW,
                            uvRect[1] / resH,
                            uvRect[2] / resW,
                            uvRect[3] / resH,
                            rotDeg,
                            texEnabled
                        ));
                        parsedAnyPerFace = true;
                    } else if (!texEnabled) {
                        faces.put(dir, new BbModel.FaceUv(0f, 0f, 0f, 0f, 0, false));
                        parsedAnyPerFace = true;
                    }
                }
            }
        }

        if (boxUv || !parsedAnyPerFace) {
            float[] uvOff = readVec2(el.get("uv_offset"), 0f, 0f);
            float dx = (float) Math.floor(Math.abs(to[0] - from[0]) + 1e-4f);
            float dy = (float) Math.floor(Math.abs(to[1] - from[1]) + 1e-4f);
            float dz = (float) Math.floor(Math.abs(to[2] - from[2]) + 1e-4f);
            float u = uvOff[0];
            float v = uvOff[1];

            // Standard Minecraft / Blockbench box UV net
            putBoxFace(faces, BbModel.FaceDirection.UP, u + dz, v, u + dz + dx, v + dz, resW, resH, mirrorUv);
            putBoxFace(faces, BbModel.FaceDirection.DOWN, u + dz + dx, v + dz, u + dz + dx + dx, v, resW, resH, mirrorUv);

            if (!mirrorUv) {
                putBoxFace(faces, BbModel.FaceDirection.WEST, u, v + dz, u + dz, v + dz + dy, resW, resH, false);
                putBoxFace(faces, BbModel.FaceDirection.NORTH, u + dz, v + dz, u + dz + dx, v + dz + dy, resW, resH, false);
                putBoxFace(faces, BbModel.FaceDirection.EAST, u + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy, resW, resH, false);
                putBoxFace(faces, BbModel.FaceDirection.SOUTH, u + dz + dx + dz, v + dz, u + dz + dx + dz + dx, v + dz + dy, resW, resH, false);
            } else {
                putBoxFace(faces, BbModel.FaceDirection.EAST, u + dz, v + dz, u, v + dz + dy, resW, resH, false);
                putBoxFace(faces, BbModel.FaceDirection.NORTH, u + dz + dx, v + dz, u + dz, v + dz + dy, resW, resH, false);
                putBoxFace(faces, BbModel.FaceDirection.WEST, u + dz + dx + dz, v + dz, u + dz + dx, v + dz + dy, resW, resH, false);
                putBoxFace(faces, BbModel.FaceDirection.SOUTH, u + dz + dx + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy, resW, resH, false);
            }
        }

        return new BbModel.Cube(
            uuid,
            name,
            from[0], from[1], from[2],
            to[0], to[1], to[2],
            inflate,
            origin[0], origin[1], origin[2],
            rot[0], rot[1], rot[2],
            visible,
            faces
        );
    }

    private static void putBoxFace(
        Map<BbModel.FaceDirection, BbModel.FaceUv> faces,
        BbModel.FaceDirection dir,
        float px0, float py0, float px1, float py1,
        int resW, int resH,
        boolean mirrorHorizontal
    ) {
        float u0 = (mirrorHorizontal ? px1 : px0) / resW;
        float u1 = (mirrorHorizontal ? px0 : px1) / resW;
        faces.put(dir, new BbModel.FaceUv(u0, py0 / resH, u1, py1 / resH, 0, true));
    }

    @SuppressWarnings("unchecked")
    private static byte[] parseEmbeddedPng(Object texturesObj) {
        if (!(texturesObj instanceof List)) {
            return null;
        }
        List<Object> textures = (List<Object>) texturesObj;
        for (int i = 0; i < textures.size(); i++) {
            Object entry = textures.get(i);
            if (!(entry instanceof Map)) continue;
            Map<String, Object> texMap = (Map<String, Object>) entry;
            String source = asString(texMap.get("source"));
            if (source == null) continue;
            String lower = source.toLowerCase(Locale.ROOT);
            if (!lower.startsWith("data:image/png;base64,")) {
                continue;
            }
            String b64 = source.substring("data:image/png;base64,".length()).trim();
            if (b64.isEmpty() || b64.length() > (MAX_EMBEDDED_PNG_BYTES * 2)) {
                continue;
            }
            try {
                byte[] decoded = Base64.getDecoder().decode(b64);
                if (hasPngSignature(decoded) && decoded.length <= MAX_EMBEDDED_PNG_BYTES) {
                    return decoded;
                }
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    public static boolean hasPngSignature(byte[] bytes) {
        if (bytes == null || bytes.length < PNG_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (bytes[i] != PNG_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private static float[] readVec3(Object obj, float d0, float d1, float d2) {
        if (!(obj instanceof List)) {
            return new float[] { d0, d1, d2 };
        }
        List<?> list = (List<?>) obj;
        if (list.size() < 3) {
            return new float[] { d0, d1, d2 };
        }
        return new float[] {
            clampRange(asFloat(list.get(0), d0), -MAX_COORD_ABS, MAX_COORD_ABS, "coord.x"),
            clampRange(asFloat(list.get(1), d1), -MAX_COORD_ABS, MAX_COORD_ABS, "coord.y"),
            clampRange(asFloat(list.get(2), d2), -MAX_COORD_ABS, MAX_COORD_ABS, "coord.z")
        };
    }

    private static float[] readVec2(Object obj, float d0, float d1) {
        if (!(obj instanceof List)) {
            return new float[] { d0, d1 };
        }
        List<?> list = (List<?>) obj;
        if (list.size() < 2) {
            return new float[] { d0, d1 };
        }
        return new float[] {
            asFloat(list.get(0), d0),
            asFloat(list.get(1), d1)
        };
    }

    private static float[] readUv4(Object obj) {
        if (!(obj instanceof List)) {
            return null;
        }
        List<?> list = (List<?>) obj;
        if (list.size() < 4) {
            return null;
        }
        return new float[] {
            asFloat(list.get(0), 0f),
            asFloat(list.get(1), 0f),
            asFloat(list.get(2), 0f),
            asFloat(list.get(3), 0f)
        };
    }

    private static int clampResolution(int v) {
        if (v < 1) return 16;
        if (v > 4096) return 4096;
        return v;
    }

    private static int asPositiveInt(Object val, int fallback) {
        if (val instanceof Number) {
            int n = ((Number) val).intValue();
            return n > 0 ? n : fallback;
        }
        return fallback;
    }

    private static float asFloat(Object val, float fallback) {
        if (val instanceof Number) {
            float f = ((Number) val).floatValue();
            if (!Float.isFinite(f)) {
                throw new IllegalArgumentException("Non-finite coordinate in .bbmodel");
            }
            return f;
        }
        return fallback;
    }

    private static float clampRange(float val, float min, float max, String field) {
        if (!Float.isFinite(val)) {
            throw new IllegalArgumentException("Non-finite " + field);
        }
        if (val < min) return min;
        if (val > max) return max;
        return val;
    }

    private static boolean asBoolean(Object val, boolean fallback) {
        if (val instanceof Boolean) {
            return ((Boolean) val).booleanValue();
        }
        return fallback;
    }

    private static String asString(Object val) {
        if (val instanceof String) {
            String s = ((String) val).trim();
            return s.isEmpty() ? null : s;
        }
        return null;
    }
}
