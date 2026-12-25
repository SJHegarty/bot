package project;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Decompiled Liero 1.33 core simulation engine (70 Hz, 16.16 fixed-point physics).
 * Directly uses the 40 weapons, 24 nObject types, 14 sObject types, sintab, materials,
 * and 41 x86 physics constants loaded from LIERO.EXE.
 */
public final class LieroEngine {

	public static final int FIXED_SHIFT = 16;
	public static final int ONE = 1 << FIXED_SHIFT;
	public static final int SELECTABLE_WEAPONS = 5;
	public static final int[] WORM_ANIM_TAB = {0, 7, 0, 14};

	public static final class WormWeapon {
		public int id;
		public int ammo;
		public int delayLeft;
		public int loadingLeft;
		public boolean available = true;
	}

	public static final class NinjaRope {
		public boolean out;
		public boolean attached;
		public int attachedWorm = -1;
		public int x, y;
		public int velX, velY;
		public int curLen;
		public int anchorX, anchorY;
	}

	public static final class Worm {
		public final int index;
		public String name;
		public boolean cpu;
		public int x, y;
		public int velX, velY;
		public int aimingAngle;
		public int aimingSpeed;
		public int direction; // 0 = left, 1 = right
		public int health = 100;
		public int maxHealth = 100;
		public int lives = 15;
		public int kills = 0;
		public boolean visible = false;
		public int killedTimer = 30;
		public int currentWeapon = 0;
		public int currentFrame = 3;
		public boolean animate = false;
		public int fireCone = 0;
		public boolean fireConeActive = false;
		public int lastKilledBy = -1;
		public int aiThinkTimer = 0;
		public int aiMoveDir = 1;
		public int aiJumpTimer = 0;
		public int aiRopeTimer = 0;
		public int aiWeaponTimer = 0;
		public final WormWeapon[] weapons = new WormWeapon[SELECTABLE_WEAPONS];
		public final NinjaRope rope = new NinjaRope();

		// Control inputs
		public boolean keyLeft, keyRight, keyUp, keyDown, keyFire, keyJump, keyChange, keyRope, keyDig;
		public boolean prevJump, prevChange, prevRope;

		public Worm(int index, String name, boolean cpu) {
			this.index = index;
			this.name = name;
			this.cpu = cpu;
			for (int i = 0; i < SELECTABLE_WEAPONS; i++) {
				weapons[i] = new WormWeapon();
			}
		}
	}

	public static final class WObject {
		public int x, y;
		public int velX, velY;
		public int id;
		public int ownerIndex;
		public int curFrame;
		public int timeLeft;
		public int trailTimer;
		public boolean used = true;
	}

	public static final class NObject {
		public int x, y;
		public int velX, velY;
		public int id;
		public int ownerIndex;
		public int curFrame;
		public int timeLeft;
		public int colour;
		public boolean used = true;
	}

	public static final class SObject {
		public int x, y;
		public int id;
		public int ownerIndex;
		public int curFrame;
		public int animDelay;
		public boolean used = true;
	}

	public static final class BObject {
		public int x, y;
		public int velX, velY;
		public int colour;
		public boolean used = true;
	}

	public static final class Bonus {
		public int x, y;
		public int velY;
		public int frame; // 0 = weapon, 1 = health
		public int weaponId;
		public int timer;
		public boolean used = true;
	}

	public final LieroExeData exe;
	public final LieroSprites sprites;
	public final LieroLevel level;
	public final Random rng;
	public final Worm[] worms = new Worm[2];
	public final List<WObject> wObjects = new ArrayList<>();
	public final List<NObject> nObjects = new ArrayList<>();
	public final List<SObject> sObjects = new ArrayList<>();
	public final List<BObject> bObjects = new ArrayList<>();
	public final List<Bonus> bonuses = new ArrayList<>();

	public long cycles = 0;
	public int screenShake = 0;
	public int screenFlash = 0;
	public int shotsFired = 0;
	public int explosionsTriggered = 0;
	public int lastSoundId = -1;
	public String eventBanner = "LIERO 1⅓ — DECOMPILED FROM LIERO.EXE 1.33";
	public int bannerTimer = 280;

	public LieroEngine(LieroExeData exe, LieroSprites sprites, long seed) {
		this.exe = exe;
		this.sprites = sprites;
		this.rng = new Random(seed);
		this.level = new LieroLevel(exe, sprites);
		this.worms[0] = new Worm(0, "PLAYER 1", false);
		this.worms[1] = new Worm(1, "CPU WORM", true);
		newMatch();
	}

	public void newMatch() {
		wObjects.clear();
		nObjects.clear();
		sObjects.clear();
		bObjects.clear();
		bonuses.clear();
		level.generateRandom(rng);
		assignDefaultWeapons(worms[0], new int[]{3, 0, 1, 33, 28}); // Bazooka, Shotgun, Chaingun, Chiquita Bomb, Laser
		assignDefaultWeapons(worms[1], new int[]{14, 10, 27, 16, 39}); // Minigun, Grenade, Bouncy Larpa, Super Shotgun, Gauss Gun
		for (Worm w : worms) {
			w.lives = 15;
			w.kills = 0;
			w.health = w.maxHealth;
			w.visible = false;
			w.killedTimer = 5;
			w.rope.out = false;
			w.rope.attached = false;
			spawnWorm(w);
		}
		screenShake = 0;
		screenFlash = 0;
		eventBanner = "NEW CAVERN — 40 WEAPONS LIVE FROM LIERO.EXE";
		bannerTimer = 240;
	}

