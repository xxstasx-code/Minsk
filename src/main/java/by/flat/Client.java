package by.flat;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public class Client {
    static CompoundTag hud;
    static String note = "";
    static long noteUntil;

    static void handle(CompoundTag t) {
        switch (t.getString("type")) {
            case "hud" -> hud = t;
            case "menu" -> {
                String title = t.getString("title");
                boolean block = title.equals("Кухонная плита") || title.equals("Агентство недвижимости");
                Minecraft.getInstance().setScreen(block ? new Menu(t) : new Phone(t));
            }
            case "note" -> { note = t.getString("text"); noteUntil = System.currentTimeMillis() + 3000; }
            case "credits" -> Minecraft.getInstance().setScreen(new Credits(t.getString("name")));
            default -> {}
        }
    }

    static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(ResourceLocation.fromNamespaceAndPath("minskflat", "hud"), (g, delta) -> {
            var mc = Minecraft.getInstance();
            if (hud == null || mc.options.hideGui || mc.gameMode == null) return;
            // левый верхний угол: деньги, приёмы пищи и энергия
            g.drawString(mc.font, hud.getInt("money") + " руб. | еда " + Math.min(3, hud.getInt("meals")) + "/3", 6, 6, 0xFFFFFF);
            int energy = 100 - hud.getInt("fatigue");
            for (int i = 0; i < 10; i++) icon(g, "bolt", energy - i * 10, 6 + i * 8, 18);
            // капли жажды над голодом, убывают слева направо, как еда
            if (!mc.gameMode.canHurtPlayer()) return;
            int right = g.guiWidth() / 2 + 91, y = g.guiHeight() - mc.gui.rightHeight;
            for (int i = 0; i < 10; i++) icon(g, "drop", hud.getInt("thirst") - i * 10, right - i * 8 - 9, y);
            mc.gui.rightHeight += 10;
        });
    }

    /** value: 8 и больше - полный значок, от 1 - половина, иначе пустой. */
    private static void icon(GuiGraphics g, String name, int value, int x, int y) {
        String state = value >= 8 ? "full" : value > 0 ? "half" : "empty";
        g.blit(RenderType::guiTextured, ResourceLocation.fromNamespaceAndPath("minskflat",
                "textures/gui/" + name + "_" + state + ".png"), x, y, 0, 0, 9, 9, 9, 9);
    }

    static class Menu extends Screen {
        private final CompoundTag t;
        Menu(CompoundTag t) { super(Component.literal(t.getString("title"))); this.t = t; }

        @Override
        protected void init() {
            ListTag b = t.getList("buttons", Tag.TAG_COMPOUND);
            int cols = b.size() > 7 ? 2 : 1, w = cols == 2 ? 150 : 220;
            int top = 40 + t.getList("lines", Tag.TAG_STRING).size() * 11;
            for (int i = 0; i < b.size(); i++) {
                CompoundTag o = b.getCompound(i);
                String action = o.getString("a");
                addRenderableWidget(Button.builder(Component.literal(o.getString("l")), btn -> {
                    onClose();
                    PacketDistributor.sendToServer(new MinskFlat.Click(action));
                }).bounds(width / 2 - w * cols / 2 + (i % cols) * w, top + (i / cols) * 21, w - 2, 20).build());
            }
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float pt) {
            super.render(g, mx, my, pt);
            g.drawCenteredString(font, title, width / 2, 16, 0xFFD54A);
            ListTag l = t.getList("lines", Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) g.drawCenteredString(font, l.getString(i), width / 2, 32 + i * 11, 0xFFFFFF);
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }

    /** Смартфон: строка состояния, приложения, прокрутка, кнопки «назад» и «домой». */
    static class Phone extends Screen {
        private static String lastTitle = "";
        private static int scroll;
        private final CompoundTag t;
        private final boolean home;
        private final List<String[]> rows = new ArrayList<>();
        private String back = "app:phone";
        private int x, y, h, listTop, listBottom, maxScroll;
        private static final int W = 176;

        Phone(CompoundTag t) {
            super(Component.literal(t.getString("title")));
            this.t = t;
            home = t.getString("title").equals("Телефон");
            if (!t.getString("title").equals(lastTitle)) scroll = 0;
            lastTitle = t.getString("title");
            ListTag b = t.getList("buttons", Tag.TAG_COMPOUND);
            for (int i = 0; i < b.size(); i++) {
                CompoundTag o = b.getCompound(i);
                if (o.getString("l").startsWith("‹")) back = o.getString("a");
                else rows.add(new String[]{o.getString("l"), o.getString("a")});
            }
        }

        @Override
        protected void init() {
            h = Math.min(height - 8, 290);
            x = width / 2 - W / 2;
            y = (height - h) / 2;
        }

        private static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
            g.fill(x + 3, y, x + w - 3, y + h, color);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
            g.fill(x, y + 3, x + w, y + h - 3, color);
        }

        private boolean in(double mx, double my, int bx, int by, int bw, int bh) {
            return mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float pt) {
            super.render(g, mx, my, pt);
            round(g, x - 5, y - 2, W + 10, h + 4, 0xFF5A5D66);
            round(g, x - 4, y - 1, W + 8, h + 2, 0xFF0B0B0D);
            g.fill(x, y + 4, x + W, y + h - 4, home ? 0xFF1B2A52 : 0xFFF2F2F7);
            if (home) g.fillGradient(x, y + 4, x + W, y + h - 4, 0xFF243B7A, 0xFF6A2F6E);

            // строка состояния и вырез камеры
            int ink = home ? 0xFFFFFFFF : 0xFF111111;
            g.drawString(font, t.getString("time"), x + 8, y + 8, ink, false);
            round(g, x + W / 2 - 22, y + 5, 44, 11, 0xFF000000);
            for (int i = 0; i < 4; i++) g.fill(x + W - 42 + i * 4, y + 15 - i * 2, x + W - 39 + i * 4, y + 16, ink);
            g.fill(x + W - 22, y + 9, x + W - 8, y + 16, ink);
            g.fill(x + W - 8, y + 11, x + W - 6, y + 14, ink);

            ListTag lines = t.getList("lines", Tag.TAG_STRING);
            listBottom = y + h - 24;
            if (home) renderHome(g, mx, my, lines);
            else renderApp(g, mx, my, lines);

            // панель навигации
            g.drawCenteredString(font, "‹", x + W / 4, y + h - 17, ink);
            round(g, x + W / 2 - 22, y + h - 13, 44, 3, ink);
            g.drawCenteredString(font, "✕", x + W * 3 / 4, y + h - 17, ink);

            if (System.currentTimeMillis() < noteUntil) {
                var text = font.split(Component.literal(note.replaceAll("§.", "")), W - 22);
                round(g, x + 5, y + 20, W - 10, 8 + text.size() * 10, 0xF0303036);
                for (int i = 0; i < text.size(); i++) g.drawString(font, text.get(i), x + 11, y + 25 + i * 10, 0xFFFFFF, false);
            }
        }

        private void renderHome(GuiGraphics g, int mx, int my, ListTag lines) {
            g.pose().pushPose();
            g.pose().translate(x + W / 2f, y + 24, 0);
            g.pose().scale(3, 3, 1);
            g.drawCenteredString(font, t.getString("time"), 0, 0, 0xFFFFFF);
            g.pose().popPose();
            g.drawCenteredString(font, "Минск, день " + t.getLong("day"), x + W / 2, y + 52, 0xFFDDDDEE);
            if (lines.size() > 0) g.drawCenteredString(font, lines.getString(0), x + W / 2, y + 64, 0xFFFFE08A);
            for (int i = 0; i < rows.size(); i++) {
                int ix = iconX(i), iy = iconY(i);
                String app = rows.get(i)[1].substring(4);
                if (in(mx, my, ix - 2, iy - 2, 36, 36)) round(g, ix - 2, iy - 2, 36, 36, 0x66FFFFFF);
                g.blit(RenderType::guiTextured, ResourceLocation.fromNamespaceAndPath("minskflat", "textures/gui/app_" + app + ".png"),
                        ix, iy, 0, 0, 32, 32, 32, 32);
                String name = new String[]{"Банк", "Еда", "Работа", "Карты", "Такси", "ЖКХ", "Казино"}[i % 7];
                g.drawCenteredString(font, name, ix + 16, iy + 36, 0xFFFFFF);
            }
        }

        private int iconX(int i) { return x + 9 + (i % 4) * 42; }
        private int iconY(int i) { return y + 82 + (i / 4) * 52; }

        private void renderApp(GuiGraphics g, int mx, int my, ListTag lines) {
            g.drawString(font, title.copy().withStyle(ChatFormatting.BOLD), x + 10, y + 24, 0xFF111111, false);
            listTop = y + 37;
            g.enableScissor(x, listTop, x + W, listBottom);
            int cy = listTop + 2 - scroll;
            for (int i = 0; i < lines.size(); i++) {
                var parts = font.split(Component.literal(lines.getString(i)), W - 24);
                round(g, x + 6, cy, W - 12, parts.size() * 10 + 7, 0xFFFFFFFF);
                for (int k = 0; k < parts.size(); k++) g.drawString(font, parts.get(k), x + 12, cy + 4 + k * 10, 0xFF333333, false);
                cy += parts.size() * 10 + 10;
            }
            for (String[] row : rows) {
                boolean over = in(mx, my, x + 6, cy, W - 12, 27) && my >= listTop && my < listBottom;
                round(g, x + 6, cy, W - 12, 27, over ? 0xFFD6E8FF : 0xFFFFFFFF);
                int tx = x + 12;
                if (row[1].startsWith("buy:")) {
                    g.renderItem(new ItemStack(Game.item(row[1].substring(4))), tx, cy + 5);
                    tx += 21;
                }
                String[] text = row[0].split(" — ", 2);
                g.drawString(font, font.plainSubstrByWidth(text[0], x + W - 18 - tx), tx, cy + (text.length > 1 ? 4 : 10), 0xFF0A66D0, false);
                if (text.length > 1) g.drawString(font, text[1], tx, cy + 15, 0xFF777777, false);
                g.drawString(font, "›", x + W - 14, cy + 10, 0xFF999999, false);
                cy += 30;
            }
            g.disableScissor();
            maxScroll = Math.max(0, cy + scroll - listBottom);
            scroll = Math.min(scroll, maxScroll);
        }

        private void send(String action) { PacketDistributor.sendToServer(new MinskFlat.Click(action)); }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (button != 0) return false;
            if (my >= y + h - 22 && my < y + h) {
                if (in(mx, my, x, y + h - 22, W / 3, 22)) { if (home) onClose(); else send(back); }
                else if (in(mx, my, x + W / 3, y + h - 22, W / 3, 22)) send("app:phone");
                else if (in(mx, my, x + W * 2 / 3, y + h - 22, W / 3, 22)) onClose();
                return true;
            }
            if (home) {
                for (int i = 0; i < rows.size(); i++)
                    if (in(mx, my, iconX(i) - 2, iconY(i) - 2, 36, 46)) { send(rows.get(i)[1]); return true; }
                return false;
            }
            if (my < listTop || my >= listBottom) return false;
            int cy = listTop + 2 - scroll;
            ListTag lines = t.getList("lines", Tag.TAG_STRING);
            for (int i = 0; i < lines.size(); i++) cy += font.split(Component.literal(lines.getString(i)), W - 24).size() * 10 + 10;
            for (String[] row : rows) {
                if (in(mx, my, x + 6, cy, W - 12, 27)) {
                    if (row[1].startsWith("taxi:")) onClose();
                    send(row[1]);
                    return true;
                }
                cy += 30;
            }
            return false;
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double dx, double dy) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (dy * 20)));
            return true;
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }

    static class Credits extends Screen {
        private final String[] text;
        private final long start = System.currentTimeMillis();

        Credits(String player) {
            super(Component.literal("Титры"));
            text = new String[]{"КВАРТИРА В МИНСКЕ", "", "Вы сделали невозможное", "", "В главной роли", player, "",
                    "Курьер, повар и кассир", player, "", "Банк", "тот самый, с 15,3% в день", "",
                    "Квитанции ЖКХ", "приходили исправно", "", "Ни один драник не пострадал зря", "", "КОНЕЦ"};
        }

        @Override
        public void render(GuiGraphics g, int mx, int my, float pt) {
            g.fill(0, 0, width, height, 0xFF000000);
            int y = height - (int) ((System.currentTimeMillis() - start) / 40);
            for (int i = 0; i < text.length; i++) g.drawCenteredString(font, text[i], width / 2, y + i * 16, 0xFFFFFF);
            if (y + text.length * 16 < 0) onClose();
        }
    }
}
