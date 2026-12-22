package dev.basefinder;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;

/** How much each block counts toward "this looks like a base". Tweak freely. */
public final class BlockValues {
	private static final Map<Block, Integer> WEIGHTS = new HashMap<>();

	static {
		put(1, Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.FURNACE,
				Blocks.BLAST_FURNACE, Blocks.SMOKER, Blocks.HOPPER, Blocks.DISPENSER,
				Blocks.DROPPER, Blocks.BREWING_STAND);
		put(2, Blocks.ENCHANTING_TABLE, Blocks.GOLD_BLOCK);
		put(3, Blocks.ENDER_CHEST, Blocks.DIAMOND_BLOCK, Blocks.EMERALD_BLOCK);
		put(5, Blocks.BEACON, Blocks.NETHERITE_BLOCK);
	}

	private BlockValues() {}

	private static void put(int weight, Block... blocks) {
		for (Block b : blocks) WEIGHTS.put(b, weight);
	}

	public static int weight(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof ShulkerBoxBlock) return 2; // all colours
		return WEIGHTS.getOrDefault(block, 0);
	}

	/** Blocks that hold player items. These are what the raided/not raided guess counts. */
	public static boolean isStorage(BlockState state) {
		Block b = state.getBlock();
		return b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST || b == Blocks.BARREL
				|| b instanceof ShulkerBoxBlock;
	}
}
