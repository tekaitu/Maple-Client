package dev.mapleclient.core.dashboard;

import java.util.Collections;
import java.util.List;

/**
 * What Maple's website says about the menus of the game: the store button, partner servers and announcements. Only
 * {@link DashboardParser} makes one from a document, so what is in it has been checked and has a limited size. Without a document
 * everything is empty and the menus show nothing in its place.
 */
public final class DashboardConfig {
    public static final int SCHEMA = 1;
    public static final DashboardConfig EMPTY = new DashboardConfig(0, new Store("STORE", "", false),
        Collections.<Partner>emptyList(), Collections.<News>emptyList(), Collections.<StorePromo>emptyList());

    private final long revision;
    private final Store store;
    private final List<Partner> partners;
    private final List<News> news;
    private final List<StorePromo> storePromos;

    DashboardConfig(long revision, Store store, List<Partner> partners, List<News> news, List<StorePromo> storePromos) {
        this.revision = revision;
        this.store = store;
        this.partners = partners;
        this.news = news;
        this.storePromos = storePromos;
    }

    public long revision() { return revision; }
    public Store store() { return store; }
    public List<Partner> partners() { return partners; }
    public List<News> news() { return news; }
    public List<StorePromo> storePromos() { return storePromos; }

    /** The store button. */
    public static final class Store {
        private final String label, url;
        private final boolean enabled;

        Store(String label, String url, boolean enabled) {
            this.label = label;
            this.url = url;
            this.enabled = enabled;
        }

        /** What the button says. */
        public String label() { return label.equals("STORE") ? "Store" : label; }
        /** An https address, or empty when there is no store. */
        public String url() { return url; }
        public boolean enabled() { return enabled; }
    }

    /** A partner server. */
    public static final class Partner {
        private final String id, name, address, tagline, iconUrl;
        private final int color, order;

        Partner(String id, String name, String address, String tagline, int color, String iconUrl, int order) {
            this.id = id;
            this.name = name;
            this.address = address;
            this.tagline = tagline;
            this.color = color;
            this.iconUrl = iconUrl;
            this.order = order;
        }

        public String id() { return id; }
        public String name() { return name; }
        /** host[:port] */
        public String address() { return address; }
        public String tagline() { return tagline; }
        public int color() { return color; }
        /** An https address, or empty. */
        public String iconUrl() { return iconUrl; }
        public int order() { return order; }
        /** The line under the name. */
        public String description() { return tagline.isEmpty() ? address : tagline; }
    }

    /** An announcement. */
    public static final class News {
        private final String id, title, body, url;
        private final int order;

        News(String id, String title, String body, String url, int order) {
            this.id = id;
            this.title = title;
            this.body = body;
            this.url = url;
            this.order = order;
        }

        public String id() { return id; }
        public String title() { return title; }
        public String body() { return body; }
        /** An https address, or empty. */
        public String url() { return url; }
        public int order() { return order; }
    }

    /** One line about the store, shown when the pointer is on its button. */
    public static final class StorePromo {
        private final String id, text;
        private final int order;

        StorePromo(String id, String text, int order) {
            this.id = id;
            this.text = text;
            this.order = order;
        }

        public String id() { return id; }
        public String text() { return text; }
        public int order() { return order; }
    }
}
