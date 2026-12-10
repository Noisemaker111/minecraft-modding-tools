package mmt.standin.net.minecraft.world.level.levelgen.structure;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * NeoForge's 1.21 primer says "PoolElementStructurePiece now takes in LiquidSettings":
 * https://github.com/neoforged/.github/blob/661686cd9d2fed1900368a9492ce81f11dca5664/primers/1.21/index.md
 * The six-argument constructor used the template's default keepLiquids behavior in
 * 1.20.6. In 1.21 the default StructurePlaceSettings uses APPLY_WATERLOGGING.
 */
public final class PoolElementStructurePiece {
    private PoolElementStructurePiece() {}

    public static net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece init(
            StructureTemplateManager templates, StructurePoolElement element, BlockPos position,
            int groundLevelDelta, Rotation rotation, BoundingBox bounds) {
        return new net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece(
            templates, element, position, groundLevelDelta, rotation, bounds, LiquidSettings.APPLY_WATERLOGGING);
    }
}
