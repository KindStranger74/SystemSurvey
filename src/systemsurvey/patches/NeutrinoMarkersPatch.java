package systemsurvey.patches;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.CustomEntitySpecAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.OrbitalStationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.SectorEntityToken.VisibilityLevel;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.abilities.GraviticScanAbility;
import com.fs.starfarer.api.impl.campaign.abilities.GraviticScanData;
import com.fs.starfarer.api.impl.campaign.abilities.GraviticScanData.GSPing;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.Misc;

import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;
import patchlib.api.query.FieldQuery;
import patchlib.api.ref.Ref;
import patchlib.api.spec.FieldQuerySpec;
import systemsurvey.SurveyData;

/**
 * In a fully surveyed system, draws a small marker just outside the Neutrino Detector ring for each tick that comes
 * from an object the player has identified (scanned and no longer discoverable), or from a fleet on sensors. A tick
 * without a marker is an unidentified object or an unseen fleet; false readings are already gone there
 * ({@link NeutrinoFalseReadingsPatch}).
 *
 * Runs after vanilla GraviticScanAbility.render and copies its geometry (0.98a-RC8): the ring starts at
 * getRingRadius(), is 75 wide, pulses by up to 10 and bulges outward by min(reading, 750) / 3 * level. A marker
 * fades with the brightness of the ping at its angle, so it pulses with its own tick, and between pings stays at
 * reduced alpha for a short while so it can be pointed at.
 */
@Patch(target = @ClassMatch(subtype = GraviticScanAbility.class))
public class NeutrinoMarkersPatch {

	public static final String JUMP_POINT_ICON = "graphics/icons/jump-point2.png";
	public static final String FLEET_ICON = "graphics/icons/fleet_triangle.png";
	public static final String STATION_ICON = "graphics/icons/station0.png";

	private static final FieldQuerySpec DATA = FieldQuery.create().subtype(GraviticScanData.class).build();
	private static final FieldQuerySpec PINGS = FieldQuery.create().fieldName("pings").build();

	/** vanilla ring: band width, pulse, bulge cap and scale */
	private static final float RING_WIDTH = 75f;
	private static final float RING_PULSE = 10f;
	/** a ping this many degrees or less from an object's bearing counts as its tick */
	private static final float MATCH_DEGREES = 3f;
	/** a marker stays this many days after its last ping, at HELD_ALPHA, so it can be pointed at between pings */
	private static final float HOLD_DAYS = 0.6f;
	private static final float HELD_ALPHA = 0.45f;
	/** entity id to clock timestamp of its last ping; transient, rebuilt as pings come in */
	private static final Map<String, Long> lastPinged = new HashMap<String, Long>();

	/** markers drawn on the last rendered frame; read by the live checks */
	public static int lastMarkerCount = 0;

	/** The marker under the mouse on the last frame, for {@link systemsurvey.NeutrinoMarkerLabel}. */
	public static class Hover {
		public String title;
		public String detail;
		public Color color;
		/** marker centre and half size in UI coordinates */
		public float x, y, half;
		public long nanos;
	}

	public static volatile Hover hover = null;

	/** Set by the live checks to stand in for the mouse, in world coordinates; null uses the real mouse. */
	public static Vector2f testMouse = null;

	/** world position of each marker on the last frame; read by the live checks */
	public static Map<SectorEntityToken, Vector2f> lastPositions = new HashMap<SectorEntityToken, Vector2f>();

	private static final Map<String, SpriteAPI> sprites = new HashMap<String, SpriteAPI>();

	private static class Marker {
		SectorEntityToken entity;
		float angle;
		float radius;
		float alpha;
		String icon;
		Color color;
		boolean circle;
		float scale = 1f;
	}

