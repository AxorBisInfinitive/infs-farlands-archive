package com.inf.farlands;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(InfFarlands.MODID)
public class InfFarlands {

    public static final String MODID = "inf_farlands";
    public static final Logger LOGGER = LogUtils.getLogger();

    public InfFarlands(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        modEventBus.addListener(Config::onLoad);

        LOGGER.info("Inf's Farlands loaded. The edge of the world awaits.");
    }
}
