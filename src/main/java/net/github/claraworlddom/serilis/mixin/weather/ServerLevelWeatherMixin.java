package net.github.claraworlddom.serilis.mixin.weather;

import net.github.claraworlddom.serilis.common.world.weather.PlanetWeather;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.WeatherData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Serilis worlds have no global rain cycle: the planetary weather ({@link PlanetWeather}) is local. Vanilla's cycle
 * is held at clear (an old save that was raining stops, and clients are told), and its thunder (a random bolt in any
 * loaded chunk while it thunders) gives way to the weather's own lightning from thunderstorms.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelWeatherMixin {
    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void serilis$noGlobalWeather(CallbackInfo ci) {
        ServerLevel level = (ServerLevel) (Object) this;
        if (PlanetWeather.of(level) == null) return;
        ci.cancel();
        WeatherData data = level.getWeatherData();
        if (data.isRaining() || data.isThundering()) {
            data.setRaining(false);
            data.setThundering(false);
            data.setRainTime(0);
            data.setThunderTime(0);
        }
        if (level.getRainLevel(1) != 0 || level.getThunderLevel(1) != 0) {
            level.setRainLevel(0);
            level.setThunderLevel(0);
            var players = level.getServer().getPlayerList();
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING, 0), level.dimension());
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 0), level.dimension());
            players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 0), level.dimension());
        }
    }

    @Inject(method = "tickThunder", at = @At("HEAD"), cancellable = true)
    private void serilis$noGlobalThunder(LevelChunk chunk, CallbackInfo ci) {
        if (PlanetWeather.of((ServerLevel) (Object) this) != null) ci.cancel();
    }
}
