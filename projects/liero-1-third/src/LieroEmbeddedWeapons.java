package project;

/**
 * Liero 1.33 weapon table (all 40 weapons) and the alphabetical weapon-menu order,
 * extracted once from LIERO.EXE and embedded here as plain Java source.
 * Each row lists every {@link LieroExeData.Weapon} field in declaration order:
 * id, name, detectDistance, affectByWorm, blowAway, gravity, shadow, laserSight, launchSound,
 * loopSound, exploSound, speed, addSpeed, distribution, parts, recoil, multSpeed, delay,
 * loadingTime, ammo, createOnExp, dirtEffect, leaveShells, leaveShellDelay, playReloadSound,
 * wormExplode, explGround, wormCollide, fireCone, collideWithObjects, affectByExplosions, bounce,
 * timeToExplo, timeToExploV, hitDamage, bloodOnHit, startFrame, numFrames, loopAnim, shotType,
 * colourBullets, splinterAmount, splinterColour, splinterType, splinterScatter, objTrailType,
 * objTrailDelay, partTrailType, partTrailObj, partTrailDelay.
 */
final class LieroEmbeddedWeapons {

	private LieroEmbeddedWeapons() {
	}

	static final Object[][] WEAPONS = {
		// 0: SHOTGUN
		{
			0,
			"SHOTGUN",
			0, true, 4, 5124, true, true, -1, true, -1, 0,
			170, 0, 0, 15, 1591, 100, 0, 38, 4, 2,
			0, 1, true, true, false, true, 1, true, false, 0,
			0, 400, 50, 1, 1027, 69, false, 0, 0, 75,
			0, -1, 3, -1, 0, 0, -1, 0
		},
		// 1: CHAINGUN
		{
			1,
			"CHAINGUN",
			0, true, 5, 8973, true, true, -1, true, -1, 0,
			300, 0, 125, 1, 3910, 100, 70, 2, 49, 2,
			0, 2, true, true, false, true, 1, true, false, 0,
			0, 1000, 0, 3, 7700, 0, false, 0, 0, 68,
			0, -1, 3, -1, 0, 0, -1, 0
		},
		// 2: RIFLE
		{
			2,
			"RIFLE",
			0, true, 70, 3612, false, true, 0, true, -1, 14,
			180, 0, 0, 1, 0, 100, 30, 28, 0, 2,
			0, 1, true, true, false, true, 1, true, false, 0,
			7710, 70, 44, 34, 0, 70, false, 0, 4, 68,
			4, 66, 4, -1, 0, 0, -1, 0
		},
		// 3: BAZOOKA
		{
			3,
			"BAZOOKA",
			1, true, 0, 539, false, true, -1, true, -1, 0,
			40, 0, 0, 1, 8960, 98, 20, 2, 2, 0,
			0, 0, true, true, true, true, 1, true, false, 0,
			40, 13000, 1, 12, 3860, 0, false, 0, 3, 0,
			12, 65, 4, -1, 4, 4, -1, 0
		},
		// 4: DIRTBALL
		{
			4,
			"DIRTBALL",
			0, true, 0, 4130, true, true, -1, true, -1, 0,
			180, 0, 64, 1, 15, 100, 0, 194, 4, -1,
			5, 0, true, true, true, false, 0, false, false, 1,
			0, 45, 4, 0, 10, 85, false, 0, 0, 0,
			5, -1, 14, -1, 0, 0, -1, 0
		},
		// 5: EXPLOSIVES
		{
			5,
			"EXPLOSIVES",
			0, true, 0, 9749, true, true, -1, true, -1, 0,
			150, 0, 31, 3, 5120, 100, 0, 1, 0, 0,
			0, 0, true, false, true, false, 0, false, false, 1,
			40, 150, 0, 0, 1536, 0, true, 1, 0, 0,
			0, -1, 3, -1, 0, 0, -1, 0
		},
		// 6: MINE
		{
			6,
			"MINE",
			2, true, 60, 2309, true, true, -1, true, -1, 0,
			200, 0, 176, 1, 30, 100, 10, 24, 0, 0,
			0, 0, true, false, true, false, 1, false, false, 1,
			25600, 0, 88, 12, 4608, 68, true, 1, 0, 0,
			5, 65, 4, -1, 0, 0, -1, 0
		},
		// 7: WINCHESTER
		{
			7,
			"WINCHESTER",
			0, true, 70, 6406, false, true, -1, true, -1, 0,
			220, 0, 54, 1, 6, 100, 30, 1, 8, 2,
			0, 1, true, true, false, true, 1, true, false, 0,
			12800, 380, 2, 12, 2, 0, false, 0, 4, 68,
			3, 66, 4, -1, 0, 0, -1, 0
		},
		// 8: DOOMSDAY
		{
			8,
			"DOOMSDAY",
			1, true, 15, 6154, false, true, -1, true, -1, 0,
			100, 0, 224, 2, 5320, 100, 0, 220, 7, 1,
			0, 0, true, true, true, true, 1, true, false, 0,
			0, 0, 10, 0, 1026, 255, false, 0, 3, 0,
			0, -1, 3, -1, 7, 2, -1, 0
		},
		// 9: FLAMER
		{
			9,
			"FLAMER",
			1, true, 0, 9256, false, false, -1, false, 0, 1294,
			110, 0, 46, 2, 10, 100, 0, 0, 99, -1,
			6, 0, true, false, false, true, 1, false, false, 0,
			16640, 700, 0, 1, 0, 255, true, 0, 0, 0,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 10: GRENADE
		{
			10,
			"GRENADE",
			0, true, 0, 2835, true, true, -1, true, -1, 0,
			130, 0, 32, 1, 7680, 100, 0, 128, 0, 0,
			0, 0, true, false, false, false, 0, false, false, 1,
			25690, 120, 20, 0, 3840, 69, true, 1, 0, 0,
			50, 53, 6, -1, 0, 0, -1, 0
		},
		// 11: LARPA
		{
			11,
			"LARPA",
			1, true, 40, 6674, true, true, -1, true, -1, 5,
			220, 0, 3, 1, 20, 100, 1, 2, 4, 1,
			0, 0, true, true, true, true, 1, true, false, 0,
			25675, 0, 0, 0, 4608, 0, false, 0, 1, 0,
			5, 66, 4, -1, 0, 0, 0, 6
		},
		// 12: BLASTER
		{
			12,
			"BLASTER",
			0, true, 0, 7436, true, true, -1, true, -1, 0,
			230, 150, 44, 1, 12802, 100, 0, 194, 2, 0,
			0, 0, true, true, true, true, 0, true, false, 0,
			20480, 0, 0, 0, 3840, 83, false, 0, 0, 0,
			45, 74, 4, -1, 4, 8, -1, 0
		},
		// 13: BOUNCY MINE
		{
			13,
			"BOUNCY MINE",
			2, true, 22, 3847, true, true, -1, true, -1, 0,
			170, 0, 1, 1, 5160, 100, 0, 1, 0, 1,
			0, 0, true, false, true, false, 1, false, false, 1,
			25600, 150, 0, 18, 1551, 0, true, 1, 0, 0,
			7, 65, 4, -1, 0, 0, -1, 0
		},
		// 14: MINIGUN
		{
			14,
			"MINIGUN",
			0, true, 5, 9495, true, true, -1, true, -1, 0,
			100, 0, 0, 1, 0, 100, 0, 134, 69, 2,
			0, 4, true, true, false, true, 1, true, false, 0,
			15360, 4000, 50, 2, 5120, 84, false, 0, 0, 68,
			0, -1, 3, -1, 0, 0, -1, 0
		},
		// 15: CLUSTER BOMB
		{
			15,
			"CLUSTER BOMB",
			0, true, 0, 7969, false, true, -1, true, -1, 5,
			190, 0, 0, 1, 512, 100, 0, 1, 0, 0,
			0, 0, true, false, false, false, 0, false, false, 1,
			0, 130, 0, 0, 768, 0, true, 1, 0, 0,
			20, -1, 9, -1, 0, 0, -1, 0
		},
		// 16: SUPER SHOTGUN
		{
			16,
			"SUPER SHOTGUN",
			0, true, 3, 807, false, true, -1, true, -1, 0,
			170, 3, 10, 40, 15, 100, 7, 144, 1, 2,
			0, 1, true, true, false, true, 1, true, false, 0,
			10240, 0, 0, 1, 30, 255, false, 0, 0, 75,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 17: HANDGUN
		{
			17,
			"HANDGUN",
			0, true, 20, 7681, false, true, 0, true, -1, 0,
			220, 0, 0, 1, 0, 100, 30, 1, 14, 2,
			0, 1, true, true, true, true, 1, true, false, 0,
			30, 0, 0, 6, 20, 255, false, 0, 0, 68,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 18: GREENBALL
		{
			18,
			"GREENBALL",
			3, true, 0, 8209, true, true, -1, false, -1, 0,
			190, 0, 192, 1, 5, 100, 2, 144, 39, -1,
			7, 0, true, true, true, true, 1, false, false, 1,
			0, 580, 100, 0, 2568, 71, false, 0, 0, 54,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 19: BIG NUKE
		{
			19,
			"BIG NUKE",
			0, true, 0, 5640, true, true, -1, true, -1, 0,
			200, 0, 93, 1, 23044, 100, 5, 1, 0, -1,
			0, 0, true, false, false, false, 0, false, false, 1,
			99, 0, 0, 0, 1796, 0, false, 0, 0, 0,
			50, -1, 10, -1, 0, 0, -1, 0
		},
		// 20: CRACKLER
		{
			20,
			"CRACKLER",
			0, true, 0, 700, true, true, -1, true, -1, 250,
			0, 12000, 208, 1, 100, 57, 235, 4, 0, 1,
			0, 0, true, true, false, false, 0, false, false, 1,
			0, 0, 10, 0, -1, 75, false, 0, 0, 0,
			8, 74, 5, -1, 0, 0, -1, 5
		},
		// 21: ZIMM
		{
			21,
			"ZIMM",
			1, true, 0, 700, true, false, -1, true, -1, 250,
			0, 3000, 7, 1, 100, 3, 315, 1, 1, 4,
			0, 0, true, true, true, false, 1, false, false, 0,
			0, 0, 0, 49, -1, 0, false, 0, 0, 0,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 22: MINI NUKE
		{
			22,
			"MINI NUKE",
			0, true, 0, 20, true, true, -1, true, -1, 250,
			0, 0, 232, 1, 100, 0, 275, 140, 1, -1,
			0, 0, true, false, false, false, 0, false, false, 1,
			0, 0, 0, 0, -1, 255, false, 0, 0, 0,
			6, -1, 12, 0, 0, 0, -1, 0
		},
		// 23: FLOAT MINE
		{
			23,
			"FLOAT MINE",
			2, true, 22, 0, true, true, -1, true, -1, 200,
			3, 0, 3, 1, 100, 75, 410, 0, 1, 0,
			0, 0, true, true, true, false, 1, false, false, 1,
			0, 0, 0, 0, 2, 255, false, 0, 0, 0,
			8, 66, 5, -1, 0, 0, -1, 0
		},
		// 24: FAN
		{
			24,
			"FAN",
			1, true, 30, 1000, false, false, -1, false, 0, 200,
			0, 12000, 0, 1, 100, 20, 225, 224, 149, -1,
			0, 0, true, false, false, true, 1, false, true, 0,
			80, 20, 0, 0, 87, 0, false, 0, 0, 25,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 25: HELLRAIDER
		{
			25,
			"HELLRAIDER",
			0, true, 60, 1000, false, true, -1, true, -1, 150,
			0, 16000, 0, 1, 100, 0, 113, 1, 0, 0,
			0, 0, true, true, true, false, 0, true, false, 0,
			55, 10, 0, 5, 88, 0, false, 0, 0, 0,
			10, -1, 11, -1, 2, 8, -1, 0
		},
		// 26: CANNON
		{
			26,
			"CANNON",
			1, true, 20, 1000, true, true, -1, true, -1, 95,
			0, 8000, 88, 1, 100, 0, 220, 88, 5, 1,
			0, 0, true, true, true, true, 1, true, false, 1,
			15000, 600, 15, 0, 63, 105, false, 0, 0, 0,
			5, 65, 4, -1, 0, 0, -1, 0
		},
		// 27: BOUNCY LARPA
		{
			27,
			"BOUNCY LARPA",
			1, true, 40, 20, true, true, -1, true, -1, 250,
			0, 100, 27, 1, 100, 35, 410, 2, 3, 1,
			0, 0, true, true, true, true, 1, true, false, 0,
			0, 0, 0, 0, -1, 0, false, 0, 0, 0,
			5, 66, 4, -1, 0, 0, 0, 4
		},
		// 28: LASER
		{
			28,
			"LASER",
			0, false, 0, 0, true, false, -1, false, -1, 170,
			3, 2000, 32, 1, 100, 11, 500, 44, 79, 9,
			0, 0, true, true, false, true, 1, false, false, 1,
			0, 0, 88, 1, 17, 100, false, 0, 4, 104,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 29: SPIKEBALLS
		{
			29,
			"SPIKEBALLS",
			2, true, 20, -300, true, true, -1, true, -1, 140,
			0, 10000, 78, 8, 100, 2, 320, 1, 0, 2,
			0, 0, true, true, false, false, 1, false, false, 1,
			40, 5, 2, 9, 49, 0, true, 1, 0, 0,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 30: NAPALM
		{
			30,
			"NAPALM",
			0, true, 0, 1300, true, true, -1, true, -1, 170,
			0, 7000, 88, 1, 100, 0, 260, 44, 0, -1,
			0, 0, true, false, true, true, 0, false, false, 1,
			115, 10, 50, 0, 96, 129, true, 1, 0, 0,
			17, 113, 13, -1, 0, 0, -1, 0
		},
		// 31: UZI
		{
			31,
			"UZI",
			0, true, 5, 200, true, true, -1, true, -1, 220,
			0, 0, 27, 1, 100, 20, 360, 1, 14, 2,
			0, 2, true, true, false, true, 1, true, false, 0,
			0, 0, 0, 2, 30, 0, false, 0, 0, 75,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 32: MISSILE
		{
			32,
			"MISSILE",
			1, true, 0, 1000, false, true, -1, true, -1, 150,
			0, 0, 88, 1, 100, 80, 320, 124, 0, 0,
			0, 0, true, true, true, true, 1, true, false, 0,
			0, 0, 0, 12, 86, 113, false, 0, 2, 0,
			12, 65, 4, -1, 4, 4, -1, 0
		},
		// 33: CHIQUITA BOMB
		{
			33,
			"CHIQUITA BOMB",
			0, true, 0, 1000, false, true, -1, true, -1, 100,
			0, 8000, 2, 1, 100, 0, 250, 1, 0, 0,
			0, 0, true, false, false, false, 0, false, false, 1,
			12000, 800, 0, 0, 126, 0, true, 1, 0, 0,
			22, -1, 15, -1, 0, 0, -1, 0
		},
		// 34: BOOBY TRAP
		{
			34,
			"BOOBY TRAP",
			3, true, 0, 700, true, true, -1, true, -1, 260,
			0, 6000, 0, 1, 100, 0, 500, 200, 0, 0,
			0, 0, true, false, true, false, 1, false, false, 1,
			0, 0, 0, 5, -1, 113, false, 1, 0, 0,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 35: GRASSHOPPER
		{
			35,
			"GRASSHOPPER",
			1, true, 0, 1300, false, true, -1, true, -1, 170,
			0, 7000, 0, 1, 100, 0, 400, 0, 0, 0,
			0, 0, true, false, true, true, 1, false, false, 1,
			135, 15, 0, 0, 96, 0, false, 0, 0, 0,
			1, -1, 16, -1, 0, 0, -1, 0
		},
		// 36: MINI ROCKETS
		{
			36,
			"MINI ROCKETS",
			1, true, 10, 700, true, true, -1, true, -1, 260,
			0, 20000, 232, 1, 100, 80, 420, 4, 9, 10,
			0, 0, true, true, true, true, 1, true, false, 0,
			0, 0, 70, 2, -1, 255, false, 0, 3, 0,
			0, -1, 0, -1, 7, 2, -1, 0
		},
		// 37: DART
		{
			37,
			"DART",
			0, true, 28, 700, true, true, -1, true, -1, 360,
			0, 2000, 3, 1, 100, 20, 220, 1, 4, 2,
			0, 0, true, false, false, true, 0, false, false, 0,
			0, 0, 0, 5, -1, 255, false, 0, 1, 0,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 38: RB RAMPAGE
		{
			38,
			"RB RAMPAGE",
			0, true, 4, 700, true, true, -1, true, -1, 200,
			0, 8000, 0, 1, 100, 4, 220, 144, 9, 2,
			0, 1, true, true, true, false, 1, true, false, 0,
			0, 0, 0, 0, -1, 86, false, 0, 0, 101,
			0, -1, 0, -1, 0, 0, -1, 0
		},
		// 39: GAUSS GUN
		{
			39,
			"GAUSS GUN",
			1, true, 20, 1000, false, true, -1, true, -1, 170,
			0, 20000, 0, 5, 100, 0, 700, 1, 0, 1,
			0, 0, true, true, true, true, 1, true, false, 0,
			170, 20, 0, 0, 16, 0, false, 0, 4, 0,
			1, 74, 4, -1, 0, 0, -1, 0
		}
	};

	static final int[] WEAP_ORDER = {
		3, 19, 12, 34, 27, 13, 26, 1, 33, 15,
		20, 37, 4, 8, 5, 24, 9, 23, 39, 35,
		18, 10, 17, 25, 11, 28, 6, 22, 36, 14,
		32, 30, 38, 2, 0, 29, 16, 31, 7, 21
	};

	static void fill(LieroExeData.Weapon[] weapons, int[] weapOrder) {
		for (int i = 0; i < WEAPONS.length; i++) {
			Object[] r = WEAPONS[i];
			LieroExeData.Weapon x = new LieroExeData.Weapon();
			int k = 0;
			x.id = (Integer) r[k++];
			x.name = (String) r[k++];
			x.detectDistance = (Integer) r[k++];
			x.affectByWorm = (Boolean) r[k++];
			x.blowAway = (Integer) r[k++];
			x.gravity = (Integer) r[k++];
			x.shadow = (Boolean) r[k++];
			x.laserSight = (Boolean) r[k++];
			x.launchSound = (Integer) r[k++];
			x.loopSound = (Boolean) r[k++];
			x.exploSound = (Integer) r[k++];
			x.speed = (Integer) r[k++];
			x.addSpeed = (Integer) r[k++];
			x.distribution = (Integer) r[k++];
			x.parts = (Integer) r[k++];
			x.recoil = (Integer) r[k++];
			x.multSpeed = (Integer) r[k++];
			x.delay = (Integer) r[k++];
			x.loadingTime = (Integer) r[k++];
			x.ammo = (Integer) r[k++];
			x.createOnExp = (Integer) r[k++];
			x.dirtEffect = (Integer) r[k++];
			x.leaveShells = (Integer) r[k++];
			x.leaveShellDelay = (Integer) r[k++];
			x.playReloadSound = (Boolean) r[k++];
			x.wormExplode = (Boolean) r[k++];
			x.explGround = (Boolean) r[k++];
			x.wormCollide = (Boolean) r[k++];
			x.fireCone = (Integer) r[k++];
			x.collideWithObjects = (Boolean) r[k++];
			x.affectByExplosions = (Boolean) r[k++];
			x.bounce = (Integer) r[k++];
			x.timeToExplo = (Integer) r[k++];
			x.timeToExploV = (Integer) r[k++];
			x.hitDamage = (Integer) r[k++];
			x.bloodOnHit = (Integer) r[k++];
			x.startFrame = (Integer) r[k++];
			x.numFrames = (Integer) r[k++];
			x.loopAnim = (Boolean) r[k++];
			x.shotType = (Integer) r[k++];
			x.colourBullets = (Integer) r[k++];
			x.splinterAmount = (Integer) r[k++];
			x.splinterColour = (Integer) r[k++];
			x.splinterType = (Integer) r[k++];
			x.splinterScatter = (Integer) r[k++];
			x.objTrailType = (Integer) r[k++];
			x.objTrailDelay = (Integer) r[k++];
			x.partTrailType = (Integer) r[k++];
			x.partTrailObj = (Integer) r[k++];
			x.partTrailDelay = (Integer) r[k++];
			weapons[i] = x;
		}
		System.arraycopy(WEAP_ORDER, 0, weapOrder, 0, WEAP_ORDER.length);
	}
}
