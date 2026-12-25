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
			0, true, 4, 700, true, false, 0, false, -1, 250, 0,
			12000, 15, 55, 100, 57, 235, 5, 2, -1, 1, 28,
			true, false, true, true, 9, false, false, 0, 0, 0, 1,
			3, -1, 0, false, 0, 75, 0, 0, 2, 0, -1,
			0, 0, -1, 0
		},
		// 1: CHAINGUN
		{
			1,
			"CHAINGUN",
			0, true, 5, 700, true, false, 1, false, -1, 250, 0,
			3000, 1, 6, 100, 3, 315, 50, 2, -1, 2, 1,
			true, false, true, true, 6, false, false, 0, 0, 0, 3,
			4, -1, 0, false, 0, 68, 0, 0, 2, 0, -1,
			0, 0, -1, 0
		},
		// 2: RIFLE
		{
			2,
			"RIFLE",
			0, true, 70, 20, true, true, 2, false, -1, 250, 0,
			0, 1, 70, 100, 0, 275, 1, 2, -1, 1, 1,
			true, false, true, true, 8, false, false, 0, 0, 0, 34,
			20, -1, 0, false, 4, 68, 4, 67, 3, 0, -1,
			0, 0, -1, 0
		},
		// 3: BAZOOKA
		{
			3,
			"BAZOOKA",
			1, true, 0, 0, true, false, 3, false, -1, 200, 3,
			0, 1, 15, 100, 75, 410, 3, 0, -1, 0, 1,
			true, true, true, true, 9, false, false, 0, 0, 0, 12,
			30, 2, 0, false, 3, 0, 12, 66, 3, 0, 3,
			4, 0, -1, 0
		},
		// 4: DIRTBALL
		{
			4,
			"DIRTBALL",
			0, true, 0, 1000, true, false, 4, false, 13, 200, 0,
			12000, 1, 0, 100, 20, 225, 5, -1, 4, 0, 1,
			true, true, false, false, 0, false, true, 30, 80, 20, 0,
			0, 87, 0, false, 0, 0, 5, 0, 13, 0, -1,
			0, 0, -1, 0
		},
		// 5: EXPLOSIVES
		{
			5,
			"EXPLOSIVES",
			0, true, 0, 1000, true, false, 5, false, -1, 150, 0,
			16000, 3, 0, 100, 0, 113, 1, 0, -1, 0, 1,
			false, true, false, false, 0, false, true, 30, 55, 10, 0,
			0, 88, 3, true, 0, 0, 0, 0, 2, 0, -1,
			0, 0, -1, 0
		},
		// 6: MINE
		{
			6,
			"MINE",
			2, true, 60, 1000, true, false, 5, false, -1, 95, 0,
			8000, 1, 0, 100, 0, 220, 1, 0, -1, 0, 1,
			false, true, false, true, 0, false, true, 40, 15000, 600, 12,
			20, 63, 3, true, 0, 0, 5, 66, 3, 0, -1,
			0, 0, -1, 0
		},
		// 7: WINCHESTER
		{
			7,
			"WINCHESTER",
			0, true, 70, 20, true, false, 2, false, -1, 250, 0,
			100, 1, 35, 100, 35, 410, 9, 2, -1, 1, 1,
			true, false, true, true, 8, false, false, 0, 0, 0, 12,
			15, -1, 0, false, 4, 68, 3, 67, 3, 0, -1,
			0, 0, -1, 0
		},
		// 8: DOOMSDAY
		{
			8,
			"DOOMSDAY",
			1, true, 15, 0, true, false, 6, false, -1, 170, 3,
			2000, 2, 15, 100, 11, 500, 8, 1, -1, 0, 1,
			true, true, true, true, 8, false, false, 0, 0, 0, 0,
			10, 17, 0, false, 3, 0, 0, 0, 2, 0, 6,
			2, 0, -1, 0
		},
		// 9: FLAMER
		{
			9,
			"FLAMER",
			1, true, 0, -300, false, false, -1, true, -1, 140, 0,
			10000, 2, 0, 100, 2, 320, 100, -1, 5, 0, 1,
			false, false, true, true, 0, false, false, 0, 40, 5, 1,
			0, 49, 5, false, 0, 0, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 10: GRENADE
		{
			10,
			"GRENADE",
			0, true, 0, 1300, true, false, 5, false, -1, 170, 0,
			7000, 1, 0, 100, 0, 260, 1, 0, -1, 0, 1,
			false, false, false, false, 0, false, true, 40, 115, 10, 0,
			0, 96, 3, true, 0, 0, 50, 54, 5, 0, -1,
			0, 0, -1, 0
		},
		// 11: LARPA
		{
			11,
			"LARPA",
			1, true, 40, 200, true, false, 6, false, -1, 220, 0,
			0, 1, 20, 100, 20, 360, 5, 1, -1, 0, 1,
			true, true, true, true, 7, false, false, 0, 0, 0, 0,
			6, 30, 0, false, 1, 0, 5, 67, 3, 0, -1,
			0, 1, 5, 4
		},
		// 12: BLASTER
		{
			12,
			"BLASTER",
			0, true, 0, 1000, true, false, 4, false, -1, 150, 0,
			0, 1, 30, 100, 80, 320, 3, 0, -1, 0, 1,
			true, true, true, false, 8, false, false, 0, 0, 0, 0,
			0, 86, 0, false, 0, 0, 45, 75, 3, 0, 3,
			8, 0, -1, 0
		},
		// 13: BOUNCY MINE
		{
			13,
			"BOUNCY MINE",
			2, true, 22, 1000, true, false, 5, false, -1, 100, 0,
			8000, 1, 0, 100, 0, 250, 1, 1, -1, 0, 1,
			false, true, false, true, 0, false, true, 100, 12000, 800, 18,
			18, 126, 2, true, 0, 0, 7, 66, 3, 0, -1,
			0, 0, -1, 0
		},
		// 14: MINIGUN
		{
			14,
			"MINIGUN",
			0, true, 5, 700, true, false, 1, false, -1, 260, 0,
			6000, 1, 6, 100, 0, 500, 70, 2, -1, 4, 1,
			true, false, true, true, 6, false, false, 0, 0, 0, 2,
			2, -1, 0, false, 0, 68, 0, 0, 2, 0, -1,
			0, 0, -1, 0
		},
		// 15: CLUSTER BOMB
		{
			15,
			"CLUSTER BOMB",
			0, true, 0, 1300, true, false, 5, false, -1, 170, 0,
			7000, 1, 0, 100, 0, 400, 1, 0, -1, 0, 1,
			false, false, false, false, 0, false, true, 50, 135, 15, 0,
			0, 96, 3, true, 0, 0, 20, 0, 8, 0, -1,
			0, 0, -1, 0
		},
		// 16: SUPER SHOTGUN
		{
			16,
			"SUPER SHOTGUN",
			0, true, 3, 700, true, false, 0, false, -1, 260, 0,
			20000, 40, 200, 100, 80, 420, 2, 2, -1, 1, 28,
			true, false, true, true, 10, false, false, 0, 0, 0, 1,
			2, -1, 0, false, 0, 75, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 17: HANDGUN
		{
			17,
			"HANDGUN",
			0, true, 20, 700, true, true, 1, false, -1, 360, 0,
			2000, 1, 20, 100, 20, 220, 15, 2, -1, 1, 1,
			true, true, true, true, 6, false, false, 0, 0, 0, 6,
			4, -1, 0, false, 0, 68, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 18: GREENBALL
		{
			18,
			"GREENBALL",
			3, true, 0, 700, true, false, -1, false, 13, 200, 0,
			8000, 1, 10, 100, 4, 220, 40, -1, 6, 0, 1,
			true, true, true, true, 0, false, true, 0, 0, 0, 0,
			0, -1, 0, false, 0, 54, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 19: BIG NUKE
		{
			19,
			"BIG NUKE",
			0, true, 0, 1000, true, false, 5, false, 4, 170, 0,
			20000, 1, 0, 100, 0, 700, 1, -1, -1, 0, 1,
			false, false, false, false, 0, false, true, 65, 170, 20, 0,
			0, 16, 0, false, 0, 0, 50, 0, 9, 0, -1,
			0, 0, -1, 0
		},
		// 20: CRACKLER
		{
			20,
			"CRACKLER",
			0, true, 0, 1000, true, false, 5, false, -1, 170, 0,
			32000, 1, 0, 100, 0, 550, 1, 1, -1, 0, 1,
			true, false, false, false, 0, false, true, 90, 400, 50, 0,
			0, 69, 0, false, 0, 0, 8, 75, 4, 0, -1,
			0, 0, 4, 2
		},
		// 21: ZIMM
		{
			21,
			"ZIMM",
			1, true, 0, 0, false, false, 6, false, -1, 300, 0,
			0, 1, 30, 100, 70, 540, 2, 4, -1, 0, 1,
			true, true, false, true, 0, false, false, 100, 1000, 300, 49,
			15, 70, 0, false, 0, 0, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 22: MINI NUKE
		{
			22,
			"MINI NUKE",
			0, true, 0, 1000, true, false, 5, false, 4, 180, 0,
			8000, 1, 20, 100, 30, 450, 2, -1, -1, 0, 1,
			false, false, false, false, 0, false, true, 75, 70, 4, 0,
			0, 85, 0, false, 0, 0, 6, 0, 11, 1, -1,
			0, 0, -1, 0
		},
		// 23: FLOAT MINE
		{
			23,
			"FLOAT MINE",
			2, true, 22, 5, true, false, 5, false, -1, 40, 0,
			14000, 1, 0, 98, 20, 280, 2, 0, -1, 0, 1,
			true, true, false, true, 0, false, true, 100, 13000, 600, 0,
			18, 68, 0, false, 0, 0, 8, 67, 4, 0, -1,
			0, 0, -1, 0
		},
		// 24: FAN
		{
			24,
			"FAN",
			1, true, 30, 0, false, false, -1, true, -1, 180, 0,
			12000, 1, 2, 100, 0, 220, 150, -1, -1, 0, 1,
			false, false, true, true, 0, true, false, 0, 45, 10, 0,
			0, -1, 0, false, 0, 25, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 25: HELLRAIDER
		{
			25,
			"HELLRAIDER",
			0, true, 60, 1000, true, false, 3, false, -1, 150, 0,
			800, 1, 50, 100, 0, 640, 1, 0, -1, 0, 1,
			true, true, false, false, 8, false, false, 80, 150, 20, 5,
			15, 69, 0, false, 0, 0, 10, 0, 10, 0, 1,
			8, 0, -1, 0
		},
		// 26: CANNON
		{
			26,
			"CANNON",
			1, true, 20, 700, true, false, 11, false, -1, 200, 0,
			300, 1, 40, 100, 10, 450, 6, 1, -1, 0, 1,
			true, true, true, true, 8, false, true, 0, 0, 0, 0,
			15, 83, 0, false, 0, 0, 5, 66, 3, 0, -1,
			0, 0, -1, 0
		},
		// 27: BOUNCY LARPA
		{
			27,
			"BOUNCY LARPA",
			1, true, 40, 200, true, false, 6, false, -1, 220, 0,
			0, 1, 20, 100, 30, 390, 4, 1, -1, 0, 1,
			true, true, true, true, 7, false, false, 100, 380, 50, 0,
			6, 84, 0, false, 0, 0, 5, 67, 3, 0, -1,
			0, 1, 3, 4
		},
		// 28: LASER
		{
			28,
			"LASER",
			0, false, 0, 0, false, false, -1, false, -1, 100, 0,
			10, 1, 0, 100, 0, 400, 80, 9, -1, 0, 1,
			true, false, true, true, 0, false, true, 0, 0, 0, 1,
			0, -1, 0, false, 4, 104, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 29: SPIKEBALLS
		{
			29,
			"SPIKEBALLS",
			2, true, 20, 1000, true, false, 5, false, -1, 110, 0,
			24000, 8, 0, 100, 0, 400, 1, 2, -1, 0, 1,
			true, false, false, true, 0, false, true, 60, 700, 100, 9,
			20, 71, 3, true, 0, 0, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 30: NAPALM
		{
			30,
			"NAPALM",
			0, true, 0, 1000, true, false, 5, false, 4, 130, 0,
			2000, 1, 0, 100, 0, 260, 1, -1, -1, 0, 1,
			false, true, true, false, 0, false, true, 0, 120, 10, 0,
			0, 75, 7, true, 0, 0, 17, 114, 12, 0, -1,
			0, 0, -1, 0
		},
		// 31: UZI
		{
			31,
			"UZI",
			0, true, 5, 700, true, false, 1, false, -1, 220, 0,
			1000, 1, 2, 100, 1, 140, 15, 2, -1, 2, 1,
			true, false, true, true, 6, false, false, 0, 0, 0, 2,
			3, -1, 0, false, 0, 75, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 32: MISSILE
		{
			32,
			"MISSILE",
			1, true, 0, 0, true, false, 3, false, -1, 230, 150,
			0, 1, 15, 100, 0, 480, 1, 0, -1, 0, 1,
			true, true, true, true, 9, false, false, 0, 0, 0, 12,
			30, 0, 0, false, 2, 0, 12, 66, 3, 0, 3,
			4, 0, -1, 0
		},
		// 33: CHIQUITA BOMB
		{
			33,
			"CHIQUITA BOMB",
			0, true, 0, 1300, true, false, 5, false, -1, 170, 0,
			7000, 1, 0, 100, 0, 600, 1, 0, -1, 0, 1,
			false, false, false, false, 0, false, true, 40, 150, 15, 0,
			0, 105, 3, true, 0, 0, 22, 0, 14, 0, -1,
			0, 0, -1, 0
		},
		// 34: BOOBY TRAP
		{
			34,
			"BOOBY TRAP",
			3, true, 0, 1500, true, false, 5, false, -1, 100, 0,
			20000, 1, 0, 100, 0, 300, 1, 0, -1, 0, 1,
			false, true, false, true, 0, false, true, 30, 4000, 600, 5,
			20, 100, 0, true, 0, 0, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 35: GRASSHOPPER
		{
			35,
			"GRASSHOPPER",
			1, true, 0, 1100, true, false, 5, false, -1, 190, 0,
			7000, 1, 0, 100, 0, 300, 1, 0, -1, 0, 1,
			false, true, true, true, 0, false, true, 0, 130, 50, 0,
			0, 129, 0, false, 0, 0, 1, 0, 15, 0, -1,
			0, 0, -1, 0
		},
		// 36: MINI ROCKETS
		{
			36,
			"MINI ROCKETS",
			1, true, 10, 0, true, false, 6, false, -1, 170, 3,
			600, 1, 5, 100, 7, 380, 10, 10, -1, 0, 1,
			true, true, true, true, 7, false, false, 0, 0, 0, 2,
			8, 113, 0, false, 3, 0, 0, 0, -1, 0, 6,
			2, 0, -1, 0
		},
		// 37: DART
		{
			37,
			"DART",
			0, true, 28, 200, true, false, 5, false, -1, 220, 0,
			0, 1, 0, 100, 30, 200, 5, 2, -1, 0, 1,
			false, false, true, false, 0, false, false, 0, 0, 0, 5,
			10, 113, 0, false, 1, 0, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 38: RB RAMPAGE
		{
			38,
			"RB RAMPAGE",
			0, true, 4, 700, true, false, 1, false, -1, 190, 0,
			1000, 1, 4, 100, 2, 260, 10, 2, -1, 1, 1,
			true, true, false, true, 6, false, false, 99, 580, 70, 0,
			4, -1, 0, false, 0, 101, 0, 0, -1, 0, -1,
			0, 0, -1, 0
		},
		// 39: GAUSS GUN
		{
			39,
			"GAUSS GUN",
			1, true, 20, 50, true, false, 10, false, -1, 200, 0,
			0, 5, 90, 100, 5, 400, 1, 1, -1, 0, 1,
			true, true, true, true, 10, false, false, 0, 0, 0, 0,
			7, 86, 0, false, 4, 0, 1, 75, 3, 0, -1,
			0, 0, -1, 0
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
