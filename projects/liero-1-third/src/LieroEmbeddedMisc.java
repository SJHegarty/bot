package project;

/**
 * Liero 1.33 sound-name table (30), menu item tables, colour animations, bonus/AI tables,
 * UI strings and physics constants, extracted once from LIERO.EXE and embedded here as plain Java source.
 */
final class LieroEmbeddedMisc {

	private LieroEmbeddedMisc() {
	}

	// Each of the 30 sound-name entries, stored as a String literal whose characters are exactly the
	// ISO-8859-1 bytes the previous LIERO.EXE loader produced (non-printable and high-bit bytes are
	// written as Unicode escapes; the table is unused by the game but kept identical bit-for-bit).
	static final String[] SOUND_NAMES = {
		"", // 0
		"", // 1
		"L\u0008RELOADED\u0006MOVEUP\u0000\u0000\u0008MOVEDOWN\u0006SELECT\u0000\u0000\u0005BOING\u0000\u0000\u0000\u0006BURNER\u0000\u0000&2\u0010#Xx\u0081\u0085\u0000\u0001\u0002\u0001\u0002\u0006", // 2
		"D\u0006MOVEUP\u0000\u0000\u0008MOVEDOWN\u0006SELECT\u0000\u0000\u0005BOING\u0000\u0000\u0000\u0006BURNER\u0000\u0000&2\u0010#Xx\u0081\u0085\u0000\u0001\u0002\u0001\u0002\u0006\u0002\u0006\u00ff\u00fc\u0000\u00fc\u0001\u00fc\u0002", // 3
		"", // 4
		"N\u0006SELECT\u0000\u0000\u0005BOING\u0000\u0000\u0000\u0006BURNER\u0000\u0000&2\u0010#Xx\u0081\u0085\u0000\u0001\u0002\u0001\u0002\u0006\u0002\u0006\u00ff\u00fc\u0000\u00fc\u0001\u00fc\u0002\u00fc\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u00fd\u0001\u00fe\u0001\u00ff\u0001\u0000\u0001\u0001\u0001\u0002\u0001\u0003\u00ff\u0004\u0000\u0004\u0001\u0004\u0002\u0004\u0000\u0000\u0000\u0000\u0000\u0000\u00ff", // 5
		"", // 6
		"", // 7
		"", // 8
		"\u0000\u0001\u0002\u0001\u0002\u0006\u0002\u0006\u00ff\u00fc\u0000\u00fc\u0001\u00fc\u0002\u00fc\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u00fd\u0001\u00fe\u0001\u00ff\u0001\u0000\u0001\u0001\u0001\u0002\u0001\u0003\u00ff\u0004\u0000\u0004\u0001\u0004\u0002\u0004\u0000\u0000\u0000\u0000\u0000\u0000\u00ff\u00fd\u00ff\u00fe\u00ff\u00ff\u00ff\u0000\u00ff\u0001\u00ff\u0002\u00ff\u0003\u00fd\u00fc\u00fc\u00fc\u00fd\u00fe\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa\u0003\u0004\u0004\u0004\u0003\u0002\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa0\u00a8\n\u00a8\r\u00ff\nRESUME GAME\n\u00ff\nNEW GAME\u0000\u0000\u0000\u0009\u00ff0OPTION", // 9
		"\u00fc\u0000\u00fc\u0001\u00fc\u0002\u00fc\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u00fd\u0001\u00fe\u0001\u00ff\u0001\u0000\u0001\u0001\u0001\u0002\u0001\u0003\u00ff\u0004\u0000\u0004\u0001\u0004\u0002\u0004\u0000\u0000\u0000\u0000\u0000\u0000\u00ff\u00fd\u00ff\u00fe\u00ff\u00ff\u00ff\u0000\u00ff\u0001\u00ff\u0002\u00ff\u0003\u00fd\u00fc\u00fc\u00fc\u00fd\u00fe\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa\u0003\u0004\u0004\u0004\u0003\u0002\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa0\u00a8\n\u00a8\r\u00ff\nRESUME GAME\n\u00ff\nNEW GAME\u0000\u0000\u0000\u0009\u00ff0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bMAX BONUSES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010NAMES ON BONUSES\u0000\u0000\u0000\u0000\u0003MAP\u0000\u0000\u0000", // 10
		"", // 11
		"\u00ff", // 12
		"\u00ff\u0004\u0000", // 13
		"", // 14
		"\u00ff\u00ff\u00ff\u0000\u00ff\u0001\u00ff\u0002\u00ff\u0003\u00fd\u00fc\u00fc\u00fc\u00fd\u00fe\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa\u0003\u0004\u0004\u0004\u0003\u0002\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa0\u00a8\n\u00a8\r\u00ff\nRESUME GAME\n\u00ff\nNEW GAME\u0000\u0000\u0000\u0009\u00ff0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bMAX BONUSES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010NAMES ON BONUSES\u0000\u0000\u0000\u0000\u0003MAP\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000fAMOUNT OF BLOOD\u0000\u0000\u0000\u0000\u0000\u0005LEVEL\u0000\u0000\u0000", // 15
		"\u0003\u00fd\u00fc\u00fc\u00fc\u00fd\u00fe\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa\u0003\u0004\u0004\u0004\u0003\u0002\u0000\u0001\u0000\u00fe\u00fc\u00fb\u00fa\u00fa0\u00a8\n\u00a8\r\u00ff\nRESUME GAME\n\u00ff\nNEW GAME\u0000\u0000\u0000\u0009\u00ff0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bMAX BONUSES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010NAMES ON BONUSES\u0000\u0000\u0000\u0000\u0003MAP\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000fAMOUNT OF BLOOD\u0000\u0000\u0000\u0000\u0000\u0005LEVEL\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000", // 16
		"\u0000", // 17
		"\u0004\u0003\u0002\u0000", // 18
		"\u00fa\u00fa0\u00a8\n\u00a8\r\u00ff\nRESUME GAME\n\u00ff\nNEW GAME\u0000\u0000\u0000\u0009\u00ff0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bMAX BONUSES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010NAMES ON BONUSES\u0000\u0000\u0000\u0000\u0003MAP\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000fAMOUNT OF BLOOD\u0000\u0000\u0000\u0000\u0000\u0005LEVEL\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010REGENERATE LEVEL\u0000\u0000\u0000\u0000", // 19
		"RESUME GAM", // 20
		"ME\n\u00ff\nNEW GAME\u0000\u0000\u0000\u0009\u00ff0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000", // 21
		"GAME\u0000\u0000\u0000\u0009\u00ff0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO ", // 22
		"0OPTIONS\u0000\u0000\u0000\u0000\u000c\u00ff\u0006QUIT TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bMAX BONUSES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010NAMES ON BONUSES\u0000\u0000\u0000\u0000\u0003MAP\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000fAMOUNT OF BLOOD\u0000\u0000\u0000\u0000\u0000\u0005LEVEL\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0010REGENERATE LEVEL\u0000\u0000\u0000\u0000\u0007SHADOWS\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000cSCREEN SYNC.\u0000\u0000\u0000\u0000\u0000\u0000", // 23
		"", // 24
		"T TO OS\u0000\u0009GAME MODE\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bM", // 25
		"GAME MODE", // 26
		"\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\rLOADING TIMES\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u000bMAX BONUSES\u0000\u0000\u0000\u0000", // 27
		"", // 28
		"" // 29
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
		System.arraycopy(SOUND_NAMES, 0, x.soundNames, 0, SOUND_NAMES.length);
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
