package dev.powerkeys.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

/** Click-to-use list of every power, plus pickers for the projectile and the guardian type. */
public class PowerMenuScreen extends Screen {
    private static int page;
    private Component pageLabel;

    public PowerMenuScreen() {
        super(Component.translatable("screen.powerkeys.title"));
    }

    @Override
    protected void init() {
        String[] actions = ClientKeys.MENU_ACTIONS;
        int cols = 5, bw = 88, bh = 20, gap = 4;
        int left = width / 2 - (cols * bw + (cols - 1) * gap) / 2;
        int top = 28;
        // the power grid gets whatever height the fixed rows below leave, split into pages
        int reserved = 6 + (GuardianPresets.all().isEmpty() ? 0 : 26) + (CompanionPresets.all().isEmpty() ? 0 : 26) + 50 + 30 + 24;
        int rows = Math.max(2, Math.min((actions.length + cols - 1) / cols, (height - top - reserved) / (bh + gap)));
        int perPage = rows * cols, pages = (actions.length + perPage - 1) / perPage;
        page = Math.floorMod(page, pages);
        int first = page * perPage;
        for (int i = 0; i < Math.min(perPage, actions.length - first); i++) {
            String a = actions[first + i];
            addRenderableWidget(Button.builder(Component.translatable("menu.powerkeys." + a), b -> ClientKeys.run(a))
                    .bounds(left + (i % cols) * (bw + gap), top + (i / cols) * (bh + gap), bw, bh).build());
        }
        pageLabel = pages > 1 ? Component.translatable("screen.powerkeys.page", page + 1, pages) : null;
        if (pages > 1) {
            int right = left + cols * bw + (cols - 1) * gap;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; rebuildWidgets(); }).bounds(left, 4, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; rebuildWidgets(); }).bounds(right - 20, 4, 20, 20).build());
        }
        int y = top + rows * (bh + gap) + 6;
        var guardianPresets = GuardianPresets.all();
        if (!guardianPresets.isEmpty()) {
            for (int i = 0; i < guardianPresets.size(); i++) {
                final int slot = i;
                addRenderableWidget(Button.builder(Component.literal(guardianPresets.get(i).name()), b -> ClientKeys.summonGuardianPreset(slot))
                        .bounds(width / 2 - 154 + i * 78, y, 74, 20).build());
            }
            y += 26;
        }
        var presets = CompanionPresets.all();
        if (!presets.isEmpty()) {
            for (int i = 0; i < presets.size(); i++) {
                final int slot = i;
                addRenderableWidget(Button.builder(Component.literal(presets.get(i).name()), b -> ClientKeys.invokePreset(slot))
                        .bounds(width / 2 - 154 + i * 78, y, 74, 20).build());
            }
            y += 26;
        }
        var mount = MountPresets.selected();
        Component mountLabel = Component.translatable("screen.powerkeys.mount.selected",
                mount == null ? Component.translatable("screen.powerkeys.mount.none") : Component.literal(mount.name()));
        picker(y, mountLabel, () -> ClientKeys.run("mount_call"), d -> MountPresets.cycle(d));
        String[] mountActions = {"mount_create", "mount_set_home", "mount_home", "mount_call"};
        for (int i = 0; i < mountActions.length; i++) {
            String action = mountActions[i];
            String label = switch (action) {
                case "mount_create" -> "menu.powerkeys.mount_create";
                case "mount_set_home" -> "menu.powerkeys.mount_set_home";
                case "mount_home" -> "menu.powerkeys.mount_home";
                default -> "menu.powerkeys.mount_call";
            };
            addRenderableWidget(Button.builder(Component.translatable(label), b -> ClientKeys.run(action))
                    .bounds(width / 2 - 154 + i * 78, y + 24, 74, 20).build());
        }
        y += 50;
        picker(y, Component.translatable("screen.powerkeys.fire", ClientKeys.entityName(ClientKeys.selectedProjectile())),
                () -> ClientKeys.run("fire"), d -> ClientKeys.cycleProjectile(d));
        int fy = y + 30;
        addRenderableWidget(Button.builder(Component.translatable("screen.powerkeys.controls"),
                b -> minecraft.setScreen(new KeyBindsScreen(this, minecraft.options))).bounds(width / 2 - 154, fy, 150, 20).build());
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, pageLabel == null ? 10 : 5, 0xFFFFFFFF);
        if (pageLabel != null) g.drawCenteredString(font, pageLabel, width / 2, 16, 0xFFAAAAAA);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
