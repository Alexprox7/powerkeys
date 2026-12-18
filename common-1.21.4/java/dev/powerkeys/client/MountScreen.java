package dev.powerkeys.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Names and creates a special horse; its actions use one of the four saved mount key slots. */
public final class MountScreen extends Screen {
    private final Screen parent;
    private EditBox name;

    public MountScreen(Screen parent) {
        super(Component.translatable("screen.powerkeys.mount.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        name = addRenderableWidget(new EditBox(font, width / 2 - 120, height / 2 - 12, 240, 20,
                Component.translatable("screen.powerkeys.mount.name")));
        name.setMaxLength(32);
        name.setValue("Thiago");
        setInitialFocus(name);
        addRenderableWidget(Button.builder(Component.translatable("screen.powerkeys.mount.create"), b -> save())
                .bounds(width / 2 - 120, height / 2 + 20, 116, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(width / 2 + 4, height / 2 + 20, 116, 20).build());
    }

    private void save() {
        String value = name.getValue().trim();
        if (value.isEmpty() || value.codePoints().anyMatch(Character::isISOControl)) {
            minecraft.player.displayClientMessage(Component.translatable("msg.powerkeys.bad_mount_name"), true);
            return;
        }
        if (minecraft.getConnection() == null) {
            minecraft.player.displayClientMessage(Component.translatable("msg.powerkeys.no_server_mod"), true);
            return;
        }
        try {
            MountPresets.save(value);
            ClientKeys.submitMountCreate(value);
            minecraft.setScreen(new PowerMenuScreen());
        } catch (RuntimeException e) {
            minecraft.player.displayClientMessage(Component.translatable("msg.powerkeys.mount_profile_save_failed"), true);
        }
    }

    @Override
    public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 44, 0xFFFFFFFF);
    }

    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
