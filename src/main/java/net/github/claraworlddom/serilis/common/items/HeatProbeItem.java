package net.github.claraworlddom.serilis.common.items;

import net.github.claraworlddom.serilis.common.world.HeatField;
import net.github.claraworlddom.serilis.common.world.HeatSolver;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

import java.util.Locale;

/**
 * Heat probe (debug tool): used on a block, it reports what the heat field holds there: the kind of cell, its exact
 * temperature, its net heat flow per tick and each face's share of it, and for melt how much is still molten and how
 * fast it is cooling; the environment's air and water temperature there with their parts (annual mean, season, time
 * of day, altitude or depth; see {@code WorldTemperature}). Sneak to probe the cell in front of the face clicked instead (the air or water beside a block).
 * In or beside water it also shows the water's chemistry (oxygen, suspended food, dissolved organic matter, the cell's
 * oxygen budget and whether it sleeps; see {@code WaterChemistry}).
 */
public class HeatProbeItem extends Item {
    public HeatProbeItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        BlockPos pos = player.isShiftKeyDown() ? context.getClickedPos().relative(context.getClickedFace()) : context.getClickedPos();
        HeatField field = HeatField.of(level);
        HeatSolver solver = field.solver();
        long key = HeatSolver.key(pos.getX(), pos.getY(), pos.getZ());
        HeatSolver.Kind kind = solver.kindAt(key);
        double t = solver.temperature(key);
        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Heat at %d, %d, %d: %s, %s", pos.getX(), pos.getY(), pos.getZ(),
                kind.name().toLowerCase(Locale.ROOT), Double.isNaN(t) ? "no temperature (passes no heat)" : String.format(Locale.ROOT, "%.4f °C", t)))
                .withStyle(ChatFormatting.GOLD));
        // the environment's air and water temperature, with their parts (annual mean, season, day)
        for (String line : net.github.claraworlddom.serilis.common.world.temperature.WorldTemperature.of(level).describe(pos)) {
            player.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.YELLOW));
        }
        // the water's chemistry: here, or in the water in front of the face clicked
        BlockPos wet = level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER) ? pos : context.getClickedPos().relative(context.getClickedFace());
        for (String line : net.github.claraworlddom.serilis.common.world.WaterChemistry.report(level, wet)) {
            player.sendSystemMessage(Component.literal(line).withStyle(ChatFormatting.AQUA));
        }
        if (Double.isNaN(t)) return InteractionResult.SUCCESS;
        double net = solver.netFlow(key);
        StringBuilder faces = new StringBuilder();
        for (Direction d : Direction.values()) {
            BlockPos np = pos.relative(d);
            long n = HeatSolver.key(np.getX(), np.getY(), np.getZ());
            double tn = solver.temperature(n);
            if (Double.isNaN(tn)) continue;
            double g = solver.faceConductance(key, n);
            if (g <= 0) continue;
            faces.append(String.format(Locale.ROOT, " %s %s %+.5f", d.getSerializedName(), solver.kindAt(n).name().toLowerCase(Locale.ROOT), g * (tn - t)));
        }
        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Net heat flow %+.6f °C/tick (%s); faces:%s",
                net, kind.member ? solver.awake(key) ? "awake" : "asleep" : "a reservoir: its temperature is held", faces)).withStyle(ChatFormatting.GRAY));
        if (kind == HeatSolver.Kind.MELT) {
            player.sendSystemMessage(Component.literal(String.format(Locale.ROOT, "Melt: %.1f%% molten, cooling %.4f °C/tick", 100 * solver.molten(key),
                    solver.coolingRate(key))).withStyle(ChatFormatting.GRAY));
        }
        return InteractionResult.SUCCESS;
    }
}
