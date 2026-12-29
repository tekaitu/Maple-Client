package dev.mapleclient.core.i18n;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight Java 8 localization registry for Maple Core and Fabric Mod UI.
 *
 * <p>Synchronized from the Maple Launcher via {@code MAPLE_LANGUAGE} and {@code /v1/session}.
 * Brand names (Maple Client, Maple+, Minecraft, Fabric, Discord, Microsoft), player usernames,
 * and technical identifiers remain untranslated. Missing keys always fall back to English.
 */
public final class MapleLanguage {
    public static final String DEFAULT_LANGUAGE = "en";
    public static final String[] SUPPORTED_CODES = {"en", "es", "ar", "pt", "fr"};

    private static volatile String activeLanguage = DEFAULT_LANGUAGE;

    private static final Map<String, Map<String, String>> CATALOGS;

    static {
        Map<String, Map<String, String>> all = new LinkedHashMap<String, Map<String, String>>();
        all.put("en", buildEn());
        all.put("es", buildEs());
        all.put("ar", buildAr());
        all.put("pt", buildPt());
        all.put("fr", buildFr());
        CATALOGS = Collections.unmodifiableMap(all);
    }

    private MapleLanguage() { }

    /** Normalizes a raw language tag or code to one of {@code en}, {@code es}, {@code ar}, {@code pt}, {@code fr}. */
    public static String normalize(String raw) {
        if (raw == null) return DEFAULT_LANGUAGE;
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) return DEFAULT_LANGUAGE;
        int dash = trimmed.indexOf('-');
        int under = trimmed.indexOf('_');
        int split = -1;
        if (dash >= 0 && under >= 0) split = Math.min(dash, under);
        else if (dash >= 0) split = dash;
        else if (under >= 0) split = under;
        String base = split > 0 ? trimmed.substring(0, split) : trimmed;
        for (int i = 0; i < SUPPORTED_CODES.length; i++) {
            if (SUPPORTED_CODES[i].equals(base)) return SUPPORTED_CODES[i];
        }
        return DEFAULT_LANGUAGE;
    }

    public static String getActive() {
        return activeLanguage;
    }

    public static void setActive(String raw) {
        activeLanguage = normalize(raw);
    }

    public static String resolveInitialFromEnv(String envValue) {
        String normalized = normalize(envValue);
        activeLanguage = normalized;
        return normalized;
    }

    public static boolean isRtl() {
        return "ar".equals(activeLanguage);
    }

    public static Set<String> keys() {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(CATALOGS.get(DEFAULT_LANGUAGE).keySet()));
    }

    public static boolean hasKey(String languageCode, String key) {
        if (key == null) return false;
        Map<String, String> catalog = CATALOGS.get(normalize(languageCode));
        return catalog != null && catalog.containsKey(key);
    }

    /** Translates {@code key} using the active language, falling back to English, then {@code key}. */
    public static String tr(String key) {
        return trFor(activeLanguage, key);
    }

    public static String trFor(String languageCode, String key) {
        if (key == null) return "";
        String norm = normalize(languageCode);
        Map<String, String> cat = CATALOGS.get(norm);
        if (cat != null) {
            String val = cat.get(key);
            if (val != null && !val.trim().isEmpty()) return val;
        }
        Map<String, String> en = CATALOGS.get(DEFAULT_LANGUAGE);
        String fallback = en != null ? en.get(key) : null;
        return fallback != null ? fallback : key;
    }

    public static String fmt(String key, Object... args) {
        return fmtFor(activeLanguage, key, args);
    }

    public static String fmtFor(String languageCode, String key, Object... args) {
        String pattern = trFor(languageCode, key);
        try {
            return String.format(Locale.ROOT, pattern, args);
        } catch (RuntimeException e) {
            return pattern;
        }
    }

    public static java.util.List<String> supportedCodes() {
        return Collections.unmodifiableList(Arrays.asList(SUPPORTED_CODES));
    }

    private static Map<String, String> buildEn() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("overview.heading", "MAPLE CLIENT OVERVIEW");
        m.put("overview.openMods", "Open mods");
        m.put("overview.friends", "Friends");
        m.put("overview.wardrobe", "Wardrobe");
        m.put("overview.editHud", "Edit HUD");
        m.put("overview.appearance", "Appearance");
        m.put("overview.minecraft", "Minecraft");
        m.put("overview.modules", "Modules");
        m.put("overview.modulesEnabled", "%d of %d enabled");
        m.put("overview.instance", "This instance");
        m.put("overview.playtime", "Playtime");
        m.put("overview.playtimeNote", "Total playtime across instances is tracked in Maple Launcher");
        m.put("overview.maple", "Maple");
        m.put("overview.connected", "Connected");
        m.put("overview.social", "Social");
        m.put("overview.socialOnline", "%d online");
        m.put("overview.unreadDmSingular", "%d unread DM");
        m.put("overview.unreadDmPlural", "%d unread DMs");
        m.put("overview.signInLauncher", "Sign in with Microsoft in Launcher");
        m.put("overview.connectLauncherSocial", "Connect in Launcher to unlock Friends & Badges");

        m.put("social.title", "MAPLE FRIENDS & CHAT");
        m.put("social.signInTitle", "Sign in with Microsoft in Maple Launcher");
        m.put("social.signInBody", "Connect your account in the Maple Launcher to see online friends, share live status, and send 1-to-1 private DMs.");
        m.put("social.tab.friends", "Friends");
        m.put("social.tab.chats", "Chats");
        m.put("social.tab.requests", "Requests");
        m.put("social.tab.find", "Find");
        m.put("social.tab.blocked", "Blocked");
        m.put("social.tab.privacy", "Privacy");
        m.put("social.status.online", "Online");
        m.put("social.status.away", "Away");
        m.put("social.status.idle", "Idle");
        m.put("social.status.dnd", "Do Not Disturb");
        m.put("social.status.offline", "Offline");
        m.put("social.status.inMenu", "In Menu");
        m.put("social.status.onlineDetail", "Online \u00b7 click to change status");
        m.put("social.status.awayDetail", "Away \u00b7 click to change status");
        m.put("social.searchPlayersPlaceholder", "Minecraft name");
        m.put("social.filterListPlaceholder", "Filter friends or chats");
        m.put("social.findBtn", "Find");
        m.put("social.syncTooltip", "Sync social state");
        m.put("social.notificationsTooltip", "Notifications (%d)");
        m.put("social.emptyFriendsTitle", "No Maple friends yet");
        m.put("social.emptyFriendsBody", "Use Find to add verified players");
        m.put("social.emptyRequests", "No pending requests");
        m.put("social.emptyBlocked", "No blocked players");
        m.put("social.emptyChats", "No recent chats yet");
        m.put("social.emptyChatsBody", "Pick a friend to start a DM");
        m.put("social.pendingRequests", "Pending Requests (%d)");
        m.put("social.onlineCount", "Online (%d)");
        m.put("social.offlineCount", "Offline (%d)");
        m.put("social.accept", "Accept");
        m.put("social.decline", "No");
        m.put("social.cancel", "Cancel");
        m.put("social.add", "Add");
        m.put("social.block", "Block");
        m.put("social.unblock", "Unblock");
        m.put("social.send", "Send");
        m.put("social.back", "Back");
        m.put("social.friendsLimitFree", "Friends: %d / %d");
        m.put("social.friendsLimitUnlimited", "Friends: %d \u00b7 Maple+ Unlimited");
        m.put("social.nearLimitNote", "Near limit \u00b7 Maple+ unlocks unlimited");
        m.put("social.limitReachedUpgrade", "Friend limit reached (%d max). Upgrade to Maple+ on the website for unlimited friends.");
        m.put("social.privacy.friendRequests", "Friend Requests");
        m.put("social.privacy.presence", "Online status");
        m.put("social.privacy.dm", "Direct Messages");
        m.put("announcements.title", "Announcements");
        m.put("announcements.none", "No announcements right now");
        m.put("social.notifications.title", "Notifications");
        m.put("social.notifications.newBadge", "%d new");
        m.put("social.notifications.signInPrompt", "Sign in via Maple Launcher for alerts");
        m.put("social.notifications.allCaughtUp", "All caught up");
        m.put("social.notifications.nonePending", "No pending friend requests or unread DMs");
        m.put("social.notifications.more", "%d more in Friends");
        m.put("menu.nav.keybinds", "Keybinds");
        m.put("menu.nav.themes", "Themes");
        m.put("menu.reset.title", "Confirm Reset");
        m.put("menu.reset.body", "Restore default settings? Your other customization choices will stay untouched.");
        m.put("menu.reset.confirm", "Reset");
        m.put("menu.reset.cancel", "Cancel");
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> buildEs() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("overview.heading", "RESUMEN DE MAPLE CLIENT");
        m.put("overview.openMods", "Abrir mods");
        m.put("overview.friends", "Amigos");
        m.put("overview.wardrobe", "Armario");
        m.put("overview.editHud", "Editar HUD");
        m.put("overview.appearance", "Apariencia");
        m.put("overview.minecraft", "Minecraft");
        m.put("overview.modules", "M\u00f3dulos");
        m.put("overview.modulesEnabled", "%d de %d activos");
        m.put("overview.instance", "Esta instancia");
        m.put("overview.playtime", "Tiempo");
        m.put("overview.playtimeNote", "El tiempo total entre instancias se sigue en Maple Launcher");
        m.put("overview.maple", "Maple");
        m.put("overview.connected", "Conectado");
        m.put("overview.social", "Social");
        m.put("overview.socialOnline", "%d en l\u00ednea");
        m.put("overview.unreadDmSingular", "%d MD sin leer");
        m.put("overview.unreadDmPlural", "%d MD sin leer");
        m.put("overview.signInLauncher", "Inicia sesi\u00f3n con Microsoft en el Launcher");
        m.put("overview.connectLauncherSocial", "Con\u00e9ctate en el Launcher para desbloquear Amigos e insignias");

        m.put("social.title", "MAPLE AMIGOS Y CHAT");
        m.put("social.signInTitle", "Inicia sesi\u00f3n con Microsoft en Maple Launcher");
        m.put("social.signInBody", "Conecta tu cuenta en Maple Launcher para ver amigos en l\u00ednea, compartir estado y enviar mensajes directos 1 a 1.");
        m.put("social.tab.friends", "Amigos");
        m.put("social.tab.chats", "Chats");
        m.put("social.tab.requests", "Solicitudes");
        m.put("social.tab.find", "Buscar");
        m.put("social.tab.blocked", "Bloqueados");
        m.put("social.tab.privacy", "Privacidad");
        m.put("social.status.online", "En l\u00ednea");
        m.put("social.status.away", "Ausente");
        m.put("social.status.idle", "Inactivo");
        m.put("social.status.dnd", "No molestar");
        m.put("social.status.offline", "Desconectado");
        m.put("social.status.inMenu", "En el men\u00fa");
        m.put("social.status.onlineDetail", "En l\u00ednea \u00b7 clic para cambiar estado");
        m.put("social.status.awayDetail", "Ausente \u00b7 clic para cambiar estado");
        m.put("social.searchPlayersPlaceholder", "Buscar jugador Maple (2+ car.)");
        m.put("social.filterListPlaceholder", "Filtrar amigos o chats...");
        m.put("social.findBtn", "Buscar");
        m.put("social.syncTooltip", "Sincronizar estado social");
        m.put("social.notificationsTooltip", "Notificaciones (%d)");
        m.put("social.emptyFriendsTitle", "A\u00fan no tienes amigos en Maple");
        m.put("social.emptyFriendsBody", "Usa Buscar para agregar jugadores verificados");
        m.put("social.emptyRequests", "Sin solicitudes pendientes");
        m.put("social.emptyBlocked", "Sin jugadores bloqueados");
        m.put("social.emptyChats", "Sin chats recientes");
        m.put("social.emptyChatsBody", "Elige un amigo para iniciar un MD");
        m.put("social.pendingRequests", "Solicitudes pendientes (%d)");
        m.put("social.onlineCount", "En l\u00ednea (%d)");
        m.put("social.offlineCount", "Desconectados (%d)");
        m.put("social.accept", "Aceptar");
        m.put("social.decline", "No");
        m.put("social.cancel", "Cancelar");
        m.put("social.add", "A\u00f1adir");
        m.put("social.block", "Bloquear");
        m.put("social.unblock", "Desbloq.");
        m.put("social.send", "Enviar");
        m.put("social.back", "Atr\u00e1s");
        m.put("social.friendsLimitFree", "Amigos: %d / %d");
        m.put("social.friendsLimitUnlimited", "Amigos: %d \u00b7 Maple+ Ilimitado");
        m.put("social.nearLimitNote", "Cerca del l\u00edmite \u00b7 Maple+ desbloquea ilimitados");
        m.put("social.limitReachedUpgrade", "L\u00edmite de amigos alcanzado (%d m\u00e1x.). Mejora a Maple+ en la web para amigos ilimitados.");
        m.put("social.privacy.friendRequests", "Solicitudes de amistad");
        m.put("social.privacy.presence", "Visibilidad de estado");
        m.put("social.privacy.dm", "Mensajes directos");
        m.put("announcements.title", "Anuncios");
        m.put("announcements.none", "No hay anuncios por ahora");
        m.put("social.notifications.title", "Notificaciones");
        m.put("social.notifications.newBadge", "%d nuevas");
        m.put("social.notifications.signInPrompt", "Inicia sesi\u00f3n en Maple Launcher para ver alertas");
        m.put("social.notifications.allCaughtUp", "Todo al d\u00eda");
        m.put("social.notifications.nonePending", "Sin solicitudes pendientes ni MD sin leer");
        m.put("social.notifications.more", "%d m\u00e1s en Amigos");
        m.put("menu.nav.keybinds", "Atajos");
        m.put("menu.nav.themes", "Temas");
        m.put("menu.reset.title", "Confirmar restablecimiento");
        m.put("menu.reset.body", "\u00bfRestaurar la configuraci\u00f3n predeterminada? tus dem\u00e1s ajustes seguir\u00e1n intactos.");
        m.put("menu.reset.confirm", "Restablecer");
        m.put("menu.reset.cancel", "Cancelar");
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> buildAr() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("overview.heading", "\u0646\u0638\u0631\u0629 \u0639\u0627\u0645\u0629 \u0639\u0644\u0649 MAPLE CLIENT");
        m.put("overview.openMods", "\u0627\u0644\u0645\u0648\u062f\u0627\u062a");
        m.put("overview.friends", "\u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621");
        m.put("overview.wardrobe", "\u0627\u0644\u062e\u0632\u0627\u0646\u0629");
        m.put("overview.editHud", "\u062a\u0639\u062f\u064a\u0644 HUD");
        m.put("overview.appearance", "\u0627\u0644\u0645\u0638\u0647\u0631");
        m.put("overview.minecraft", "Minecraft");
        m.put("overview.modules", "\u0627\u0644\u0648\u062d\u062f\u0627\u062a");
        m.put("overview.modulesEnabled", "%d \u0645\u0646 %d \u0645\u0641\u0639\u0651\u0644");
        m.put("overview.instance", "\u0647\u0630\u0647 \u0627\u0644\u0646\u0633\u062e\u0629");
        m.put("overview.playtime", "\u0648\u0642\u062a \u0627\u0644\u0644\u0639\u0628");
        m.put("overview.playtimeNote", "\u064a\u062a\u0645 \u062a\u062a\u0628\u0639 \u0625\u062c\u0645\u0627\u0644\u064a \u0648\u0642\u062a \u0627\u0644\u0644\u0639\u0628 \u0641\u064a Maple Launcher");
        m.put("overview.maple", "Maple");
        m.put("overview.connected", "\u0645\u062a\u0635\u0644");
        m.put("overview.social", "\u0627\u0644\u062a\u0648\u0627\u0635\u0644");
        m.put("overview.socialOnline", "%d \u0645\u062a\u0635\u0644");
        m.put("overview.unreadDmSingular", "%d \u0631\u0633\u0627\u0644\u0629 \u063a\u064a\u0631 \u0645\u0642\u0631\u0648\u0621\u0629");
        m.put("overview.unreadDmPlural", "%d \u0631\u0633\u0627\u0626\u0644 \u063a\u064a\u0631 \u0645\u0642\u0631\u0648\u0621\u0629");
        m.put("overview.signInLauncher", "\u0633\u062c\u0651\u0644 \u0627\u0644\u062f\u062e\u0648\u0644 \u0628\u0640 Microsoft \u0641\u064a \u0627\u0644\u0645\u0634\u063a\u0644");
        m.put("overview.connectLauncherSocial", "\u0627\u062a\u0635\u0644 \u0641\u064a \u0627\u0644\u0645\u0634\u063a\u0644 \u0644\u0641\u062a\u062d \u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621 \u0648\u0627\u0644\u0634\u0627\u0631\u0627\u062a");

        m.put("social.title", "MAPLE \u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621 \u0648\u0627\u0644\u062f\u0631\u062f\u0634\u0629");
        m.put("social.signInTitle", "\u0633\u062c\u0651\u0644 \u0627\u0644\u062f\u062e\u0648\u0644 \u0628\u0640 Microsoft \u0641\u064a Maple Launcher");
        m.put("social.signInBody", "\u0627\u0631\u0628\u0637 \u062d\u0633\u0627\u0628\u0643 \u0641\u064a Maple Launcher \u0644\u0631\u0624\u064a\u0629 \u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621 \u0627\u0644\u0645\u062a\u0635\u0644\u064a\u0646 \u0648\u0625\u0631\u0633\u0627\u0644 \u0627\u0644\u0631\u0633\u0627\u0626\u0644 \u0627\u0644\u062e\u0627\u0635\u0629.");
        m.put("social.tab.friends", "\u0623\u0635\u062f\u0642\u0627\u0621");
        m.put("social.tab.chats", "\u062f\u0631\u062f\u0634\u0629");
        m.put("social.tab.requests", "\u0637\u0644\u0628\u0627\u062a");
        m.put("social.tab.find", "\u0628\u062d\u062b");
        m.put("social.tab.blocked", "\u062d\u0638\u0631");
        m.put("social.tab.privacy", "\u062e\u0635\u0648\u0635\u064a\u0629");
        m.put("social.status.online", "\u0645\u062a\u0635\u0644");
        m.put("social.status.away", "\u0628\u0639\u064a\u062f");
        m.put("social.status.idle", "\u062e\u0627\u0645\u0644");
        m.put("social.status.dnd", "\u0639\u062f\u0645 \u0627\u0644\u0625\u0632\u0639\u0627\u062c");
        m.put("social.status.offline", "\u063a\u064a\u0631 \u0645\u062a\u0635\u0644");
        m.put("social.status.inMenu", "\u0641\u064a \u0627\u0644\u0642\u0627\u0626\u0645\u0629");
        m.put("social.status.onlineDetail", "\u0645\u062a\u0635\u0644 \u00b7 \u0627\u0646\u0642\u0631 \u0644\u062a\u063a\u064a\u064a\u0631 \u0627\u0644\u062d\u0627\u0644\u0629");
        m.put("social.status.awayDetail", "\u0628\u0639\u064a\u062f \u00b7 \u0627\u0646\u0642\u0631 \u0644\u062a\u063a\u064a\u064a\u0631 \u0627\u0644\u062d\u0627\u0644\u0629");
        m.put("social.searchPlayersPlaceholder", "\u0627\u0628\u062d\u062b \u0639\u0646 \u0644\u0627\u0639\u0628 Maple (+\u0662 \u0623\u062d\u0631\u0641)");
        m.put("social.filterListPlaceholder", "\u062a\u0635\u0641\u064a\u0629 \u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621 \u0623\u0648 \u0627\u0644\u0645\u062d\u0627\u062f\u062b\u0627\u062a...");
        m.put("social.findBtn", "\u0628\u062d\u062b");
        m.put("social.syncTooltip", "\u0645\u0632\u0627\u0645\u0646\u0629 \u0627\u0644\u062d\u0627\u0644\u0629 \u0627\u0644\u0627\u062c\u062a\u0645\u0627\u0639\u064a\u0629");
        m.put("social.notificationsTooltip", "\u0627\u0644\u0625\u0634\u0639\u0627\u0631\u0627\u062a (%d)");
        m.put("social.emptyFriendsTitle", "\u0644\u0627 \u064a\u0648\u062c\u062f \u0623\u0635\u062f\u0642\u0627\u0621 Maple \u0628\u0639\u062f");
        m.put("social.emptyFriendsBody", "\u0627\u0633\u062a\u062e\u062f\u0645 \u0628\u062d\u062b \u0644\u0625\u0636\u0627\u0641\u0629 \u0644\u0627\u0639\u0628\u064a\u0646 \u0645\u0648\u062b\u0642\u064a\u0646");
        m.put("social.emptyRequests", "\u0644\u0627 \u062a\u0648\u062c\u062f \u0637\u0644\u0628\u0627\u062a \u0645\u0639\u0644\u0642\u0629");
        m.put("social.emptyBlocked", "\u0644\u0627 \u064a\u0648\u062c\u062f \u0644\u0627\u0639\u0628\u0648\u0646 \u0645\u062d\u0638\u0648\u0631\u0648\u0646");
        m.put("social.emptyChats", "\u0644\u0627 \u062a\u0648\u062c\u062f \u0645\u062d\u0627\u062f\u062b\u0627\u062a \u062d\u062f\u064a\u062b\u0629");
        m.put("social.emptyChatsBody", "\u0627\u062e\u062a\u0631 \u0635\u062f\u064a\u0642\u0627\u064b \u0644\u0628\u062f\u0621 \u0645\u062d\u0627\u062f\u062b\u0629 \u062e\u0627\u0635\u0629");
        m.put("social.pendingRequests", "\u0637\u0644\u0628\u0627\u062a \u0645\u0639\u0644\u0642\u0629 (%d)");
        m.put("social.onlineCount", "\u0645\u062a\u0635\u0644 (%d)");
        m.put("social.offlineCount", "\u063a\u064a\u0631 \u0645\u062a\u0635\u0644 (%d)");
        m.put("social.accept", "\u0642\u0628\u0648\u0644");
        m.put("social.decline", "\u0644\u0627");
        m.put("social.cancel", "\u0625\u0644\u063a\u0627\u0621");
        m.put("social.add", "\u0625\u0636\u0627\u0641\u0629");
        m.put("social.block", "\u062d\u0638\u0631");
        m.put("social.unblock", "\u0625\u0644\u063a\u0627\u0621");
        m.put("social.send", "\u0625\u0631\u0633\u0627\u0644");
        m.put("social.back", "\u0631\u062c\u0648\u0639");
        m.put("social.friendsLimitFree", "\u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621: %d / %d");
        m.put("social.friendsLimitUnlimited", "\u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621: %d \u00b7 Maple+ \u063a\u064a\u0631 \u0645\u062d\u062f\u0648\u062f");
        m.put("social.nearLimitNote", "\u0642\u0631\u064a\u0628 \u0645\u0646 \u0627\u0644\u062d\u062f \u00b7 Maple+ \u064a\u0641\u062a\u062d \u0623\u0635\u062f\u0642\u0627\u0621 \u0628\u0644\u0627 \u062d\u062f");
        m.put("social.limitReachedUpgrade", "\u062a\u0645 \u0627\u0644\u0648\u0635\u0648\u0644 \u0644\u062d\u062f \u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621 (%d). \u0642\u0645 \u0628\u0627\u0644\u062a\u0631\u0642\u064a\u0629 \u0625\u0644\u0649 Maple+ \u0639\u0644\u0649 \u0627\u0644\u0645\u0648\u0642\u0639.");
        m.put("social.privacy.friendRequests", "\u0637\u0644\u0628\u0627\u062a \u0627\u0644\u0635\u062f\u0627\u0642\u0629");
        m.put("social.privacy.presence", "\u0638\u0647\u0648\u0631 \u0627\u0644\u062d\u0627\u0644\u0629");
        m.put("social.privacy.dm", "\u0627\u0644\u0631\u0633\u0627\u0626\u0644 \u0627\u0644\u062e\u0627\u0635\u0629");
        m.put("announcements.title", "\u0627\u0644\u0625\u0639\u0644\u0627\u0646\u0627\u062a");
        m.put("announcements.none", "\u0644\u0627 \u062a\u0648\u062c\u062f \u0625\u0639\u0644\u0627\u0646\u0627\u062a \u0627\u0644\u0622\u0646");
        m.put("social.notifications.title", "\u0627\u0644\u0625\u0634\u0639\u0627\u0631\u0627\u062a");
        m.put("social.notifications.newBadge", "%d \u062c\u062f\u064a\u062f");
        m.put("social.notifications.signInPrompt", "\u0633\u062c\u0651\u0644 \u0627\u0644\u062f\u062e\u0648\u0644 \u0639\u0628\u0631 Maple Launcher \u0644\u0644\u062a\u0646\u0628\u064a\u0647\u0627\u062a");
        m.put("social.notifications.allCaughtUp", "\u0644\u0627 \u062a\u0648\u062c\u062f \u062a\u0646\u0628\u064a\u0647\u0627\u062a \u062c\u062f\u064a\u062f\u0629");
        m.put("social.notifications.nonePending", "\u0644\u0627 \u062a\u0648\u062c\u062f \u0637\u0644\u0628\u0627\u062a \u0635\u062f\u0627\u0642\u0629 \u0623\u0648 \u0631\u0633\u0627\u0626\u0644 \u063a\u064a\u0631 \u0645\u0642\u0631\u0648\u0621\u0629");
        m.put("social.notifications.more", "%d \u0623\u062e\u0631\u0649 \u0641\u064a \u0627\u0644\u0623\u0635\u062f\u0642\u0627\u0621");
        m.put("menu.nav.keybinds", "\u0627\u062e\u062a\u0635\u0627\u0631\u0627\u062a");
        m.put("menu.nav.themes", "\u0627\u0644\u0633\u0645\u0627\u062a");
        m.put("menu.reset.title", "\u062a\u0623\u0643\u064a\u062f \u0625\u0639\u0627\u062f\u0629 \u0627\u0644\u0636\u0628\u0637");
        m.put("menu.reset.body", "\u0647\u0644 \u062a\u0631\u064a\u062f \u0627\u0633\u062a\u0639\u0627\u062f\u0629 \u0627\u0644\u0625\u0639\u062f\u0627\u062f\u0627\u062a \u0627\u0644\u0627\u0641\u062a\u0631\u0627\u0636\u064a\u0629\u061f");
        m.put("menu.reset.confirm", "\u0625\u0639\u0627\u062f\u0629 \u0636\u0628\u0637");
        m.put("menu.reset.cancel", "\u0625\u0644\u063a\u0627\u0621");
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> buildPt() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("overview.heading", "VIS\u00c3O GERAL DO MAPLE CLIENT");
        m.put("overview.openMods", "Abrir mods");
        m.put("overview.friends", "Amigos");
        m.put("overview.wardrobe", "Guarda-roupa");
        m.put("overview.editHud", "Editar HUD");
        m.put("overview.appearance", "Apar\u00eancia");
        m.put("overview.minecraft", "Minecraft");
        m.put("overview.modules", "M\u00f3dulos");
        m.put("overview.modulesEnabled", "%d de %d ativos");
        m.put("overview.instance", "Esta inst\u00e2ncia");
        m.put("overview.playtime", "Tempo");
        m.put("overview.playtimeNote", "O tempo total entre inst\u00e2ncias \u00e9 salvo no Maple Launcher");
        m.put("overview.maple", "Maple");
        m.put("overview.connected", "Conectado");
        m.put("overview.social", "Social");
        m.put("overview.socialOnline", "%d online");
        m.put("overview.unreadDmSingular", "%d MD n\u00e3o lida");
        m.put("overview.unreadDmPlural", "%d MDs n\u00e3o lidas");
        m.put("overview.signInLauncher", "Entre com a Microsoft no Launcher");
        m.put("overview.connectLauncherSocial", "Conecte-se no Launcher para desbloquear Amigos e ins\u00edgnias");

        m.put("social.title", "MAPLE AMIGOS E CHAT");
        m.put("social.signInTitle", "Entre com a Microsoft no Maple Launcher");
        m.put("social.signInBody", "Conecte sua conta no Maple Launcher para ver amigos online, compartilhar status e enviar MDs 1 para 1.");
        m.put("social.tab.friends", "Amigos");
        m.put("social.tab.chats", "Chats");
        m.put("social.tab.requests", "Pedidos");
        m.put("social.tab.find", "Buscar");
        m.put("social.tab.blocked", "Bloqueados");
        m.put("social.tab.privacy", "Privacidade");
        m.put("social.status.online", "Online");
        m.put("social.status.away", "Ausente");
        m.put("social.status.idle", "Ocioso");
        m.put("social.status.dnd", "N\u00e3o perturbe");
        m.put("social.status.offline", "Offline");
        m.put("social.status.inMenu", "No menu");
        m.put("social.status.onlineDetail", "Online \u00b7 clique para alterar status");
        m.put("social.status.awayDetail", "Ausente \u00b7 clique para alterar status");
        m.put("social.searchPlayersPlaceholder", "Buscar jogador Maple (2+ car.)");
        m.put("social.filterListPlaceholder", "Filtrar amigos ou chats...");
        m.put("social.findBtn", "Buscar");
        m.put("social.syncTooltip", "Sincronizar estado social");
        m.put("social.notificationsTooltip", "Notifica\u00e7\u00f5es (%d)");
        m.put("social.emptyFriendsTitle", "Nenhum amigo no Maple ainda");
        m.put("social.emptyFriendsBody", "Use Buscar para adicionar jogadores verificados");
        m.put("social.emptyRequests", "Sem pedidos pendentes");
        m.put("social.emptyBlocked", "Nenhum jogador bloqueado");
        m.put("social.emptyChats", "Sem chats recentes");
        m.put("social.emptyChatsBody", "Escolha um amigo para iniciar um MD");
        m.put("social.pendingRequests", "Pedidos pendentes (%d)");
        m.put("social.onlineCount", "Online (%d)");
        m.put("social.offlineCount", "Offline (%d)");
        m.put("social.accept", "Aceitar");
        m.put("social.decline", "N\u00e3o");
        m.put("social.cancel", "Cancelar");
        m.put("social.add", "Add");
        m.put("social.block", "Bloquear");
        m.put("social.unblock", "Desbloq.");
        m.put("social.send", "Enviar");
        m.put("social.back", "Voltar");
        m.put("social.friendsLimitFree", "Amigos: %d / %d");
        m.put("social.friendsLimitUnlimited", "Amigos: %d \u00b7 Maple+ Ilimitado");
        m.put("social.nearLimitNote", "Perto do limite \u00b7 Maple+ libera ilimitados");
        m.put("social.limitReachedUpgrade", "Limite de amigos atingido (%d m\u00e1x.). Assine o Maple+ no site para ter amigos ilimitados.");
        m.put("social.privacy.friendRequests", "Pedidos de amizade");
        m.put("social.privacy.presence", "Visibilidade de presen\u00e7a");
        m.put("social.privacy.dm", "Mensagens diretas");
        m.put("announcements.title", "An\u00fancios");
        m.put("announcements.none", "Nenhum an\u00fancio no momento");
        m.put("social.notifications.title", "Notifica\u00e7\u00f5es");
        m.put("social.notifications.newBadge", "%d novas");
        m.put("social.notifications.signInPrompt", "Entre pelo Maple Launcher para ver alertas");
        m.put("social.notifications.allCaughtUp", "Tudo em dia");
        m.put("social.notifications.nonePending", "Sem pedidos pendentes ou MDs n\u00e3o lidas");
        m.put("social.notifications.more", "Mais %d em Amigos");
        m.put("menu.nav.keybinds", "Teclas");
        m.put("menu.nav.themes", "Temas");
        m.put("menu.reset.title", "Confirmar redefini\u00e7\u00e3o");
        m.put("menu.reset.body", "Restaurar as configura\u00e7\u00f5es padr\u00e3o? Suas outras op\u00e7\u00f5es permanecer\u00e3o intactas.");
        m.put("menu.reset.confirm", "Redefinir");
        m.put("menu.reset.cancel", "Cancelar");
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> buildFr() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("overview.heading", "APER\u00c7U DE MAPLE CLIENT");
        m.put("overview.openMods", "Ouvrir mods");
        m.put("overview.friends", "Amis");
        m.put("overview.wardrobe", "Garde-robe");
        m.put("overview.editHud", "Modifier HUD");
        m.put("overview.appearance", "Apparence");
        m.put("overview.minecraft", "Minecraft");
        m.put("overview.modules", "Modules");
        m.put("overview.modulesEnabled", "%d sur %d actifs");
        m.put("overview.instance", "Cette instance");
        m.put("overview.playtime", "Temps");
        m.put("overview.playtimeNote", "Le temps total entre instances est suivi dans Maple Launcher");
        m.put("overview.maple", "Maple");
        m.put("overview.connected", "Connect\u00e9");
        m.put("overview.social", "Social");
        m.put("overview.socialOnline", "%d en ligne");
        m.put("overview.unreadDmSingular", "%d MP non lu");
        m.put("overview.unreadDmPlural", "%d MP non lus");
        m.put("overview.signInLauncher", "Connectez-vous avec Microsoft dans le Launcher");
        m.put("overview.connectLauncherSocial", "Connectez-vous dans le Launcher pour d\u00e9bloquer Amis et badges");

        m.put("social.title", "MAPLE AMIS ET DISCUSSION");
        m.put("social.signInTitle", "Connectez-vous avec Microsoft dans Maple Launcher");
        m.put("social.signInBody", "Liez votre compte dans Maple Launcher pour voir vos amis en ligne, partager votre statut et envoyer des MP 1-a-1.");
        m.put("social.tab.friends", "Amis");
        m.put("social.tab.chats", "Chats");
        m.put("social.tab.requests", "Demandes");
        m.put("social.tab.find", "Trouver");
        m.put("social.tab.blocked", "Bloqu\u00e9s");
        m.put("social.tab.privacy", "Vie priv\u00e9e");
        m.put("social.status.online", "En ligne");
        m.put("social.status.away", "Absent");
        m.put("social.status.idle", "Inactif");
        m.put("social.status.dnd", "Ne pas d\u00e9ranger");
        m.put("social.status.offline", "Hors ligne");
        m.put("social.status.inMenu", "Dans le menu");
        m.put("social.status.onlineDetail", "En ligne \u00b7 cliquer pour changer");
        m.put("social.status.awayDetail", "Absent \u00b7 cliquer pour changer");
        m.put("social.searchPlayersPlaceholder", "Trouver un joueur Maple (2+ car.)");
        m.put("social.filterListPlaceholder", "Filtrer amis ou discussions...");
        m.put("social.findBtn", "Chercher");
        m.put("social.syncTooltip", "Synchroniser l'\u00e9tat social");
        m.put("social.notificationsTooltip", "Notifications (%d)");
        m.put("social.emptyFriendsTitle", "Aucun ami Maple pour l'instant");
        m.put("social.emptyFriendsBody", "Utilisez Trouver pour ajouter des joueurs v\u00e9rifi\u00e9s");
        m.put("social.emptyRequests", "Aucune demande en attente");
        m.put("social.emptyBlocked", "Aucun joueur bloqu\u00e9");
        m.put("social.emptyChats", "Aucune discussion r\u00e9cente");
        m.put("social.emptyChatsBody", "Choisissez un ami pour lancer un MP");
        m.put("social.pendingRequests", "Demandes en attente (%d)");
        m.put("social.onlineCount", "En ligne (%d)");
        m.put("social.offlineCount", "Hors ligne (%d)");
        m.put("social.accept", "Accepter");
        m.put("social.decline", "Non");
        m.put("social.cancel", "Annuler");
        m.put("social.add", "Ajouter");
        m.put("social.block", "Bloquer");
        m.put("social.unblock", "D\u00e9bloq.");
        m.put("social.send", "Envoyer");
        m.put("social.back", "Retour");
        m.put("social.friendsLimitFree", "Amis : %d / %d");
        m.put("social.friendsLimitUnlimited", "Amis : %d \u00b7 Maple+ Illimit\u00e9");
        m.put("social.nearLimitNote", "Limite proche \u00b7 Maple+ d\u00e9bloque l'illimit\u00e9");
        m.put("social.limitReachedUpgrade", "Limite d'amis atteinte (%d max). Passez \u00e0 Maple+ sur le site pour des amis illimit\u00e9s.");
        m.put("social.privacy.friendRequests", "Demandes d'ami");
        m.put("social.privacy.presence", "Visibilit\u00e9 du statut");
        m.put("social.privacy.dm", "Messages priv\u00e9s");
        m.put("announcements.title", "Annonces");
        m.put("announcements.none", "Aucune annonce pour le moment");
        m.put("social.notifications.title", "Notifications");
        m.put("social.notifications.newBadge", "%d nouv.");
        m.put("social.notifications.signInPrompt", "Connectez-vous via Maple Launcher pour les alertes");
        m.put("social.notifications.allCaughtUp", "Tout est \u00e0 jour");
        m.put("social.notifications.nonePending", "Aucune demande en attente ni MP non lu");
        m.put("social.notifications.more", "%d de plus dans Amis");
        m.put("menu.nav.keybinds", "Raccourcis");
        m.put("menu.nav.themes", "Th\u00e8mes");
        m.put("menu.reset.title", "Confirmer la r\u00e9initialisation");
        m.put("menu.reset.body", "R\u00e9tablir les param\u00e8tres par d\u00e9faut ? Vos autres r\u00e9glages resteront intacts.");
        m.put("menu.reset.confirm", "R\u00e9initialiser");
        m.put("menu.reset.cancel", "Annuler");
        return Collections.unmodifiableMap(m);
    }
}
