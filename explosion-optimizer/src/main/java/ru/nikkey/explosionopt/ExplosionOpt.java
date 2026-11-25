package ru.nikkey.explosionopt;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

@Mod(ExplosionOpt.MOD_ID)
public final class ExplosionOpt {
    public static final String MOD_ID = "explosionopt";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ExplosionOpt(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, Config.COMMON_SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT_SPEC);
        DebugCommands.registerIfEnabled();

        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Pre.class, e -> {
            if (e.getLevel() instanceof ServerLevel) {
                ExplosionContext.resetStaleState();
            }
        });
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, e -> {
            if (e.getLevel() instanceof ServerLevel level) {
                TntMerger.mergeAll(level);
                ExplosionBatcher.flush(level);
                DropCollector.flush(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> {
            ExplosionBatcher.clearAll();
            TntMerger.clearAll();
            DropCollector.clearAll();
        });
    }
}
