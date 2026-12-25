package project;

/**
 * Liero 1.33 sObject types (14), nObject types (24) and terrain textures (9),
 * extracted once from LIERO.EXE and embedded here as plain Java source.
 */
final class LieroEmbeddedObjects {

	private LieroEmbeddedObjects() {
	}

	// sObject rows: id, startSound, numSounds, animDelay, startFrame, numFrames, detectRange, damage, blowAway, shadow, shake, flash, dirtEffect
	static final Object[][] SOBJECTS = {
		{0, 9, 4, 2, 40, 15, 20, 15, 3000, true, 4, 8, 0},
		{1, 9, 4, 2, 45, 10, 14, 10, 3000, true, 2, 4, 1},
		{2, 7, 2, 2, 50, 5, 8, 5, 3000, true, 1, 0, 2},
		{3, -1, 0, 4, 64, 4, 0, 0, 0, false, 0, 0, -1},
		{4, -1, 0, 4, 100, 3, 0, 0, 0, true, 0, 0, 5},
		{5, -1, 0, 2, 104, 3, 0, 0, 0, false, 0, 0, -1},
		{6, -1, 0, 2, 76, 2, 0, 0, 0, true, 0, 0, -1},
		{7, -1, 0, 2, 91, 4, 0, 0, 0, true, 0, 0, -1},
		{8, -1, 0, 2, 49, 6, 8, 7, 0, true, 0, 0, 2},
		{9, -1, 0, 2, 53, 2, 6, 0, 0, true, 0, 0, 5},
		{10, 9, 4, 2, 47, 8, 10, 8, 3000, true, 2, 3, 8},
		{11, 9, 4, 2, 42, 13, 15, 13, 3000, true, 3, 6, 1},
		{12, 9, 4, 2, 44, 11, 14, 12, 3000, true, 3, 5, 1},
		{13, -1, 0, 0, 0, 0, 0, 0, 65793, false, 0, 0, -1}
	};

