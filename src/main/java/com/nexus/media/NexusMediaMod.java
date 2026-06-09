package com.nexus.media;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NexusMediaMod implements ModInitializer {
    public static final String MOD_ID = "nexusmedia";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("[Nexus Media] Mod carregado (toda a logica roda no cliente).");
    }
}
