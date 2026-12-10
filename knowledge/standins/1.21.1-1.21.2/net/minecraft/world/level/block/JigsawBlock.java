package mmt.standin.net.minecraft.world.level.block;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.JigsawBlockEntity.JointType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * 1.21.1's JigsawBlock.canAttach for raw structure block data on 1.21.2.
 *
 * The old game checked the same facing and joint rules as the new game, then compared the raw NBT target
 * and name strings. 1.21.2 takes JigsawBlockInfo, whose factory parses and normalizes the ids as resource
 * locations. Keep the raw comparison so unqualified names and missing values match as in 1.21.1.
 */
public final class JigsawBlock {

    private JigsawBlock() {}

    public static boolean canAttach(StructureBlockInfo source, StructureBlockInfo target) {
        Direction front = net.minecraft.world.level.block.JigsawBlock.getFrontFacing(source.state());
        Direction targetFront = net.minecraft.world.level.block.JigsawBlock.getFrontFacing(target.state());
        String joint = source.nbt().getString("joint");
        boolean rollable = joint.equals(JointType.ROLLABLE.getSerializedName())
            || !joint.equals(JointType.ALIGNED.getSerializedName()) && !front.getAxis().isHorizontal();
        if (front != targetFront.getOpposite()) {
            return false;
        }
        if (!rollable && net.minecraft.world.level.block.JigsawBlock.getTopFacing(source.state())
                != net.minecraft.world.level.block.JigsawBlock.getTopFacing(target.state())) {
            return false;
        }
        return source.nbt().getString("target").equals(target.nbt().getString("name"));
    }
}
