package dev.basefinder;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.network.chat.Component;

public class BaseFinderMod implements ClientModInitializer {
	public static final String MOD_ID = "basefinder";

	@Override
	public void onInitializeClient() {
		BaseFinder finder = new BaseFinder();
		ClientTickEvents.END_CLIENT_TICK.register(finder::onTick);
		Tracer.init();

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
				dispatcher.register(literal("basefinder")
						.then(literal("toggle").executes(ctx -> {
							BaseFinder.enabled = !BaseFinder.enabled;
							reply(ctx, "Base finder " + (BaseFinder.enabled ? "ON" : "OFF"));
							return 1;
						}))
						.then(literal("radius")
								.then(argument("chunks", IntegerArgumentType.integer(1, 32)).executes(ctx -> {
									BaseFinder.radius = IntegerArgumentType.getInteger(ctx, "chunks");
									reply(ctx, "Radius set to " + BaseFinder.radius + " chunks");
									return 1;
								})))
						.then(literal("minimum")
								.then(argument("storage", IntegerArgumentType.integer(1, 500)).executes(ctx -> {
									BaseFinder.minStorage = IntegerArgumentType.getInteger(ctx, "storage");
									reply(ctx, "Minimum underground storage blocks set to " + BaseFinder.minStorage);
									return 1;
								})))
						.then(literal("group")
								.then(argument("storage", IntegerArgumentType.integer(1, 500)).executes(ctx -> {
									BaseFinder.minGroup = IntegerArgumentType.getInteger(ctx, "storage");
									reply(ctx, "Minimum nearby group size set to " + BaseFinder.minGroup);
									return 1;
								})))
						.then(literal("threshold")
								.then(argument("score", IntegerArgumentType.integer(1, 100)).executes(ctx -> {
									BaseFinder.threshold = IntegerArgumentType.getInteger(ctx, "score");
									reply(ctx, "Alert threshold set to " + BaseFinder.threshold);
									return 1;
								})))
						.then(literal("full")
								.then(argument("storage", IntegerArgumentType.integer(1, 500)).executes(ctx -> {
									BaseFinder.fullAt = IntegerArgumentType.getInteger(ctx, "storage");
									reply(ctx, BaseFinder.fullAt + "+ chests = looks not raided");
									return 1;
								})))
						.then(literal("raided")
								.then(argument("storage", IntegerArgumentType.integer(0, 100)).executes(ctx -> {
									BaseFinder.raidedAt = IntegerArgumentType.getInteger(ctx, "storage");
									reply(ctx, BaseFinder.raidedAt + " or fewer chests = looks raided");
									return 1;
								})))
						.then(literal("clear").executes(ctx -> {
							Tracer.clear();
							reply(ctx, "Purple lines cleared");
							return 1;
						}))
						.then(literal("reset").executes(ctx -> {
							finder.reset();
							Tracer.clear();
							reply(ctx, "Cleared scan data, alerts and lines");
							return 1;
						}))));
	}

	private static void reply(CommandContext<FabricClientCommandSource> ctx, String msg) {
		ctx.getSource().sendFeedback(Component.literal("[BaseFinder] " + msg));
	}
}
