package dev.basefinder;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a purple line (through walls) from your crosshair to every base found,
 * plus a tall purple beam on the spot. Built from Fabric's 1.21.11 custom render pipeline example.
 */
public final class Tracer {
	private static final List<BlockPos> TARGETS = new ArrayList<>();

	// Purple, and how thick the line is on screen (bigger = thicker).
	private static final float R = 0.70F, G = 0.20F, B = 1.00F, A = 0.90F;
	private static final double THICKNESS = 0.0018;

	private static final RenderPipeline PIPELINE = RenderPipelines.register(
			RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
					.withLocation(Identifier.fromNamespaceAndPath(BaseFinderMod.MOD_ID, "pipeline/purple_line"))
					.withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
					.build());

	private static final ByteBufferBuilder allocator = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
	private static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
	private static final Vector3f MODEL_OFFSET = new Vector3f();
	private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();

	private BufferBuilder buffer;
	private MappableRingBuffer vertexBuffer;

	public static void init() {
		Tracer tracer = new Tracer();
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(tracer::onRender);
	}

	public static void add(BlockPos pos) {
		if (!TARGETS.contains(pos)) TARGETS.add(pos);
		while (TARGETS.size() > 10) TARGETS.remove(0);
	}

	public static void clear() {
		TARGETS.clear();
	}

	/** Removes lines you have already walked up to. */
	public static void prune(double x, double z) {
		TARGETS.removeIf(p -> {
			double dx = p.getX() + 0.5 - x;
			double dz = p.getZ() + 0.5 - z;
			return dx * dx + dz * dz < 36;
		});
	}

	private void onRender(WorldRenderContext context) {
		if (TARGETS.isEmpty()) return;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return;

		PoseStack matrices = context.matrices();
		Vec3 cam = context.worldState().cameraRenderState.pos;
		Vec3 start = cam.add(client.player.getLookAngle().scale(1.5));
		Matrix4fc pose = matrices.last().pose();

		if (buffer == null) {
			buffer = new BufferBuilder(allocator, PIPELINE.getVertexFormatMode(), PIPELINE.getVertexFormat());
		}

		for (BlockPos target : TARGETS) {
			Vec3 end = new Vec3(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
			line(pose, cam, start, end);
			beam(pose, cam, end);
		}

		drawBuffer(client, PIPELINE);
	}

	/** A flat ribbon from a to b that keeps the same thickness on screen at any distance. */
	private void line(Matrix4fc pose, Vec3 cam, Vec3 a, Vec3 b) {
		Vec3 dir = b.subtract(a);
		double len = dir.length();
		if (len < 0.5) return;
		dir = dir.scale(1.0 / len);
		if (len > 4000) b = a.add(dir.scale(4000));

		Vec3 mid = a.add(b).scale(0.5).subtract(cam);
		Vec3 side = dir.cross(mid);
		if (side.lengthSqr() < 1.0E-8) side = dir.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 1.0E-8) side = new Vec3(1, 0, 0);
		side = side.normalize();

		double wa = THICKNESS * a.distanceTo(cam);
		double wb = THICKNESS * b.distanceTo(cam);
		quad(pose, cam,
				a.add(side.scale(wa)), b.add(side.scale(wb)),
				b.subtract(side.scale(wb)), a.subtract(side.scale(wa)));
	}

	/** A tall beam of light at the base so you can spot it from far away. */
	private void beam(Matrix4fc pose, Vec3 cam, Vec3 base) {
		double w = Math.max(0.12, THICKNESS * 2.0 * base.distanceTo(cam));
		Vec3 bottom = base.add(0, -30, 0);
		Vec3 top = base.add(0, 150, 0);
		Vec3 sx = new Vec3(w, 0, 0);
		Vec3 sz = new Vec3(0, 0, w);
		quad(pose, cam, bottom.add(sx), top.add(sx), top.subtract(sx), bottom.subtract(sx));
		quad(pose, cam, bottom.add(sz), top.add(sz), top.subtract(sz), bottom.subtract(sz));
	}

	/** Draws a quad from both sides, so it shows whichever way you look at it. */
	private void quad(Matrix4fc pose, Vec3 cam, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 p4) {
		vertex(pose, cam, p1);
		vertex(pose, cam, p2);
		vertex(pose, cam, p3);
		vertex(pose, cam, p4);

		vertex(pose, cam, p4);
		vertex(pose, cam, p3);
		vertex(pose, cam, p2);
		vertex(pose, cam, p1);
	}

