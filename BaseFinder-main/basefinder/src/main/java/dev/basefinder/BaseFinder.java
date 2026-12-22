package dev.basefinder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.chunk.LevelChunk;

public final class BaseFinder {
	// Settings (changed in game with /basefinder ...)
	public static boolean enabled = true;
	public static int radius = 32;        // in chunks, max 32
	public static int threshold = 8;      // combined score needed to alert
	public static int minStorage = 8;     // ignore isolated/small storage finds
	public static int minGroup = 4;       // require a nearby group of this many storage blocks
	public static int fullAt = 15;        // this many storage blocks or more = looks not raided
	public static int raidedAt = 4;       // this many or fewer = looks raided

	private static final int CHUNKS_PER_TICK = 24;
	private static final int RESCAN_TICKS = 1200; // re-check each chunk every minute
	private static final int CLUSTER_RADIUS = 2;  // counts a 5x5 chunk area as one base
	private static final int SUPPRESS_RADIUS = 5; // don't alert twice for the same base

	private record Cluster(int total, List<BlockPos> storage, ChunkScanner.Result best) {}

	private record Candidate(int cx, int cz, Cluster cluster) {}

	private final Map<Long, ChunkScanner.Result> results = new HashMap<>();
	private final Map<Long, Long> scannedAt = new HashMap<>();
	private final Set<Long> alerted = new HashSet<>();
	private final ArrayDeque<int[]> queue = new ArrayDeque<>();
	private final Map<Long, int[]> pending = new LinkedHashMap<>();
	private ClientLevel lastLevel;
	private long tick;

	public void reset() {
		results.clear();
		scannedAt.clear();
		alerted.clear();
		queue.clear();
		pending.clear();
	}

	public void onTick(Minecraft mc) {
		if (!enabled || mc.level == null || mc.player == null) return;

		if (mc.level != lastLevel) { // joined a server or changed dimension
			reset();
			Tracer.clear();
			lastLevel = mc.level;
		}

		tick++;
		Tracer.prune(mc.player.getX(), mc.player.getZ());

		if (queue.isEmpty() && tick % 20 == 0) fillQueue(mc);

		for (int i = 0; i < CHUNKS_PER_TICK && !queue.isEmpty(); i++) {
			int[] c = queue.poll();
			scanChunk(mc, c[0], c[1]);
		}

		// Judge bases only once a full pass is done, so every chunk of a base has been counted.
		if (queue.isEmpty() && !pending.isEmpty()) evaluatePending(mc);
	}

