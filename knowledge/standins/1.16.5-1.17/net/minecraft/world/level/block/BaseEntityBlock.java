package mmt.standin.net.minecraft.world.level.block;

import mmt.standin.net.minecraft.world.level.block.entity.TickableBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.16.5's Level ticked block entities that implemented TickableBlockEntity. In 1.17, the block's
 * EntityBlock.getTicker supplies the callback. Keep the old instance dispatch for legacy block entities.
 */
public abstract class BaseEntityBlock extends net.minecraft.world.level.block.BaseEntityBlock {
    protected BaseEntityBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntityTicker getTicker(Level level, BlockState state, BlockEntityType type) {
        return (world, pos, blockState, entity) -> {
            if (entity instanceof TickableBlockEntity) {
                ((TickableBlockEntity) entity).tick();
            }
        };
    }
}
