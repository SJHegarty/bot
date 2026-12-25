package project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Authentic binary loader for Liero 1.33 (LIERO.EXE, 135,856 bytes, Borland Turbo Pascal 7.0 MZ).
 * Reads all 40 weapons, 14 sObject types, 24 nObject types, 9 textures, 256 material bitmasks,
 * 256-entry 16.16 fixed-point sintab, 250-glyph 8x8 bitmap font, 256-color 6-bit VGA palette,
 * 4 colour animations, 30 sound names, menu item tables, AI parameters, and all x86 physics
 * constants straight out of LIERO.EXE.
 */
public final class LieroExeData {

	public static final int MAT_DIRT = 1 << 0;
	public static final int MAT_DIRT2 = 1 << 1;
	public static final int MAT_ROCK = 1 << 2;
	public static final int MAT_BACKGROUND = 1 << 3;
	public static final int MAT_SEE_SHADOW = 1 << 4;
	public static final int MAT_WORM = 1 << 5;

	public static final int ST_NORMAL = 0;
	public static final int ST_DTYPE1 = 1;
	public static final int ST_STEERABLE = 2;
	public static final int ST_DTYPE2 = 3;
	public static final int ST_LASER = 4;

	public static final class Weapon {
		public int id;
		public String name;
		public int detectDistance;
		public boolean affectByWorm;
		public int blowAway;
		public int gravity;
		public boolean shadow;
		public boolean laserSight;
		public int launchSound;
		public boolean loopSound;
		public int exploSound;
		public int speed;
		public int addSpeed;
		public int distribution;
		public int parts;
		public int recoil;
		public int multSpeed;
		public int delay;
		public int loadingTime;
		public int ammo;
		public int createOnExp;
		public int dirtEffect;
		public int leaveShells;
		public int leaveShellDelay;
		public boolean playReloadSound;
		public boolean wormExplode;
		public boolean explGround;
		public boolean wormCollide;
		public int fireCone;
		public boolean collideWithObjects;
		public boolean affectByExplosions;
		public int bounce;
		public int timeToExplo;
		public int timeToExploV;
		public int hitDamage;
		public int bloodOnHit;
		public int startFrame;
		public int numFrames;
		public boolean loopAnim;
		public int shotType;
		public int colourBullets;
		public int splinterAmount;
		public int splinterColour;
		public int splinterType;
		public int splinterScatter;
		public int objTrailType;
		public int objTrailDelay;
		public int partTrailType;
		public int partTrailObj;
		public int partTrailDelay;
	}

	public static final class SObjectType {
		public int id;
		public int startSound;
		public int numSounds;
		public int animDelay;
		public int startFrame;
		public int numFrames;
		public int detectRange;
		public int damage;
		public int blowAway;
		public boolean shadow;
		public int shake;
		public int flash;
		public int dirtEffect;
	}

	public static final class NObjectType {
		public int id;
		public int detectDistance;
		public int gravity;
		public int speed;
		public int speedV;
		public int distribution;
		public int blowAway;
		public int bounce;
		public int hitDamage;
		public boolean wormExplode;
		public boolean explGround;
		public boolean wormDestroy;
		public int bloodOnHit;
		public int startFrame;
		public int numFrames;
		public boolean drawOnMap;
		public int colourBullets;
		public int createOnExp;
		public boolean affectByExplosions;
		public int dirtEffect;
		public int splinterAmount;
		public int splinterColour;
		public int splinterType;
		public boolean bloodTrail;
		public int bloodTrailDelay;
		public int leaveObj;
		public int leaveObjDelay;
		public int timeToExplo;
		public int timeToExploV;
	}

	public static final class Texture {
		public boolean nDrawBack;
		public int mFrame;
		public int sFrame;
		public int rFrame;
	}

	public static final class FontGlyph {
		public final byte[] pixels = new byte[56]; // 7x8
		public int width;
	}

	public static final class MenuEntry {
		public final int colour;
		public final int disColour;
		public final String text;

		public MenuEntry(int colour, int disColour, String text) {
			this.colour = colour;
			this.disColour = disColour;
			this.text = text;
		}
	}

