package project;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 non-blocking translation of Liero 1.33's Menu / MenuItem (menu.cpp) and
 * Main Menu / Options / Player 1 & 2 / Weapon Options screens (gfx.cpp).
 */
public final class LieroMenus {

	public enum Action {
		NONE,
		NEW_GAME,
		RESUME_GAME,
		QUIT_REQUESTED
	}

	public enum SubScreen {
		MAIN,
		OPTIONS,
		PLAYER1,
		PLAYER2,
		WEAPON_OPTIONS
	}

	public static final class MenuItem {
		public int colour;
		public int disColour;
		public String text;

		public MenuItem(int colour, int disColour, String text) {
			this.colour = colour;
			this.disColour = disColour;
			this.text = text;
		}

		public void draw(LieroVga vga, LieroExeData exe, int x, int y, boolean selected, boolean disabled, boolean centered) {
			int wid = vga.getTextWidth(exe, text);
			if (centered) {
				x -= (wid >> 1);
			}
			if (selected) {
				vga.drawRoundedBox(x, y, 0, 7, wid);
			} else {
				vga.drawText(exe, text, x + 3, y + 2, 0);
			}
			int c = disabled ? disColour : (selected ? 168 : colour);
			vga.drawText(exe, text, x + 2, y + 1, c);
		}
	}

	public static final class Menu {
		public final List<MenuItem> items = new ArrayList<>();
		public int itemHeight = 8;
		public boolean centered;

		public Menu(boolean centered) {
			this.centered = centered;
		}

		public void draw(LieroVga vga, LieroExeData exe, int x, int y, boolean disabled, int selection, int firstItem, int lastItem) {
			int last = lastItem < 0 ? items.size() - 1 : Math.min(lastItem, items.size() - 1);
			int cy = y;
			for (int c = firstItem; c <= last; c++) {
				if (disabled) {
					items.get(c).draw(vga, exe, x, cy, false, true, centered);
				} else {
					items.get(c).draw(vga, exe, x, cy, c == selection, false, centered);
				}
				cy += itemHeight;
			}
		}
	}

	private static final String[] GAME_MODE_NAMES = {
		"KILL'EM ALL",
		"GAME OF TAG",
		"CAPTURE THE FLAG",
		"SIMPLE CTF"
	};
	private static final String[] GAME_MODE_SPEC = {"LIVES", "TIME TO LOSE", "FLAGS TO WIN"};
	private static final String[] ON_OFF = {"OFF", "ON"};
	private static final String[] CONTROLLERS = {"HUMAN", "CPU"};
	private static final String[] WEAP_STATES = {"AVAILABLE", "BONUS", "BANNED"};

	private final LieroGame game;
	private final Path assetsDir;
	private final Menu mainMenu = new Menu(false);
	private final Menu settingsMenu = new Menu(false);
	private final Menu settingsValues = new Menu(true);
	private final Menu playerMenu = new Menu(false);
	private final Menu playerValues = new Menu(true);

	public SubScreen subScreen = SubScreen.MAIN;
	public int firstMenuItem = 1; // 1 = hide RESUME GAME until a match has started; 0 = show RESUME GAME
	public int mainSel = 1;
	public int optSel = 0;
	public int playerSel = 0;
	public int weapSel = 0;
	public int weapTop = 0;
	private int fadeValue = 0;
	private int menuCyclic = 0;
	private String statusNote = "";

	public LieroMenus(LieroGame game, Path assetsDir) {
		this.game = game;
		this.assetsDir = assetsDir;
		for (LieroExeData.MenuEntry e : game.exe.mainMenuEntries) {
			mainMenu.items.add(new MenuItem(e.colour, e.disColour, e.text));
		}
		for (LieroExeData.MenuEntry e : game.exe.settingsMenuEntries) {
			settingsMenu.items.add(new MenuItem(e.colour, e.disColour, e.text));
		}
		settingsMenu.items.add(new MenuItem(48, 7, "SPLITSCREEN COLS"));
		settingsMenu.items.add(new MenuItem(48, 7, "SPLITSCREEN ROWS"));
		for (int i = 0; i < 17; i++) {
			settingsValues.items.add(new MenuItem(48, 7, ""));
		}
		for (LieroExeData.MenuEntry e : game.exe.playerMenuEntries) {
			playerMenu.items.add(new MenuItem(e.colour, e.disColour, e.text));
		}
		for (int i = 0; i < 13; i++) {
			playerValues.items.add(new MenuItem(48, 7, ""));
		}
		updateSettingsMenu();
	}

