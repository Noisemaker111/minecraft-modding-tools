package mmt.standin.net.minecraft.world.level.block.entity;

/** 1.16.5's single-method tick contract. In 1.17 a block supplies the ticker for its block entity. */
public interface TickableBlockEntity {
    void tick();
}
