package dev.basefinder;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;

/**
 * Looks at how the storage blocks are arranged.
 * largestGroup = biggest cluster of storage blocks within 3 blocks of each other.
 * gaps = spots in a row where a chest/barrel is missing between two others (sign of looting).
 */
public record Layout(int largestGroup, int gaps) {
	private static final int GROUP_RANGE = 3;

	public static Layout analyze(List<BlockPos> storage) {
		Set<BlockPos> all = new HashSet<>(storage);
		Set<BlockPos> seen = new HashSet<>();
		int largest = 0;

		for (BlockPos start : all) {
			if (!seen.add(start)) continue;
			int size = 0;
			ArrayDeque<BlockPos> stack = new ArrayDeque<>();
			stack.push(start);
			while (!stack.isEmpty()) {
				BlockPos p = stack.pop();
				size++;
				// Treat chests in the same room as one group, even with an aisle
				// or a few blocks between rows. Manhattan distance keeps this bounded.
				for (int dx = -GROUP_RANGE; dx <= GROUP_RANGE; dx++) {
					for (int dy = -GROUP_RANGE; dy <= GROUP_RANGE; dy++) {
						for (int dz = -GROUP_RANGE; dz <= GROUP_RANGE; dz++) {
							if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > GROUP_RANGE) continue;
							if (dx == 0 && dy == 0 && dz == 0) continue;
							BlockPos n = p.offset(dx, dy, dz);
							if (all.contains(n) && seen.add(n)) stack.push(n);
						}
					}
				}
			}
			largest = Math.max(largest, size);
		}

		int gaps = 0;
		for (BlockPos p : all) {
			if (all.contains(p.offset(2, 0, 0)) && !all.contains(p.offset(1, 0, 0))) gaps++;
			if (all.contains(p.offset(0, 0, 2)) && !all.contains(p.offset(0, 0, 1))) gaps++;
		}
		return new Layout(largest, gaps);
	}
}
