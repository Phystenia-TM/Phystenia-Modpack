package ru.nikkey.explosionopt.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.nikkey.explosionopt.Config;

@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @Shadow private float desiredChunksPerTick;

    /** Vanilla lets a fast client pull up to 64 chunk packets per tick, each built on the server thread. */
    @Inject(method = "sendNextChunks", at = @At("HEAD"))
    private void explosionopt$capChunksPerTick(ServerPlayer player, CallbackInfo ci) {
        int cap = Config.CHUNK_MAX_SENDS_PER_TICK.get();
        if (cap > 0 && this.desiredChunksPerTick > cap) this.desiredChunksPerTick = cap;
    }
}
