package project;

import studio.StudioApp;
import studio.StudioContext;

import java.awt.Color;
import java.awt.Graphics2D;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Liero 1⅓ — 1:1 translation of Liero 1.33's MAIN_GAME procedures running on
 * three thin hardware shims:
 *   1. LieroVga   (VGA Mode 13h 320x200 8-bit paletted framebuffer + blitters)
 *   2. LieroAudio (SMIX 8-channel 22,050 Hz mixer -> CompactAudio)
 *   3. LieroInput (DOS 177-scancode keyboard matrix + 70 Hz step loop)
 */
public final class LieroOneThirdApp implements StudioApp {

	public enum State {
		MAIN_MENU,
		WEAPON_SELECT,
		IN_GAME
	}

	private StudioContext ctx;
	private Path assetsDir;
	private LieroExeData exe;
	private LieroSprites sprites;
	private LieroSoundBank soundBank;
	private LieroVga vga;
	private LieroAudio audio;
	private LieroInput input;
	private LieroSettings settings;
	private LieroGame game;
	private LieroMenus menus;
	private LieroWeapSel weapSel;
	private State state = State.MAIN_MENU;
	private double accum = 0.0;
	private long ticks = 0;
	private String loadError;

	@Override
	public void init(StudioContext ctx) {
		this.ctx = ctx;
		try {
			this.assetsDir = ctx.assetPath("LIERO.CHR").getParent();
			this.exe = LieroExeData.embedded();
			this.sprites = LieroSprites.load(ctx.assetPath("LIERO.CHR"), ctx.seed());
			this.soundBank = LieroSoundBank.load(ctx.assetPath("LIERO.SND"));
			this.vga = new LieroVga(exe);
			this.audio = new LieroAudio(soundBank);
			this.input = new LieroInput();
			this.settings = new LieroSettings();
			LieroRand optRand = new LieroRand(ctx.seed());
			this.settings.load(ctx.assetPath("LIERO.OPT"), ctx.assetPath("NAMES.DAT"), optRand);

			// Ensure P1 defaults to human-playable WASD + Space + Shift + E if LIERO.OPT had legacy DOS scancodes
			this.settings.wormSettings[0].controller = 0;
			this.settings.wormSettings[1].controller = 1;
			this.game = new LieroGame(exe, sprites, audio, input, vga, settings, ctx.seed());
			this.game.generateOrLoadLevel(assetsDir);
			this.game.startNewGame(assetsDir);
			this.game.gameStarted = false;

			this.menus = new LieroMenus(game, assetsDir);
			this.weapSel = new LieroWeapSel(game);
			this.menus.enter(false);
			this.state = State.MAIN_MENU;
			this.audio.start();

			ctx.log("Liero 1⅓ (1:1) ready: embedded Liero 1.33 parameters (" + exe.exeSize + " B exe), "
					+ exe.weapons.length + " weapons, " + soundBank.count() + " SFX");
		} catch (IOException ex) {
			this.loadError = ex.getMessage();
			ctx.log("Liero 1⅓ asset load failed: " + loadError);
		}
	}

	@Override
	public void step(double dt) {
		ticks++;
		if (game == null) return;
		accum += Math.min(Math.max(dt, 0.0), 0.05);
		double stepDt = 1.0 / 70.0;
		while (accum >= stepDt) {
			tick70Hz();
			accum -= stepDt;
		}
	}