	// Tables read directly from LIERO.EXE
	public final String[] soundNames = new String[30];
	public final Weapon[] weapons = new Weapon[40];
	public final int[] weapOrder = new int[40];
	public final SObjectType[] sObjects = new SObjectType[14];
	public final NObjectType[] nObjects = new NObjectType[24];
	public final Texture[] textures = new Texture[9];
	public final int[] materials = new int[256];
	public final int[] sintab = new int[256];
	public final FontGlyph[] font = new FontGlyph[250];
	public final int[] paletteRgb = new int[256];
	public final int[][] palette6 = new int[256][3];
	public final int[][] colourAnim = new int[4][2];
	public final int[][] bonusRandTimer = new int[2][2];
	public final int[][] aiParams = new int[2][7];
	public final int[] bonusSObjects = new int[2];
	public final int[] bonusFrames = new int[2];
	public final MenuEntry[] mainMenuEntries = new MenuEntry[4];
	public final MenuEntry[] settingsMenuEntries = new MenuEntry[15];
	public final MenuEntry[] playerMenuEntries = new MenuEntry[13];

	// Strings extracted from LIERO.EXE
	public final String strCommittedSuicide;
	public final String strKilled;
	public final String strYoureIt;
	public final String strLoadingAndThinking;
	public final String strPressAnyKey;

	// Physics constants extracted from 16-bit x86 immediate operands in LIERO.EXE
	public final int nrInitialLength;
	public final int nrAttachLength;
	public final int wormGravity;
	public final int walkVelLeft;
	public final int maxVelLeft;
	public final int walkVelRight;
	public final int maxVelRight;
	public final int jumpForce;
	public final int minBounceUp;
	public final int minBounceDown;
	public final int minBounceLeft;
	public final int minBounceRight;
	public final int maxAimVelLeft;
	public final int aimAccLeft;
	public final int maxAimVelRight;
	public final int aimAccRight;
	public final int ninjaropeGravity;
	public final int nrMinLength;
	public final int nrMaxLength;
	public final int bonusGravity;
	public final int bObjGravity;
	public final int wormFricMult;
	public final int wormFricDiv;
	public final int wormMinSpawnDistLast;
	public final int wormMinSpawnDistEnemy;
	public final int wormSpawnRectX;
	public final int wormSpawnRectY;
	public final int wormSpawnRectW;
	public final int wormSpawnRectH;
	public final int aimFricMult;
	public final int aimFricDiv;
	public final int nrThrowVelX;
	public final int nrThrowVelY;
	public final int nrForceShlX;
	public final int nrForceDivX;
	public final int nrForceShlY;
	public final int nrForceDivY;
	public final int nrForceLenShl;
	public final int bonusBounceMul;
	public final int bonusBounceDiv;
	public final int bonusFlickerTime;
	public final int bonusDropChance;
	public final int splinterLarpaVelDiv;
	public final int splinterCracklerVelDiv;
	public final int bonusSpawnRectW;
	public final int bonusSpawnRectH;
	public final int nrPullVel;
	public final int nrReleaseVel;
	public final int aimMaxRight;
	public final int aimMinRight;
	public final int aimMaxLeft;
	public final int aimMinLeft;
	public final int nrColourBegin;
	public final int nrColourEnd;
	public final int bonusExplodeRisk;
	public final int bonusHealthVar;
	public final int bonusMinHealth;
	public final int firstBloodColour;
	public final int numBloodColours;
	public final int laserWeapon;
	public final int exeSize;

