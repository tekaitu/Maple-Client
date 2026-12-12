package dev.mapleclient.core.cosmetics;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class BbModelParserTest {
    private static final byte[] TINY_VALID_PNG = new byte[] {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4, (byte) 0x89,
        0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
        0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
        0x0D, 0x0A, 0x2D, (byte) 0xB4,
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        (byte) 0xAE, 0x42, 0x60, (byte) 0x82
    };

    @Test
    void parsesOutlinerHierarchyPerFaceUvsAndCoordinatesCorrectly() {
        String pngB64 = Base64.getEncoder().encodeToString(TINY_VALID_PNG);
        String json = "{"
            + "\"name\":\"Maple Crown\","
            + "\"resolution\":{\"width\":32,\"height\":32},"
            + "\"elements\":["
            + "  {"
            + "    \"uuid\":\"c1\","
            + "    \"name\":\"band\","
            + "    \"from\":[-4,30,-4],"
            + "    \"to\":[4,32,4],"
            + "    \"inflate\":0.25,"
            + "    \"origin\":[0,24,0],"
            + "    \"rotation\":[0,0,0],"
            + "    \"faces\":{"
            + "      \"north\":{\"uv\":[0,0,8,2],\"rotation\":90,\"texture\":0},"
            + "      \"south\":{\"uv\":[8,0,16,2],\"texture\":0},"
            + "      \"down\":{\"uv\":[0,0,8,8],\"texture\":null}"
            + "    }"
            + "  },"
            + "  {"
            + "    \"uuid\":\"c2\","
            + "    \"name\":\"hidden_part\","
            + "    \"from\":[0,24,0],\"to\":[1,25,1],"
            + "    \"visibility\":false,"
            + "    \"uv_offset\":[0,0]"
            + "  }"
            + "],"
            + "\"outliner\":["
            + "  {"
            + "    \"name\":\"hat_root\","
            + "    \"uuid\":\"g1\","
            + "    \"origin\":[0,24,0],"
            + "    \"rotation\":[5,-10,15],"
            + "    \"children\":[\"c1\",\"c2\"]"
            + "  }"
            + "],"
            + "\"textures\":[{\"source\":\"data:image/png;base64," + pngB64 + "\"}]"
            + "}";

        BbModel model = BbModelParser.parse(json, "hats");
        assertEquals("Maple Crown", model.name());
        assertEquals(32, model.resolutionWidth());
        assertEquals(32, model.resolutionHeight());
        assertEquals(2, model.totalCubes());
        assertNotNull(model.embeddedPng());
        assertArrayEquals(TINY_VALID_PNG, model.embeddedPng());

        assertEquals(1, model.rootGroups().size());
        BbModel.Group grp = model.rootGroups().get(0);
        assertEquals(BbModel.BoneAnchor.HEAD, grp.anchor());
        assertTrue(grp.explicitAnchor());
        assertEquals(5f, grp.rotXDeg(), 1e-4f);
        assertEquals(-10f, grp.rotYDeg(), 1e-4f);
        assertEquals(15f, grp.rotZDeg(), 1e-4f);
        assertEquals(2, grp.cubes().size());

        BbModel.Cube band = grp.cubes().get(0);
        assertTrue(band.visible());
        // north + south present, down disabled (texture: null) -> 2 quads
        assertEquals(2, band.quads().size());
        BbModel.CubeQuad north = band.quads().get(0);
        assertEquals(BbModel.FaceDirection.NORTH, north.direction());
        // With from.y=30, to.y=32, inflate=0.25, origin.y=24 -> mcY top=-(32.25-24)/16 < bottom=-(29.75-24)/16
        assertTrue(north.y(0) < north.y(2));
        // 90 deg rotation shifts corners cleanly across normalized [0..0.25, 0..0.0625]
        assertEquals(0f, north.u(0), 1e-5f);
        assertEquals(2f / 32f, north.v(0), 1e-5f);

        BbModel.Cube hidden = grp.cubes().get(1);
        assertFalse(hidden.visible());
        assertTrue(hidden.quads().isEmpty());
    }

    @Test
    void computesBoxUvWhenPerFaceOmittedAndInfersKindFallback() {
        String json = "{"
            + "\"name\":\"Amber Wings\","
            + "\"meta\":{\"box_uv\":true},"
            + "\"resolution\":{\"width\":64,\"height\":64},"
            + "\"elements\":[{"
            + "  \"uuid\":\"wing1\","
            + "  \"from\":[1,12,2],\"to\":[11,22,3],"
            + "  \"origin\":[0,24,2],"
            + "  \"uv_offset\":[16,16]"
            + "}]"
            + "}";

        BbModel model = BbModelParser.parse(json, "wings");
        assertTrue(model.boxUv());
        assertEquals(1, model.rootGroups().size());
        BbModel.Group grp = model.rootGroups().get(0);
        assertEquals(BbModel.BoneAnchor.BODY, grp.anchor());
        assertEquals(6, grp.cubes().get(0).quads().size());
    }

    @Test
    void rejectsMalformedOrOversizedPayloadsGracefully() {
        assertThrows(IllegalArgumentException.class, () -> BbModelParser.parse("not json", "hats"));
        assertThrows(IllegalArgumentException.class, () -> BbModelParser.parse("[]", "hats"));

        StringBuilder tooDeep = new StringBuilder();
        for (int i = 0; i < 60; i++) tooDeep.append("{\"a\":");
        tooDeep.append("1");
        for (int i = 0; i < 60; i++) tooDeep.append("}");
        assertThrows(IllegalArgumentException.class,
            () -> BbModelParser.parse(tooDeep.toString().getBytes(StandardCharsets.UTF_8), "hats"));

        // Invalid embedded PNG magic must be ignored (returns null embeddedPng)
        String badPng = "{"
            + "\"name\":\"BadTex\","
            + "\"elements\":[],"
            + "\"textures\":[{\"source\":\"data:image/png;base64,"
            + Base64.getEncoder().encodeToString("NOTAPNG1234".getBytes(StandardCharsets.UTF_8))
            + "\"}]"
            + "}";
        BbModel parsed = BbModelParser.parse(badPng, "cape");
        assertNull(parsed.embeddedPng());
    }
}
