package net.narrowgauge.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.network.StationNetworking;

/** Names a station, and starts or stops the automatic service of a train standing there. */
public class StationScreen extends Screen {
	private static final Component NAME_LABEL = Component.translatable("screen.narrowgauge.station.name");
	private static final int WIDTH = 200;

	private final StationNetworking.Open station;
	private EditBox name;

	public StationScreen(StationNetworking.Open station) {
		super(Component.translatable("screen.narrowgauge.station"));
		this.station = station;
	}

	@Override
	protected void init() {
		int left = (this.width - WIDTH) / 2;
		int top = this.height / 2 - 40;
		String text = this.name == null ? this.station.name() : this.name.getValue();
		this.name = new EditBox(this.font, left, top, WIDTH, 20, NAME_LABEL);
		this.name.setMaxLength(StationBlockEntity.MAX_NAME_LENGTH);
		this.name.setValue(text);
		this.name.moveCursorToEnd(false);
		this.name.setHighlightPos(0);
		this.addRenderableWidget(this.name);

		String service = !this.station.trainHere() ? "no_train" : this.station.inService() ? "stop_service" : "start_service";
		Button serviceButton = Button.builder(Component.translatable("screen.narrowgauge.station." + service), button -> this.finish(true))
			.bounds(left, top + 30, WIDTH, 20).build();
		serviceButton.active = this.station.trainHere();
		this.addRenderableWidget(serviceButton);
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.finish(false)).bounds(left, top + 54, WIDTH, 20).build());
	}

	@Override
	protected void setInitialFocus() {
		this.setInitialFocus(this.name);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.getFocused() == this.name && event.isConfirmation()) {
			this.finish(false);
			return true;
		}
		return super.keyPressed(event);
	}

	private void finish(boolean toggleService) {
		ClientPlayNetworking.send(new StationNetworking.Update(this.station.pos(), this.name.getValue(), toggleService));
		this.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTicks) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTicks);
		graphics.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 72, 0xFFFFFFFF);
		graphics.text(this.font, NAME_LABEL, (this.width - WIDTH) / 2, this.height / 2 - 52, 0xFFA0A0A0);
	}
}
