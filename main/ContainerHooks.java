package local.anvilplanner.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

public interface ContainerHooks {
    @Mixin(ShulkerBoxBlock.class)
    interface Box {
        @Invoker("canOpen") static boolean planner$clear(BlockState s, Level level, BlockPos pos, ShulkerBoxBlockEntity box) {
            throw new AssertionError();
        }
    }
    @Mixin(ChiseledBookShelfBlockEntity.class)
    interface Shelf {
        @Invoker("updateState") void planner$update(int slot);
    }
}
