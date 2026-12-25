package project;

/**
 * Liero 1.33 sound-name table (30), menu item tables, colour animations, bonus/AI tables,
 * UI strings and physics constants, extracted once from LIERO.EXE and embedded here as plain Java source.
 */
final class LieroEmbeddedMisc {

	private LieroEmbeddedMisc() {
	}

	// Each of the 30 sound-name entries, stored as its ISO-8859-1 character codes, exactly as the
	// previous LIERO.EXE loader produced them (kept identical so every field matches bit-for-bit).
	static final int[][] SOUND_NAME_CHARS = {
		{}, // 0
		{}, // 1
		{76, 8, 82, 69, 76, 79, 65, 68, 69, 68, 6, 77, 79, 86, 69, 85, 80, 0, 0, 8, 77, 79, 86, 69, 68, 79, 87, 78, 6, 83, 69, 76, 69, 67, 84, 0, 0, 5, 66, 79, 73, 78, 71, 0, 0, 0, 6, 66, 85, 82, 78, 69, 82, 0, 0, 38, 50, 16, 35, 88, 120, 129, 133, 0, 1, 2, 1, 2, 6}, // 2
		{68, 6, 77, 79, 86, 69, 85, 80, 0, 0, 8, 77, 79, 86, 69, 68, 79, 87, 78, 6, 83, 69, 76, 69, 67, 84, 0, 0, 5, 66, 79, 73, 78, 71, 0, 0, 0, 6, 66, 85, 82, 78, 69, 82, 0, 0, 38, 50, 16, 35, 88, 120, 129, 133, 0, 1, 2, 1, 2, 6, 2, 6, 255, 252, 0, 252, 1, 252, 2}, // 3
		{}, // 4
		{78, 6, 83, 69, 76, 69, 67, 84, 0, 0, 5, 66, 79, 73, 78, 71, 0, 0, 0, 6, 66, 85, 82, 78, 69, 82, 0, 0, 38, 50, 16, 35, 88, 120, 129, 133, 0, 1, 2, 1, 2, 6, 2, 6, 255, 252, 0, 252, 1, 252, 2, 252, 0, 0, 0, 0, 0, 0, 1, 253, 1, 254, 1, 255, 1, 0, 1, 1, 1, 2, 1, 3, 255, 4, 0, 4, 1, 4, 2, 4, 0, 0, 0, 0, 0, 0, 255}, // 5
		{}, // 6
		{}, // 7
		{}, // 8
		{0, 1, 2, 1, 2, 6, 2, 6, 255, 252, 0, 252, 1, 252, 2, 252, 0, 0, 0, 0, 0, 0, 1, 253, 1, 254, 1, 255, 1, 0, 1, 1, 1, 2, 1, 3, 255, 4, 0, 4, 1, 4, 2, 4, 0, 0, 0, 0, 0, 0, 255, 253, 255, 254, 255, 255, 255, 0, 255, 1, 255, 2, 255, 3, 253, 252, 252, 252, 253, 254, 0, 1, 0, 254, 252, 251, 250, 250, 3, 4, 4, 4, 3, 2, 0, 1, 0, 254, 252, 251, 250, 250, 48, 168, 10, 168, 13, 255, 10, 82, 69, 83, 85, 77, 69, 32, 71, 65, 77, 69, 10, 255, 10, 78, 69, 87, 32, 71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78}, // 9
		{252, 0, 252, 1, 252, 2, 252, 0, 0, 0, 0, 0, 0, 1, 253, 1, 254, 1, 255, 1, 0, 1, 1, 1, 2, 1, 3, 255, 4, 0, 4, 1, 4, 2, 4, 0, 0, 0, 0, 0, 0, 255, 253, 255, 254, 255, 255, 255, 0, 255, 1, 255, 2, 255, 3, 253, 252, 252, 252, 253, 254, 0, 1, 0, 254, 252, 251, 250, 250, 3, 4, 4, 4, 3, 2, 0, 1, 0, 254, 252, 251, 250, 250, 48, 168, 10, 168, 13, 255, 10, 82, 69, 83, 85, 77, 69, 32, 71, 65, 77, 69, 10, 255, 10, 78, 69, 87, 32, 71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77, 65, 88, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 78, 65, 77, 69, 83, 32, 79, 78, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 3, 77, 65, 80, 0, 0, 0}, // 10
		{}, // 11
		{255}, // 12
		{255, 4, 0}, // 13
		{}, // 14
		{255, 255, 255, 0, 255, 1, 255, 2, 255, 3, 253, 252, 252, 252, 253, 254, 0, 1, 0, 254, 252, 251, 250, 250, 3, 4, 4, 4, 3, 2, 0, 1, 0, 254, 252, 251, 250, 250, 48, 168, 10, 168, 13, 255, 10, 82, 69, 83, 85, 77, 69, 32, 71, 65, 77, 69, 10, 255, 10, 78, 69, 87, 32, 71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77, 65, 88, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 78, 65, 77, 69, 83, 32, 79, 78, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 3, 77, 65, 80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 15, 65, 77, 79, 85, 78, 84, 32, 79, 70, 32, 66, 76, 79, 79, 68, 0, 0, 0, 0, 0, 5, 76, 69, 86, 69, 76, 0, 0, 0}, // 15
		{3, 253, 252, 252, 252, 253, 254, 0, 1, 0, 254, 252, 251, 250, 250, 3, 4, 4, 4, 3, 2, 0, 1, 0, 254, 252, 251, 250, 250, 48, 168, 10, 168, 13, 255, 10, 82, 69, 83, 85, 77, 69, 32, 71, 65, 77, 69, 10, 255, 10, 78, 69, 87, 32, 71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77, 65, 88, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 78, 65, 77, 69, 83, 32, 79, 78, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 3, 77, 65, 80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 15, 65, 77, 79, 85, 78, 84, 32, 79, 70, 32, 66, 76, 79, 79, 68, 0, 0, 0, 0, 0, 5, 76, 69, 86, 69, 76, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, // 16
		{0}, // 17
		{4, 3, 2, 0}, // 18
		{250, 250, 48, 168, 10, 168, 13, 255, 10, 82, 69, 83, 85, 77, 69, 32, 71, 65, 77, 69, 10, 255, 10, 78, 69, 87, 32, 71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77, 65, 88, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 78, 65, 77, 69, 83, 32, 79, 78, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 3, 77, 65, 80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 15, 65, 77, 79, 85, 78, 84, 32, 79, 70, 32, 66, 76, 79, 79, 68, 0, 0, 0, 0, 0, 5, 76, 69, 86, 69, 76, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 82, 69, 71, 69, 78, 69, 82, 65, 84, 69, 32, 76, 69, 86, 69, 76, 0, 0, 0, 0}, // 19
		{82, 69, 83, 85, 77, 69, 32, 71, 65, 77}, // 20
		{77, 69, 10, 255, 10, 78, 69, 87, 32, 71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, // 21
		{71, 65, 77, 69, 0, 0, 0, 9, 255, 48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32}, // 22
		{48, 79, 80, 84, 73, 79, 78, 83, 0, 0, 0, 0, 12, 255, 6, 81, 85, 73, 84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77, 65, 88, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 78, 65, 77, 69, 83, 32, 79, 78, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0, 3, 77, 65, 80, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 15, 65, 77, 79, 85, 78, 84, 32, 79, 70, 32, 66, 76, 79, 79, 68, 0, 0, 0, 0, 0, 5, 76, 69, 86, 69, 76, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 16, 82, 69, 71, 69, 78, 69, 82, 65, 84, 69, 32, 76, 69, 86, 69, 76, 0, 0, 0, 0, 7, 83, 72, 65, 68, 79, 87, 83, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 12, 83, 67, 82, 69, 69, 78, 32, 83, 89, 78, 67, 46, 0, 0, 0, 0, 0, 0}, // 23
		{}, // 24
		{84, 32, 84, 79, 32, 79, 83, 0, 9, 71, 65, 77, 69, 32, 77, 79, 68, 69, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77}, // 25
		{71, 65, 77, 69, 32, 77, 79, 68, 69}, // 26
		{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 13, 76, 79, 65, 68, 73, 78, 71, 32, 84, 73, 77, 69, 83, 0, 0, 0, 0, 0, 0, 0, 11, 77, 65, 88, 32, 66, 79, 78, 85, 83, 69, 83, 0, 0, 0, 0}, // 27
		{}, // 28
		{} // 29
	};

	// rows: colour, disColour, text
	static final Object[][] MAIN_MENU = {
		{10, 10, "RESUME GAME"},
		{10, 10, "NEW GAME"},
		{48, 48, "OPTIONS"},
		{6, 6, "QUIT TO OS"}
	};

	// rows: colour, disColour, text
	static final Object[][] SETTINGS_MENU = {
		{48, 7, "GAME MODE"},
		{48, 7, ""},
		{48, 7, "LOADING TIMES"},
		{48, 7, "MAX BONUSES"},
		{48, 7, "NAMES ON BONUSES"},
		{48, 7, "MAP"},
		{48, 7, "AMOUNT OF BLOOD"},
		{48, 7, "LEVEL"},
		{48, 7, "REGENERATE LEVEL"},
		{48, 7, "SHADOWS"},
		{48, 7, "SCREEN SYNC."},
		{48, 7, "LOAD+CHANGE"},
		{48, 7, "PLAYER 1 OPTIONS"},
		{48, 7, "PLAYER 2 OPTIONS"},
		{48, 7, "WEAPON OPTIONS"}
	};

	// rows: colour, disColour, text
	static final Object[][] PLAYER_MENU = {
		{48, 7, "NAME"},
		{48, 7, "HEALTH"},
		{48, 7, "Red"},
		{48, 7, "Green"},
		{48, 7, "Blue"},
		{48, 7, "AIM UP"},
		{48, 7, "AIM DOWN"},
		{48, 7, "MOVE LEFT"},
		{48, 7, "MOVE RIGHT"},
		{48, 7, "FIRE"},
		{48, 7, "CHANGE"},
		{48, 7, "JUMP"},
		{48, 7, "CONTROLLER"}
	};

	static final int[] COLOUR_ANIM = {129, 131, 133, 136, 152, 159, 168, 171};
	static final int[] BONUS_RAND_TIMER = {3000, 2000, 2000, 2000};
	static final int[] AI_PARAMS = {120, 120, 50, 50, 80, 300, 400, 20, 20, 20, 20, 80, 60, 1};
	static final int[] BONUS_SOBJECTS = {0, 4};
	static final int[] BONUS_FRAMES = {100, 101};

	static final String strCommittedSuicide = " committed suicide";
	static final String strKilled = "Killed ";
	static final String strYoureIt = "You're 'IT' now!";
	static final String strLoadingAndThinking = "Loading & thinking...";
	static final String strPressAnyKey = "Press any key...";
	static final int nrInitialLength = 4000;
	static final int nrAttachLength = 450;
	static final int wormGravity = 1500;
	static final int walkVelLeft = 3000;
	static final int maxVelLeft = -29184;
	static final int walkVelRight = 3000;
	static final int maxVelRight = 29184;
	static final int jumpForce = 56064;
	static final int minBounceUp = -53248;
	static final int minBounceDown = 53248;
	static final int minBounceLeft = -53248;
	static final int minBounceRight = 53248;
	static final int maxAimVelLeft = 70000;
	static final int aimAccLeft = 4000;
	static final int maxAimVelRight = -70000;
	static final int aimAccRight = 4000;
	static final int ninjaropeGravity = 1000;
	static final int nrMinLength = 170;
	static final int nrMaxLength = 4000;
	static final int bonusGravity = 1500;
	static final int bObjGravity = 1000;
	static final int wormFricMult = 89;
	static final int wormFricDiv = 100;
	static final int wormMinSpawnDistLast = 160;
	static final int wormMinSpawnDistEnemy = 160;
	static final int wormSpawnRectX = 5;
	static final int wormSpawnRectY = 5;
	static final int wormSpawnRectW = 494;
	static final int wormSpawnRectH = 340;
	static final int aimFricMult = 83;
	static final int aimFricDiv = 100;
	static final int nrThrowVelX = 2;
	static final int nrThrowVelY = 2;
	static final int nrForceShlX = 2;
	static final int nrForceDivX = 3;
	static final int nrForceShlY = 2;
	static final int nrForceDivY = 3;
	static final int nrForceLenShl = 4;
	static final int bonusBounceMul = 40;
	static final int bonusBounceDiv = 100;
	static final int bonusFlickerTime = 220;
	static final int bonusDropChance = 1700;
	static final int splinterLarpaVelDiv = 3;
	static final int splinterCracklerVelDiv = 3;
	static final int bonusSpawnRectW = 504;
	static final int bonusSpawnRectH = 350;
	static final int nrPullVel = 24;
	static final int nrReleaseVel = 24;
	static final int aimMaxRight = 116;
	static final int aimMinRight = 64;
	static final int aimMaxLeft = 12;
	static final int aimMinLeft = 64;
	static final int nrColourBegin = 62;
	static final int nrColourEnd = 64;
	static final int bonusExplodeRisk = 10;
	static final int bonusHealthVar = 51;
	static final int bonusMinHealth = 10;
	static final int firstBloodColour = 80;
	static final int numBloodColours = 2;
	static final int laserWeapon = 29;
	static final int exeSize = 135856;

	static void fill(LieroExeData x) {
		for (int i = 0; i < SOUND_NAME_CHARS.length; i++) {
			char[] cs = new char[SOUND_NAME_CHARS[i].length];
			for (int c = 0; c < cs.length; c++) cs[c] = (char) SOUND_NAME_CHARS[i][c];
			x.soundNames[i] = new String(cs);
		}
		fillMenu(MAIN_MENU, x.mainMenuEntries);
		fillMenu(SETTINGS_MENU, x.settingsMenuEntries);
		fillMenu(PLAYER_MENU, x.playerMenuEntries);
		for (int i = 0; i < 4; i++) { x.colourAnim[i][0] = COLOUR_ANIM[i * 2]; x.colourAnim[i][1] = COLOUR_ANIM[i * 2 + 1]; }
		for (int j = 0; j < 2; j++) for (int i = 0; i < 2; i++) x.bonusRandTimer[j][i] = BONUS_RAND_TIMER[j * 2 + i];
		for (int i = 0; i < 2; i++) for (int j = 0; j < 7; j++) x.aiParams[i][j] = AI_PARAMS[i * 7 + j];
		System.arraycopy(BONUS_SOBJECTS, 0, x.bonusSObjects, 0, 2);
		System.arraycopy(BONUS_FRAMES, 0, x.bonusFrames, 0, 2);
	}

	private static void fillMenu(Object[][] rows, LieroExeData.MenuEntry[] out) {
		for (int i = 0; i < rows.length; i++) {
			out[i] = new LieroExeData.MenuEntry((Integer) rows[i][0], (Integer) rows[i][1], (String) rows[i][2]);
		}
	}
}
