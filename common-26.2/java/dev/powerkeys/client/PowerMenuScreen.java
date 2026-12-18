package dev.powerkeys.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

/** Click-to-use list of every power, plus pickers for the projectile and the guardian type. */
public class PowerMenuScreen extends Screen {
    public PowerMenuScreen() {
        super(Component.translatable("screen.powerkeys.title"));
    }

    @Override
    protected void init() {
        String[] actions = ClientKeys.MENU_ACTIONS;
        int cols = 4, bw = 100, bh = 20, gap = 4;
        int left = width / 2 - (cols * bw + (cols - 1) * gap) / 2;
        int top = 28;
        for (int i = 0; i < actions.length; i++) {
            String a = actions[i];
            addRenderableWidget(Button.builder(Component.translatable("key.powerkeys." + a), b -> ClientKeys.run(a))
                    .bounds(left + (i % cols) * (bw + gap), top + (i / cols) * (bh + gap), bw, bh).build());
        }
        int y = top + ((actions.length + cols - 1) / cols) * (bh + gap) + 6;
        picker(y, Component.translatable("screen.powerkeys.fire", ClientKeys.entityName(ClientKeys.selectedProjectile())),
                () -> ClientKeys.run("fire"), d -> ClientKeys.cycleProjectile(d));
        picker(y + 24, Component.translatable("screen.powerkeys.summon", ClientKeys.entityName(ClientKeys.selectedGuardian())),
                () -> ClientKeys.run("summon_guardian"), d -> ClientKeys.cycleGuardian(d));
        int fy = y + 54;
        addRenderableWidget(Button.builder(Component.translatable("screen.powerkeys.controls"),
                b -> minecraft.gui.setScreen(new KeyBindsScreen(this, minecraft.options))).bounds(width / 2 - 154, fy, 150, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(width / 2 + 4, fy, 150, 20).build());
    }

    private void picker(int y, Component label, Runnable use, java.util.function.IntConsumer cycle) {
        addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            cycle.accept(-1);
            rebuildWidgets();
        }).bounds(width / 2 - 154, y, 20, 20).build());
        addRenderableWidget(Button.builder(label, b -> use.run()).bounds(width / 2 - 130, y, 260, 20).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            cycle.accept(1);
            rebuildWidgets();
        }).bounds(width / 2 + 134, y, 20, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        g.centeredText(font, title, width / 2, 10, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