	public void enter(boolean canResume) {
		this.firstMenuItem = canResume ? 0 : 1;
		this.mainSel = canResume ? 0 : 1;
		this.subScreen = SubScreen.MAIN;
		this.fadeValue = 0;
		this.statusNote = "";
		game.renderMenuBackdrop();
		game.vga.fillRect(0, 151, 160, 7, 0);
		game.vga.drawText(game.exe, "LIERO 1.33  (C) 1998-99 METSA-ELAIN", 2, 152, 19);
		game.vga.freezeScreen();
		updateSettingsMenu();
	}

	public Action tick() {
		menuCyclic = (menuCyclic + 1) % 5;
		game.vga.origpal.rotate(168, 174);
		if (fadeValue < 32) {
			fadeValue += 2;
			if (fadeValue > 32) fadeValue = 32;
		}
		game.vga.pal.copyFrom(game.vga.origpal);
		if (fadeValue < 32) {
			game.vga.pal.fade(fadeValue);
		}
		game.vga.activatePalette();

		return switch (subScreen) {
			case MAIN -> tickMain();
			case OPTIONS -> tickOptions();
			case PLAYER1 -> tickPlayer(0);
			case PLAYER2 -> tickPlayer(1);
			case WEAPON_OPTIONS -> tickWeaponOptions();
		};
	}