	public void randomizeWeapons() {
		for (Worm w : worms) {
			int[] picks = new int[SELECTABLE_WEAPONS];
			for (int i = 0; i < SELECTABLE_WEAPONS; i++) {
				picks[i] = rng.nextInt(exe.weapons.length);
			}
			assignDefaultWeapons(w, picks);
		}
		eventBanner = "RANDOMIZED 40-WEAPON LOADOUTS";
		bannerTimer = 180;
	}

	public void assignDefaultWeapons(Worm w, int[] ids) {
		for (int i = 0; i < SELECTABLE_WEAPONS; i++) {
			int id = Math.max(0, Math.min(exe.weapons.length - 1, ids[i]));
			LieroExeData.Weapon weap = exe.weapons[id];
			w.weapons[i].id = id;
			w.weapons[i].ammo = Math.max(1, weap.ammo);
			w.weapons[i].delayLeft = 0;
			w.weapons[i].loadingLeft = 0;
			w.weapons[i].available = true;
		}
		w.currentWeapon = 0;
	}

	public void spawnWorm(Worm w) {
		int sx = (w.index == 0) ? (80 + rng.nextInt(140)) : (280 + rng.nextInt(140));
		int sy = 60 + rng.nextInt(HEIGHT_SAFE());
		for (int tries = 0; tries < 80; tries++) {
			int tx = 36 + rng.nextInt(LieroLevel.WIDTH - 72);
			int ty = 36 + rng.nextInt(LieroLevel.HEIGHT - 72);
			Worm other = worms[1 - w.index];
			int ox = other.visible ? (other.x >> FIXED_SHIFT) : (w.index == 0 ? 380 : 120);
			int oy = other.visible ? (other.y >> FIXED_SHIFT) : 175;
			int d2 = (tx - ox) * (tx - ox) + (ty - oy) * (ty - oy);
			if (d2 >= 70 * 70 && !level.isRock(tx, ty)) {
				sx = tx;
				sy = ty;
				break;
			}
		}
		level.carveCircle(sx, sy, 12, rng);
		w.x = sx << FIXED_SHIFT;
		w.y = sy << FIXED_SHIFT;
		w.velX = 0;
		w.velY = 0;
		w.health = w.maxHealth;
		w.visible = true;
		w.killedTimer = 0;
		w.rope.out = false;
		w.rope.attached = false;
		if (w.index == 0) {
			w.direction = 1;
			w.aimingAngle = 96 << FIXED_SHIFT;
		} else {
			w.direction = 0;
			w.aimingAngle = 32 << FIXED_SHIFT;
		}
		w.aimingSpeed = 0;
		createSObject(8, sx, sy, w.index); // teleport puff
	}

	private static int HEIGHT_SAFE() {
		return LieroLevel.HEIGHT - 120;
	}

	public void tick() {
		cycles++;
		if (screenShake > 0) screenShake--;
		if (screenFlash > 0) screenFlash--;
		if (bannerTimer > 0) bannerTimer--;

		// Periodically drop a bonus crate
		if (bonuses.size() < 2 && (cycles % 600 == 240)) {
			spawnBonus();
		}

		for (Worm w : worms) {
			if (w.cpu) {
				runCpuAi(w, worms[1 - w.index]);
			}
			updateWorm(w);
		}
		updateWObjects();
		updateNObjects();
		updateSObjects();
		updateBObjects();
		updateBonuses();
	}

