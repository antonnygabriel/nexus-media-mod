package com.nexus.media.client;

import com.nexus.media.NexusMediaMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.glfw.GLFW;

public class NexusMediaClient implements ClientModInitializer {
    private static final String CATEGORY = "Nexus Media";

    public static MediaState STATE;
    public static OverlayConfig CONFIG;
    public static HelperProcess HELPER;
    public static MediaOverlay OVERLAY;

    private KeyBinding keyToggle;
    private KeyBinding keyEditPos;
    private KeyBinding keyPanel;
    private KeyBinding keyTheme;
    private KeyBinding keyPlayPause;
    private KeyBinding keyNext;
    private KeyBinding keyPrev;
    private KeyBinding keyVolUp;
    private KeyBinding keyVolDown;
    private KeyBinding keyMute;

    @Override
    public void onInitializeClient() {
        STATE = new MediaState();
        CONFIG = OverlayConfig.load();
        HELPER = new HelperProcess(STATE);
        OVERLAY = new MediaOverlay(STATE, CONFIG);

        if (isWindows()) {
            HELPER.start();
            // envia config inicial pro helper (pasta de tokens, Client ID, fonte)
            HELPER.send("init " + FabricLoader.getInstance().getConfigDir().toString());
            if (CONFIG.spotifyClientId != null && !CONFIG.spotifyClientId.isBlank()) {
                HELPER.send("spotify_setid " + CONFIG.spotifyClientId);
            }
            HELPER.send("set_source " + (CONFIG.source == null ? "pc" : CONFIG.source));
        } else {
            NexusMediaMod.LOGGER.warn("[Nexus Media] So funciona no Windows; helper nao iniciado.");
        }

        keyToggle = register("toggle_overlay", GLFW.GLFW_KEY_M);
        keyEditPos = register("open_settings", GLFW.GLFW_KEY_O);
        keyPanel = register("open_panel", GLFW.GLFW_KEY_B);
        keyTheme = register("cycle_theme", GLFW.GLFW_KEY_J);
        keyPlayPause = register("play_pause", GLFW.GLFW_KEY_P);
        keyNext = register("next", GLFW.GLFW_KEY_RIGHT_BRACKET);
        keyPrev = register("prev", GLFW.GLFW_KEY_LEFT_BRACKET);
        keyVolUp = register("vol_up", GLFW.GLFW_KEY_EQUAL);
        keyVolDown = register("vol_down", GLFW.GLFW_KEY_MINUS);
        keyMute = register("mute", GLFW.GLFW_KEY_BACKSLASH);

        HudRenderCallback.EVENT.register(OVERLAY::render);
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);

        // CD da musica atual na tela inicial (menu principal)
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof TitleScreen) {
                ScreenEvents.afterRender(screen).register((scr, ctx, mx, my, td) ->
                        OVERLAY.renderTitleCd(ctx, client));
            }
        });

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (HELPER != null) HELPER.stop();
        }));
    }

    private KeyBinding register(String name, int key) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.nexusmedia." + name,
                InputUtil.Type.KEYSYM,
                key,
                CATEGORY));
    }

    private void onTick(MinecraftClient client) {
        while (keyToggle.wasPressed()) OVERLAY.visible = !OVERLAY.visible;
        while (keyEditPos.wasPressed()) client.setScreen(new NexusSettingsScreen());
        while (keyPanel.wasPressed()) client.setScreen(new NexusPanelScreen());
        while (keyTheme.wasPressed()) CONFIG.cycleTheme();
        while (keyPlayPause.wasPressed()) HELPER.send("playpause");
        while (keyNext.wasPressed()) HELPER.send("next");
        while (keyPrev.wasPressed()) HELPER.send("prev");
        while (keyVolUp.wasPressed()) HELPER.send("volup");
        while (keyVolDown.wasPressed()) HELPER.send("voldown");
        while (keyMute.wasPressed()) HELPER.send("mute");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
