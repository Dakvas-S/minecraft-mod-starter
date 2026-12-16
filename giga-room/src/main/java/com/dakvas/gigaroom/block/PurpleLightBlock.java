package com.dakvas.gigaroom.block;

import com.dakvas.gigaroom.room.RoomReplicator;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Invisible, intangible light source that triggers the infinite room.
 *
 * <p>Has no collision and no geometry at all; emits block light level 15.
 * Behaves like a replaceable "air-like" block: any block can be placed into it,
 * and it does not block view or spawning logic. Touching the block teleports a
 * player into the Giga Room void dimension.</p>
 *
 * <p>For testing it is rendered as a thin purple frame (block model) and has a
 * full-cube selection outline; collision stays empty.</p>
 */
public class PurpleLightBlock extends Block {
	public PurpleLightBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		// Selection outline only (collision is still empty because noCollision()).
		return Shapes.block();
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity,
			InsideBlockEffectApplier applier, boolean inside) {
		if (!level.isClientSide() && entity instanceof ServerPlayer player) {
			RoomReplicator.queueActivation(player);
		}
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
		return 1.0F;
	}
}
