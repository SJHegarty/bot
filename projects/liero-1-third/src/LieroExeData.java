package project;

import java.nio.file.Path;

/**
 * Authentic Liero 1.33 parameters (originally stored in LIERO.EXE, 135,856 bytes, Borland Turbo Pascal 7.0 MZ).
 * Holds all 40 weapons, 14 sObject types, 24 nObject types, 9 textures, 256 material bitmasks,
 * 256-entry 16.16 fixed-point sintab, 250-glyph 8x8 bitmap font, 256-color 6-bit VGA palette,
 * 4 colour animations, 30 sound names, menu item tables, AI parameters, and all x86 physics
 * constants.
 *
 * The values were extracted once from LIERO.EXE and are now embedded directly in Java source
 * ({@link LieroEmbeddedWeapons}, {@link LieroEmbeddedObjects}, {@link LieroEmbeddedGraphics},
 * {@link LieroEmbeddedMisc}), so LIERO.EXE is never read at runtime.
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

	// Tables extracted from LIERO.EXE (embedded in source)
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

	// Strings extracted from LIERO.EXE (embedded in source)
	public final String strCommittedSuicide;
	public final String strKilled;
	public final String strYoureIt;
	public final String strLoadingAndThinking;
	public final String strPressAnyKey;

	// Physics constants extracted from 16-bit x86 immediate operands in LIERO.EXE (embedded in source)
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

	private LieroExeData() {
		this.strCommittedSuicide = LieroEmbeddedMisc.strCommittedSuicide;
		this.strKilled = LieroEmbeddedMisc.strKilled;
		this.strYoureIt = LieroEmbeddedMisc.strYoureIt;
		this.strLoadingAndThinking = LieroEmbeddedMisc.strLoadingAndThinking;
		this.strPressAnyKey = LieroEmbeddedMisc.strPressAnyKey;
		this.nrInitialLength = LieroEmbeddedMisc.nrInitialLength;
		this.nrAttachLength = LieroEmbeddedMisc.nrAttachLength;
		this.wormGravity = LieroEmbeddedMisc.wormGravity;
		this.walkVelLeft = LieroEmbeddedMisc.walkVelLeft;
		this.maxVelLeft = LieroEmbeddedMisc.maxVelLeft;
		this.walkVelRight = LieroEmbeddedMisc.walkVelRight;
		this.maxVelRight = LieroEmbeddedMisc.maxVelRight;
		this.jumpForce = LieroEmbeddedMisc.jumpForce;
		this.minBounceUp = LieroEmbeddedMisc.minBounceUp;
		this.minBounceDown = LieroEmbeddedMisc.minBounceDown;
		this.minBounceLeft = LieroEmbeddedMisc.minBounceLeft;
		this.minBounceRight = LieroEmbeddedMisc.minBounceRight;
		this.maxAimVelLeft = LieroEmbeddedMisc.maxAimVelLeft;
		this.aimAccLeft = LieroEmbeddedMisc.aimAccLeft;
		this.maxAimVelRight = LieroEmbeddedMisc.maxAimVelRight;
		this.aimAccRight = LieroEmbeddedMisc.aimAccRight;
		this.ninjaropeGravity = LieroEmbeddedMisc.ninjaropeGravity;
		this.nrMinLength = LieroEmbeddedMisc.nrMinLength;
		this.nrMaxLength = LieroEmbeddedMisc.nrMaxLength;
		this.bonusGravity = LieroEmbeddedMisc.bonusGravity;
		this.bObjGravity = LieroEmbeddedMisc.bObjGravity;
		this.wormFricMult = LieroEmbeddedMisc.wormFricMult;
		this.wormFricDiv = LieroEmbeddedMisc.wormFricDiv;
		this.wormMinSpawnDistLast = LieroEmbeddedMisc.wormMinSpawnDistLast;
		this.wormMinSpawnDistEnemy = LieroEmbeddedMisc.wormMinSpawnDistEnemy;
		this.wormSpawnRectX = LieroEmbeddedMisc.wormSpawnRectX;
		this.wormSpawnRectY = LieroEmbeddedMisc.wormSpawnRectY;
		this.wormSpawnRectW = LieroEmbeddedMisc.wormSpawnRectW;
		this.wormSpawnRectH = LieroEmbeddedMisc.wormSpawnRectH;
		this.aimFricMult = LieroEmbeddedMisc.aimFricMult;
		this.aimFricDiv = LieroEmbeddedMisc.aimFricDiv;
		this.nrThrowVelX = LieroEmbeddedMisc.nrThrowVelX;
		this.nrThrowVelY = LieroEmbeddedMisc.nrThrowVelY;
		this.nrForceShlX = LieroEmbeddedMisc.nrForceShlX;
		this.nrForceDivX = LieroEmbeddedMisc.nrForceDivX;
		this.nrForceShlY = LieroEmbeddedMisc.nrForceShlY;
		this.nrForceDivY = LieroEmbeddedMisc.nrForceDivY;
		this.nrForceLenShl = LieroEmbeddedMisc.nrForceLenShl;
		this.bonusBounceMul = LieroEmbeddedMisc.bonusBounceMul;
		this.bonusBounceDiv = LieroEmbeddedMisc.bonusBounceDiv;
		this.bonusFlickerTime = LieroEmbeddedMisc.bonusFlickerTime;
		this.bonusDropChance = LieroEmbeddedMisc.bonusDropChance;
		this.splinterLarpaVelDiv = LieroEmbeddedMisc.splinterLarpaVelDiv;
		this.splinterCracklerVelDiv = LieroEmbeddedMisc.splinterCracklerVelDiv;
		this.bonusSpawnRectW = LieroEmbeddedMisc.bonusSpawnRectW;
		this.bonusSpawnRectH = LieroEmbeddedMisc.bonusSpawnRectH;
		this.nrPullVel = LieroEmbeddedMisc.nrPullVel;
		this.nrReleaseVel = LieroEmbeddedMisc.nrReleaseVel;
		this.aimMaxRight = LieroEmbeddedMisc.aimMaxRight;
		this.aimMinRight = LieroEmbeddedMisc.aimMinRight;
		this.aimMaxLeft = LieroEmbeddedMisc.aimMaxLeft;
		this.aimMinLeft = LieroEmbeddedMisc.aimMinLeft;
		this.nrColourBegin = LieroEmbeddedMisc.nrColourBegin;
		this.nrColourEnd = LieroEmbeddedMisc.nrColourEnd;
		this.bonusExplodeRisk = LieroEmbeddedMisc.bonusExplodeRisk;
		this.bonusHealthVar = LieroEmbeddedMisc.bonusHealthVar;
		this.bonusMinHealth = LieroEmbeddedMisc.bonusMinHealth;
		this.firstBloodColour = LieroEmbeddedMisc.firstBloodColour;
		this.numBloodColours = LieroEmbeddedMisc.numBloodColours;
		this.laserWeapon = LieroEmbeddedMisc.laserWeapon;
		this.exeSize = LieroEmbeddedMisc.exeSize;

		LieroEmbeddedWeapons.fill(weapons, weapOrder);
		LieroEmbeddedObjects.fill(sObjects, nObjects, textures);
		LieroEmbeddedGraphics.fill(materials, sintab, palette6, paletteRgb, font);
		LieroEmbeddedMisc.fill(this);
	}

	/**
	 * Returns the authentic Liero 1.33 parameters embedded in Java source.
	 * Does not read LIERO.EXE (or any other file).
	 */
	public static LieroExeData embedded() {
		return new LieroExeData();
	}

	/**
	 * Compatibility wrapper for callers that previously passed the LIERO.EXE path.
	 * The path is ignored: the parameters now come from the embedded Java source tables,
	 * so the file does not need to exist.
	 */
	public static LieroExeData load(Path exePath) {
		return embedded();
	}


	public int cosTable(int angle128) {
		return sintab[(angle128 & 127) * 2];
	}

	public int sinTable(int angle128) {
		return sintab[(angle128 & 127) * 2 + 1];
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
}
