package systemsurvey;

import java.awt.Color;

import org.lwjgl.opengl.GL11;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.listeners.CampaignUIRenderingListener;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;

import systemsurvey.patches.NeutrinoMarkersPatch;

/**
 * Names the Neutrino Detector marker under the mouse: the object's name in its marker colour, and below it what the
 * object is and why it is marked ("Station, Tri-Tachyon - identified"). Drawn in UI coordinates, below tooltips.
 */
public class NeutrinoMarkerLabel implements CampaignUIRenderingListener {

	/** a hover older than this is from a frame where the ring was not drawn */
	private static final long STALE_NANOS = 150_000_000L;
	private static final float PAD = 5f;

	private transient LabelAPI title;
	private transient LabelAPI detail;
	private transient String titleText;
	private transient String detailText;

	@Override
	public void renderInUICoordsBelowUI(ViewportAPI viewport) {
	}

	@Override
	public void renderInUICoordsAboveUIAndTooltips(ViewportAPI viewport) {
	}

	@Override
	public void renderInUICoordsAboveUIBelowTooltips(ViewportAPI viewport) {
		try {
			render();
		} catch (Throwable t) {
			Global.getLogger(NeutrinoMarkerLabel.class).warn("neutrino marker label failed", t);
		}
	}

	private void render() {
		NeutrinoMarkersPatch.Hover h = NeutrinoMarkersPatch.hover;
		if (h == null || System.nanoTime() - h.nanos > STALE_NANOS) return;
		CampaignUIAPI ui = Global.getSector().getCampaignUI();
		if (ui == null || ui.isShowingDialog() || ui.isShowingMenu() || ui.getCurrentCoreTab() != null || ui.isHideUI()) return;

		if (title == null || !h.title.equals(titleText)) {
			title = Global.getSettings().createLabel(h.title, Fonts.DEFAULT_SMALL);
			titleText = h.title;
		}
		if (detail == null || !h.detail.equals(detailText)) {
			detail = Global.getSettings().createLabel(h.detail, Fonts.DEFAULT_SMALL);
			detail.setColor(Misc.getGrayColor());
			detailText = h.detail;
		}
		title.setColor(h.color != null ? h.color : Misc.getTextColor());

		float tw = Global.getSettings().computeStringWidth(h.title, Fonts.DEFAULT_SMALL);
		float dw = Global.getSettings().computeStringWidth(h.detail, Fonts.DEFAULT_SMALL);
		float lh = title.computeTextHeight("Ag");
		float w = (float) Math.ceil(Math.max(tw, dw)) + 2f;
		float bw = w + PAD * 2f;
		float bh = lh * 2f + PAD * 2f + 2f;

		// right of the marker, flipped left near the screen edge
		float sw = Global.getSettings().getScreenWidth();
		float sh = Global.getSettings().getScreenHeight();
		float bx = h.x + h.half + 6f;
		if (bx + bw > sw - 4f) bx = h.x - h.half - 6f - bw;
		float by = h.y - bh / 2f;
		by = Math.max(4f, Math.min(by, sh - bh - 4f));
		bx = (float) Math.floor(bx);
		by = (float) Math.floor(by);

		box(bx, by, bw, bh);
		// label positions are bottom left in UI coordinates
		title.getPosition().setSize(w, lh);
		title.getPosition().setLocation(bx + PAD, by + PAD + lh + 2f);
		title.render(1f);
		detail.getPosition().setSize(w, lh);
		detail.getPosition().setLocation(bx + PAD, by + PAD);
		detail.render(1f);
	}

	private static void box(float x, float y, float w, float h) {
		Color border = Global.getSettings().getColor("widgetBorderColorBright");
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		GL11.glColor4f(0f, 0f, 0f, 0.8f);
		GL11.glBegin(GL11.GL_QUADS);
		GL11.glVertex2f(x, y);
		GL11.glVertex2f(x + w, y);
		GL11.glVertex2f(x + w, y + h);
		GL11.glVertex2f(x, y + h);
		GL11.glEnd();
		GL11.glColor4ub((byte) border.getRed(), (byte) border.getGreen(), (byte) border.getBlue(), (byte) 200);
		GL11.glBegin(GL11.GL_LINE_LOOP);
		GL11.glVertex2f(x + 0.5f, y + 0.5f);
		GL11.glVertex2f(x + w - 0.5f, y + 0.5f);
		GL11.glVertex2f(x + w - 0.5f, y + h - 0.5f);
		GL11.glVertex2f(x + 0.5f, y + h - 0.5f);
		GL11.glEnd();
		GL11.glEnable(GL11.GL_TEXTURE_2D);
	}
}
