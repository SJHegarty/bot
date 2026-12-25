package project;

/**
 * 1:1 non-blocking translation of Liero 1.33's Weapon Selection screen (weapsel.cpp).
 * Both players choose 5 weapons from all 40 weapons in LIERO.EXE's weapOrder,
 * respecting weapTable availability, with Randomize, Done, and CPU auto-ready.
 */
public final class LieroWeapSel {

	private final LieroGame game;
	private final LieroMenus.Menu[] menus = {new LieroMenus.Menu(false), new LieroMenus.Menu(false)};
	private final int[] curSel = new int[2];
	private final boolean[] isReady = new boolean[2];
	private int fadeValue = 0;

	public LieroWeapSel(LieroGame game) {
		this.game = game;
	}

	public void begin() {
		int enabledWeaps = 0;
		for (int i = 0; i < 40; i++) {
			if (game.settings.weapTable[i] == 0) enabledWeaps++;
		}
		if (enabledWeaps == 0) {
			game.settings.weapTable[0] = 0;
			enabledWeaps = 1;
		}
		boolean enoughWeapons = enabledWeaps >= LieroSettings.SELECTABLE_WEAPONS;

		for (int i = 0; i < 2; i++) {
			menus[i].items.clear();
			boolean[] weapUsed = new boolean[40];
			LieroGame.Worm worm = game.worms.get(i);
			LieroSettings.WormSettings ws = worm.settings;

			menus[i].items.add(new LieroMenus.MenuItem(1, 1, "RANDOMIZE"));

			for (int j = 0; j < LieroSettings.SELECTABLE_WEAPONS; j++) {
				int orderIdx = ws.weapons[j];
				if (orderIdx < 0 || orderIdx >= 40) {
					orderIdx = game.rand.nextInt(40);
				}
				int guard = 0;
				while (guard++ < 200) {
					int w = game.exe.weapOrder[orderIdx];
					if ((!enoughWeapons || !weapUsed[w]) && game.settings.weapTable[w] == 0) {
						break;
					}
					orderIdx = game.rand.nextInt(40);
				}
				ws.weapons[j] = orderIdx;
				int w = game.exe.weapOrder[orderIdx];
				weapUsed[w] = true;
				worm.weapons[j].id = w;
				worm.weapons[j].ammo = Math.max(1, game.exe.weapons[w].ammo);
				worm.weapons[j].available = true;
				worm.weapons[j].loadingLeft = 0;
				worm.weapons[j].delayLeft = 0;
				menus[i].items.add(new LieroMenus.MenuItem(48, 48, game.exe.weapons[w].name));
			}

			menus[i].items.add(new LieroMenus.MenuItem(10, 10, "DONE"));
			worm.currentWeapon = 0;
			curSel[i] = 0;
			isReady[i] = (ws.controller != 0);
		}

		// Freeze backdrop over the newly generated level
		game.renderInGame();
		LieroVga vga = game.vga;
		LieroExeData exe = game.exe;
		String title = "SELECT YOUR WEAPONS";
		vga.drawRoundedBox(114, 2, 0, 7, vga.getTextWidth(exe, title));
		vga.drawText(exe, title, 116, 3, 50);

		for (int i = 0; i < 2; i++) {
			LieroSettings.WormSettings ws = game.settings.wormSettings[i];
			int w = vga.getTextWidth(exe, ws.name);
			vga.drawRoundedBox(ws.selWeapX + 29 - w / 2, 18, 0, 7, w);
			vga.drawText(exe, ws.name, ws.selWeapX + 31 - w / 2, 19, ws.colour + 1);
		}
		String levText = game.settings.randomLevel || game.settings.levelFile.isEmpty()
				? "LEVEL: RANDOM"
				: ("LEVEL: " + game.settings.levelFile);
		vga.drawText(exe, levText, 4, 162, 50);
		vga.freezeScreen();
		fadeValue = 0;
	}