	@After(target = @MethodMatch(methodName = "render", parameterCount = 2))
	public static void drawMarkers(AfterContext context) {
		if (!context.isMostDerivedCall()) return;
		if (context.getArg(0) == CampaignEngineLayers.ABOVE) {
			lastMarkerCount = 0;
			hover = null;
		}
		if (!SurveyData.getBoolean("systemsurvey_neutrinoMarkers", true)) return;
		if (context.getArg(0) != CampaignEngineLayers.ABOVE) return;
		Object self = context.getSelf();
		if (!(self instanceof GraviticScanAbility)) return;
		GraviticScanAbility ability = (GraviticScanAbility) self;
		CampaignFleetAPI fleet = ability.getFleet();
		if (fleet == null || !fleet.isPlayerFleet() || fleet.isInHyperspace()) return;
		if (!(fleet.getContainingLocation() instanceof StarSystemAPI)) return;
		StarSystemAPI system = (StarSystemAPI) fleet.getContainingLocation();
		if (!SurveyData.isComplete(system)) return;

		float level = ability.getProgressFraction();
		if (level <= 0f) return;
		ViewportAPI viewport = (ViewportAPI) context.getArg(1);
		float alphaMult = viewport.getAlphaMult() * level;
		if (alphaMult <= 0f) return;

		if (!context.hasField(DATA)) return;
		Ref<GraviticScanData> dataRef = context.getField(DATA);
		GraviticScanData data = dataRef.get();
		if (data == null || !context.hasField(PINGS, data)) return;
		Ref<List<GSPing>> pingsRef = context.getField(PINGS, data);
		List<GSPing> pings = pingsRef.get();
		if (pings == null || pings.isEmpty()) return;

		List<Marker> markers = collect(ability, fleet, system, data, pings, level, alphaMult);
		if (markers.isEmpty()) return;

		float size = SurveyData.getFloat("systemsurvey_neutrinoMarkerSize", 16f) * viewport.getViewMult();
		layout(markers, size);
		lastMarkerCount = markers.size();
		Map<SectorEntityToken, Vector2f> where = new HashMap<SectorEntityToken, Vector2f>();
		for (Marker m : markers) where.put(m.entity, position(fleet.getLocation(), m));
		lastPositions = where;
		Marker hovered = findHovered(viewport, fleet.getLocation(), markers, size);
		if (hovered != null) {
			hovered.scale *= 1.35f;
			hovered.alpha = Math.max(hovered.alpha, alphaMult);
		}
		render(fleet.getLocation(), markers, size);
	}

	// ---- hover ----

	private static Marker findHovered(ViewportAPI viewport, Vector2f center, List<Marker> markers, float size) {
		float mx, my;
		if (testMouse != null) {
			mx = testMouse.x;
			my = testMouse.y;
		} else {
			mx = viewport.convertScreenXToWorldX(Global.getSettings().getMouseX());
			my = viewport.convertScreenYToWorldY(Global.getSettings().getMouseY());
		}
		Marker best = null;
		float bestDist = size * 0.75f;
		for (Marker m : markers) {
			Vector2f p = position(center, m);
			float d = Misc.getDistance(p.x, p.y, mx, my);
			if (d <= bestDist) {
				best = m;
				bestDist = d;
			}
		}
		if (best == null) return null;
		Vector2f p = position(center, best);
		Hover h = new Hover();
		h.title = best.entity.getName();
		h.detail = describe(best.entity);
		h.color = best.color;
		h.x = viewport.convertWorldXtoScreenX(p.x);
		h.y = viewport.convertWorldYtoScreenY(p.y);
		h.half = viewport.convertWorldWidthToScreenWidth(size * best.scale * 1.35f) * 0.5f;
		h.nanos = System.nanoTime();
		hover = h;
		return best;
	}

	/** Where a marker sits in world coordinates. */
	private static Vector2f position(Vector2f center, Marker m) {
		Vector2f p = Misc.getUnitVectorAtDegreeAngle(m.angle);
		p.scale(m.radius);
		Vector2f.add(p, center, p);
		return p;
	}

	/** What the object is and why it is marked, e.g. "Station, Tri-Tachyon - identified". */
	public static String describe(SectorEntityToken e) {
		if (e instanceof CampaignFleetAPI) {
			FactionAPI f = e.getFaction();
			String who = f != null && !f.isNeutralFaction() ? ", " + f.getDisplayName() : "";
			return "Fleet" + who + " - on sensors";
		}
		String kind;
		if (e instanceof PlanetAPI) {
			PlanetAPI planet = (PlanetAPI) e;
			kind = planet.isStar() ? "Star" : planet.getTypeNameWithWorld();
			if (kind == null || kind.isEmpty()) kind = planet.isStar() ? "Star" : "Planet";
		} else if (e instanceof JumpPointAPI) {
			kind = "Jump point";
		} else {
			// the game's own word for it: "research station", "orbital habitat", "derelict ship", ...
			CustomEntitySpecAPI spec = e instanceof CustomCampaignEntityAPI ? e.getCustomEntitySpec() : null;
			String noun = spec != null ? spec.getNameInText() : null;
			boolean station = e instanceof OrbitalStationAPI || e.hasTag(Tags.STATION);
			if (station && (noun == null || noun.isEmpty() || !noun.contains("station"))) noun = "station";
			if (noun == null || noun.isEmpty()) noun = "object";
			kind = Misc.ucFirst(noun);
			FactionAPI f = e.getFaction();
			if (station && f != null && !f.isNeutralFaction()) kind += ", " + f.getDisplayName();
			if (e.hasTag(Tags.SALVAGEABLE)) kind += ", salvageable";
		}
		return kind + " - identified";
	}


