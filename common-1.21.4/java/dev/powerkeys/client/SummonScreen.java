package dev.powerkeys.client;

import java.util.List;
import dev.powerkeys.CompanionPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractContainerWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Editor for a summon request; companion fields live in a real scrollable, focusable panel. */
public final class SummonScreen extends Screen {
    private final String action;
    private final Screen parent;
    private final String defaultId;
    private EditBox entityId;
    private EditorPanel editor;

    public SummonScreen(String action, Screen parent, String defaultId) {
        super(Component.translatable("screen.powerkeys.summon.title"));
        this.action = action;
        this.parent = parent;
        this.defaultId = action.equals("summon_companion") ? "minecraft:wolf"
                : action.equals("summon_guardian") && defaultId.startsWith("combo:") ? "minecraft:iron_golem" : defaultId;
    }

    @Override
    protected void init() {
        if (isPresetEditor()) {
            boolean guardian = action.equals("summon_guardian");
            String[] keys = {"name", "entity", "passenger", "health", "speed", "jump"};
            String[] standard = {
                    Double.toString(CompanionPreset.STANDARD_HEALTH),
                    Double.toString(CompanionPreset.STANDARD_SPEED),
                    Double.toString(CompanionPreset.STANDARD_JUMP)
            };
            String[] defaults = guardian
                    ? new String[] {"Guardiano", defaultId, "", standard[0], standard[1], standard[2]}
                    : new String[] {"Compagno", "minecraft:wolf", "", standard[0], standard[1], standard[2]};
            editor = addRenderableWidget(new EditorPanel(minecraft, font, width / 2 - 154, 54, 308, height - 102, keys, defaults));
            editor.setFocused(editor.firstField());
            setInitialFocus(editor);
            addRenderableWidget(Button.builder(Component.translatable("screen.powerkeys.preset.save"), b -> save())
                    .bounds(width / 2 - 152, height - 34, 96, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("screen.powerkeys.preset.summon"), b -> submit())
                    .bounds(width / 2 - 48, height - 34, 96, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                    .bounds(width / 2 + 56, height - 34, 96, 20).build());
        } else {
            entityId = addRenderableWidget(new EditBox(font, width / 2 - 120, height / 2 - 8, 240, 20,
                    Component.translatable("screen.powerkeys.summon.entity")));
            entityId.setMaxLength(256);
            entityId.setValue(defaultId);
            setInitialFocus(entityId);
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> submit())
                    .bounds(width / 2 - 120, height / 2 + 24, 116, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                    .bounds(width / 2 + 4, height / 2 + 24, 116, 20).build());
        }
    }

    private CompanionPresets.Preset preset() {
        boolean guardian = action.equals("summon_guardian");
        String name = editor.value(0).trim(), type = editor.value(1).trim(), passenger = editor.value(2).trim();
        double hp = Double.parseDouble(editor.value(3).trim());
        double move = Double.parseDouble(editor.value(4).trim());
        double leap = Double.parseDouble(editor.value(5).trim());
        if (name.isEmpty() || type.isEmpty() || !Double.isFinite(hp) || !Double.isFinite(move) || !Double.isFinite(leap)
                || hp < 1 || hp > 1024 || move < 0.01 || move > 2 || leap < 0 || leap > 2) throw new IllegalArgumentException();
        return new CompanionPresets.Preset(name, type, passenger, hp, move, leap);
    }

    private void save() {
        try {
            CompanionPresets.Preset preset = preset();
            if (!(action.equals("summon_guardian") ? ClientKeys.saveGuardianPreset(preset) : ClientKeys.savePreset(preset))) return;
            minecraft.setScreen(parent instanceof PowerMenuScreen ? new PowerMenuScreen() : parent);
        } catch (RuntimeException e) {
            minecraft.player.displayClientMessage(Component.translatable("msg.powerkeys.bad_preset_fields"), true);
        }
    }

    private void submit() {
        if (isPresetEditor()) {
            try {
                CompanionPresets.Preset preset = preset();
                if (action.equals("summon_guardian")) ClientKeys.submitGuardianPreset(preset);
                else ClientKeys.submitPreset(preset);
                onClose();
            } catch (RuntimeException e) {
                minecraft.player.displayClientMessage(Component.translatable("msg.powerkeys.bad_preset_fields"), true);
            }
            return;
        }
        String id = entityId.getValue().trim();
        if (!id.isEmpty()) {
            ClientKeys.submitSummon(action, id);
            onClose();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 24, 0xFFFFFFFF);
    }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public boolean isPauseScreen() { return false; }

    private boolean isPresetEditor() { return action.equals("summon_companion") || action.equals("summon_guardian"); }

    private static final class EditorPanel extends AbstractContainerWidget {
        private static final int ROW_HEIGHT = 40;
        private final net.minecraft.client.gui.Font font;
        private final String[] labels;
        private final List<EditBox> fields;

        EditorPanel(Minecraft minecraft, net.minecraft.client.gui.Font font, int x, int y, int width, int height,
                String[] keys, String[] defaults) {
            super(x, y, width, Math.max(48, height), Component.translatable("screen.powerkeys.preset.fields"));
            this.font = font;
            this.labels = keys;
            this.fields = java.util.stream.IntStream.range(0, keys.length)
                    .mapToObj(i -> new EditBox(font, 0, 0, 10, 20, Component.translatable("screen.powerkeys.preset." + keys[i])))
                    .toList();
            for (int i = 0; i < fields.size(); i++) {
                fields.get(i).setMaxLength(i == 0 ? 32 : 128);
                fields.get(i).setValue(defaults[i]);
            }
            fields.get(2).setResponder(value -> setPairMode(!value.isBlank(), defaults));
            setPairMode(false, defaults);
            arrangeFields();
        }

        EditBox firstField() { return fields.get(0); }
        String value(int index) { return fields.get(index).getValue(); }

        private void setPairMode(boolean paired, String[] defaults) {
            for (int i = 3; i < fields.size(); i++) {
                fields.get(i).setEditable(!paired);
                if (paired) fields.get(i).setValue(defaults[i]);
            }
        }

        private void arrangeFields() {
            int boxX = getX() + 160;
            int boxWidth = Math.max(80, getWidth() - 176);
            for (int i = 0; i < fields.size(); i++)
                fields.get(i).setPosition(boxX, getY() + i * ROW_HEIGHT - (int) scrollAmount() + 10);
            fields.forEach(f -> f.setWidth(boxWidth));
        }

        @Override
        public List<? extends GuiEventListener> children() { return fields; }

        @Override
        protected int contentHeight() { return fields.size() * ROW_HEIGHT; }

        @Override
        protected double scrollRate() { return ROW_HEIGHT; }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            arrangeFields();
            graphics.enableScissor(getX(), getY(), getX() + getWidth() - 8, getY() + getHeight());
            for (int i = 0; i < fields.size(); i++) {
                int rowY = getY() + i * ROW_HEIGHT - (int) scrollAmount();
                graphics.drawString(font, Component.translatable("screen.powerkeys.preset." + labels[i]), getX() + 4, rowY + 14, 0xFFFFFFFF);
                fields.get(i).render(graphics, mouseX, mouseY, partialTick);
            }
            graphics.disableScissor();
            renderScrollbar(graphics);
        }

        @Override
        public void setFocused(GuiEventListener listener) {
            super.setFocused(listener);
            if (listener instanceof EditBox field) field.setFocused(true);
        }

        @Override
        protected void updateWidgetNarration(net.minecraft.client.gui.narration.NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