	private void runCpuAi(Worm w, Worm enemy) {
		w.keyLeft = false;
		w.keyRight = false;
		w.keyUp = false;
		w.keyDown = false;
		w.keyFire = false;
		w.keyJump = false;
		w.keyChange = false;
		w.keyRope = false;
		w.keyDig = false;

		if (!w.visible || !enemy.visible) return;

		int wx = w.x >> FIXED_SHIFT;
		int wy = w.y >> FIXED_SHIFT;
		int ex = enemy.x >> FIXED_SHIFT;
		int ey = enemy.y >> FIXED_SHIFT;
		int dx = ex - wx;
		int dy = ey - wy;
		int dist = (int) Math.hypot(dx, dy);

		// Aim toward opponent
		int desiredDir = (dx >= 0) ? 1 : 0;
		if (desiredDir != w.direction) {
			if (desiredDir == 1) w.keyRight = true;
			else w.keyLeft = true;
		} else if (dist > 55) {
			if (desiredDir == 1) w.keyRight = true;
			else w.keyLeft = true;
		}

		// Compute target Liero angle (0=down, 32=left, 64=up, 96=right)
		double rad = Math.atan2(dy, dx); // 0=right, +pi/2=down, -pi/2=up
		int targetAngle;
		if (w.direction == 1) {
			// right: 64 (up) .. 96 (right) .. 116 (down-right)
			double norm = (rad + Math.PI / 2.0) / Math.PI; // 0=up .. 1=down
			targetAngle = 64 + (int) Math.round(norm * 52.0);
			targetAngle = Math.max(exe.aimMinRight, Math.min(exe.aimMaxRight, targetAngle));
		} else {
			// left: 64 (up) .. 32 (left) .. 12 (down-left)
			double deg = Math.toDegrees(rad);
			double fromUp = (deg < 0) ? (-90.0 - deg) : (270.0 - deg);
			double norm = Math.max(0.0, Math.min(1.0, fromUp / 180.0));
			targetAngle = 64 - (int) Math.round(norm * 52.0);
			targetAngle = Math.max(exe.aimMaxLeft, Math.min(exe.aimMinLeft, targetAngle));
		}
		int curAng = w.aimingAngle >> FIXED_SHIFT;
		if (w.direction == 1) {
			if (curAng > targetAngle + 2) w.keyUp = true;
			else if (curAng < targetAngle - 2) w.keyDown = true;
		} else {
			if (curAng < targetAngle - 2) w.keyUp = true;
			else if (curAng > targetAngle + 2) w.keyDown = true;
		}

		// Dig if blocked horizontally
		int aheadX = wx + (w.direction == 1 ? 6 : -6);
		if (level.isDirtRock(aheadX, wy)) {
			w.keyDig = true;
			if (rng.nextInt(18) == 0) w.keyJump = true;
		}

		// Jump or use ninja rope when enemy is above
		if (dy < -24) {
			if (rng.nextInt(25) == 0) w.keyJump = true;
			if (!w.rope.out && w.aiRopeTimer <= 0 && rng.nextInt(45) == 0) {
				w.keyRope = true;
				w.aiRopeTimer = 110;
			}
		}
		if (w.rope.out && w.aiRopeTimer < 40) {
			w.keyRope = true; // release rope
		}
		if (w.aiRopeTimer > 0) w.aiRopeTimer--;

		// Fire when roughly aimed and within range
		boolean lineOpen = hasLineOfSight(wx, wy, ex, ey);
		if (Math.abs(curAng - targetAngle) <= 14 && (lineOpen || dist < 130)) {
			w.keyFire = true;
		}

		// Switch weapons if reloading
		WormWeapon curW = w.weapons[w.currentWeapon];
		if (curW.loadingLeft > 0 || (w.aiWeaponTimer++ > 220 && rng.nextInt(20) == 0)) {
			w.currentWeapon = (w.currentWeapon + 1) % SELECTABLE_WEAPONS;
			w.aiWeaponTimer = 0;
		}
	}

