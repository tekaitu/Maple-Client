package dev.mapleclient.core.dashboard;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DashboardTest {
    private static final String FULL = """
        {"schema":1,"revision":9,"somethingNew":{"a":[1,2]},
         "store":{"label":"SHOP","url":"https://maple.example/store","enabled":true},
         "partners":[
           {"id":"alpha","name":"Alpha Network","address":"play.alpha.example:25570","tagline":"Official","color":"#1B8FFF","iconUrl":"https://cdn.example/alpha.png","order":2},
           {"id":"beta","name":"Beta","address":"beta.example","order":1}],
         "news":[{"id":"n1","title":"News","body":"First line\\nsecond line","url":"https://maple.example/news","date":"2026-01-05T00:00:00Z"},{"id":"n2","title":"No page","url":"http://insecure.example"}],
         "storePromos":[{"id":"s1","text":"20% off"}]}
        """;

    @Test void readsEverythingTheMenusShow() {
        DashboardConfig c = DashboardParser.parse(FULL);
        assertEquals(9, c.revision());
        assertEquals("SHOP", c.store().label());
        assertEquals("https://maple.example/store", c.store().url());
        assertTrue(c.store().enabled());
        assertEquals("beta", c.partners().get(0).id(), "partners are ordered by 'order'");
        assertEquals("https://cdn.example/alpha.png", c.partners().get(1).iconUrl());
        assertEquals(0x1B8FFF, c.partners().get(1).color());
        assertEquals("Official", c.partners().get(1).description());
        assertEquals("beta.example", c.partners().get(0).description(), "the address when there is no tagline");
        assertEquals("First line second line", c.news().get(0).body());
        assertEquals("https://maple.example/news", c.news().get(0).url());
        assertEquals("", c.news().get(1).url());
        assertEquals("20% off", c.storePromos().get(0).text());
    }

    /** Copied from https://mapleclient.net/api/v1/client/dashboard on 2026-12-29. */
    @Test void readsWhatTheWebsiteReallySends() {
        DashboardConfig c = DashboardParser.parse("{\"schema\":1,\"store\":{\"label\":\"STORE\",\"url\":\"https://store.mapleclient.net/\",\"enabled\":true},\"partners\":[],"
            + "\"news\":[{\"id\":\"ann_97118dcfe353b1adf0f4\",\"title\":\"Beta Access Application Open!\",\"body\":\"The beta access applications are open!\","
            + "\"url\":\"https://support.mapleclient.net/articles/installing-maple-launcher\",\"date\":\"2026-12-26T21:22:53.643Z\",\"order\":0}]}");
        assertTrue(c.store().enabled());
        assertEquals("Store", c.store().label());
        assertEquals("Beta Access Application Open!", c.news().get(0).title());
    }

    @Test void emptyHasNoStoreAndNothingElse() {
        DashboardConfig c = DashboardConfig.EMPTY;
        assertTrue(c.partners().isEmpty() && c.news().isEmpty() && c.storePromos().isEmpty());
        assertFalse(c.store().enabled());
    }

    @Test void rejectsAnotherSchemaGarbageAndLargeDocuments() {
        for (String bad : new String[] {"{\"schema\":2}", "not json", "[]", "", null, "x".repeat(DashboardParser.MAX_BYTES + 1)})
            assertThrows(IllegalArgumentException.class, () -> DashboardParser.parse(bad));
    }

    @Test void dropsBadEntriesButKeepsGoodOnes() {
        DashboardConfig c = DashboardParser.parse("{\"schema\":1,\"store\":5,\"news\":{},\"partners\":["
            + "{\"id\":\"ok\",\"name\":\"Good\",\"address\":\"mc.example.com:25570\",\"order\":\"first\"},"
            + "{\"id\":\"BAD ID\",\"name\":\"x\",\"address\":\"mc.example.com\"},"
            + "{\"id\":\"noaddr\",\"name\":\"x\",\"address\":\"not a host!\"},"
            + "{\"id\":\"port\",\"name\":\"x\",\"address\":\"a.example.com:99999\"},"
            + "{\"id\":\"ok\",\"name\":\"Dup\",\"address\":\"dup.example.com\"},"
            + "\"junk\",42,null]}");
        assertEquals(1, c.partners().size());
        assertEquals("Good", c.partners().get(0).name());
        assertEquals(0x286FE8, c.partners().get(0).color(), "default colour when none given");
        assertTrue(c.news().isEmpty());
        assertFalse(c.store().enabled());
    }

    @Test void pagesMustBeHttpsWithAHostAndNoPassword() {
        assertEquals("https://maple.example/store", DashboardParser.https("https://maple.example/store"));
        for (String bad : new String[] {"http://maple.example", "javascript:alert(1)", "file:///etc/passwd", "https://user:pw@maple.example", "https://", "", " ", "ftp://x.example", "https://a b", null})
            assertEquals("", DashboardParser.https(bad), bad);
        DashboardConfig c = DashboardParser.parse("{\"schema\":1,\"store\":{\"url\":\"http://insecure.example\",\"enabled\":true}}");
        assertFalse(c.store().enabled(), "no button that leads somewhere unsafe");
        assertFalse(DashboardParser.parse("{\"schema\":1,\"store\":{\"url\":\"https://maple.example\",\"enabled\":false}}").store().enabled());
    }

    @Test void textIsCleanedAndLimited() {
        DashboardConfig.News n = DashboardParser.parse("{\"schema\":1,\"news\":[{\"id\":\"b\",\"title\":\"§cRed\\u0007 Title " + "x".repeat(100) + "\"}]}").news().get(0);
        assertTrue(n.title().length() <= 80);
        assertTrue(n.title().startsWith("cRed Title x"), n.title());
    }

    @Test void listsHaveAGreatestSize() {
        StringBuilder sb = new StringBuilder("{\"schema\":1,\"partners\":[");
        for (int i = 0; i < 30; i++) sb.append(i > 0 ? "," : "").append("{\"id\":\"p").append(i).append("\",\"name\":\"N").append(i).append("\",\"address\":\"h").append(i).append(".example.com\",\"order\":").append(30 - i).append("}");
        DashboardConfig c = DashboardParser.parse(sb.append("]}").toString());
        assertEquals(DashboardParser.MAX_PARTNERS, c.partners().size());
        assertTrue(c.partners().get(0).order() < c.partners().get(1).order());
    }

    @Test void serverAddresses() {
        for (String good : new String[] {"play.example.com", "localhost:25565", "127.0.0.1"}) assertTrue(DashboardParser.validAddress(good), good);
        for (String bad : new String[] {"play.example.com:0", "bad host", "-bad.example.com", "", null}) assertFalse(DashboardParser.validAddress(bad), bad);
    }

    @Test void aGoodAnswerIsShownAndKeptForTheNextStart(@TempDir Path dir) {
        DashboardRepository first = new DashboardRepository(dir, (url, max) -> FULL.getBytes(StandardCharsets.UTF_8));
        assertSame(DashboardConfig.EMPTY, first.get());
        assertTrue(first.refresh("https://maple.example/dashboard"));
        assertEquals(9, first.get().revision());
        DashboardRepository next = new DashboardRepository(dir, (url, max) -> { throw new IOException("HTTP 503"); });
        assertEquals(9, next.get().revision());
        DashboardConfig before = next.get();
        assertFalse(next.refresh("https://maple.example/dashboard"));
        assertSame(before, next.get(), "after a failure the last answer stays");
    }

    @Test void aBadAnswerReplacesNothing(@TempDir Path dir) throws IOException {
        DashboardRepository repository = new DashboardRepository(dir, (url, max) -> "<html>Not found</html>".getBytes(StandardCharsets.UTF_8));
        assertFalse(repository.refresh("https://maple.example/dashboard"));
        assertSame(DashboardConfig.EMPTY, repository.get());
        assertFalse(Files.exists(dir.resolve("config")));
        Path saved = dir.resolve("config/maple-client/dashboard-cache.json");
        Files.createDirectories(saved.getParent());
        Files.writeString(saved, "{ corrupt");
        assertSame(DashboardConfig.EMPTY, new DashboardRepository(dir, null).get());
    }

    @Test void onlyHttpsIsAsked(@TempDir Path dir) {
        DashboardRepository repository = new DashboardRepository(dir, (url, max) -> { throw new AssertionError("asked " + url); });
        assertFalse(repository.refresh(""));
        assertFalse(repository.refresh("http://insecure.example/dashboard.json"));
    }
}
