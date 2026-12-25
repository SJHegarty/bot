package project;

import studio.StudioApp;
import studio.StudioContext;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.io.IOException;

/**
 * Liero 1⅓ — Runnable Java port decompiled directly from Liero 1.33 (LIERO.EXE + LIERO.CHR + LIERO.SND).
 * Opens cleanly in CompactUi Studio's APP tab with live AI demo combat that hands control to
 * Player 1 as soon as you press WASD / Space / R / C.
 */
public final class LieroOneThirdApp implements StudioApp {

	private StudioContext ctx;
	private LieroExeData exe;
	private LieroSprites sprites;
	private LieroSoundBank sounds;
	private LieroEngine engine;
	private LieroRenderer renderer;
	private double accum = 0.0;
	private long ticks = 0;
	private boolean overviewMode = false;
	private String loadError;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		try {
			this.exe = LieroExeData.load(ctx.assetPath("LIERO.EXE"));
			this.sprites = LieroSprites.load(ctx.assetPath("LIERO.CHR"), ctx.seed());
			this.sounds = LieroSoundBank.load(ctx.assetPath("LIERO.SND"));
			this.engine = new LieroEngine(exe, sprites, ctx.seed());
			this.renderer = new LieroRenderer(exe, sprites);
			// Start in lively CPU vs CPU attract combat until user touches P1 keys
			this.engine.worms[0].cpu = true;
			this.engine.worms[1].cpu = true;
			ctx.log("Liero 1⅓ ready: LIERO.EXE (" + exe.exeSize + " B), " + exe.weapons.length
					+ " weapons, " + sounds.count() + " SFX");
		} catch (IOException ex) {
			this.loadError = ex.getMessage();
			ctx.log("Liero 1⅓ asset load failed: " + loadError);
		}
	}

	@Override
	public void step(double dt) {
		ticks++;
		if (engine == null) return;
		accum += Math.min(Math.max(dt, 0.0), 0.05);
		double stepDt = 1.0 / 70.0;
		while (accum >= stepDt) {
			engine.tick();
			accum -= stepDt;
		}
	}

	@Override
	public void render(Graphics2D g, int width, int height) {
		if (renderer == null || engine == null) {
			g.setColor(Color.BLACK);
			g.fillRect(0, 0, width, height);
			g.setColor(Color.RED);
			g.drawString("LIERO 1⅓ error: " + loadError, 12, 24);
			return;
		}
		renderer.render(g, width, height, engine, overviewMode);
	}

	@Override
	public void onKey(int keyCode, boolean pressed) {
		if (engine == null) return;
		LieroEngine.Worm p1 = engine.worms[0];
		LieroEngine.Worm p2 = engine.worms[1];

		// Any P1 combat key hands control immediately from AI demo to Human Player 1
		if (pressed && isP1Key(keyCode) && p1.cpu) {
			p1.cpu = false;
			p1.name = "PLAYER 1";
			engine.eventBanner = "PLAYER 1 TOOK CONTROL";
			engine.bannerTimer = 140;
		}

		switch (keyCode) {
			case KeyEvent.VK_A -> p1.keyLeft = pressed;
			case KeyEvent.VK_D -> p1.keyRight = pressed;
			case KeyEvent.VK_W -> p1.keyUp = pressed;
			case KeyEvent.VK_S -> p1.keyDown = pressed;
			case KeyEvent.VK_SPACE, KeyEvent.VK_F -> p1.keyFire = pressed;
			case KeyEvent.VK_X, KeyEvent.VK_Z -> p1.keyJump = pressed;
			case KeyEvent.VK_E -> p1.keyChange = pressed;
			case KeyEvent.VK_Q -> {
				if (pressed) p1.currentWeapon = (p1.currentWeapon + LieroEngine.SELECTABLE_WEAPONS - 1) % LieroEngine.SELECTABLE_WEAPONS;
			}
			case KeyEvent.VK_R, KeyEvent.VK_SHIFT -> p1.keyRope = pressed;
			case KeyEvent.VK_C -> p1.keyDig = pressed;
			case KeyEvent.VK_1 -> { if (pressed) p1.currentWeapon = 0; }
			case KeyEvent.VK_2 -> { if (pressed) p1.currentWeapon = 1; }
			case KeyEvent.VK_3 -> { if (pressed) p1.currentWeapon = 2; }
			case KeyEvent.VK_4 -> { if (pressed) p1.currentWeapon = 3; }
			case KeyEvent.VK_5 -> { if (pressed) p1.currentWeapon = 4; }

			// Player 2 keys (if human)
			case KeyEvent.VK_LEFT -> { if (!p2.cpu) p2.keyLeft = pressed; }
			case KeyEvent.VK_RIGHT -> { if (!p2.cpu) p2.keyRight = pressed; }
			case KeyEvent.VK_UP -> { if (!p2.cpu) p2.keyUp = pressed; }
			case KeyEvent.VK_DOWN -> { if (!p2.cpu) p2.keyDown = pressed; }
			case KeyEvent.VK_ENTER, KeyEvent.VK_M -> { if (!p2.cpu) p2.keyFire = pressed; }
			case KeyEvent.VK_COMMA -> { if (!p2.cpu) p2.keyJump = pressed; }
			case KeyEvent.VK_PERIOD -> { if (!p2.cpu) p2.keyRope = pressed; }
			case KeyEvent.VK_SLASH -> { if (!p2.cpu) p2.keyChange = pressed; }

			// Utility hotkeys
			case KeyEvent.VK_TAB -> { if (pressed) overviewMode = !overviewMode; }
			case KeyEvent.VK_N -> { if (pressed) engine.newMatch(); }
			case KeyEvent.VK_G -> { if (pressed) engine.randomizeWeapons(); }
			case KeyEvent.VK_P -> {
				if (pressed) {
					p2.cpu = !p2.cpu;
					p2.name = p2.cpu ? "CPU WORM" : "PLAYER 2";
					engine.eventBanner = "P2 MODE: " + (p2.cpu ? "CPU AI" : "HUMAN (ARROWS+ENTER)");
					engine.bannerTimer = 150;
				}
			}
			default -> {}
		}
	}

	private static boolean isP1Key(int code) {
		return code == KeyEvent.VK_A || code == KeyEvent.VK_D || code == KeyEvent.VK_W
				|| code == KeyEvent.VK_S || code == KeyEvent.VK_SPACE || code == KeyEvent.VK_F
				|| code == KeyEvent.VK_X || code == KeyEvent.VK_R || code == KeyEvent.VK_C;
	}

	@Override
	public void onControl(String id, Object value) {
		if (engine == null || id == null) return;
		if ("new_level".equals(id)) engine.newMatch();
		else if ("random_weapons".equals(id)) engine.randomizeWeapons();
		else if ("overview".equals(id) && value instanceof Boolean b) overviewMode = b;
	}

	@Override
	public double metric(String key) {
		if ("ticks".equals(key)) return ticks;
		if (engine == null) return Double.NaN;
		if ("weapons".equals(key)) return exe.weapons.length;
		if ("shots".equals(key)) return engine.shotsFired;
		if ("explosions".equals(key)) return engine.explosionsTriggered;
		if ("p1_kills".equals(key)) return engine.worms[0].kills;
		if ("p2_kills".equals(key)) return engine.worms[1].kills;
		return Double.NaN;
	}

	@Override
	public String selfCheck() {
		if (loadError != null || exe == null || engine == null) {
			return "LOAD_ERROR: " + loadError;
		}
		if (exe.weapons.length != 40) {
			return "TABLE_ERROR: expected 40 weapons from LIERO.EXE, got " + exe.weapons.length;
		}
		return null;
	}

	@Override
	public String statusLine() {
		if (engine == null) return "LIERO 1⅓ | ERROR";
		return "LIERO 1⅓ | " + engine.worms[0].kills + "-" + engine.worms[1].kills
				+ " | SHOTS " + engine.shotsFired + " | 40 WEAPONS (LIERO.EXE 1.33)";
	}
}
