package dev.basefinder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

public final class ChunkScanner {
	private static final int MAX_STORAGE = 600;

	public record Result(int score, BlockPos best, int bestWeight, Block bestBlock, List<BlockPos> storage) {}

	private ChunkScanner() {}

	public static Result scan(LevelChunk chunk, int cx, int cz) {
		int score = 0;
		int bestWeight = 0;
		BlockPos best = null;
		Block bestBlock = null;
		List<BlockPos> storage = new ArrayList<>();

		LevelChunkSection[] sections = chunk.getSections();
		int index0 = chunk.getSectionIndex(0); // lets us work out each section's height
		int baseX = cx << 4;
		int baseZ = cz << 4;
		int[][] surfaceHeights = new int[16][16];
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				surfaceHeights[x][z] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			}
		}

		for (int i = 0; i < sections.length; i++) {
			LevelChunkSection section = sections[i];
			// maybeHas checks the section's palette first, so sections without
			// any interesting block are skipped almost for free.
			if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> BlockValues.weight(s) > 0)) {
				continue;
			}
			int baseY = (i - index0) * 16;
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState state = section.getBlockState(x, y, z);
						// Only count blocks that are properly underground: at least 4 blocks
						// below the local world-surface height. Surface storage is ignored.
						int worldX = baseX + x;
						int worldZ = baseZ + z;
						int surfaceY = surfaceHeights[x][z];
						int worldY = baseY + y;
						if (worldY > surfaceY - 4) continue;
						int w = BlockValues.weight(state);
						if (w <= 0) continue;
						score += w;
						BlockPos pos = new BlockPos(worldX, worldY, worldZ);
						if (w > bestWeight) {
							bestWeight = w;
							best = pos;
							bestBlock = state.getBlock();
						}
						if (BlockValues.isStorage(state) && storage.size() < MAX_STORAGE) {
							storage.add(pos);
						}
					}
				}
			}
		}
		return new Result(score, best, bestWeight, bestBlock, storage);
	}
}
