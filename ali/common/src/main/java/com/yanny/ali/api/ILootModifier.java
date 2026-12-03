package com.yanny.ali.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public interface ILootModifier<T> {
    boolean predicate(T value);

    @NotNull
    List<Modification> getModifications();

    @NotNull
    IType<T> getType();

    sealed interface IType<T> permits IType.BlockType, IType.EntityType, IType.LootTableType, IType.UnboundedType {
        IType<Block> BLOCK = new BlockType();
        IType<Entity> ENTITY = new EntityType();
        IType<ResourceLocation> LOOT_TABLE = new LootTableType();
        IType<Object> UNBOUNDED = new UnboundedType();

        final class BlockType implements IType<Block> {}
        final class EntityType implements IType<Entity> {}
        final class LootTableType implements IType<ResourceLocation> {}
        final class UnboundedType implements IType<Object> {}
    }

}