	private Action tickMain() {
		if (game.input.testKeyOnce(LieroInput.DOS_UP)) {
			game.audio.play(26, -1, 0);
			mainSel--;
			if (mainSel < firstMenuItem) mainSel = mainMenu.items.size() - 1;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_DOWN)) {
			game.audio.play(25, -1, 0);
			mainSel++;
			if (mainSel >= mainMenu.items.size()) mainSel = firstMenuItem;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_F5)) {
			saveOptions();
		}
		if (game.input.testKeyOnce(LieroInput.DOS_F6)) {
			loadOptions();
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ENTER) || game.input.testKeyOnce(LieroInput.DOS_KP_ENTER)
				|| game.input.testKeyOnce(LieroInput.DOS_SPACE)) {
			game.audio.play(27, -1, 0);
			return switch (mainSel) {
				case 0 -> Action.RESUME_GAME;
				case 1 -> Action.NEW_GAME;
				case 2 -> {
					subScreen = SubScreen.OPTIONS;
					optSel = 0;
					updateSettingsMenu();
					yield Action.NONE;
				}
				case 3 -> Action.QUIT_REQUESTED;
				default -> Action.NONE;
			};
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ESC) && firstMenuItem == 0) {
			game.audio.play(27, -1, 0);
			return Action.RESUME_GAME;
		}
		return Action.NONE;
	}

	private Action tickOptions() {
		if (game.input.testKeyOnce(LieroInput.DOS_UP)) {
			game.audio.play(26, -1, 0);
			optSel = (optSel - 1 + settingsMenu.items.size()) % settingsMenu.items.size();
		}
		if (game.input.testKeyOnce(LieroInput.DOS_DOWN)) {
			game.audio.play(25, -1, 0);
			optSel = (optSel + 1) % settingsMenu.items.size();
		}
		if (game.input.testKeyOnce(LieroInput.DOS_LEFT)) {
			game.audio.play(25, -1, 0);
			settingLeftRight(-1, optSel);
			updateSettingsMenu();
		}
		if (game.input.testKeyOnce(LieroInput.DOS_RIGHT)) {
			game.audio.play(26, -1, 0);
			settingLeftRight(1, optSel);
			updateSettingsMenu();
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ENTER) || game.input.testKeyOnce(LieroInput.DOS_KP_ENTER)) {
			game.audio.play(27, -1, 0);
			if (optSel == 12) {
				subScreen = SubScreen.PLAYER1;
				playerSel = 0;
				updatePlayerMenu(0);
			} else if (optSel == 13) {
				subScreen = SubScreen.PLAYER2;
				playerSel = 0;
				updatePlayerMenu(1);
			} else if (optSel == 14) {
				subScreen = SubScreen.WEAPON_OPTIONS;
				weapSel = 0;
				weapTop = 0;
			} else if (optSel == OPT_SPLIT_COLS || optSel == OPT_SPLIT_ROWS) {
				settingLeftRight(1, optSel);
				updateSettingsMenu();
			} else {
				settingLeftRight(1, optSel);
				updateSettingsMenu();
			}
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ESC)) {
			game.audio.play(27, -1, 0);
			subScreen = SubScreen.MAIN;
		}
		return Action.NONE;
	}

	private Action tickPlayer(int player) {
		LieroSettings.WormSettings ws = game.settings.wormSettings[player];
		if (game.input.testKeyOnce(LieroInput.DOS_UP)) {
			game.audio.play(26, -1, 0);
			playerSel = (playerSel - 1 + 13) % 13;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_DOWN)) {
			game.audio.play(25, -1, 0);
			playerSel = (playerSel + 1) % 13;
		}
		if (menuCyclic == 0 || game.input.testKeyOnce(LieroInput.DOS_LEFT) || game.input.testKeyOnce(LieroInput.DOS_RIGHT)) {
			boolean left = game.input.testKey(LieroInput.DOS_LEFT);
			boolean right = game.input.testKey(LieroInput.DOS_RIGHT);
			if (playerSel == 1) {
				if (left && ws.health > 10) ws.health -= 10;
				if (right && ws.health < 1000) ws.health += 10;
				updatePlayerMenu(player);
			} else if (playerSel >= 2 && playerSel <= 4) {
				int ch = playerSel - 2;
				if (left && ws.rgb[ch] > 0) ws.rgb[ch]--;
				if (right && ws.rgb[ch] < 63) ws.rgb[ch]++;
				game.applyWormColours();
				updatePlayerMenu(player);
			} else if (playerSel == 12) {
				if (left || right) {
					game.input.releaseKey(LieroInput.DOS_LEFT);
					game.input.releaseKey(LieroInput.DOS_RIGHT);
					ws.controller = (ws.controller + 1) & 1;
					updatePlayerMenu(player);
				}
			}
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ENTER) || game.input.testKeyOnce(LieroInput.DOS_KP_ENTER)) {
			if (playerSel == 12) {
				ws.controller = (ws.controller + 1) & 1;
				updatePlayerMenu(player);
			}
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ESC)) {
			game.audio.play(27, -1, 0);
			subScreen = SubScreen.OPTIONS;
		}
		return Action.NONE;
	}

	private Action tickWeaponOptions() {
		if (game.input.testKeyOnce(LieroInput.DOS_UP)) {
			game.audio.play(26, -1, 0);
			if (weapSel > 0) weapSel--;
			if (weapTop > weapSel) weapTop = weapSel;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_DOWN)) {
			game.audio.play(25, -1, 0);
			if (weapSel < 39) weapSel++;
			if (weapTop + 13 < weapSel) weapTop = weapSel - 13;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_LEFT)) {
			game.audio.play(25, -1, 0);
			int wid = game.exe.weapOrder[weapSel];
			game.settings.weapTable[wid] = (game.settings.weapTable[wid] + 2) % 3;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_RIGHT) || game.input.testKeyOnce(LieroInput.DOS_ENTER)) {
			game.audio.play(26, -1, 0);
			int wid = game.exe.weapOrder[weapSel];
			game.settings.weapTable[wid] = (game.settings.weapTable[wid] + 1) % 3;
		}
		if (game.input.testKeyOnce(LieroInput.DOS_ESC)) {
			int avail = 0;
			for (int i = 0; i < 40; i++) {
				if (game.settings.weapTable[i] == 0) avail++;
			}
			if (avail > 0) {
				game.audio.play(27, -1, 0);
				subScreen = SubScreen.OPTIONS;
			}
		}
		return Action.NONE;
	}

	public static final int OPT_SPLIT_COLS = 15;
	public static final int OPT_SPLIT_ROWS = 16;

	/** Changes one splitscreen dimension, keeping at least 2 cells (1x1 becomes 2x1 / 1x2). */
	private void changeSplit(int delta, boolean cols) {
		LieroSettings s = game.settings;
		if (cols) {
			int c = s.splitCols + delta;
			if (c > LieroSettings.MAX_SPLIT) c = 1;
			if (c < 1) c = LieroSettings.MAX_SPLIT;
			int r = s.splitRows;
			if (c * r < 2) r = 2;
			s.setSplitGrid(c, r);
		} else {
			int r = s.splitRows + delta;
			if (r > LieroSettings.MAX_SPLIT) r = 1;
			if (r < 1) r = LieroSettings.MAX_SPLIT;
			int c = s.splitCols;
			if (c * r < 2) c = 2;
			s.setSplitGrid(c, r);
		}
		game.syncSplitGrid();
	}

	private void settingLeftRight(int delta, int item) {
		LieroSettings s = game.settings;
		switch (item) {
			case 0 -> s.gameMode = (s.gameMode + delta + 4) % 4;
			case 1 -> {
				if (s.gameMode == LieroSettings.GM_KILL_EM_ALL) {
					s.lives = Math.max(1, Math.min(999, s.lives + delta));
				} else if (s.gameMode == LieroSettings.GM_GAME_OF_TAG) {
					s.timeToLose = Math.max(10, Math.min(3600, s.timeToLose + delta * 10));
				} else {
					s.flagsToWin = Math.max(1, Math.min(999, s.flagsToWin + delta));
				}
			}
			case 2 -> s.loadingTime = Math.max(0, Math.min(999, s.loadingTime + delta * 10));
			case 3 -> s.maxBonuses = Math.max(0, Math.min(99, s.maxBonuses + delta));
			case 4 -> s.namesOnBonuses = !s.namesOnBonuses;
			case 5 -> s.map = !s.map;
			case 6 -> s.blood = Math.max(0, Math.min(500, s.blood + delta * 10));
			case 7 -> s.randomLevel = !s.randomLevel;
			case 8 -> s.regenerateLevel = !s.regenerateLevel;
			case 9 -> s.shadow = !s.shadow;
			case 10 -> s.screenSync = !s.screenSync;
			case 11 -> s.loadChange = !s.loadChange;
			case OPT_SPLIT_COLS -> changeSplit(delta, true);
			case OPT_SPLIT_ROWS -> changeSplit(delta, false);
			default -> {}
		}
	}

	public void updateSettingsMenu() {
		LieroSettings s = game.settings;
		settingsValues.items.get(0).text = GAME_MODE_NAMES[s.gameMode];
		if (s.gameMode == LieroSettings.GM_KILL_EM_ALL) {
			settingsMenu.items.get(1).text = GAME_MODE_SPEC[0];
			settingsValues.items.get(1).text = Integer.toString(s.lives);
		} else if (s.gameMode == LieroSettings.GM_GAME_OF_TAG) {
			settingsMenu.items.get(1).text = GAME_MODE_SPEC[1];
			settingsValues.items.get(1).text = LieroGame.timeToString(s.timeToLose);
		} else {
			settingsMenu.items.get(1).text = GAME_MODE_SPEC[2];
			settingsValues.items.get(1).text = Integer.toString(s.flagsToWin);
		}
		settingsValues.items.get(2).text = s.loadingTime + "%";
		settingsValues.items.get(3).text = Integer.toString(s.maxBonuses);
		settingsValues.items.get(4).text = ON_OFF[s.namesOnBonuses ? 1 : 0];
		settingsValues.items.get(5).text = ON_OFF[s.map ? 1 : 0];
		settingsValues.items.get(6).text = s.blood + "%";
		settingsValues.items.get(7).text = s.randomLevel ? "RANDOM" : ("\"" + s.levelFile + "\"");
		settingsValues.items.get(8).text = ON_OFF[s.regenerateLevel ? 1 : 0];
		settingsValues.items.get(9).text = ON_OFF[s.shadow ? 1 : 0];
		settingsValues.items.get(10).text = ON_OFF[s.screenSync ? 1 : 0];
		settingsValues.items.get(11).text = ON_OFF[s.loadChange ? 1 : 0];
		settingsValues.items.get(OPT_SPLIT_COLS).text = Integer.toString(s.splitCols);
		settingsValues.items.get(OPT_SPLIT_ROWS).text = s.splitRows + " (" + s.splitCols + "X" + s.splitRows
				+ "=" + s.wormCount() + ")";
	}

	public void updatePlayerMenu(int player) {
		LieroSettings.WormSettings ws = game.settings.wormSettings[player];
		playerValues.items.get(0).text = ws.name;
		playerValues.items.get(1).text = ws.health + "%";
		playerValues.items.get(2).text = Integer.toString(ws.rgb[0]);
		playerValues.items.get(3).text = Integer.toString(ws.rgb[1]);
		playerValues.items.get(4).text = Integer.toString(ws.rgb[2]);
		for (int i = 0; i < 7; i++) {
			playerValues.items.get(5 + i).text = LieroInput.dosKeyName(ws.controls[i]);
		}
		playerValues.items.get(12).text = CONTROLLERS[ws.controller & 1];
	}

	private void saveOptions() {
		if (assetsDir == null) return;
		try {
			game.settings.save(assetsDir.resolve("LIERO.OPT"));
			statusNote = "SAVED LIERO.OPT";
		} catch (IOException ex) {
			statusNote = "SAVE FAILED";
		}
	}

	private void loadOptions() {
		if (assetsDir == null) return;
		if (game.settings.load(assetsDir.resolve("LIERO.OPT"), assetsDir.resolve("NAMES.DAT"), game.rand)) {
			game.applyWormColours();
			game.syncSplitGrid();
			updateSettingsMenu();
			statusNote = "LOADED LIERO.OPT";
		}
	}

	public void render() {
		LieroVga vga = game.vga;
		LieroExeData exe = game.exe;
		vga.restoreFrozenScreen();

		// Draw basic menu footer hints on left viewport
		String curOpt = statusNote.isEmpty() ? "OPTIONS: LIERO.OPT" : statusNote;
		vga.drawText(exe, curOpt, 36, 66, 0);
		vga.drawText(exe, curOpt, 35, 65, 147);
		vga.drawText(exe, "F5 - SAVE OPTIONS", 36, 74, 0);
		vga.drawText(exe, "F5 - SAVE OPTIONS", 36, 73, 10);
		vga.drawText(exe, "F6 - LOAD OPTIONS", 36, 81, 0);
		vga.drawText(exe, "F6 - LOAD OPTIONS", 36, 80, 10);

		boolean mainFocused = (subScreen == SubScreen.MAIN);
		mainMenu.draw(vga, exe, 53, 20, !mainFocused, mainFocused ? mainSel : -1, firstMenuItem, -1);

		if (subScreen == SubScreen.OPTIONS) {
			settingsMenu.draw(vga, exe, 178, 20, false, optSel, 0, -1);
			settingsValues.draw(vga, exe, 273, 20, false, optSel < 12 ? optSel : -1, 0, -1);
		} else if (subScreen == SubScreen.PLAYER1 || subScreen == SubScreen.PLAYER2) {
			int pIdx = (subScreen == SubScreen.PLAYER1) ? 0 : 1;
			LieroSettings.WormSettings ws = game.settings.wormSettings[pIdx];
			playerMenu.draw(vga, exe, 178, 20, false, playerSel, 0, -1);
			playerValues.draw(vga, exe, 273, 20, false, playerSel, 0, -1);
			for (int o = 2; o <= 4; o++) {
				int ypos = o << 3;
				int rgbVal = ws.rgb[o - 2];
				vga.drawRoundedBox(202, ypos + 20, o == playerSel ? 168 : 0, 7, Math.max(1, rgbVal - 1));
				vga.fillRect(203, ypos + 21, rgbVal, 5, ws.colour);
			}
			vga.drawRoundedBox(163, 19, 0, 12, 11);
			vga.blitImage(game.sprites.worm[pIdx][1][2], 163, 20, 16, 16);
		} else if (subScreen == SubScreen.WEAPON_OPTIONS) {
			vga.drawRoundedBox(178, 12, 0, 134, 136);
			for (int row = 0; row < 14; row++) {
				int idx = weapTop + row;
				if (idx >= 40) break;
				int wid = exe.weapOrder[idx];
				int y = 20 + row * 8;
				boolean sel = (idx == weapSel);
				String name = exe.weapons[wid].name;
				String stateStr = WEAP_STATES[game.settings.weapTable[wid]];
				if (sel) {
					vga.drawRoundedBox(182, y - 1, 0, 7, 126);
				}
				vga.drawText(exe, name, 184, y, sel ? 168 : 48);
				int sw = vga.getTextWidth(exe, stateStr);
				vga.drawText(exe, stateStr, 306 - sw, y, sel ? 168 : 7);
			}
		}
	}
}
