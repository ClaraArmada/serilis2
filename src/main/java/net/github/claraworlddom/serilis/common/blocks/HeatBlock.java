package net.github.claraworlddom.serilis.common.blocks;

import net.github.claraworlddom.serilis.common.world.HeatField;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * The temperature test's blocks (debug; see {@link HeatField}): a heater (holds +100), a cooler (holds -100), an
 * insulator (passes no heat), and a conductor that takes on a temperature, exchanges heat with everything it touches
 * and shows it as a colour (16 steps, blue through grey to red). Heaters and coolers pulse every second to wake their
 * neighbours.
 */
public class HeatBlock extends Block {
    public enum Role { HEATER, COOLER, CONDUCTOR, INSULATOR }

    /** A conductor's colour step: 0 at -100 (blue) .. 15 at +100 (red). */
    public static final IntegerProperty STEP = IntegerProperty.create("step", 0, 15);
    private static final int PULSE = 20;
    private final Role role;

    public HeatBlock(Role role, Properties properties) {
        super(properties);
        this.role = role;
        if (role == Role.CONDUCTOR) registerDefaultState(stateDefinition.any().setValue(STEP, stepOf(HeatField.AMBIENT)));
    }

    public Role role() {
        return role;
    }

    public static int stepOf(float temperature) {
        return Math.clamp(Math.round((temperature - HeatField.COLD) / (HeatField.HOT - HeatField.COLD) * 15), 0, 15);
    }

    public static float temperatureOf(int step) {
        return HeatField.COLD + step / 15f * (HeatField.HOT - HeatField.COLD);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        // (called from Block's constructor, before role is set: every heat block gets the property; only conductors use it)
        builder.add(STEP);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!(level instanceof ServerLevel server) || old.is(this)) return;
        HeatField.of(server).placed(pos, state);
        if (role == Role.HEATER || role == Role.COOLER) level.scheduleTick(pos, this, PULSE);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        HeatField.of(level).removed(pos);
    }

    /** What touches it changed (water poured beside it, a block broken): the field looks again. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, net.minecraft.world.level.redstone.Orientation orientation,
                                   boolean moved) {
        if (level instanceof ServerLevel server) HeatField.of(server).neighbourChanged(pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        HeatField.of(level).wake(pos);
        level.scheduleTick(pos, this, PULSE);
    }
}
