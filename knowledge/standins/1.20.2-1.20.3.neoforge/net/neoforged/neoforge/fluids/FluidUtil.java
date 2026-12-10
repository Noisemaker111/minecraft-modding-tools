package mmt.standin.net.neoforged.neoforge.fluids;

import java.util.Optional;
import mmt.standin.net.neoforged.neoforge.common.util.LazyOptional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * NeoForge 20.2.93's FluidUtil found the fluid capability on a stack or block and returned a LazyOptional. NeoForge
 * 20.3.8 provides those same lookups through its new capability system with an Optional result.
 */
public final class FluidUtil {

    private FluidUtil() {}

    public static LazyOptional getFluidHandler(ItemStack stack) {
        return wrap(net.neoforged.neoforge.fluids.FluidUtil.getFluidHandler(stack));
    }

    public static LazyOptional getFluidHandler(Level level, BlockPos pos, Direction side) {
        return wrap(net.neoforged.neoforge.fluids.FluidUtil.getFluidHandler(level, pos, side));
    }

    private static LazyOptional wrap(Optional handler) {
        return handler.isPresent() ? LazyOptional.of(handler::get) : LazyOptional.empty();
    }
}