	// ---- which ticks get a marker ----

	private static List<Marker> collect(GraviticScanAbility ability, CampaignFleetAPI fleet, StarSystemAPI system, GraviticScanData data,
			List<GSPing> pings, float level, float alphaMult) {
		Vector2f loc = fleet.getLocation();
		float ringOuter = ability.getRingRadius() + RING_WIDTH + RING_PULSE;
		Set<String> scanned = SurveyData.getScanned(system);
		List<Marker> result = new ArrayList<Marker>();

		List<SectorEntityToken> sources = new ArrayList<SectorEntityToken>();
		for (SectorEntityToken e : SurveyData.getScannables(system)) {
			if (!scanned.contains(e.getId()) || e.isDiscoverable()) continue;
			sources.add(e);
		}
		for (CampaignFleetAPI other : system.getFleets()) {
			if (other == fleet || !other.isAlive()) continue;
			VisibilityLevel vis = other.getVisibilityLevelToPlayerFleet();
			if (vis == null || vis == VisibilityLevel.NONE) continue;
			sources.add(other);
		}

		com.fs.starfarer.api.campaign.CampaignClockAPI clock = Global.getSector().getClock();
		if (lastPinged.size() > 500) lastPinged.clear();
		for (SectorEntityToken e : sources) {
			if (e.getRadius() <= 0f) continue;
			float angle = Misc.getAngleInDegrees(loc, e.getLocation());
			float brightness = 0f;
			for (GSPing ping : pings) {
				if (Misc.getAngleDiff(ping.angle, angle) > MATCH_DEGREES) continue;
				brightness = Math.max(brightness, ping.fader.getBrightness());
			}
			if (brightness > 0.05f) {
				lastPinged.put(e.getId(), clock.getTimestamp());
			} else {
				// derelicts and stations ping only every ~0.1 days (low-signal ones skip 4 in 5), so a marker that
				// followed its tick exactly would blink out between pings and could not be pointed at
				Long seen = lastPinged.get(e.getId());
				if (seen == null || clock.getElapsedDaysSince(seen) > HOLD_DAYS) continue;
				brightness = HELD_ALPHA;
			}

			Marker m = new Marker();
			m.entity = e;
			m.angle = angle;
			m.alpha = alphaMult * Math.max(HELD_ALPHA, Math.min(1f, brightness * 1.25f));
			// the ring texture fades out before its geometric tip, so sit a little inside it
			float bulge = Math.min(data.getDataAt(angle), 750f) * (250f / 750f) * level * 0.8f;
			m.radius = ringOuter + bulge;
			style(m, e);
			result.add(m);
		}
		return result;
	}

	private static void style(Marker m, SectorEntityToken e) {
		if (e instanceof PlanetAPI) {
			PlanetAPI planet = (PlanetAPI) e;
			m.circle = true;
			Color c = planet.getSpec().getIconColor();
			if (c == null) c = planet.isStar() ? planet.getSpec().getCoronaColor() : planet.getSpec().getPlanetColor();
			m.color = brighten(c != null ? c : Misc.getTextColor());
			m.scale = planet.isStar() ? 0.8f : planet.isGasGiant() ? 0.65f : 0.5f;
			return;
		}
		if (e instanceof CampaignFleetAPI) {
			m.icon = FLEET_ICON;
			m.color = factionColor(e.getFaction());
			m.scale = 0.8f;
			return;
		}
		if (e instanceof JumpPointAPI) {
			m.icon = JUMP_POINT_ICON;
			m.color = Misc.getBasePlayerColor();
			return;
		}
		boolean station = e instanceof OrbitalStationAPI || e.hasTag(Tags.STATION);
		CustomEntitySpecAPI spec = e instanceof CustomCampaignEntityAPI ? e.getCustomEntitySpec() : null;
		String icon = spec != null ? spec.getIconName() : null;
		m.icon = icon != null && !icon.isEmpty() ? icon : station ? STATION_ICON : null;
		if (station && e.getFaction() != null && !e.getFaction().isNeutralFaction()) {
			m.color = factionColor(e.getFaction());
		} else if (spec != null && spec.getIconColor() != null) {
			m.color = spec.getIconColor();
		} else {
			m.color = Misc.getHighlightColor();
		}
		if (m.icon == null) {
			m.circle = true;
			m.scale = 0.45f;
		}
	}

