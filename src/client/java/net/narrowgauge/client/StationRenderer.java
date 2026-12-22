package net.narrowgauge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.block.StationBlockEntity;
import org.jspecify.annotations.Nullable;

/** Writes the station's name on both sides of its board. */
public class StationRenderer implements BlockEntityRenderer<StationBlockEntity, StationRenderer.State> {
	private static final int INK = 0xFF2A0D14;
	/** Centre of the board, the clear space between its posts, and its half thickness, in blocks. */
	private static final float BOARD_CENTRE = 21.5F / 16.0F;
	private static final float WRITING_WIDTH = 16.4F / 16.0F;
	private static final float WRITING_HEIGHT = 7.6F / 16.0F;
	private static final float SURFACE = 1.03F / 16.0F;
	private static final float MAX_SCALE = 0.026F;

	private static final int LINE_HEIGHT = 10;

	private final Font font;
	private final Map<String, Writing> writings = new HashMap<>();

	/** A name split into lines, at the largest size that fits the board. */
	private record Writing(List<FormattedCharSequence> lines, float scale) {
	}

	public StationRenderer(BlockEntityRendererProvider.Context context) {
		this.font = context.font();
	}

	public static class State extends BlockEntityRenderState {
		private float yRot;
		private Writing writing = new Writing(List.of(), MAX_SCALE);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(StationBlockEntity station, State state, float partialTicks, Vec3 camera, @Nullable CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(station, state, partialTicks, camera, breaking);
		state.yRot = station.getBlockState().getValue(HorizontalDirectionalBlock.FACING).toYRot();
		if (this.writings.size() > 200) {
			this.writings.clear();
		}
		state.writing = this.writings.computeIfAbsent(station.name(), this::fit);
	}

	private Writing fit(String name) {
		Component text = Component.literal(name);
		int widestWord = 1;
		for (String word : name.split(" ")) {
			widestWord = Math.max(widestWord, this.font.width(word));
		}
		Writing best = new Writing(List.of(), 0.0F);
		// Try every line width from one word per line up to all on one line.
		for (int wrap = widestWord; wrap <= Math.max(widestWord, this.font.width(text)); wrap++) {
			List<FormattedCharSequence> lines = this.font.split(text, wrap);
			int width = Math.max(1, lines.stream().mapToInt(this.font::width).max().orElse(1));
			float scale = Math.min(MAX_SCALE, Math.min(WRITING_WIDTH / width, WRITING_HEIGHT / (lines.size() * LINE_HEIGHT - 2)));
			if (scale > best.scale || scale == best.scale && lines.size() < best.lines.size()) {
				best = new Writing(lines, scale);
			}
		}
		return best;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		List<FormattedCharSequence> lines = state.writing.lines;
		float scale = state.writing.scale;
		float top = -(lines.size() * LINE_HEIGHT - 2) / 2.0F;
		for (int side = 0; side < 2; side++) {
			poseStack.pushPose();
			poseStack.translate(0.5F, BOARD_CENTRE, 0.5F);
			poseStack.rotateDegrees(Axis.YP, side * 180.0F - state.yRot);
			poseStack.translate(0.0F, 0.0F, SURFACE);
			poseStack.scale(scale, -scale, scale);
			for (int i = 0; i < lines.size(); i++) {
				float left = -this.font.width(lines.get(i)) / 2.0F;
				collector.submitText(
					poseStack, left, top + i * LINE_HEIGHT, lines.get(i), false, Font.DisplayMode.POLYGON_OFFSET, state.lightCoords, INK, 0, 0
				);
			}
			poseStack.popPose();
		}
	}
}
