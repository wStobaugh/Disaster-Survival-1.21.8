package disastersimulator.client.ui;

import disastersimulator.net.Net;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class CardSelectionOverlay {
    private static final MinecraftClient MC = MinecraftClient.getInstance();

    public static final class ClientCard {
        public final String id, name, description;
        public final Identifier texture;
        public ClientCard(String id, String name, String description, Identifier texture) {
            this.id = id; this.name = name; this.description = description; this.texture = texture;
        }
    }

    private static final List<ClientCard> CURRENT = new ArrayList<>(3);
    private static boolean VISIBLE = false;

    // Keys: G, H, J (replaces 1/2/3)
    private static KeyBinding KEY_H, KEY_J, KEY_K;

    public static void initClient() {
        // --- initClient(): register H/J/K ---
        KEY_H = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.disastersimulator.pick_h", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, "key.categories.multiplayer"));
        KEY_J = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.disastersimulator.pick_j", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "key.categories.multiplayer"));
        KEY_K = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.disastersimulator.pick_k", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.multiplayer"));


        HudRenderCallback.EVENT.register(CardSelectionOverlay::renderHud);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // --- END_CLIENT_TICK: listen for H/J/K ---
            if (!VISIBLE) return;
            if (MC.currentScreen != null) return;

            if (KEY_H.wasPressed()) sendPick(0);   // left
            if (KEY_J.wasPressed()) sendPick(1);   // middle
            if (KEY_K.wasPressed()) sendPick(2);   // right

        });

        ClientPlayNetworking.registerGlobalReceiver(Net.OpenCardsS2CPayload.ID, (payload, context) -> {
            var list = new ArrayList<ClientCard>(payload.cards().size());
            for (var cw : payload.cards()) list.add(new ClientCard(cw.id(), cw.name(), cw.description(), cw.texture()));
            context.client().execute(() -> {
                CURRENT.clear();
                CURRENT.addAll(list);
                VISIBLE = true;
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Net.AnnounceS2CPayload.ID,
                (payload, context) -> context.client().execute(() -> showTitle(payload.title(), payload.subtitle())));
    }

    private static void sendPick(int idx) {
        if (idx < 0 || idx >= CURRENT.size()) return;
        ClientPlayNetworking.send(new Net.PickCardC2SPayload(CURRENT.get(idx).id));
        VISIBLE = false;
        CURRENT.clear();
    }

    // simple top-of-screen title/subtitle for ~4s
    private static int titleTicks = 0;
    private static String title = "";
    private static String subtitle = "";
    private static void showTitle(String t, String s) { title = t; subtitle = s; titleTicks = 80; }

    // NOTE: second param is RenderTickCounter on 1.21.8
    private static void renderHud(DrawContext ctx, RenderTickCounter tickCounter) {
        int sw = ctx.getScaledWindowWidth();
        int sh = ctx.getScaledWindowHeight();

        // announcement overlay
        if (titleTicks > 0) {
            titleTicks--;
            var ts = MC.textRenderer;
            int y = 8;
            var titleTxt = Text.literal(title).styled(st -> st.withBold(true));
            int tw = ts.getWidth(titleTxt);
            ctx.drawText(ts, titleTxt, (sw - tw) / 2, y, 0xFFFFFFFF, true);

            if (!subtitle.isEmpty()) {
                var sub = Text.literal(subtitle);
                int swid = ts.getWidth(sub);
                ctx.drawText(ts, sub, (sw - swid) / 2, y + 12, 0xFFEEEEEE, false);
            }
        }

        if (!VISIBLE || CURRENT.isEmpty()) return;

        // --- Horizontal row of compact cards ---
        int n = CURRENT.size();
        int gap = 6;
        int sideMargin = 16;

        // keep them compact
        int maxPerCard = (sw - sideMargin * 2 - (n - 1) * gap) / n;
        int cardW = Math.max(170, Math.min(220, maxPerCard));
        int cardH = 86;

        int totalW = n * cardW + (n - 1) * gap;
        int xStart = (sw - totalW) / 2;
        int y = Math.max(40, (int)(sh * 0.16)); // sit under boss bars

        var tr = MC.textRenderer;

        for (int i = 0; i < n; i++) {
            var c = CURRENT.get(i);
            int cx = xStart + i * (cardW + gap);
            int cy = y;

            // panel background
            ctx.fill(cx - 2, cy - 2, cx + cardW + 2, cy + cardH + 2, 0xAA000000);
            ctx.fill(cx,     cy,     cx + cardW,     cy + cardH,     0xCC1F1F1F);

            int centerX = cx + cardW / 2;

            // --- Icon (centered) ---
            // If your source PNGs are 256×160 you can change srcW/srcH accordingly.
            int imgW = 72, imgH = 54;    // Display size
            int imgX = centerX - imgW / 2;
            int imgY = cy + 6;
            ctx.drawTexture(
                    RenderPipelines.GUI_TEXTURED,
                    c.texture,
                    imgX, imgY,
                    0f, 0f,
                    imgW, imgH,          // region (full image)
                    imgW, imgH           // texture size (matches region for these icons)
            );

            // --- Title (wrapped to 2 lines, centered, with ellipsis if needed) ---
            int textMaxW = cardW - 16;             // side padding
            int ty = imgY + imgH + 4;

            var titleTxt = Text.literal(c.name).styled(st -> st.withBold(true));
            java.util.List<OrderedText> lines = tr.wrapLines(titleTxt, textMaxW);
            int maxLines = 2;

            if (lines.size() <= maxLines) {
                for (int k = 0; k < lines.size(); k++) {
                    OrderedText line = lines.get(k);
                    int lw = tr.getWidth(line);
                    ctx.drawText(tr, line, centerX - lw / 2, ty, 0xFFFFFFFF, true);
                    ty += 10;
                }
            } else {
                // line 1
                OrderedText l1 = lines.get(0);
                int w1 = tr.getWidth(l1);
                ctx.drawText(tr, l1, centerX - w1 / 2, ty, 0xFFFFFFFF, true);
                ty += 10;

                // line 2 (trim to make room for …)
                int ellW = tr.getWidth("…");
                String base = lines.get(1).toString();
                OrderedText trimmed = (OrderedText) tr.trimToWidth(StringVisitable.plain(base), textMaxW - ellW);
                int tW = tr.getWidth(trimmed);
                int lx = centerX - (tW + ellW) / 2;
                ctx.drawText(tr, trimmed, lx, ty, 0xFFFFFFFF, true);
                ctx.drawText(tr, Text.literal("…"), lx + tW, ty, 0xFFFFFFFF, true);
                ty += 10;
            }

            // --- Hint (centered) ---
            String hint = switch (i) { case 0 -> "[Press H]"; case 1 -> "[Press J]"; default -> "[Press K]"; };
            int hw = tr.getWidth(hint);
            ctx.drawText(tr, Text.literal(hint), centerX - hw / 2, ty, 0xFFAAAAAA, false);

            // Top-right badge (letter)
            String badge = switch (i) { case 0 -> "H"; case 1 -> "J"; default -> "K"; };
            var big = Text.literal(badge).styled(s -> s.withBold(true));
            ctx.drawText(tr, big, cx + cardW - tr.getWidth(big) - 6, cy + 6, 0xFFFFFFFF, true);
        }
    }
}