	private boolean hasLineOfSight(int x0, int y0, int x1, int y1) {
		int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) / 4);
		for (int i = 1; i < steps; i++) {
			int x = x0 + (x1 - x0) * i / steps;
			int y = y0 + (y1 - y0) * i / steps;
			if (level.isDirtRock(x, y)) return false;
		}
		return true;
	}

	private void updateWorm(Worm w) {
		if (!w.visible) {
			if (--w.killedTimer <= 0) {
				spawnWorm(w);
			}
			return;
		}

		if (w.fireCone > 0) {
			w.fireCone--;
			if (w.fireCone == 0) w.fireConeActive = false;
		}

		// Weapon reload & delay timers
		for (int i = 0; i < SELECTABLE_WEAPONS; i++) {
			WormWeapon ww = w.weapons[i];
			if (ww.delayLeft > 0) ww.delayLeft--;
			if (ww.loadingLeft > 0) {
				ww.loadingLeft--;
				if (ww.loadingLeft == 0) {
					LieroExeData.Weapon weap = exe.weapons[ww.id];
					ww.ammo = Math.max(1, weap.ammo);
					if (weap.playReloadSound) lastSoundId = 24; // RELOADED
				}
			}
		}

		// Weapon switch edge
		if (w.keyChange && !w.prevChange) {
			w.currentWeapon = (w.currentWeapon + 1) % SELECTABLE_WEAPONS;
		}
		w.prevChange = w.keyChange;

		// Aiming physics using LIERO.EXE constants
		if (w.keyUp) {
			if (w.direction == 1) {
				if (w.aimingSpeed > exe.maxAimVelRight) w.aimingSpeed -= exe.aimAccRight;
			} else {
				if (w.aimingSpeed < exe.maxAimVelLeft) w.aimingSpeed += exe.aimAccLeft;
			}
		} else if (w.keyDown) {
			if (w.direction == 1) {
				if (w.aimingSpeed < exe.maxAimVelLeft) w.aimingSpeed += exe.aimAccLeft;
			} else {
				if (w.aimingSpeed > exe.maxAimVelRight) w.aimingSpeed -= exe.aimAccRight;
			}
		} else {
			w.aimingSpeed = (int) (((long) w.aimingSpeed * exe.aimFricMult) / exe.aimFricDiv);
		}
		w.aimingAngle += w.aimingSpeed;
		if (w.direction == 1) {
			int minA = exe.aimMinRight << FIXED_SHIFT;
			int maxA = exe.aimMaxRight << FIXED_SHIFT;
			if (w.aimingAngle < minA) { w.aimingAngle = minA; w.aimingSpeed = 0; }
			if (w.aimingAngle > maxA) { w.aimingAngle = maxA; w.aimingSpeed = 0; }
		} else {
			int minA = exe.aimMaxLeft << FIXED_SHIFT;
			int maxA = exe.aimMinLeft << FIXED_SHIFT;
			if (w.aimingAngle < minA) { w.aimingAngle = minA; w.aimingSpeed = 0; }
			if (w.aimingAngle > maxA) { w.aimingAngle = maxA; w.aimingSpeed = 0; }
		}

		// Walking & facing
		w.animate = false;
		if (w.keyLeft && !w.keyRight) {
			if (w.direction != 0) {
				w.direction = 0;
				w.aimingAngle = (128 << FIXED_SHIFT) - w.aimingAngle;
			}
			if (w.velX > exe.maxVelLeft) {
				w.velX -= exe.walkVelLeft;
			}
			w.animate = true;
		} else if (w.keyRight && !w.keyLeft) {
			if (w.direction != 1) {
				w.direction = 1;
				w.aimingAngle = (128 << FIXED_SHIFT) - w.aimingAngle;
			}
			if (w.velX < exe.maxVelRight) {
				w.velX += exe.walkVelRight;
			}
			w.animate = true;
		} else {
			w.velX = (int) (((long) w.velX * exe.wormFricMult) / exe.wormFricDiv);
		}

		// Digging (carves dirt in front of worm)
		if (w.keyDig || (w.keyLeft && w.keyRight)) {
			int ang = (w.aimingAngle >> FIXED_SHIFT) & 127;
			int digX = (w.x >> FIXED_SHIFT) + ((exe.cosTable(ang) * 4) >> FIXED_SHIFT);
			int digY = (w.y >> FIXED_SHIFT) + ((exe.sinTable(ang) * 4) >> FIXED_SHIFT);
			level.drawDirtEffect(7, digX, digY, rng);
		}

		// Jump when grounded
		int ix = w.x >> FIXED_SHIFT;
		int iy = w.y >> FIXED_SHIFT;
		boolean grounded = isWormBlocked(ix, iy + 1);
		if (w.keyJump && !w.prevJump && grounded) {
			w.velY = -exe.jumpForce;
		}
		w.prevJump = w.keyJump;

		// Ninja Rope toggle & physics
		if (w.keyRope && !w.prevRope) {
			if (w.rope.out) {
				w.rope.out = false;
				w.rope.attached = false;
				w.rope.attachedWorm = -1;
			} else {
				throwNinjaRope(w);
			}
		}
		w.prevRope = w.keyRope;
		updateNinjaRope(w);

		// Gravity
		w.velY += exe.wormGravity;

		// Integrate X with step-up climbing and bounce
		int nextX = w.x + w.velX;
		int nix = nextX >> FIXED_SHIFT;
		if (isWormBlocked(nix, iy)) {
			// Try stepping up 1..3 px
			boolean stepped = false;
			for (int step = 1; step <= 3; step++) {
				if (!isWormBlocked(nix, iy - step)) {
					w.x = nextX;
					w.y -= (step << FIXED_SHIFT);
					iy = w.y >> FIXED_SHIFT;
					stepped = true;
					break;
				}
			}
			if (!stepped) {
				if (w.velX > exe.minBounceRight || w.velX < exe.minBounceLeft) {
					w.velX = -w.velX / 3;
					lastSoundId = 14; // BUMP
				} else {
					w.velX = 0;
				}
			}
		} else {
			w.x = nextX;
			ix = nix;
		}

		// Integrate Y with floor/ceiling collision & bounce
		int nextY = w.y + w.velY;
		int niy = nextY >> FIXED_SHIFT;
		if (isWormBlocked(ix, niy)) {
			if (w.velY > exe.minBounceDown || w.velY < exe.minBounceUp) {
				w.velY = -w.velY / 3;
				lastSoundId = 14; // BUMP
			} else {
				w.velY = 0;
			}
		} else {
			w.y = nextY;
		}

		// Clamp to arena bounds
		w.x = Math.max(8 << FIXED_SHIFT, Math.min((LieroLevel.WIDTH - 9) << FIXED_SHIFT, w.x));
		w.y = Math.max(8 << FIXED_SHIFT, Math.min((LieroLevel.HEIGHT - 9) << FIXED_SHIFT, w.y));

		// Update upright animation frame index (0..20)
		int tempAng = aimToSpriteAngle(w);
		if (w.animate) {
			w.currentFrame = tempAng + WORM_ANIM_TAB[(int) ((cycles & 31) >> 3)];
		} else {
			w.currentFrame = tempAng;
		}

		// Firing active weapon
		if (w.keyFire) {
			fireWormWeapon(w);
		}
	}

	public int aimToSpriteAngle(Worm w) {
		int a = w.aimingAngle >> FIXED_SHIFT;
		if (w.direction == 1) {
			// 64 (up) .. 116 (down) -> 0..6
			int idx = ((a - 64) * 7) / 53;
			return Math.max(0, Math.min(6, idx));
		} else {
			// 64 (up) .. 12 (down) -> 0..6
			int idx = ((64 - a) * 7) / 53;
			return Math.max(0, Math.min(6, idx));
		}
	}

	private boolean isWormBlocked(int cx, int cy) {
		for (int dy = -3; dy <= 4; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				if (level.isDirtRock(cx + dx, cy + dy)) {
					return true;
				}
			}
		}
		return false;
	}

	private void throwNinjaRope(Worm w) {
		int ang = (w.aimingAngle >> FIXED_SHIFT) & 127;
		w.rope.out = true;
		w.rope.attached = false;
		w.rope.attachedWorm = -1;
		w.rope.x = w.x;
		w.rope.y = w.y;
		w.rope.velX = exe.cosTable(ang) << exe.nrThrowVelX;
		w.rope.velY = exe.sinTable(ang) << exe.nrThrowVelY;
		w.rope.curLen = exe.nrInitialLength;
		lastSoundId = 5; // THROW
	}

	private void updateNinjaRope(Worm w) {
		NinjaRope r = w.rope;
		if (!r.out) return;

		if (!r.attached) {
			r.velY += exe.ninjaropeGravity;
			r.x += r.velX;
			r.y += r.velY;
			int rx = r.x >> FIXED_SHIFT;
			int ry = r.y >> FIXED_SHIFT;
			if (rx <= 1 || rx >= LieroLevel.WIDTH - 2 || ry <= 1 || ry >= LieroLevel.HEIGHT - 2) {
				r.out = false;
				return;
			}
			// Check attach to terrain
			if (level.isDirtRock(rx, ry)) {
				r.attached = true;
				r.velX = 0;
				r.velY = 0;
				r.curLen = Math.max(exe.nrMinLength, Math.min(exe.nrMaxLength, r.curLen));
				return;
			}
			// Check attach to enemy worm
			Worm enemy = worms[1 - w.index];
			if (enemy.visible && Math.abs((enemy.x >> FIXED_SHIFT) - rx) < 6 && Math.abs((enemy.y >> FIXED_SHIFT) - ry) < 6) {
				r.attached = true;
				r.attachedWorm = enemy.index;
			}
		} else {
			if (r.attachedWorm >= 0) {
				Worm target = worms[r.attachedWorm];
				if (!target.visible) {
					r.out = false;
					r.attached = false;
					return;
				}
				r.x = target.x;
				r.y = target.y;
			}
			// Reel in/out with up/down when attached
			if (w.keyUp && r.curLen > exe.nrMinLength) {
				r.curLen -= exe.nrPullVel;
			} else if (w.keyDown && r.curLen < exe.nrMaxLength) {
				r.curLen += exe.nrReleaseVel;
			}
			// Apply spring pull force using LIERO.EXE NRForce constants
			int diffX = (r.x - w.x) >> FIXED_SHIFT;
			int diffY = (r.y - w.y) >> FIXED_SHIFT;
			int dist = (int) Math.hypot(diffX, diffY);
			int targetDist = Math.max(8, r.curLen >> 5);
			if (dist > targetDist && dist > 0) {
				int fx = ((diffX << exe.nrForceShlX) / exe.nrForceDivX) << 8;
				int fy = ((diffY << exe.nrForceShlY) / exe.nrForceDivY) << 8;
				w.velX += fx;
				w.velY += fy;
			}
		}
	}

	public void fireWormWeapon(Worm w) {
		WormWeapon ww = w.weapons[w.currentWeapon];
		if (ww.loadingLeft > 0 || ww.delayLeft > 0) return;
		LieroExeData.Weapon weap = exe.weapons[ww.id];

		int ang = (w.aimingAngle >> FIXED_SHIFT) & 127;
		int cosA = exe.cosTable(ang);
		int sinA = exe.sinTable(ang);

		// Recoil on worm
		if (weap.recoil > 0) {
			w.velX -= (cosA * weap.recoil) / 100;
			w.velY -= (sinA * weap.recoil) / 100;
		}
		if (weap.fireCone > 0) {
			w.fireCone = weap.fireCone;
			w.fireConeActive = true;
		}
		if (weap.launchSound >= 0) {
			lastSoundId = weap.launchSound;
		}

		// Spawn projectiles (parts)
		int parts = Math.max(1, weap.parts);
		for (int i = 0; i < parts; i++) {
			int spread = (weap.distribution > 0) ? (rng.nextInt(weap.distribution * 2 + 1) - weap.distribution) : 0;
			int pAng = (ang + (spread >> 8)) & 127;
			int pCos = exe.cosTable(pAng);
			int pSin = exe.sinTable(pAng);

			if (weap.shotType == LieroExeData.ST_LASER) {
				fireLaserBeam(w, weap, pCos, pSin);
			} else {
				WObject obj = new WObject();
				obj.id = weap.id;
				obj.ownerIndex = w.index;
				obj.x = w.x + pCos * 5;
				obj.y = w.y + pSin * 5;
				int spd = Math.max(30, weap.speed);
				obj.velX = (pCos * spd) / 100 + (weap.addSpeed != 0 ? (w.velX * weap.addSpeed) / 100 : 0);
				obj.velY = (pSin * spd) / 100 + (weap.addSpeed != 0 ? (w.velY * weap.addSpeed) / 100 : 0);
				obj.curFrame = 0;
				obj.timeLeft = weap.timeToExplo + (weap.timeToExploV > 0 ? rng.nextInt(weap.timeToExploV + 1) : 0);
				if (obj.timeLeft <= 0) obj.timeLeft = 400;
				wObjects.add(obj);
			}
		}

		// Shell casing ejection
		if (weap.leaveShells > 0 && nObjects.size() < 400) {
			spawnNObject(7, w.x, w.y, -cosA / 3, -sinA / 3 - (ONE / 2), 0, w.index);
		}

		shotsFired++;
		ww.delayLeft = Math.max(1, weap.delay);
		ww.ammo--;
		if (ww.ammo <= 0) {
			ww.loadingLeft = Math.max(12, weap.loadingTime);
		}
	}

	private void fireLaserBeam(Worm w, LieroExeData.Weapon weap, int cosA, int sinA) {
		int x = w.x + cosA * 5;
		int y = w.y + sinA * 5;
		for (int step = 0; step < 180; step++) {
			x += cosA * 2;
			y += sinA * 2;
			int ix = x >> FIXED_SHIFT;
			int iy = y >> FIXED_SHIFT;
			if (ix < 0 || ix >= LieroLevel.WIDTH || iy < 0 || iy >= LieroLevel.HEIGHT) break;
			if (step % 3 == 0 && bObjects.size() < 500) {
				BObject b = new BObject();
				b.x = x;
				b.y = y;
				b.velX = 0;
				b.velY = 0;
				b.colour = weap.colourBullets != 0 ? weap.colourBullets : 15;
				bObjects.add(b);
			}
			// Hit enemy worm
			for (Worm target : worms) {
				if (!target.visible || target.index == w.index) continue;
				if (Math.abs((target.x >> FIXED_SHIFT) - ix) <= 5 && Math.abs((target.y >> FIXED_SHIFT) - iy) <= 5) {
					damageWorm(target, Math.max(1, weap.hitDamage), w.index, weap.bloodOnHit, cosA, sinA, weap.blowAway);
					if (weap.createOnExp >= 0) createSObject(weap.createOnExp, ix, iy, w.index);
					return;
				}
			}
			if (level.isDirtRock(ix, iy)) {
				if (weap.dirtEffect >= 0) level.drawDirtEffect(weap.dirtEffect, ix, iy, rng);
				if (weap.createOnExp >= 0) createSObject(weap.createOnExp, ix, iy, w.index);
				return;
			}
		}
	}

	private void updateWObjects() {
		for (int i = wObjects.size() - 1; i >= 0; i--) {
			WObject o = wObjects.get(i);
			LieroExeData.Weapon w = exe.weapons[o.id];

			o.velY += w.gravity;
			if (w.multSpeed != 100 && w.multSpeed > 0) {
				o.velX = (o.velX * w.multSpeed) / 100;
				o.velY = (o.velY * w.multSpeed) / 100;
			}

			int nx = o.x + o.velX;
			int ny = o.y + o.velY;
			int ix = nx >> FIXED_SHIFT;
			int iy = ny >> FIXED_SHIFT;

			// Particle / object trails (e.g. Bazooka smoke, Larpa droplets)
			if (w.objTrailType >= 0 && w.objTrailDelay > 0 && (++o.trailTimer >= w.objTrailDelay)) {
				o.trailTimer = 0;
				createSObject(w.objTrailType, o.x >> FIXED_SHIFT, o.y >> FIXED_SHIFT, o.ownerIndex);
			} else if (w.partTrailObj >= 0 && w.partTrailDelay > 0 && (++o.trailTimer >= w.partTrailDelay)) {
				o.trailTimer = 0;
				spawnNObject(w.partTrailObj, o.x, o.y, o.velX / 3, o.velY / 3, w.splinterColour, o.ownerIndex);
			}

			// Terrain collision
			boolean exploded = false;
			if (ix < 1 || ix >= LieroLevel.WIDTH - 1 || iy < 1 || iy >= LieroLevel.HEIGHT - 1 || level.isDirtRock(ix, iy)) {
				if (w.explGround) {
					explodeWObject(o, w, o.x >> FIXED_SHIFT, o.y >> FIXED_SHIFT);
					exploded = true;
				} else if (w.bounce > 0) {
					if (level.isDirtRock(ix, o.y >> FIXED_SHIFT)) o.velX = -(o.velX * w.bounce) / 100;
					else o.x = nx;
					if (level.isDirtRock(o.x >> FIXED_SHIFT, iy)) o.velY = -(o.velY * w.bounce) / 100;
					else o.y = ny;
				} else {
					o.velX = 0;
					o.velY = 0;
				}
			} else {
				o.x = nx;
				o.y = ny;
			}

			// Worm collision
			if (!exploded && (w.wormCollide || w.wormExplode)) {
				int px = o.x >> FIXED_SHIFT;
				int py = o.y >> FIXED_SHIFT;
				int det = Math.max(4, w.detectDistance + 4);
				for (Worm target : worms) {
					if (!target.visible) continue;
					if (target.index == o.ownerIndex && o.timeLeft > Math.max(0, w.timeToExplo - 8)) continue;
					if (Math.abs((target.x >> FIXED_SHIFT) - px) <= det && Math.abs((target.y >> FIXED_SHIFT) - py) <= det) {
						if (w.hitDamage > 0) {
							damageWorm(target, w.hitDamage, o.ownerIndex, w.bloodOnHit, o.velX, o.velY, w.blowAway);
						}
						if (w.wormExplode) {
							explodeWObject(o, w, px, py);
							exploded = true;
							break;
						}
					}
				}
			}

			// Timer fuse
			if (!exploded && --o.timeLeft <= 0) {
				explodeWObject(o, w, o.x >> FIXED_SHIFT, o.y >> FIXED_SHIFT);
				exploded = true;
			}

			if (exploded || !o.used) {
				wObjects.remove(i);
			} else if (w.numFrames > 0 && (cycles % 4 == 0)) {
				o.curFrame = (o.curFrame + 1) % (w.numFrames + 1);
			}
		}
	}

	private void explodeWObject(WObject o, LieroExeData.Weapon w, int ix, int iy) {
		o.used = false;
		if (w.exploSound >= 0) lastSoundId = w.exploSound;
		if (w.dirtEffect >= 0) {
			level.drawDirtEffect(w.dirtEffect, ix, iy, rng);
		}
		if (w.createOnExp >= 0) {
			createSObject(w.createOnExp, ix, iy, o.ownerIndex);
		}
		if (w.splinterAmount > 0 && w.splinterType >= 0) {
			int amt = Math.min(w.splinterAmount, 28);
			for (int k = 0; k < amt; k++) {
				int ang = rng.nextInt(128);
				LieroExeData.NObjectType nt = exe.nObjects[w.splinterType];
				int spd = Math.max(20, nt.speed + (nt.speedV > 0 ? rng.nextInt(nt.speedV + 1) : 0));
				spawnNObject(w.splinterType, ix << FIXED_SHIFT, iy << FIXED_SHIFT,
						(exe.cosTable(ang) * spd) / 100, (exe.sinTable(ang) * spd) / 100,
						w.splinterColour, o.ownerIndex);
			}
		}
	}

	private void spawnNObject(int typeId, int x, int y, int vx, int vy, int colour, int ownerIndex) {
		if (typeId < 0 || typeId >= exe.nObjects.length || nObjects.size() >= 450) return;
		LieroExeData.NObjectType nt = exe.nObjects[typeId];
		NObject n = new NObject();
		n.id = typeId;
		n.x = x;
		n.y = y;
		n.velX = vx;
		n.velY = vy;
		n.ownerIndex = ownerIndex;
		n.colour = (colour != 0) ? colour : nt.colourBullets;
		n.timeLeft = nt.timeToExplo + (nt.timeToExploV > 0 ? rng.nextInt(nt.timeToExploV + 1) : 0);
		if (n.timeLeft <= 0) n.timeLeft = 120;
		nObjects.add(n);
	}

	private void updateNObjects() {
		for (int i = nObjects.size() - 1; i >= 0; i--) {
			NObject n = nObjects.get(i);
			LieroExeData.NObjectType nt = exe.nObjects[n.id];
			n.velY += nt.gravity;
			int nx = n.x + n.velX;
			int ny = n.y + n.velY;
			int ix = nx >> FIXED_SHIFT;
			int iy = ny >> FIXED_SHIFT;
			boolean done = false;

			if (ix < 1 || ix >= LieroLevel.WIDTH - 1 || iy < 1 || iy >= LieroLevel.HEIGHT - 1 || level.isDirtRock(ix, iy)) {
				if (nt.explGround) {
					if (nt.dirtEffect >= 0) level.drawDirtEffect(nt.dirtEffect, n.x >> FIXED_SHIFT, n.y >> FIXED_SHIFT, rng);
					if (nt.createOnExp >= 0) createSObject(nt.createOnExp, n.x >> FIXED_SHIFT, n.y >> FIXED_SHIFT, n.ownerIndex);
					done = true;
				} else if (nt.bounce > 0) {
					n.velX = -(n.velX * nt.bounce) / 100;
					n.velY = -(n.velY * nt.bounce) / 100;
				} else {
					if (nt.drawOnMap && n.colour > 0) {
						level.setPixel(n.x >> FIXED_SHIFT, n.y >> FIXED_SHIFT, n.colour);
					}
					done = true;
				}
			} else {
				n.x = nx;
				n.y = ny;
			}

			if (!done && (nt.wormExplode || nt.wormDestroy)) {
				int px = n.x >> FIXED_SHIFT;
				int py = n.y >> FIXED_SHIFT;
				for (Worm target : worms) {
					if (!target.visible) continue;
					if (Math.abs((target.x >> FIXED_SHIFT) - px) <= 5 && Math.abs((target.y >> FIXED_SHIFT) - py) <= 5) {
						if (nt.hitDamage > 0) {
							damageWorm(target, nt.hitDamage, n.ownerIndex, nt.bloodOnHit, n.velX, n.velY, nt.blowAway);
						}
						if (nt.createOnExp >= 0) createSObject(nt.createOnExp, px, py, n.ownerIndex);
						done = true;
						break;
					}
				}
			}

			if (!done && --n.timeLeft <= 0) {
				if (nt.dirtEffect >= 0) level.drawDirtEffect(nt.dirtEffect, n.x >> FIXED_SHIFT, n.y >> FIXED_SHIFT, rng);
				if (nt.createOnExp >= 0) createSObject(nt.createOnExp, n.x >> FIXED_SHIFT, n.y >> FIXED_SHIFT, n.ownerIndex);
				done = true;
			}
			if (done) nObjects.remove(i);
		}
	}

	public void createSObject(int typeId, int x, int y, int ownerIndex) {
		if (typeId < 0 || typeId >= exe.sObjects.length || sObjects.size() >= 180) return;
		LieroExeData.SObjectType st = exe.sObjects[typeId];
		SObject s = new SObject();
		s.id = typeId;
		s.x = x;
		s.y = y;
		s.ownerIndex = ownerIndex;
		s.curFrame = 0;
		s.animDelay = Math.max(1, st.animDelay);
		sObjects.add(s);
		explosionsTriggered++;

		if (st.startSound >= 0) {
			lastSoundId = st.startSound + (st.numSounds > 1 ? rng.nextInt(st.numSounds) : 0);
		}
		if (st.shake > screenShake) screenShake = st.shake;
		if (st.flash > screenFlash) screenFlash = st.flash;
		if (st.dirtEffect >= 0) {
			level.drawDirtEffect(st.dirtEffect, x, y, rng);
		}

		// Splash damage & knockback to worms within detectRange
		if (st.detectRange > 0 && st.damage > 0) {
			for (Worm target : worms) {
				if (!target.visible) continue;
				int dx = (target.x >> FIXED_SHIFT) - x;
				int dy = (target.y >> FIXED_SHIFT) - y;
				int dist = (int) Math.hypot(dx, dy);
				if (dist <= st.detectRange) {
					int dmg = Math.max(1, (st.damage * (st.detectRange - dist + 1)) / (st.detectRange + 1));
					damageWorm(target, dmg, ownerIndex, dmg / 2 + 2, dx << 12, dy << 12, 80);
				}
			}
		}
	}

	private void updateSObjects() {
		for (int i = sObjects.size() - 1; i >= 0; i--) {
			SObject s = sObjects.get(i);
			LieroExeData.SObjectType st = exe.sObjects[s.id];
			if (--s.animDelay <= 0) {
				s.curFrame++;
				s.animDelay = Math.max(1, st.animDelay);
				if (s.curFrame > st.numFrames) {
					sObjects.remove(i);
				}
			}
		}
	}

	private void damageWorm(Worm target, int dmg, int attackerIndex, int blood, int impulseX, int impulseY, int blowAway) {
		target.health -= dmg;
		if (blowAway > 0) {
			target.velX += (impulseX * blowAway) / 400;
			target.velY += (impulseY * blowAway) / 400;
		}
		// Spawn blood particles
		int count = Math.min(14, Math.max(2, blood));
		for (int i = 0; i < count && bObjects.size() < 500; i++) {
			BObject b = new BObject();
			b.x = target.x;
			b.y = target.y;
			b.velX = (rng.nextInt(120) - 60) << 9;
			b.velY = (rng.nextInt(120) - 75) << 9;
			b.colour = exe.firstBloodColour + rng.nextInt(Math.max(1, exe.numBloodColours));
			bObjects.add(b);
		}
		if (target.health <= 0) {
			target.health = 0;
			target.visible = false;
			target.killedTimer = 110;
			target.rope.out = false;
			target.rope.attached = false;
			target.lives = Math.max(0, target.lives - 1);
			if (attackerIndex >= 0 && attackerIndex < 2 && attackerIndex != target.index) {
				worms[attackerIndex].kills++;
				eventBanner = worms[attackerIndex].name + " FRAGGED " + target.name;
			} else {
				eventBanner = target.name + " COMMITTED SUICIDE";
			}
			bannerTimer = 180;
			lastSoundId = 15 + rng.nextInt(3); // DEATH1..3
			createSObject(0, target.x >> FIXED_SHIFT, target.y >> FIXED_SHIFT, target.index);
		} else {
			lastSoundId = 18 + rng.nextInt(3); // HURT1..3
		}
	}

	private void updateBObjects() {
		for (int i = bObjects.size() - 1; i >= 0; i--) {
			BObject b = bObjects.get(i);
			b.velY += exe.bObjGravity;
			b.x += b.velX;
			b.y += b.velY;
			int ix = b.x >> FIXED_SHIFT;
			int iy = b.y >> FIXED_SHIFT;
			if (ix < 0 || ix >= LieroLevel.WIDTH || iy < 0 || iy >= LieroLevel.HEIGHT) {
				bObjects.remove(i);
			} else if (level.isDirtRock(ix, iy)) {
				if (!level.isRock(ix, iy)) {
					level.setPixel(ix, iy, b.colour);
				}
				bObjects.remove(i);
			}
		}
	}

	private void spawnBonus() {
		Bonus b = new Bonus();
		b.x = (40 + rng.nextInt(LieroLevel.WIDTH - 80)) << FIXED_SHIFT;
		b.y = 24 << FIXED_SHIFT;
		b.velY = 0;
		b.frame = rng.nextInt(2); // 0 = weapon, 1 = health
		b.weaponId = rng.nextInt(exe.weapons.length);
		b.timer = 1200;
		bonuses.add(b);
	}

	private void updateBonuses() {
		for (int i = bonuses.size() - 1; i >= 0; i--) {
			Bonus b = bonuses.get(i);
			b.velY += exe.bonusGravity;
			int ny = b.y + b.velY;
			int ix = b.x >> FIXED_SHIFT;
			int iy = ny >> FIXED_SHIFT;
			if (iy >= LieroLevel.HEIGHT - 5 || level.isDirtRock(ix, iy + 3)) {
				b.velY = -(b.velY / 3);
				if (Math.abs(b.velY) < 4000) b.velY = 0;
			} else {
				b.y = ny;
			}
			boolean picked = false;
			for (Worm w : worms) {
				if (!w.visible) continue;
				if (Math.abs((w.x >> FIXED_SHIFT) - ix) <= 7 && Math.abs((w.y >> FIXED_SHIFT) - (b.y >> FIXED_SHIFT)) <= 7) {
					if (b.frame == 1) {
						w.health = Math.min(w.maxHealth, w.health + 40);
						eventBanner = w.name + " +40 HEALTH";
					} else {
						w.weapons[w.currentWeapon].id = b.weaponId;
						w.weapons[w.currentWeapon].ammo = Math.max(1, exe.weapons[b.weaponId].ammo);
						w.weapons[w.currentWeapon].loadingLeft = 0;
						eventBanner = w.name + " PICKED UP " + exe.weapons[b.weaponId].name;
					}
					bannerTimer = 150;
					lastSoundId = 21; // ALIVE
					picked = true;
					break;
				}
			}
			if (picked || --b.timer <= 0) {
				bonuses.remove(i);
			}
		}
	}
}