	private void vertex(Matrix4fc pose, Vec3 cam, Vec3 p) {
		buffer.addVertex(pose, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
				.setColor(R, G, B, A);
	}

	// ---- Drawing phase, taken from Fabric's 1.21.11 "Rendering in the World" example ----

	private void drawBuffer(Minecraft client, RenderPipeline pipeline) {
		// Build the buffer
		MeshData builtBuffer = buffer.buildOrThrow();
		MeshData.DrawState drawParameters = builtBuffer.drawState();
		VertexFormat format = drawParameters.format();

		GpuBuffer vertices = upload(drawParameters, format, builtBuffer);

		draw(client, pipeline, builtBuffer, drawParameters, vertices, format);

		// Rotate the vertex buffer so we are less likely to use buffers that the GPU is using
		vertexBuffer.rotate();
		buffer = null;
	}

	private GpuBuffer upload(MeshData.DrawState drawParameters, VertexFormat format, MeshData builtBuffer) {
		// Calculate the size needed for the vertex buffer
		int vertexBufferSize = drawParameters.vertexCount() * format.getVertexSize();

		// Initialize or resize the vertex buffer as needed
		if (vertexBuffer == null || vertexBuffer.size() < vertexBufferSize) {
			if (vertexBuffer != null) {
				vertexBuffer.close();
			}

			vertexBuffer = new MappableRingBuffer(() -> BaseFinderMod.MOD_ID + " purple line", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, vertexBufferSize);
		}

		// Copy vertex data into the vertex buffer
		CommandEncoder commandEncoder = RenderSystem.getDevice().createCommandEncoder();

		try (GpuBuffer.MappedView mappedView = commandEncoder.mapBuffer(vertexBuffer.currentBuffer().slice(0, builtBuffer.vertexBuffer().remaining()), false, true)) {
			MemoryUtil.memCopy(builtBuffer.vertexBuffer(), mappedView.data());
		}

		return vertexBuffer.currentBuffer();
	}

	private static void draw(Minecraft client, RenderPipeline pipeline, MeshData builtBuffer, MeshData.DrawState drawParameters, GpuBuffer vertices, VertexFormat format) {
		GpuBuffer indices;
		VertexFormat.IndexType indexType;

		if (pipeline.getVertexFormatMode() == VertexFormat.Mode.QUADS) {
			// Sort the quads if there is translucency
			builtBuffer.sortQuads(allocator, RenderSystem.getProjectionType().vertexSorting());
			// Upload the index buffer
			indices = pipeline.getVertexFormat().uploadImmediateIndexBuffer(builtBuffer.indexBuffer());
			indexType = builtBuffer.drawState().indexType();
		} else {
			// Use the general shape index buffer for non-quad draw modes
			RenderSystem.AutoStorageIndexBuffer shapeIndexBuffer = RenderSystem.getSequentialBuffer(pipeline.getVertexFormatMode());
			indices = shapeIndexBuffer.getBuffer(drawParameters.indexCount());
			indexType = shapeIndexBuffer.type();
		}

		// Actually execute the draw
		GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms()
				.writeTransform(RenderSystem.getModelViewMatrix(), COLOR_MODULATOR, MODEL_OFFSET, TEXTURE_MATRIX);
		try (RenderPass renderPass = RenderSystem.getDevice()
				.createCommandEncoder()
				.createRenderPass(() -> BaseFinderMod.MOD_ID + " purple line rendering", client.getMainRenderTarget().getColorTextureView(), OptionalInt.empty(), client.getMainRenderTarget().getDepthTextureView(), OptionalDouble.empty())) {
			renderPass.setPipeline(pipeline);

			RenderSystem.bindDefaultUniforms(renderPass);
			renderPass.setUniform("DynamicTransforms", dynamicTransforms);

			renderPass.setVertexBuffer(0, vertices);
			renderPass.setIndexBuffer(indices, indexType);

			// The base vertex is the starting index when we copied the data into the vertex buffer divided by vertex size
			//noinspection ConstantValue
			renderPass.drawIndexed(0 / format.getVertexSize(), 0, drawParameters.indexCount(), 1);
		}

		builtBuffer.close();
	}
}