	private void tick70Hz() {
		switch (state) {
			case MAIN_MENU -> {
				LieroMenus.Action act = menus.tick();
				if (act == LieroMenus.Action.NEW_GAME) {
					if (settings.regenerateLevel) {
						game.generateOrLoadLevel(assetsDir);
					}
					game.startNewGame(assetsDir);
					weapSel.begin();
					state = State.WEAPON_SELECT;
				} else if (act == LieroMenus.Action.RESUME_GAME && game.gameStarted) {
					game.resizeForGame();
					state = State.IN_GAME;
				} else if (act == LieroMenus.Action.QUIT_REQUESTED) {
					menus.enter(game.gameStarted);
				}
			}
			case WEAPON_SELECT -> {
				if (input.testKeyOnce(LieroInput.DOS_ESC)) {
					audio.play(27, -1, 0);
					menus.enter(false);
					state = State.MAIN_MENU;
				} else if (weapSel.tick()) {
					// Apply chosen weapons to worms and launch live match
					for (LieroGame.Worm w : game.worms) {
						for (int j = 0; j < LieroSettings.SELECTABLE_WEAPONS; j++) {
							int wid = exe.weapOrder[w.settings.weapons[j]];
							w.weapons[j].id = wid;
							w.weapons[j].ammo = Math.max(1, exe.weapons[wid].ammo);
							w.weapons[j].available = true;
							w.weapons[j].loadingLeft = 0;
						}
					}
					game.gameStarted = true;
					game.resizeForGame();
					state = State.IN_GAME;
				}
			}
			case IN_GAME -> {
				if (input.testKeyOnce(LieroInput.DOS_ESC)) {
					audio.stopAll();
					audio.play(27, -1, 0);
					menus.enter(!game.gameOver);
					state = State.MAIN_MENU;
					return;
				}
				if (game.gameOver && (input.testKeyOnce(LieroInput.DOS_ENTER) || input.testKeyOnce(LieroInput.DOS_SPACE))) {
					audio.stopAll();
					menus.enter(false);
					state = State.MAIN_MENU;
					return;
				}
				if (input.testKeyOnce(LieroInput.DOS_N)) {
					game.generateOrLoadLevel(assetsDir);
					game.startNewGame(assetsDir);
				}
				game.processFrame();
			}
		}
	}

	@Override
	public void render(Graphics2D g, int width, int height) {
		if (game == null || vga == null) {
			g.setColor(Color.BLACK);
			g.fillRect(0, 0, width, height);
			g.setColor(Color.RED);
			g.drawString("LIERO 1⅓ error: " + loadError, 12, 24);
			return;
		}
		switch (state) {
			case MAIN_MENU -> menus.render();
			case WEAPON_SELECT -> weapSel.render();
			case IN_GAME -> game.renderInGame();
		}
		vga.present(g, width, height);
	}

	@Override
	public void onKey(int keyCode, boolean pressed) {
		if (input == null) return;
		input.onJavaKey(keyCode, pressed);
	}

	public State state() {
		return state;
	}

	public LieroGame game() {
		return game;
	}

	public LieroAudio audio() {
		return audio;
	}

	public LieroSettings settings() {
		return settings;
	}

	@Override
	public String statusLine() {
		if (loadError != null) return "ERROR: " + loadError;
		if (game == null) return "INIT";
		return switch (state) {
			case MAIN_MENU -> "LIERO 1⅓ | MAIN MENU (ENTER: PLAY, ARROWS: NAV, ESC: BACK)";
			case WEAPON_SELECT -> "LIERO 1⅓ | WEAPON SELECT (ARROWS: PICK, SPACE/ENTER: READY)";
			case IN_GAME -> "LIERO 1⅓ | " + game.settings.splitCols + "X" + game.settings.splitRows + " | P1 "
					+ game.worms.get(0).kills + " - " + game.worms.get(1).kills + " P2 (ESC: MENU)";
		};
	}

	@Override
	public double metric(String key) {
		if ("ticks".equals(key)) return ticks;
		if (game == null) return Double.NaN;
		return switch (key) {
			case "cycles" -> game.cycles;
			case "state" -> state.ordinal();
			case "p1_health" -> game.worms.get(0).health;
			case "p2_health" -> game.worms.get(1).health;
			case "p1_kills" -> game.worms.get(0).kills;
			case "p2_kills" -> game.worms.get(1).kills;
			case "sfx_played" -> audio != null ? audio.totalPlayed() : 0.0;
			default -> Double.NaN;
		};
	}

	@Override
	public String selfCheck() {
		if (loadError != null) return "ASSET_ERROR: " + loadError;
		if (exe == null || exe.weapons.length != 40) return "DATA_ERROR: embedded Liero 1.33 weapon table not loaded";
		if (sprites == null || soundBank == null || soundBank.count() < 30) return "ASSET_ERROR: LIERO.CHR/SND incomplete";
		return null;
	}

	@Override
	public void dispose() {
		if (audio != null) {
			audio.close();
		}
	}
}
