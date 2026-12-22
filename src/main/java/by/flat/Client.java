package by.flat;

import net.minecraft.client.Minecraft;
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

    static void handle(CompoundTag t) {
        switch (t.getString("type")) {
            case "hud" -> hud = t;
            case "menu" -> Minecraft.getInstance().setScreen(new Menu(t));
            case "credits" -> Minecraft.getInstance().setScreen(new Credits(t.getString("name")));
            default -> {}
        }
    }

    static void layers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(ResourceLocation.fromNamespaceAndPath("minskflat", "hud"), (g, delta) -> {
            var mc = Minecraft.getInstance();
            if (hud == null || mc.options.hideGui) return;
            int x = 6, y = g.guiHeight() - 62;
            g.drawString(mc.font, hud.getInt("money") + " руб. | еда " + Math.min(3, hud.getInt("meals")) + "/3", x, y, 0xFFFFFF);
            bar(g, x, y + 12, "Жажда", hud.getInt("thirst"), 0xFF3AA0FF);
            bar(g, x, y + 24, "Усталость", hud.getInt("fatigue"), 0xFFFF9A2E);
        });
    }

    static void bar(GuiGraphics g, int x, int y, String name, int value, int color) {
        g.drawString(Minecraft.getInstance().font, name, x, y, 0xFFFFFF);
        g.fill(x + 56, y + 1, x + 106, y + 8, 0xAA000000);
        g.fill(x + 56, y + 1, x + 56 + value / 2, y + 8, color);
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
