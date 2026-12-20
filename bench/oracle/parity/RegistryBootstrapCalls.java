import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class RegistryBootstrapCalls {
    public static void main(String[] args) {
        if (args.length != 1 || !(args[0].equals("cold") || args[0].equals("boot"))) {
            throw new IllegalArgumentException("Expected cold or boot");
        }
        SharedConstants.tryDetectVersion();
        var space = CommonComponents.space();
        if (!space.getString().equals(" ") || space == CommonComponents.SPACE || ComponentSerialization.CODEC == null) {
            throw new AssertionError("Chat providers must work before bootstrap");
        }
        System.out.println("chat providers available before bootstrap");
        if (args[0].equals("boot")) {
            Bootstrap.bootStrap();
            Bootstrap.bootStrap();
            var id = ResourceLocation.withDefaultNamespace("command_block");
            var registry = BuiltInRegistries.BLOCK_ENTITY_TYPE;
            var commandBlock = BlockEntityType.COMMAND_BLOCK;
            var holder = registry.getHolder(id).orElseThrow();
            if (registry.get(id) != commandBlock || holder.value() != commandBlock ||
                    registry.getHolder(id).orElseThrow() != holder || !id.equals(registry.getKey(commandBlock)) ||
                    !commandBlock.isValid(Blocks.COMMAND_BLOCK.defaultBlockState()) ||
                    !commandBlock.isValid(Blocks.CHAIN_COMMAND_BLOCK.defaultBlockState()) ||
                    !commandBlock.isValid(Blocks.REPEATING_COMMAND_BLOCK.defaultBlockState()) ||
                    commandBlock.isValid(Blocks.STONE.defaultBlockState())) {
                throw new AssertionError("Wrong command block registration");
            }
            System.out.println("boot " + id + " id=" + registry.getId(commandBlock) + " holder preserves value identity");
        } else {
            try {
                if (BlockEntityType.COMMAND_BLOCK != null) throw new AssertionError("Unexpected cold registry value");
            } catch (ExceptionInInitializerError error) {
                if (!(error.getCause() instanceof IllegalArgumentException cause) ||
                        !cause.getMessage().contains("Not bootstrapped")) throw error;
                System.out.println("cold " + error.getClass().getSimpleName() + " caused by " + cause.getMessage());
                return;
            }
            throw new AssertionError("Cold class access should fail");
        }
    }
}
