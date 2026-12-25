package project;

import java.nio.file.Path;
import static project.LieroResourceLoader.Section;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;



/**
 * Authentic Liero 1.33 parameters (originally stored in LIERO.EXE, 135,856 bytes, Borland Turbo Pascal 7.0 MZ).
 * Holds all 40 weapons, 14 sObject types, 24 nObject types, 9 textures, 256 material bitmasks,
 * 256-entry 16.16 fixed-point sintab, 250-glyph 8x8 bitmap font, 256-color 6-bit VGA palette,
 * 4 colour animations, 30 sound names, menu item tables, AI parameters, and all x86 physics
 * constants.
 *
 * The values were extracted once from LIERO.EXE and live in named-property resource files under the
 * project's {@code resources/} directory ({@code weapons.cfg}, {@code nobjects.cfg}, {@code sobjects.cfg},
 * {@code misc.cfg}, {@code graphics/palette.cfg}, {@code graphics/tables.cfg}, {@code graphics/font.cfg}),
 * loaded by {@link LieroResourceLoader}, so LIERO.EXE is never read at runtime.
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
		public int colour;
		public int disColour;
		public String text;

		public MenuEntry(int colour, int disColour, String text) {
			this.colour = colour;
			this.disColour = disColour;
			this.text = text;
		}
	}

	// Tables extracted from LIERO.EXE (loaded from resources/)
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

	// Strings extracted from LIERO.EXE (loaded from resources/)
	public String strCommittedSuicide;
	public String strKilled;
	public String strYoureIt;
	public String strLoadingAndThinking;
	public String strPressAnyKey;

	// Physics constants extracted from 16-bit x86 immediate operands in LIERO.EXE (loaded from resources/)
	public int nrInitialLength;
	public int nrAttachLength;
	public int wormGravity;
	public int walkVelLeft;
	public int maxVelLeft;
	public int walkVelRight;
	public int maxVelRight;
	public int jumpForce;
	public int minBounceUp;
	public int minBounceDown;
	public int minBounceLeft;
	public int minBounceRight;
	public int maxAimVelLeft;
	public int aimAccLeft;
	public int maxAimVelRight;
	public int aimAccRight;
	public int ninjaropeGravity;
	public int nrMinLength;
	public int nrMaxLength;
	public int bonusGravity;
	public int bObjGravity;
	public int wormFricMult;
	public int wormFricDiv;
	public int wormMinSpawnDistLast;
	public int wormMinSpawnDistEnemy;
	public int wormSpawnRectX;
	public int wormSpawnRectY;
	public int wormSpawnRectW;
	public int wormSpawnRectH;
	public int aimFricMult;
	public int aimFricDiv;
	public int nrThrowVelX;
	public int nrThrowVelY;
	public int nrForceShlX;
	public int nrForceDivX;
	public int nrForceShlY;
	public int nrForceDivY;
	public int nrForceLenShl;
	public int bonusBounceMul;
	public int bonusBounceDiv;
	public int bonusFlickerTime;
	public int bonusDropChance;
	public int splinterLarpaVelDiv;
	public int splinterCracklerVelDiv;
	public int bonusSpawnRectW;
	public int bonusSpawnRectH;
	public int nrPullVel;
	public int nrReleaseVel;
	public int aimMaxRight;
	public int aimMinRight;
	public int aimMaxLeft;
	public int aimMinLeft;
	public int nrColourBegin;
	public int nrColourEnd;
	public int bonusExplodeRisk;
	public int bonusHealthVar;
	public int bonusMinHealth;
	public int firstBloodColour;
	public int numBloodColours;
	public int laserWeapon;
	public int exeSize;

	private static final String[] WEAPON_INTS = {
		"id", "detectDistance", "blowAway", "gravity", "launchSound", "exploSound", "speed", "addSpeed",
		"distribution", "parts", "recoil", "multSpeed", "delay", "loadingTime", "ammo", "createOnExp",
		"dirtEffect", "leaveShells", "leaveShellDelay", "fireCone", "bounce", "timeToExplo", "timeToExploV",
		"hitDamage", "bloodOnHit", "startFrame", "numFrames", "shotType", "colourBullets", "splinterAmount",
		"splinterColour", "splinterType", "splinterScatter", "objTrailType", "objTrailDelay", "partTrailType",
		"partTrailObj", "partTrailDelay"
	};
	private static final String[] WEAPON_BOOLS = {
		"affectByWorm", "shadow", "laserSight", "loopSound", "playReloadSound", "wormExplode", "explGround",
		"wormCollide", "collideWithObjects", "affectByExplosions", "loopAnim"
	};
	private static final String[] SOBJECT_INTS = {
		"id", "startSound", "numSounds", "animDelay", "startFrame", "numFrames", "detectRange", "damage",
		"blowAway", "shake", "flash", "dirtEffect"
	};
	private static final String[] NOBJECT_INTS = {
		"id", "detectDistance", "gravity", "speed", "speedV", "distribution", "blowAway", "bounce", "hitDamage",
		"bloodOnHit", "startFrame", "numFrames", "colourBullets", "createOnExp", "dirtEffect", "splinterAmount",
		"splinterColour", "splinterType", "bloodTrailDelay", "leaveObj", "leaveObjDelay", "timeToExplo",
		"timeToExploV"
	};
	private static final String[] NOBJECT_BOOLS = {
		"wormExplode", "explGround", "wormDestroy", "drawOnMap", "affectByExplosions", "bloodTrail"
	};

	private static final String[] STRING_FIELDS = {
		"strCommittedSuicide", "strKilled", "strYoureIt", "strLoadingAndThinking", "strPressAnyKey"
	};
	private static final String[] CONSTANT_FIELDS = {
		"nrInitialLength", "nrAttachLength", "wormGravity", "walkVelLeft", "maxVelLeft", "walkVelRight",
		"maxVelRight", "jumpForce", "minBounceUp", "minBounceDown", "minBounceLeft", "minBounceRight",
		"maxAimVelLeft", "aimAccLeft", "maxAimVelRight", "aimAccRight", "ninjaropeGravity", "nrMinLength",
		"nrMaxLength", "bonusGravity", "bObjGravity", "wormFricMult", "wormFricDiv", "wormMinSpawnDistLast",
		"wormMinSpawnDistEnemy", "wormSpawnRectX", "wormSpawnRectY", "wormSpawnRectW", "wormSpawnRectH",
		"aimFricMult", "aimFricDiv", "nrThrowVelX", "nrThrowVelY", "nrForceShlX", "nrForceDivX", "nrForceShlY",
		"nrForceDivY", "nrForceLenShl", "bonusBounceMul", "bonusBounceDiv", "bonusFlickerTime",
		"bonusDropChance", "splinterLarpaVelDiv", "splinterCracklerVelDiv", "bonusSpawnRectW",
		"bonusSpawnRectH", "nrPullVel", "nrReleaseVel", "aimMaxRight", "aimMinRight", "aimMaxLeft",
		"aimMinLeft", "nrColourBegin", "nrColourEnd", "bonusExplodeRisk", "bonusHealthVar", "bonusMinHealth",
		"firstBloodColour", "numBloodColours", "laserWeapon", "exeSize"
	};

	private LieroExeData(Path resourcesDir) {
		loadWeapons(resourcesDir);
		loadNObjects(resourcesDir);
		loadSObjectsAndTextures(resourcesDir);
		loadMisc(resourcesDir);
		loadGraphics(resourcesDir);
	}

	private static Map<String, Section> indexed(String file, List<Section> sections, String kind, int count) {
		Map<String, Section> byIndex = new LinkedHashMap<>();
		for (Section s : sections) {
			String[] parts = s.header.split(" ");
			if (parts.length != 2 || !parts[0].equals(kind)) {
				throw s.error("unexpected section [" + s.header + "], expected [" + kind + " N]");
			}
			int idx;
			try {
				idx = Integer.parseInt(parts[1]);
			} catch (NumberFormatException e) {
				throw s.error("section index must be an integer");
			}
			if (idx < 0 || idx >= count) {
				throw s.error("section index out of range 0.." + (count - 1));
			}
			byIndex.put(Integer.toString(idx), s);
		}
		for (int i = 0; i < count; i++) {
			if (!byIndex.containsKey(Integer.toString(i))) {
				throw new IllegalStateException(file + ": missing section [" + kind + " " + i + "]");
			}
		}
		return byIndex;
	}

	private static void setInt(Object target, String field, int value, Section s) {
		try {
			target.getClass().getField(field).setInt(target, value);
		} catch (ReflectiveOperationException e) {
			throw s.error("cannot assign property '" + field + "': " + e);
		}
	}

	private static void setBool(Object target, String field, boolean value, Section s) {
		try {
			target.getClass().getField(field).setBoolean(target, value);
		} catch (ReflectiveOperationException e) {
			throw s.error("cannot assign property '" + field + "': " + e);
		}
	}

	private static String[] keys(String[] a, String[] b, String... extra) {
		List<String> all = new ArrayList<>();
		all.addAll(List.of(a));
		all.addAll(List.of(b));
		all.addAll(List.of(extra));
		return all.toArray(new String[0]);
	}

	private void loadWeapons(Path dir) {
		String file = "weapons.cfg";
		Map<String, Section> secs = indexed(file, LieroResourceLoader.parse(file, LieroResourceLoader.read(dir, file)), "weapon", weapons.length);
		for (int i = 0; i < weapons.length; i++) {
			Section s = secs.get(Integer.toString(i));
			s.checkKeys(keys(WEAPON_INTS, WEAPON_BOOLS, "name"));
			Weapon x = new Weapon();
			for (String k : WEAPON_INTS) setInt(x, k, s.requireInt(k), s);
			for (String k : WEAPON_BOOLS) setBool(x, k, s.requireBool(k), s);
			x.name = s.requireString("name");
			if (x.id != i) throw s.error("id = " + x.id + " does not match section index " + i);
			weapons[i] = x;
		}
	}

	private void loadNObjects(Path dir) {
		String file = "nobjects.cfg";
		Map<String, Section> secs = indexed(file, LieroResourceLoader.parse(file, LieroResourceLoader.read(dir, file)), "nobject", nObjects.length);
		for (int i = 0; i < nObjects.length; i++) {
			Section s = secs.get(Integer.toString(i));
			s.checkKeys(keys(NOBJECT_INTS, NOBJECT_BOOLS));
			NObjectType x = new NObjectType();
			for (String k : NOBJECT_INTS) setInt(x, k, s.requireInt(k), s);
			for (String k : NOBJECT_BOOLS) setBool(x, k, s.requireBool(k), s);
			if (x.id != i) throw s.error("id = " + x.id + " does not match section index " + i);
			nObjects[i] = x;
		}
	}

	private void loadSObjectsAndTextures(Path dir) {
		String file = "sobjects.cfg";
		List<Section> all = LieroResourceLoader.parse(file, LieroResourceLoader.read(dir, file));
		List<Section> so = new ArrayList<>();
		List<Section> tx = new ArrayList<>();
		for (Section s : all) {
			if (s.header.startsWith("sobject ")) so.add(s);
			else if (s.header.startsWith("texture ")) tx.add(s);
			else throw s.error("unexpected section [" + s.header + "], expected [sobject N] or [texture N]");
		}
		Map<String, Section> secs = indexed(file, so, "sobject", sObjects.length);
		for (int i = 0; i < sObjects.length; i++) {
			Section s = secs.get(Integer.toString(i));
			s.checkKeys(keys(SOBJECT_INTS, new String[0], "shadow"));
			SObjectType x = new SObjectType();
			for (String k : SOBJECT_INTS) setInt(x, k, s.requireInt(k), s);
			x.shadow = s.requireBool("shadow");
			if (x.id != i) throw s.error("id = " + x.id + " does not match section index " + i);
			sObjects[i] = x;
		}
		Map<String, Section> texs = indexed(file, tx, "texture", textures.length);
		for (int i = 0; i < textures.length; i++) {
			Section s = texs.get(Integer.toString(i));
			s.checkKeys("nDrawBack", "mFrame", "sFrame", "rFrame");
			Texture x = new Texture();
			x.nDrawBack = s.requireBool("nDrawBack");
			x.mFrame = s.requireInt("mFrame");
			x.sFrame = s.requireInt("sFrame");
			x.rFrame = s.requireInt("rFrame");
			textures[i] = x;
		}
	}

	private static Section named(String file, Map<String, Section> byName, String name) {
		Section s = byName.get(name);
		if (s == null) throw new IllegalStateException(file + ": missing section [" + name + "]");
		return s;
	}

	private static Map<String, Section> namedSections(String file, List<Section> sections, String... allowed) {
		Map<String, Section> byName = new LinkedHashMap<>();
		List<String> ok = List.of(allowed);
		for (Section s : sections) {
			if (!ok.contains(s.header)) {
				throw s.error("unknown section [" + s.header + "]");
			}
			byName.put(s.header, s);
		}
		return byName;
	}

	/** Reads a section whose keys are exactly the indices 0..count-1. */
	private static void checkIndexKeys(Section s, int count) {
		if (!s.rows.isEmpty()) throw s.error("unexpected data row '" + s.rows.get(0) + "'");
		for (String k : s.props.keySet()) {
			int idx;
			try {
				idx = Integer.parseInt(k);
			} catch (NumberFormatException e) {
				throw s.error("unknown property '" + k + "' (expected indices 0.." + (count - 1) + ")");
			}
			if (idx < 0 || idx >= count || !k.equals(Integer.toString(idx))) {
				throw s.error("index '" + k + "' out of range 0.." + (count - 1));
			}
		}
		for (int i = 0; i < count; i++) s.require(Integer.toString(i));
	}


	private void loadMisc(Path dir) {
		String file = "misc.cfg";
		Map<String, Section> secs = namedSections(file, LieroResourceLoader.parse(file, LieroResourceLoader.read(dir, file)),
				"strings", "constants", "soundNames", "weapOrder", "aiParams", "bonusRandTimer", "bonus", "colourAnim",
				"mainMenuEntries", "settingsMenuEntries", "playerMenuEntries");

		Section strings = named(file, secs, "strings");
		strings.checkKeys(STRING_FIELDS);
		for (String k : STRING_FIELDS) {
			String v = strings.requireString(k);
			switch (k) {
				case "strCommittedSuicide" -> strCommittedSuicide = v;
				case "strKilled" -> strKilled = v;
				case "strYoureIt" -> strYoureIt = v;
				case "strLoadingAndThinking" -> strLoadingAndThinking = v;
				case "strPressAnyKey" -> strPressAnyKey = v;
				default -> throw strings.error("unknown string '" + k + "'");
			}
		}

		Section constants = named(file, secs, "constants");
		constants.checkKeys(CONSTANT_FIELDS);
		for (String k : CONSTANT_FIELDS) {
			try {
				LieroExeData.class.getField(k).setInt(this, constants.requireInt(k));
			} catch (ReflectiveOperationException e) {
				throw constants.error("cannot assign constant '" + k + "': " + e);
			}
		}

		Section sounds = named(file, secs, "soundNames");
		checkIndexKeys(sounds, soundNames.length);
		for (int i = 0; i < soundNames.length; i++) soundNames[i] = sounds.requireString(Integer.toString(i));

		Section order = named(file, secs, "weapOrder");
		checkIndexKeys(order, weapOrder.length);
		for (int i = 0; i < weapOrder.length; i++) weapOrder[i] = order.requireInt(Integer.toString(i));

		Section ai = named(file, secs, "aiParams");
		checkIndexKeys(ai, aiParams.length);
		for (int i = 0; i < aiParams.length; i++) {
			int[] row = LieroResourceLoader.parseIntList(ai, Integer.toString(i));
			if (row.length != aiParams[i].length) throw ai.error("aiParams " + i + " must have " + aiParams[i].length + " values");
			System.arraycopy(row, 0, aiParams[i], 0, row.length);
		}

		Section bonusTimer = named(file, secs, "bonusRandTimer");
		checkIndexKeys(bonusTimer, bonusRandTimer.length);
		for (int i = 0; i < bonusRandTimer.length; i++) {
			int[] row = LieroResourceLoader.parseIntList(bonusTimer, Integer.toString(i));
			if (row.length != bonusRandTimer[i].length) throw bonusTimer.error("bonusRandTimer " + i + " must have " + bonusRandTimer[i].length + " values");
			System.arraycopy(row, 0, bonusRandTimer[i], 0, row.length);
		}

		Section bonus = named(file, secs, "bonus");
		bonus.checkKeys("sObjects", "frames");
		int[] bs = LieroResourceLoader.parseIntList(bonus, "sObjects");
		int[] bf = LieroResourceLoader.parseIntList(bonus, "frames");
		if (bs.length != bonusSObjects.length || bf.length != bonusFrames.length) throw bonus.error("bonus lists must have 2 values each");
		System.arraycopy(bs, 0, bonusSObjects, 0, bs.length);
		System.arraycopy(bf, 0, bonusFrames, 0, bf.length);

		Section anim = named(file, secs, "colourAnim");
		checkIndexKeys(anim, colourAnim.length);
		for (int i = 0; i < colourAnim.length; i++) {
			int[] row = LieroResourceLoader.parseIntList(anim, Integer.toString(i));
			if (row.length != 2) throw anim.error("colourAnim " + i + " must have 2 values");
			colourAnim[i][0] = row[0];
			colourAnim[i][1] = row[1];
		}

		loadMenu(file, named(file, secs, "mainMenuEntries"), mainMenuEntries);
		loadMenu(file, named(file, secs, "settingsMenuEntries"), settingsMenuEntries);
		loadMenu(file, named(file, secs, "playerMenuEntries"), playerMenuEntries);
	}

	private static void loadMenu(String file, Section s, MenuEntry[] out) {
		checkIndexKeys(s, out.length);
		for (int i = 0; i < out.length; i++) {
			String key = Integer.toString(i);
			String v = s.require(key).trim();
			// colour, disColour, "text"
			int c1 = v.indexOf(',');
			int c2 = c1 < 0 ? -1 : v.indexOf(',', c1 + 1);
			if (c2 < 0) throw s.error("menu entry " + i + " must be 'colour, disColour, \"text\"'");
			int colour;
			int disColour;
			try {
				colour = Integer.parseInt(v.substring(0, c1).trim());
				disColour = Integer.parseInt(v.substring(c1 + 1, c2).trim());
			} catch (NumberFormatException e) {
				throw s.error("menu entry " + i + " colours must be integers");
			}
			String text = v.substring(c2 + 1).trim();
			if (text.length() < 2 || text.charAt(0) != '"' || text.charAt(text.length() - 1) != '"') {
				throw s.error("menu entry " + i + " text must be a double-quoted string");
			}
			Section holder = new Section(file, s.header, s.line);
			holder.props.put("text", text);
			out[i] = new MenuEntry(colour, disColour, holder.requireString("text"));
		}
	}

	private void loadGraphics(Path dir) {
		String pf = "graphics/palette.cfg";
		Map<String, Section> ps = namedSections(pf, LieroResourceLoader.parse(pf, LieroResourceLoader.read(dir, pf)), "palette");
		Section pal = named(pf, ps, "palette");
		checkIndexKeys(pal, 256);
		for (int i = 0; i < 256; i++) {
			int[] rgb = LieroResourceLoader.parseIntList(pal, Integer.toString(i));
			if (rgb.length != 3) throw pal.error("palette entry " + i + " must have r g b");
			for (int c = 0; c < 3; c++) {
				if (rgb[c] < 0 || rgb[c] > 63) throw pal.error("palette entry " + i + " component out of 6-bit range 0..63");
				palette6[i][c] = rgb[c];
			}
			paletteRgb[i] = ((rgb[0] * 255 / 63) << 16) | ((rgb[1] * 255 / 63) << 8) | (rgb[2] * 255 / 63);
		}

		String tf = "graphics/tables.cfg";
		Map<String, Section> ts = namedSections(tf, LieroResourceLoader.parse(tf, LieroResourceLoader.read(dir, tf)), "materials", "sintab");
		Section mats = named(tf, ts, "materials");
		if (!mats.rows.isEmpty()) throw mats.error("unexpected data row '" + mats.rows.get(0) + "'");
		boolean[] seen = new boolean[256];
		for (Map.Entry<String, String> e : mats.props.entrySet()) {
			int start;
			try {
				start = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				throw mats.error("unknown property '" + e.getKey() + "'");
			}
			int[] row = LieroResourceLoader.parseIntList(mats, e.getKey());
			for (int j = 0; j < row.length; j++) {
				int idx = start + j;
				if (start < 0 || idx >= 256) throw mats.error("materials index " + idx + " out of range 0..255");
				if (seen[idx]) throw mats.error("materials index " + idx + " given twice");
				seen[idx] = true;
				materials[idx] = row[j];
			}
		}
		for (int i = 0; i < 256; i++) {
			if (!seen[i]) throw mats.error("missing materials index " + i);
		}

		Section sin = named(tf, ts, "sintab");
		checkIndexKeys(sin, 128);
		for (int i = 0; i < 128; i++) {
			int[] pair = LieroResourceLoader.parseIntList(sin, Integer.toString(i));
			if (pair.length != 2) throw sin.error("sintab " + i + " must be 'cos sin'");
			sintab[i * 2] = pair[0];
			sintab[i * 2 + 1] = pair[1];
		}

		String ff = "graphics/font.cfg";
		Map<String, Section> glyphs = indexed(ff, LieroResourceLoader.parse(ff, LieroResourceLoader.read(dir, ff)), "glyph", font.length);
		for (int i = 0; i < font.length; i++) {
			Section s = glyphs.get(Integer.toString(i));
			s.checkKeysAllowRows("width");
			if (s.rows.size() != 8) throw s.error("glyph must have 8 pixel rows, got " + s.rows.size());
			FontGlyph g = new FontGlyph();
			g.width = s.requireInt("width");
			for (int r = 0; r < 8; r++) {
				String row = s.rows.get(r);
				if (row.length() != 7) throw s.error("glyph pixel row must have 7 hex digits, got '" + row + "'");
				for (int c = 0; c < 7; c++) {
					int d = Character.digit(row.charAt(c), 16);
					if (d < 0) throw s.error("invalid hex digit in glyph row '" + row + "'");
					g.pixels[r * 7 + c] = (byte) d;
				}
			}
			font[i] = g;
		}
	}

	/**
	 * Returns the authentic Liero 1.33 parameters, loaded from the project's named-property
	 * resource files under {@code resources/}. Does not read LIERO.EXE.
	 */
	public static LieroExeData embedded() {
		return fromResources(LieroResourceLoader.findResourcesDir());
	}

	/** Loads the parameters from an explicit {@code resources/} directory. */
	public static LieroExeData fromResources(Path resourcesDir) {
		return new LieroExeData(resourcesDir);
	}

	/**
	 * Compatibility wrapper for callers that previously passed the LIERO.EXE path.
	 * The path is ignored: the parameters come from the project's {@code resources/} files,
	 * so LIERO.EXE does not need to exist.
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