	private void fillQueue(Minecraft mc) {
		int pcx = ((int) Math.floor(mc.player.getX())) >> 4;
		int pcz = ((int) Math.floor(mc.player.getZ())) >> 4;
		List<int[]> todo = new ArrayList<>();

		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int cx = pcx + dx;
				int cz = pcz + dz;
				// Only chunks the server has actually sent us can be scanned.
				if (!mc.level.hasChunk(cx, cz)) continue;
				Long last = scannedAt.get(key(cx, cz));
				if (last == null || tick - last > RESCAN_TICKS) todo.add(new int[] {cx, cz});
			}
		}

		todo.sort(Comparator.comparingInt(c -> sq(c[0] - pcx) + sq(c[1] - pcz)));
		queue.addAll(todo);
	}

	private void scanChunk(Minecraft mc, int cx, int cz) {
		long k = key(cx, cz);
		scannedAt.put(k, tick);
		if (!mc.level.hasChunk(cx, cz)) return;

		LevelChunk chunk = mc.level.getChunk(cx, cz);
		ChunkScanner.Result r = ChunkScanner.scan(chunk, cx, cz);
		if (r.score() > 0) {
			results.put(k, r);
			pending.put(k, new int[] {cx, cz});
		} else {
			results.remove(k);
		}
	}

	private Cluster gather(int cx, int cz) {
		int total = 0;
		List<BlockPos> storage = new ArrayList<>();
		ChunkScanner.Result best = null;
		for (int dx = -CLUSTER_RADIUS; dx <= CLUSTER_RADIUS; dx++) {
			for (int dz = -CLUSTER_RADIUS; dz <= CLUSTER_RADIUS; dz++) {
				ChunkScanner.Result r = results.get(key(cx + dx, cz + dz));
				if (r == null) continue;
				total += r.score();
				storage.addAll(r.storage());
				if (best == null || r.bestWeight() > best.bestWeight()
						|| (r.bestWeight() == best.bestWeight() && r.score() > best.score())) {
					best = r;
				}
			}
		}
		return new Cluster(total, storage, best);
	}

	private void evaluatePending(Minecraft mc) {
		List<int[]> centers = new ArrayList<>(pending.values());
		pending.clear();

		List<Candidate> candidates = new ArrayList<>();
		for (int[] c : centers) candidates.add(new Candidate(c[0], c[1], gather(c[0], c[1])));
		// Richest area first, so a big base is judged by its core and not by an edge chunk.
		candidates.sort(Comparator.comparingInt((Candidate c) -> c.cluster().total()).reversed());

		for (Candidate cand : candidates) {
			if (alerted.contains(key(cand.cx(), cand.cz()))) continue;
			check(mc, cand);
		}
	}

	private void check(Minecraft mc, Candidate cand) {
		Cluster cl = cand.cluster();
		if (cl.best() == null || cl.best().best() == null) return;

		Layout layout = Layout.analyze(cl.storage());
		// Require a real underground storage cluster, not one random chest.
		if (cl.storage().size() < minStorage) return;
		if (layout.largestGroup() < minGroup) return;
		if (cl.total() < threshold) return;

		alert(mc, cl, layout);

		for (int dx = -SUPPRESS_RADIUS; dx <= SUPPRESS_RADIUS; dx++) {
			for (int dz = -SUPPRESS_RADIUS; dz <= SUPPRESS_RADIUS; dz++) {
				alerted.add(key(cand.cx() + dx, cand.cz() + dz));
			}
		}
	}

	private void alert(Minecraft mc, Cluster cl, Layout layout) {
		ChunkScanner.Result best = cl.best();
		BlockPos pos = best.best();
		int n = cl.storage().size();

		ChatFormatting color;
		String verdict;
		String reason;
		if (n >= fullAt) {
			color = ChatFormatting.GREEN;
			verdict = "LIKELY NOT RAIDED";
			reason = n + " storage blocks, looks stocked";
		} else if (n > 0 && n <= raidedAt) {
			color = ChatFormatting.RED;
			verdict = "LIKELY RAIDED";
			reason = (n == 2 && layout.largestGroup() == 2)
					? "just one double chest left"
					: "only " + n + " storage blocks left";
		} else if (n > 0 && layout.gaps() >= 2) {
			color = ChatFormatting.RED;
			verdict = "LIKELY RAIDED";
			reason = layout.gaps() + " gaps in the rows";
		} else if (n == 0) {
			color = ChatFormatting.YELLOW;
			verdict = "UNSURE";
			reason = "valuable blocks but no chests";
		} else {
			color = ChatFormatting.YELLOW;
			verdict = "UNSURE";
			reason = n + " storage blocks, not clearly full or empty";
		}

		int chunkX = pos.getX() >> 4;
		int chunkZ = pos.getZ() >> 4;
		double dx = pos.getX() + 0.5 - mc.player.getX();
		double dz = pos.getZ() + 0.5 - mc.player.getZ();
		long distance = Math.round(Math.sqrt(dx * dx + dz * dz));

		MutableComponent head = Component.literal("BASE FOUND")
				.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
				.append(Component.literal(" - " + verdict).withStyle(color, ChatFormatting.BOLD));

		MutableComponent blockName = Component.empty().append(best.bestBlock().getName())
				.withStyle(ChatFormatting.AQUA);
		MutableComponent where = Component.literal("Chunk ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(chunkX + ", " + chunkZ).withStyle(ChatFormatting.WHITE))
				.append(Component.literal("   Block ").withStyle(ChatFormatting.GRAY))
				.append(blockName)
				.append(Component.literal(" at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ())
						.withStyle(ChatFormatting.WHITE));

		MutableComponent details = Component.literal("Storage " + n
				+ "   Biggest nearby group " + layout.largestGroup()
				+ "   Row gaps " + layout.gaps()
				+ "   " + reason
				+ "   " + distance + " blocks away").withStyle(ChatFormatting.GRAY);

		mc.player.displayClientMessage(head, false);
		mc.player.displayClientMessage(where, false);
		mc.player.displayClientMessage(details, false);
		mc.player.displayClientMessage(
				Component.literal("BASE FOUND - " + verdict).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD),
				true);
		mc.player.playSound(SoundEvents.PLAYER_LEVELUP, 1.0F, 1.0F);

		Tracer.add(pos);
	}

	private static long key(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
	}

	private static int sq(int v) {
		return v * v;
	}
}