	private static Color factionColor(FactionAPI faction) {
		if (faction == null || faction.isNeutralFaction()) return Misc.getTextColor();
		return faction.getBaseUIColor();
	}

	private static Color brighten(Color c) {
		float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
		return Color.getHSBColor(hsb[0], Math.min(hsb[1], 0.8f), Math.max(hsb[2], 0.85f));
	}

	// ---- keep markers apart ----

	/** Markers closer than one marker width are pushed outward, nearest to the ring first. */
	private static void layout(List<Marker> markers, float size) {
		Collections.sort(markers, new Comparator<Marker>() {
			@Override
			public int compare(Marker a, Marker b) {
				return Float.compare(a.radius, b.radius);
			}
		});
		float gap = size * 1.1f;
		List<Marker> placed = new ArrayList<Marker>();
		for (Marker m : markers) {
			m.radius += gap * 0.5f + size * 0.25f;
			for (int tries = 0; tries < 8; tries++) {
				Marker hit = null;
				for (Marker p : placed) {
					if (distance(m, p) < gap) {
						hit = p;
						break;
					}
				}
				if (hit == null) break;
				m.radius = hit.radius + gap;
			}
			placed.add(m);
		}
	}

	private static float distance(Marker a, Marker b) {
		Vector2f pa = Misc.getUnitVectorAtDegreeAngle(a.angle);
		pa.scale(a.radius);
		Vector2f pb = Misc.getUnitVectorAtDegreeAngle(b.angle);
		pb.scale(b.radius);
		return Misc.getDistance(pa, pb);
	}

	// ---- drawing ----

	private static void render(Vector2f center, List<Marker> markers, float size) {
		GL11.glPushMatrix();
		GL11.glTranslatef(center.x, center.y, 0f);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		for (Marker m : markers) {
			Vector2f p = Misc.getUnitVectorAtDegreeAngle(m.angle);
			p.scale(m.radius);
			float s = size * m.scale;
			if (m.circle) {
				circle(p.x, p.y, s * 0.5f, m.color, m.alpha);
				continue;
			}
			SpriteAPI sprite = sprite(m.icon);
			if (sprite == null || sprite.getTextureId() == 0) {
				circle(p.x, p.y, s * 0.25f, m.color, m.alpha);
				continue;
			}
			sprite.setSize(s, s);
			sprite.setColor(m.color);
			sprite.setAlphaMult(m.alpha);
			sprite.setNormalBlend();
			sprite.renderAtCenter(p.x, p.y);
		}
		GL11.glPopMatrix();
	}

	private static void circle(float x, float y, float r, Color c, float alpha) {
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		int segments = 16;
		// dark rim so a pale dot stays readable over the ring
		GL11.glColor4ub((byte) 0, (byte) 0, (byte) 0, (byte) (160 * alpha));
		fan(x, y, r * 1.3f, segments);
		GL11.glColor4ub((byte) c.getRed(), (byte) c.getGreen(), (byte) c.getBlue(), (byte) (255 * alpha));
		fan(x, y, r, segments);
		GL11.glEnable(GL11.GL_TEXTURE_2D);
	}

	private static void fan(float x, float y, float r, int segments) {
		GL11.glBegin(GL11.GL_TRIANGLE_FAN);
		GL11.glVertex2f(x, y);
		for (int i = 0; i <= segments; i++) {
			double a = Math.PI * 2 * i / segments;
			GL11.glVertex2f(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r);
		}
		GL11.glEnd();
	}

	private static SpriteAPI sprite(String path) {
		if (path == null) return null;
		if (sprites.containsKey(path)) return sprites.get(path);
		SpriteAPI sprite = null;
		try {
			sprite = Global.getSettings().getSprite(path);
		} catch (Throwable t) {
			// missing texture: fall back to a dot
		}
		sprites.put(path, sprite);
		return sprite;
	}

	/** Loads the icons that no map uses on its own, so the first frame can draw them. */
	public static void preload() {
		for (String path : new String[] { JUMP_POINT_ICON, FLEET_ICON, STATION_ICON }) {
			try {
				Global.getSettings().loadTexture(path);
			} catch (Throwable t) {
				Global.getLogger(NeutrinoMarkersPatch.class).warn("could not load " + path, t);
			}
		}
	}
}