	// nObject rows: id, detectDistance, gravity, speed, speedV, distribution, blowAway, bounce, hitDamage, wormExplode, explGround, wormDestroy, bloodOnHit, startFrame, numFrames, drawOnMap, colourBullets, createOnExp, affectByExplosions, dirtEffect, splinterAmount, splinterColour, splinterType, bloodTrail, bloodTrailDelay, leaveObj, leaveObjDelay, timeToExplo, timeToExploV
	static final Object[][] NOBJECTS = {
		{0, 0, 1000, 120, 40, 8000, 0, 10, 0, false, true, false, 0, 55, 3, true, 0, -1, false, -1, 0, 0, -1, true, 10, -1, 0, 0, 0},
		{1, 0, 1000, 120, 40, 8000, 0, 10, 0, false, true, false, 0, 59, 3, true, 0, -1, false, -1, 0, 0, -1, true, 10, -1, 0, 0, 0},
		{2, 0, 700, 80, 40, 10000, 0, 0, 0, false, true, false, 0, 0, 0, false, 17, -1, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{3, 0, 700, 160, 140, 2000, 10, 0, 2, false, true, true, 1, 0, 0, false, 67, 2, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{4, 0, 700, 190, 160, 2000, 10, 0, 3, false, true, true, 1, 0, 0, false, 67, 2, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{5, 0, 700, 220, 180, 2000, 15, 0, 4, false, true, true, 1, 0, 0, false, 67, 2, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{6, 0, 700, 75, 40, 20000, 0, 0, 0, false, true, false, 0, 0, 0, false, 82, -1, false, -1, 0, 0, -1, true, 10, -1, 0, 0, 0},
		{7, 0, 1000, 0, 0, 8000, 0, 40, 0, false, true, false, 0, 45, 3, true, 0, -1, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{8, 1, 1000, 220, 140, 10000, 0, 0, 1, true, true, true, 5, 92, 3, false, 0, 1, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{9, 0, 1000, 200, 120, 20000, 0, 60, 0, false, false, false, 0, 67, 0, false, 0, 0, true, -1, 3, 75, 5, false, 0, 5, 5, 200, 50},
		{10, 1, 1000, 140, 20, 20000, 15, 0, 3, true, true, true, 10, 83, 0, false, 0, 0, false, -1, 5, 66, 3, false, 0, 3, 8, 0, 0},
		{11, 1, 1000, 200, 120, 20000, 0, 60, 1, true, false, true, 9, 67, 0, false, 0, 0, true, -1, 6, 75, 4, false, 0, 5, 5, 100, 40},
		{12, 0, 1000, 150, 90, 10000, 0, 0, 0, false, true, false, 0, 0, 0, false, 10, 8, false, -1, 0, 0, -1, false, 0, 8, 4, 40, 10},
		{13, 0, 0, 400, 800, 10000, 0, 100, 0, false, false, false, 0, 0, 0, false, 0, -1, false, 4, 0, 0, -1, false, 0, -1, 0, 1, 0},
		{14, 1, 1000, 220, 150, 10000, 0, 0, 4, true, true, true, 10, 109, 3, false, 0, 0, false, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{15, 1, 1000, 120, 40, 10000, 0, 60, 1, true, false, true, 0, 129, 0, false, 0, 0, true, -1, 1, 0, 16, false, 0, -1, 0, 70, 60},
		{16, 1, 1000, 120, 40, 10000, 0, 60, 1, true, false, true, 0, 129, 0, false, 0, 0, true, -1, 1, 0, 17, false, 0, -1, 0, 70, 60},
		{17, 1, 1000, 120, 40, 10000, 0, 60, 1, true, false, true, 0, 129, 0, false, 0, 0, true, -1, 1, 0, 18, false, 0, -1, 0, 70, 60},
		{18, 1, 1000, 120, 40, 10000, 0, 60, 1, true, false, true, 0, 129, 0, false, 0, 11, true, -1, 1, 0, 19, false, 0, -1, 0, 70, 60},
		{19, 1, 1000, 120, 40, 10000, 0, 60, 1, true, false, true, 0, 129, 0, false, 0, 12, true, -1, 1, 0, 22, false, 0, -1, 0, 70, 60},
		{20, 3, 1000, 0, 0, 0, 0, 40, 0, false, false, false, 0, 103, 0, false, 0, -1, true, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{21, 3, 1000, 0, 0, 0, 0, 40, 0, false, false, false, 0, 104, 0, false, 0, -1, true, -1, 0, 0, -1, false, 0, -1, 0, 0, 0},
		{22, 1, 1000, 120, 40, 10000, 0, 40, 1, true, false, true, 0, 129, 0, false, 0, 1, true, -1, 1, 0, 23, false, 0, -1, 0, 70, 60},
		{23, 1, 1000, 120, 40, 10000, 0, 40, 1, true, false, true, 0, 129, 0, false, 0, 10, true, -1, 0, 0, -1, false, 0, -1, 0, 70, 60}
	};

	// texture rows: nDrawBack, mFrame, sFrame, rFrame
	static final Object[][] TEXTURES = {
		{true, 0, 73, 2},
		{true, 1, 73, 2},
		{true, 2, 73, 2},
		{true, 37, 73, 2},
		{false, 0, 87, 2},
		{true, 39, 73, 2},
		{false, 38, 82, 2},
		{true, 99, 73, 2},
		{true, 37, 73, 2}
	};

	static void fill(LieroExeData.SObjectType[] sObjects, LieroExeData.NObjectType[] nObjects, LieroExeData.Texture[] textures) {
		for (int i = 0; i < SOBJECTS.length; i++) {
			Object[] r = SOBJECTS[i];
			LieroExeData.SObjectType x = new LieroExeData.SObjectType();
			int k = 0;
			x.id = (Integer) r[k++];
			x.startSound = (Integer) r[k++];
			x.numSounds = (Integer) r[k++];
			x.animDelay = (Integer) r[k++];
			x.startFrame = (Integer) r[k++];
			x.numFrames = (Integer) r[k++];
			x.detectRange = (Integer) r[k++];
			x.damage = (Integer) r[k++];
			x.blowAway = (Integer) r[k++];
			x.shadow = (Boolean) r[k++];
			x.shake = (Integer) r[k++];
			x.flash = (Integer) r[k++];
			x.dirtEffect = (Integer) r[k++];
			sObjects[i] = x;
		}
		for (int i = 0; i < NOBJECTS.length; i++) {
			Object[] r = NOBJECTS[i];
			LieroExeData.NObjectType x = new LieroExeData.NObjectType();
			int k = 0;
			x.id = (Integer) r[k++];
			x.detectDistance = (Integer) r[k++];
			x.gravity = (Integer) r[k++];
			x.speed = (Integer) r[k++];
			x.speedV = (Integer) r[k++];
			x.distribution = (Integer) r[k++];
			x.blowAway = (Integer) r[k++];
			x.bounce = (Integer) r[k++];
			x.hitDamage = (Integer) r[k++];
			x.wormExplode = (Boolean) r[k++];
			x.explGround = (Boolean) r[k++];
			x.wormDestroy = (Boolean) r[k++];
			x.bloodOnHit = (Integer) r[k++];
			x.startFrame = (Integer) r[k++];
			x.numFrames = (Integer) r[k++];
			x.drawOnMap = (Boolean) r[k++];
			x.colourBullets = (Integer) r[k++];
			x.createOnExp = (Integer) r[k++];
			x.affectByExplosions = (Boolean) r[k++];
			x.dirtEffect = (Integer) r[k++];
			x.splinterAmount = (Integer) r[k++];
			x.splinterColour = (Integer) r[k++];
			x.splinterType = (Integer) r[k++];
			x.bloodTrail = (Boolean) r[k++];
			x.bloodTrailDelay = (Integer) r[k++];
			x.leaveObj = (Integer) r[k++];
			x.leaveObjDelay = (Integer) r[k++];
			x.timeToExplo = (Integer) r[k++];
			x.timeToExploV = (Integer) r[k++];
			nObjects[i] = x;
		}
		for (int i = 0; i < TEXTURES.length; i++) {
			Object[] r = TEXTURES[i];
			LieroExeData.Texture x = new LieroExeData.Texture();
			int k = 0;
			x.nDrawBack = (Boolean) r[k++];
			x.mFrame = (Integer) r[k++];
			x.sFrame = (Integer) r[k++];
			x.rFrame = (Integer) r[k++];
			textures[i] = x;
		}
	}
}
