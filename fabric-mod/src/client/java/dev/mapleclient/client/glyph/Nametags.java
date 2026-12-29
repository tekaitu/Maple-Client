package dev.mapleclient.client.glyph;

import dev.mapleclient.client.mod.ClientModContext;
import dev.mapleclient.client.mod.PvpHooks;
import dev.mapleclient.core.identity.NameMarks;
import dev.mapleclient.core.player.ServerNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Nametags on servers that draw their own ({@link ServerNames}): tells Core about the players and floating texts of the world, and puts
 * Maple's marks on the texts that belong to Maple players. Render thread only.
 */
public final class Nametags {
    private static final int EVERY_TICKS = 4;
    private static final double RANGE = 64;
    private static final ServerNames NAMES = new ServerNames();

    /** A server's text with a mark on it, put together again only when the text or the size of the mark changes. */
    private record Marked(Display.TextDisplay.CachedInfo text, Component mark, Display.TextDisplay.CachedInfo result) { }
    private static final Map<Integer, Marked> MARKED = new HashMap<>();

    private static int ticks;
    /** The scale of the world's projection: 1 / tan(half the field of view), zoom included. */
    private static float projection = 1.43f;

    private Nametags() { }

    public static void projection(float scale) { projection = scale; }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            NAMES.clear();
            MARKED.clear();
            return;
        }
        if (++ticks % EVERY_TICKS != 0) return;
        NAMES.begin();
        LocalPlayer self = mc.player;
        boolean marks = PvpHooks.NAMETAG.marksServerNames(ClientModContext.INSTANCE.config());
        boolean any = false;
        for (AbstractClientPlayer player : mc.level.players()) {
            if (player == self ? mc.options.getCameraType().isFirstPerson() : !marks || player.distanceToSqr(self) > RANGE * RANGE || !MapleGlyph.isMarked(player.getUUID())) continue;
            NAMES.player(player.getUUID(), player.getId(), player.getGameProfile().name(), player.getX(), player.getY(), player.getZ(),
                Math.hypot(player.getX() - player.xo, player.getZ() - player.zo));
            any = true;
        }
        if (!any) {
            MARKED.clear();
            return;
        }
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Display.TextDisplay text) {
                if (!NAMES.near(text.getX(), text.getY(), text.getZ())) continue;
                Display.TextDisplay.TextRenderState state = text.textRenderState();
                if (state != null) NAMES.text(text.getId(), state.text().getString(), text.getX(), text.getY(), text.getZ(), top(text, state));
            } else if (entity instanceof ArmorStand stand && stand.isCustomNameVisible() && stand.getCustomName() != null
                && NAMES.near(stand.getX(), stand.getY(), stand.getZ()))
                NAMES.text(stand.getId(), stand.getCustomName().getString(), stand.getX(), stand.getY(), stand.getZ(), stand.getY() + stand.getBbHeight() + 0.5);
        }
        MARKED.keySet().removeIf(id -> NAMES.owner(id) == null);
    }

    /** Whether your own nametag is shown in third person: as others see it, and never beside one that the server draws. */
    public static boolean showsOwn(LocalPlayer player) {
        PlayerTeam team = player.getTeam();
        boolean hidden = player.isInvisible() || player.isVehicle() || team != null && team.getNameTagVisibility() == Team.Visibility.NEVER;
        return PvpHooks.NAMETAG.showOwn(ClientModContext.INSTANCE.config(), hidden, NAMES.named(player.getId()));
    }

    /** The upper edge of a floating text. */
    private static double top(Display.TextDisplay text, Display.TextDisplay.TextRenderState state) {
        Display.RenderState display = text.renderState();
        if (display == null) return text.getY();
        var form = display.transformation().get(1);
        int lines = Math.max(1, state.text().getString().split("\n", -1).length);
        return text.getY() + form.getTranslation().y() + lines * 0.25 * form.getScale().y();
    }

    /** Where your own nametag is drawn: above the server's when both are shown. */
    public static Vec3 place(Vec3 vanilla, Entity player) {
        if (vanilla == null || player != Minecraft.getInstance().player) return vanilla;
        double lift = NAMES.lift(player.getId(), vanilla.y + 0.25);
        return lift == 0 ? vanilla : vanilla.add(0, lift, 0);
    }

    /** The name above an entity, with the mark of the Maple player it belongs to. */
    public static Component decorate(Component name, Entity entity) {
        if (name == null) return null;
        if (entity instanceof net.minecraft.world.entity.player.Player) return MapleGlyph.decorate(name, entity.getUUID(), pixels(entity));
        UUID owner = entity instanceof ArmorStand ? owner(entity) : null;
        return owner == null ? name : MapleGlyph.decorate(name, owner, pixels(entity));
    }

    /** The lines of a floating text, with the mark of the Maple player they belong to before the line with the name. */
    public static Display.TextDisplay.CachedInfo decorate(Display.TextDisplay.CachedInfo text, Entity entity) {
        UUID owner = text == null ? null : owner(entity);
        if (owner == null || !MapleGlyph.isMarked(owner)) return text;
        Component mark = MapleGlyph.mark(owner, pixels(entity));
        Marked known = MARKED.get(entity.getId());
        if (known == null || known.text != text || known.mark != mark) MARKED.put(entity.getId(), known = new Marked(text, mark, mark(text, mark, name(owner))));
        return known.result;
    }

    private static UUID owner(Entity entity) {
        UUID owner = NAMES.owner(entity.getId());
        return owner == null || !PvpHooks.NAMETAG.marksServerNames(ClientModContext.INSTANCE.config()) ? null : owner;
    }

    private static String name(UUID player) {
        var level = Minecraft.getInstance().level;
        var found = level == null ? null : level.getPlayerByUUID(player);
        return found == null ? "" : found.getGameProfile().name();
    }

    private static Display.TextDisplay.CachedInfo mark(Display.TextDisplay.CachedInfo text, Component mark, String name) {
        int width = Minecraft.getInstance().font.width(mark), widest = text.width();
        List<Display.TextDisplay.CachedLine> lines = new ArrayList<>(text.lines());
        for (int i = 0; i < lines.size(); i++) {
            Display.TextDisplay.CachedLine line = lines.get(i);
            StringBuilder plain = new StringBuilder();
            line.contents().accept((at, style, character) -> { plain.appendCodePoint(character); return true; });
            if (!ServerNames.names(plain.toString(), name)) continue;
            Display.TextDisplay.CachedLine marked = new Display.TextDisplay.CachedLine(FormattedCharSequence.composite(mark.getVisualOrderText(), line.contents()), line.width() + width);
            lines.set(i, marked);
            return new Display.TextDisplay.CachedInfo(lines, Math.max(widest, marked.width()));
        }
        return text;
    }

    /** How high a mark on this entity's nametag is on the screen: text there is 1/40 of a block per unit. */
    private static float pixels(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        double distance = Math.max(0.5, mc.gameRenderer.getMainCamera().position().distanceTo(entity.position()));
        return (float) (NameMarks.UNITS * 0.025 * projection * mc.getWindow().getHeight() / 2 / distance);
    }
}