	/**
	 * Advances weapon selection by one 70 Hz tick. Returns true when both players are ready.
	 */
	public boolean tick() {
		game.vga.origpal.rotate(168, 174);
		if (fadeValue < 32) {
			fadeValue += 2;
			if (fadeValue > 32) fadeValue = 32;
		}
		game.vga.pal.copyFrom(game.vga.origpal);
		if (fadeValue < 32) game.vga.pal.fade(fadeValue);
		game.vga.activatePalette();

		// Quick-confirm with Enter if both are CPU or user hits Enter to jump straight into match
		if (game.input.testKeyOnce(LieroInput.DOS_ENTER) || game.input.testKeyOnce(LieroInput.DOS_KP_ENTER)) {
			isReady[0] = true;
			isReady[1] = true;
			game.audio.play(27, -1, 0);
			return true;
		}

		for (int i = 0; i < 2; i++) {
			if (isReady[i]) continue;
			LieroGame.Worm worm = game.worms.get(i);
			LieroSettings.WormSettings ws = worm.settings;
			int weapSlot = curSel[i] - 1;

			if (weapSlot >= 0 && weapSlot < LieroSettings.SELECTABLE_WEAPONS) {
				if (game.input.testKeyOnce(ws.controls[LieroSettings.CTRL_LEFT])
						|| (i == 0 && game.input.testKeyOnce(LieroInput.DOS_LEFT))) {
					game.audio.play(25, -1, 0);
					cycleSlot(i, weapSlot, -1);
				}
				if (game.input.testKeyOnce(ws.controls[LieroSettings.CTRL_RIGHT])
						|| (i == 0 && game.input.testKeyOnce(LieroInput.DOS_RIGHT))) {
					game.audio.play(26, -1, 0);
					cycleSlot(i, weapSlot, 1);
				}
			}

			if (game.input.testKeyOnce(ws.controls[LieroSettings.CTRL_UP])
					|| (i == 0 && game.input.testKeyOnce(LieroInput.DOS_UP))) {
				game.audio.play(26, -1, 0);
				int s = menus[i].items.size();
				curSel[i] = (curSel[i] - 1 + s) % s;
			}
			if (game.input.testKeyOnce(ws.controls[LieroSettings.CTRL_DOWN])
					|| (i == 0 && game.input.testKeyOnce(LieroInput.DOS_DOWN))) {
				game.audio.play(25, -1, 0);
				int s = menus[i].items.size();
				curSel[i] = (curSel[i] + 1) % s;
			}
			if (game.input.testKeyOnce(ws.controls[LieroSettings.CTRL_FIRE])
					|| (i == 0 && game.input.testKeyOnce(LieroInput.DOS_SPACE))) {
				if (curSel[i] == 0) {
					game.audio.play(27, -1, 0);
					randomizePlayer(i);
				} else if (curSel[i] == LieroSettings.SELECTABLE_WEAPONS + 1) {
					game.audio.play(27, -1, 0);
					isReady[i] = true;
				}
			}
		}

		return isReady[0] && isReady[1];
	}

	private void cycleSlot(int player, int slot, int delta) {
		LieroGame.Worm worm = game.worms.get(player);
		LieroSettings.WormSettings ws = worm.settings;
		int idx = ws.weapons[slot];
		for (int t = 0; t < 40; t++) {
			idx = (idx + delta + 40) % 40;
			int wid = game.exe.weapOrder[idx];
			if (game.settings.weapTable[wid] == 0) {
				ws.weapons[slot] = idx;
				worm.weapons[slot].id = wid;
				worm.weapons[slot].ammo = Math.max(1, game.exe.weapons[wid].ammo);
				menus[player].items.get(slot + 1).text = game.exe.weapons[wid].name;
				break;
			}
		}
	}

	private void randomizePlayer(int player) {
		LieroGame.Worm worm = game.worms.get(player);
		LieroSettings.WormSettings ws = worm.settings;
		boolean[] used = new boolean[40];
		for (int j = 0; j < LieroSettings.SELECTABLE_WEAPONS; j++) {
			int idx = game.rand.nextInt(40);
			for (int t = 0; t < 80; t++) {
				int wid = game.exe.weapOrder[idx];
				if (game.settings.weapTable[wid] == 0 && !used[wid]) {
					used[wid] = true;
					break;
				}
				idx = game.rand.nextInt(40);
			}
			ws.weapons[j] = idx;
			int wid = game.exe.weapOrder[idx];
			worm.weapons[j].id = wid;
			worm.weapons[j].ammo = Math.max(1, game.exe.weapons[wid].ammo);
			menus[player].items.get(j + 1).text = game.exe.weapons[wid].name;
		}
	}

	public void render() {
		LieroVga vga = game.vga;
		LieroExeData exe = game.exe;
		vga.restoreFrozenScreen();
		for (int i = 0; i < 2; i++) {
			LieroSettings.WormSettings ws = game.settings.wormSettings[i];
			if (!isReady[i]) {
				menus[i].draw(vga, exe, ws.selWeapX - 2, 28, false, curSel[i], 0, -1);
			} else {
				String readyTxt = "READY";
				int w = vga.getTextWidth(exe, readyTxt);
				vga.drawRoundedBox(ws.selWeapX + 29 - w / 2, 52, 0, 7, w);
				vga.drawText(exe, readyTxt, ws.selWeapX + 31 - w / 2, 53, 10);
			}
		}
	}
}