	private LieroExeData(byte[] exe) {
		this.exeSize = exe.length;
		if (exe.length < 0x209AE || exe[0] != 'M' || exe[1] != 'Z') {
			throw new IllegalArgumentException("Invalid LIERO.EXE binary (expected 135,856-byte DOS MZ executable)");
		}

		// 1. Physics constants from x86 immediate operands in seg 0x0000 and seg 0x0ec2
		this.nrInitialLength = s32Split(exe, 0x32D7, 0x32DD);
		this.nrAttachLength = s32Split(exe, 0xA679, 0xA67F);
		this.wormGravity = s24(exe, 0x3BDE, 0x3BD7);
		this.walkVelLeft = s24(exe, 0x3F97, 0x3F9D);
		this.maxVelLeft = s24(exe, 0x3F8C, 0x3F83);
		this.walkVelRight = s24(exe, 0x4018, 0x401E);
		this.maxVelRight = s24(exe, 0x400D, 0x4004);
		this.jumpForce = s24(exe, 0x3327, 0x332D);
		this.minBounceUp = s24(exe, 0x3B7D, 0x3B74);
		this.minBounceDown = s24(exe, 0x3B00, 0x3AF7);
		this.minBounceLeft = s24(exe, 0x3A83, 0x3A7A);
		this.minBounceRight = s24(exe, 0x3A06, 0x39FD);
		this.maxAimVelLeft = s24(exe, 0x30F2, 0x30E9);
		this.aimAccLeft = s24(exe, 0x30FD, 0x3103);
		this.maxAimVelRight = s24(exe, 0x311A, 0x3111);
		this.aimAccRight = s24(exe, 0x3125, 0x312B);
		this.ninjaropeGravity = s24(exe, 0xA895, 0xA89B);
		this.nrMinLength = s24(exe, 0x3206, 0x31FD);
		this.nrMaxLength = s24(exe, 0x3229, 0x3220);
		this.bonusGravity = s24(exe, 0x72C3, 0x72C9);
		this.bObjGravity = s24(exe, 0x744A, 0x7450);
		this.wormFricMult = s16(exe, 0x39BD);
		this.wormFricDiv = s16(exe, 0x39C7);
		this.wormMinSpawnDistLast = s16(exe, 0x242E);
		this.wormMinSpawnDistEnemy = s16(exe, 0x244B);
		this.wormSpawnRectX = s16(exe, 0x4913);
		this.wormSpawnRectY = s16(exe, 0x4925);
		this.wormSpawnRectW = s16(exe, 0x490B);
		this.wormSpawnRectH = s16(exe, 0x491D);
		this.aimFricMult = s16(exe, 0x3003);
		this.aimFricDiv = s16(exe, 0x300D);
		this.nrThrowVelX = s16(exe, 0x329B);
		this.nrThrowVelY = s16(exe, 0x32BF);
		this.nrForceShlX = s16(exe, 0xA8AD);
		this.nrForceDivX = s16(exe, 0xA8B7);
		this.nrForceShlY = s16(exe, 0xA8DA);
		this.nrForceDivY = s16(exe, 0xA8E4);
		this.nrForceLenShl = s16(exe, 0xA91E);
		this.bonusBounceMul = s16(exe, 0x731F);
		this.bonusBounceDiv = s16(exe, 0x7329);
		this.bonusFlickerTime = s16(exe, 0x87B8);
		this.bonusDropChance = s16(exe, 0xBECA);
		this.splinterLarpaVelDiv = s16(exe, 0x677D);
		this.splinterCracklerVelDiv = s16(exe, 0x67D0);
		this.bonusSpawnRectW = s16(exe, 0x2311);
		this.bonusSpawnRectH = s16(exe, 0x231F);
		this.nrPullVel = exe[0x31D0];
		this.nrReleaseVel = exe[0x31F0];
		this.aimMaxRight = u8(exe, 0x3030);
		this.aimMinRight = u8(exe, 0x304A);
		this.aimMaxLeft = u8(exe, 0x3066);
		this.aimMinLeft = u8(exe, 0x3080);
		this.nrColourBegin = u8(exe, 0x10FD2);
		this.nrColourEnd = u8(exe, 0x11069);
		this.bonusExplodeRisk = u8(exe, 0x2DB2);
		this.bonusHealthVar = u8(exe, 0x2D56);
		this.bonusMinHealth = u8(exe, 0x2D5D);
		this.firstBloodColour = u8(exe, 0x2388);
		this.numBloodColours = u8(exe, 0x2381);
		this.laserWeapon = u8(exe, 0x7255);

		// Strings from LIERO.EXE
		this.strCommittedSuicide = readPascalString(exe, 0xE70C);
		this.strKilled = readPascalString(exe, 0xE71F);
		this.strYoureIt = readPascalString(exe, 0x75C5);
		this.strLoadingAndThinking = readPascalString(exe, 0xFB92);
		this.strPressAnyKey = readPascalString(exe, 0xFBAB);

		// 2. 30 Sound names (0x1afd8, 9 bytes each Pascal string)
		for (int i = 0; i < 30; i++) {
			soundNames[i] = readPascalString(exe, 0x1AFD8 + i * 9);
		}

		// 3. 40 Weapons (0x1b676..0x1c5df)
		for (int i = 0; i < 40; i++) {
			weapons[i] = new Weapon();
			weapons[i].id = i;
			weapons[i].name = readPascalString(exe, 0x1B676 + i * 14);
			weapOrder[i] = i;
		}
		int p = 0x1B8A6;
		for (int i = 0; i < 40; i++) weapons[i].detectDistance = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].affectByWorm = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].blowAway = u8(exe, p++);
		p = 0x1B91E;
		for (int i = 0; i < 40; i++) { weapons[i].gravity = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) weapons[i].shadow = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].laserSight = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].launchSound = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) weapons[i].loopSound = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].exploSound = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) { weapons[i].speed = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) { weapons[i].addSpeed = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) { weapons[i].distribution = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) weapons[i].parts = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].recoil = u8(exe, p++);
		for (int i = 0; i < 40; i++) { weapons[i].multSpeed = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) { weapons[i].delay = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) { weapons[i].loadingTime = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) weapons[i].ammo = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].createOnExp = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) weapons[i].dirtEffect = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) weapons[i].leaveShells = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].leaveShellDelay = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].playReloadSound = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].wormExplode = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].explGround = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].wormCollide = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].fireCone = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].collideWithObjects = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].affectByExplosions = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].bounce = u8(exe, p++);
		for (int i = 0; i < 40; i++) { weapons[i].timeToExplo = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) { weapons[i].timeToExploV = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) weapons[i].hitDamage = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].bloodOnHit = u8(exe, p++);
		for (int i = 0; i < 40; i++) { weapons[i].startFrame = s16(exe, p); p += 2; }
		for (int i = 0; i < 40; i++) weapons[i].numFrames = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].loopAnim = exe[p++] != 0;
		for (int i = 0; i < 40; i++) weapons[i].shotType = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].colourBullets = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].splinterAmount = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].splinterColour = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].splinterType = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) weapons[i].splinterScatter = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].objTrailType = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) weapons[i].objTrailDelay = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].partTrailType = u8(exe, p++);
		for (int i = 0; i < 40; i++) weapons[i].partTrailObj = u8(exe, p++) - 1;
		for (int i = 0; i < 40; i++) weapons[i].partTrailDelay = u8(exe, p++);

		// Sort weapOrder[0..39] alphabetically by weapon name (exact Liero 1.33 weapon menu order)
		for (int i = 0; i < 40; i++) {
			for (int j = i + 1; j < 40; j++) {
				if (weapons[weapOrder[i]].name.compareToIgnoreCase(weapons[weapOrder[j]].name) > 0) {
					int tmp = weapOrder[i];
					weapOrder[i] = weapOrder[j];
					weapOrder[j] = tmp;
				}
			}
		}

		// 4. 14 sObject types (0x1c212..0x1c2e0)
		for (int i = 0; i < 14; i++) {
			sObjects[i] = new SObjectType();
			sObjects[i].id = i;
		}
		p = 0x1C212;
		for (int i = 0; i < 14; i++) sObjects[i].startSound = u8(exe, p++) - 1;
		for (int i = 0; i < 14; i++) sObjects[i].numSounds = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].animDelay = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].startFrame = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].numFrames = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].detectRange = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].damage = u8(exe, p++);
		for (int i = 0; i < 14; i++) { sObjects[i].blowAway = s32(exe, p); p += 4; }
		p = 0x1C2A8; // 14th blowAway overlaps shadow[0..3] in original LIERO.EXE
		for (int i = 0; i < 14; i++) sObjects[i].shadow = exe[p++] != 0;
		for (int i = 0; i < 14; i++) sObjects[i].shake = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].flash = u8(exe, p++);
		for (int i = 0; i < 14; i++) sObjects[i].dirtEffect = u8(exe, p++) - 1;

		// 5. 24 nObject types (0x1b346..0x1b676)
		for (int i = 0; i < 24; i++) {
			nObjects[i] = new NObjectType();
			nObjects[i].id = i;
		}
		p = 0x1B346;
		for (int i = 0; i < 24; i++) nObjects[i].detectDistance = u8(exe, p++);
		for (int i = 0; i < 24; i++) { nObjects[i].gravity = s16(exe, p); p += 2; }
		for (int i = 0; i < 24; i++) { nObjects[i].speed = s16(exe, p); p += 2; }
		for (int i = 0; i < 24; i++) { nObjects[i].speedV = s16(exe, p); p += 2; }
		for (int i = 0; i < 24; i++) { nObjects[i].distribution = s16(exe, p); p += 2; }
		for (int i = 0; i < 24; i++) nObjects[i].blowAway = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].bounce = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].hitDamage = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].wormExplode = exe[p++] != 0;
		for (int i = 0; i < 24; i++) nObjects[i].explGround = exe[p++] != 0;
		for (int i = 0; i < 24; i++) nObjects[i].wormDestroy = exe[p++] != 0;
		for (int i = 0; i < 24; i++) nObjects[i].bloodOnHit = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].startFrame = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].numFrames = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].drawOnMap = exe[p++] != 0;
		for (int i = 0; i < 24; i++) nObjects[i].colourBullets = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].createOnExp = u8(exe, p++) - 1;
		for (int i = 0; i < 24; i++) nObjects[i].affectByExplosions = exe[p++] != 0;
		for (int i = 0; i < 24; i++) nObjects[i].dirtEffect = u8(exe, p++) - 1;
		for (int i = 0; i < 24; i++) nObjects[i].splinterAmount = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].splinterColour = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].splinterType = u8(exe, p++) - 1;
		for (int i = 0; i < 24; i++) nObjects[i].bloodTrail = exe[p++] != 0;
		for (int i = 0; i < 24; i++) nObjects[i].bloodTrailDelay = u8(exe, p++);
		for (int i = 0; i < 24; i++) nObjects[i].leaveObj = u8(exe, p++) - 1;
		for (int i = 0; i < 24; i++) nObjects[i].leaveObjDelay = u8(exe, p++);
		for (int i = 0; i < 24; i++) { nObjects[i].timeToExplo = s16(exe, p); p += 2; }
		for (int i = 0; i < 24; i++) { nObjects[i].timeToExploV = s16(exe, p); p += 2; }

		// 6. 9 textures
		for (int i = 0; i < 9; i++) {
			textures[i] = new Texture();
			textures[i].nDrawBack = exe[0x1BDD4 + i] != 0;
			textures[i].mFrame = u8(exe, 0x1C1EA + i);
			textures[i].sFrame = u8(exe, 0x1C1F4 + i);
			textures[i].rFrame = u8(exe, 0x1C1FE + i);
		}

		// 7. 256 materials (5 bitsets at 0x1c2e0 + 6th bitset at 0x1aea8)
		for (int bit = 0; bit < 5; bit++) {
			int baseOff = 0x1C2E0 + bit * 32;
			for (int j = 0; j < 256; j++) {
				if (((u8(exe, baseOff + (j >> 3)) >> (j & 7)) & 1) != 0) {
					materials[j] |= (1 << bit);
				}
			}
		}
		for (int j = 0; j < 256; j++) {
			if (((u8(exe, 0x1AEA8 + (j >> 3)) >> (j & 7)) & 1) != 0) {
				materials[j] |= MAT_WORM;
			}
		}

		// 8. 256-entry fixed-point sintab (0x1c41e)
		for (int i = 0; i < 256; i++) {
			sintab[i] = s32(exe, 0x1C41E + i * 4);
		}

		// 9. 250-glyph 8x8 bitmap font (0x1c825)
		for (int i = 0; i < 250; i++) {
			FontGlyph g = new FontGlyph();
			int gOff = 0x1C825 + i * 64 + 1;
			for (int y = 0; y < 8; y++) {
				for (int x = 0; x < 7; x++) {
					g.pixels[y * 7 + x] = exe[gOff + y * 8 + x];
				}
			}
			g.width = u8(exe, gOff + 63);
			font[i] = g;
		}

		// 10. 256-color 6-bit VGA palette (0x206a6) + 4 colour animations (0x209a6)
		for (int i = 0; i < 256; i++) {
			int r6 = u8(exe, 0x206A6 + i * 3) & 63;
			int g6 = u8(exe, 0x206A6 + i * 3 + 1) & 63;
			int b6 = u8(exe, 0x206A6 + i * 3 + 2) & 63;
			palette6[i][0] = r6;
			palette6[i][1] = g6;
			palette6[i][2] = b6;
			int r = r6 * 255 / 63;
			int g = g6 * 255 / 63;
			int b = b6 * 255 / 63;
			paletteRgb[i] = (r << 16) | (g << 8) | b;
		}
		for (int i = 0; i < 4; i++) {
			colourAnim[i][0] = u8(exe, 0x1AF0C + i * 2);
			colourAnim[i][1] = u8(exe, 0x1AF0C + i * 2 + 1);
		}

		// 11. Menu item tables directly from LIERO.EXE
		p = 0x1B08A;
		for (int i = 0; i < 4; i++) {
			int len = u8(exe, p);
			int col = u8(exe, p + 2);
			String txt = new String(exe, p + 3, Math.max(0, len - 2), StandardCharsets.ISO_8859_1);
			mainMenuEntries[i] = new MenuEntry(col, col, txt);
			p += 14;
		}
		p = 0x1B0C2;
		for (int i = 0; i < 15; i++) {
			String txt = readPascalString(exe, p);
			settingsMenuEntries[i] = new MenuEntry(48, 7, txt);
			p += 21;
		}
		p = 0x1B210;
		for (int i = 0; i < 13; i++) {
			String txt = readPascalString(exe, p);
			playerMenuEntries[i] = new MenuEntry(48, 7, txt);
			p += 13;
		}

		// 12. Bonus & AI tables
		p = 0x1C1E2;
		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 2; j++) {
				bonusRandTimer[j][i] = u16(exe, p);
				p += 2;
			}
		}
		p = 0x1AEF0;
		for (int i = 0; i < 2; i++) {
			for (int j = 0; j < 7; j++) {
				aiParams[i][j] = u16(exe, p);
				p += 2;
			}
		}
		bonusSObjects[0] = u8(exe, 0x1BB74) - 1;
		bonusSObjects[1] = u8(exe, 0x1BB75) - 1;
		bonusFrames[0] = u8(exe, 0x1877);
		bonusFrames[1] = u8(exe, 0x1878);
	}

	public static LieroExeData load(Path exePath) throws IOException {
		return new LieroExeData(Files.readAllBytes(exePath));
	}

	public int cosTable(int angle128) {
		return sintab[(angle128 & 127) + 32];
	}

	public int sinTable(int angle128) {
		return sintab[angle128 & 127];
	}

	public boolean isDirtRock(int palIdx) {
		return (materials[palIdx & 0xFF] & (MAT_DIRT | MAT_DIRT2 | MAT_ROCK)) != 0;
	}

	public boolean isDirtBack(int palIdx) {
		return (materials[palIdx & 0xFF] & (MAT_DIRT | MAT_DIRT2 | MAT_BACKGROUND)) != 0;
	}

	public boolean isDirt1(int palIdx) {
		return (materials[palIdx & 0xFF] & MAT_DIRT) != 0;
	}

	public boolean isDirt2(int palIdx) {
		return (materials[palIdx & 0xFF] & MAT_DIRT2) != 0;
	}

	public boolean isDirt(int palIdx) {
		return (materials[palIdx & 0xFF] & (MAT_DIRT | MAT_DIRT2)) != 0;
	}

	public boolean isRock(int palIdx) {
		return (materials[palIdx & 0xFF] & MAT_ROCK) != 0;
	}

	public boolean isBackground(int palIdx) {
		return (materials[palIdx & 0xFF] & MAT_BACKGROUND) != 0;
	}

	public boolean isSeeShadow(int palIdx) {
		return (materials[palIdx & 0xFF] & MAT_SEE_SHADOW) != 0;
	}

	public boolean isWorm(int palIdx) {
		return (materials[palIdx & 0xFF] & MAT_WORM) != 0;
	}

	private static int u8(byte[] b, int off) {
		return b[off] & 0xFF;
	}

	private static int u16(byte[] b, int off) {
		return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
	}

	private static int s16(byte[] b, int off) {
		return (short) u16(b, off);
	}

	private static int s32(byte[] b, int off) {
		return (b[off] & 0xFF)
				| ((b[off + 1] & 0xFF) << 8)
				| ((b[off + 2] & 0xFF) << 16)
				| ((b[off + 3] & 0xFF) << 24);
	}

	private static int s24(byte[] b, int loOff, int hiOff) {
		return (b[hiOff] << 16) | u16(b, loOff);
	}

	private static int s32Split(byte[] b, int loOff, int hiOff) {
		return (s16(b, hiOff) << 16) | u16(b, loOff);
	}

	private static String readPascalString(byte[] b, int off) {
		int len = b[off] & 0xFF;
		return new String(b, off + 1, len, StandardCharsets.ISO_8859_1);
	}
}
