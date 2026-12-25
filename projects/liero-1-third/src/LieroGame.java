package project;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 1:1 translation of Liero 1.33's MAIN_GAME simulation and viewport rendering:
 * Game, Worm, Ninjarope, WormWeapon, WObject, NObject, SObject, BObject, Bonus, and Viewport.
 */
public final class LieroGame {

	public static final int MAX_WOBJECTS = 600;
	public static final int MAX_NOBJECTS = 600;
	public static final int MAX_SOBJECTS = 700;
	public static final int MAX_BOBJECTS = 700;
	public static final int MAX_BONUSES = 99;

	public static int itof(int v) {
		return v << 16;
	}

	public static int ftoi(int v) {
		return v >> 16;
	}

	public static int vectorLength(int x, int y) {
		return (int) Math.sqrt((double) x * x + (double) y * y);
	}

	/** Wraps a level x coordinate horizontally into [0, level.width) (left <-> right looping map). */
	public int wrapX(int x) {
		return level.wrapX(x);
	}

	/** Wraps a 16.16 fixed-point x coordinate horizontally into [0, itof(level.width)). */
	public int wrapFixedX(int fx) {
		return level.wrapFixedX(fx);
	}

	/** Shortest signed horizontal delta from fromX to toX across the seam, in [-level.width/2, level.width/2). */
	public int wrappedDeltaX(int fromX, int toX) {
		return level.wrappedDeltaX(fromX, toX);
	}

	/** Shortest signed horizontal delta between two 16.16 fixed-point x coordinates. */
	public int wrappedDeltaFixedX(int fromFx, int toFx) {
		return level.wrappedDeltaFixedX(fromFx, toFx);
	}

	/** True when level y is inside [0, level.height); x always wraps, so only y bounds the map vertically. */
	boolean insideY(int y) {
		return y >= 0 && y < level.height;
	}

	public static int sqrVectorLength(int x, int y) {
		return x * x + y * y;
	}

	public static String timeToString(int sec) {
		int s = Math.max(0, sec);
		char[] ret = new char[5];
		ret[0] = (char) ('0' + ((s / 600) % 10));
		ret[1] = (char) ('0' + ((s % 600) / 60));
		ret[2] = ':';
		ret[3] = (char) ('0' + ((s % 60) / 10));
		ret[4] = (char) ('0' + (s % 10));
		return new String(ret);
	}

	public static final class WormWeapon {
		public int id;
		public int ammo;
		public int delayLeft;
		public int loadingLeft;
		public boolean available = true;
	}

	public static final class Ninjarope {
		public boolean out;
		public boolean attached;
		public Worm anchor;
		public int x, y, velX, velY;
		public int length, curLen;

		public void process(LieroGame game, Worm owner) {
			if (!out) return;
			x = game.wrapFixedX(x + velX);
			y += velY;
			int ix = ftoi(x);
			int iy = ftoi(y);

			anchor = null;
			for (Worm w : game.worms) {
				if (w != owner && game.checkForSpecWormHit(ix, iy, 1, w)) {
					anchor = w;
					break;
				}
			}

			// Shortest wrapped horizontal delta, so the rope pulls across the left/right seam.
			int diffX = game.wrappedDeltaFixedX(owner.x, x);
			int diffY = y - owner.y;
			int forceX = (diffX << game.exe.nrForceShlX) / game.exe.nrForceDivX;
			int forceY = (diffY << game.exe.nrForceShlY) / game.exe.nrForceDivY;
			curLen = (vectorLength(ftoi(diffX), ftoi(diffY)) + 1) << game.exe.nrForceLenShl;

			// No left/right walls: the rope only sticks to the top/bottom borders and to dirt/rock.
			if (iy <= 0 || iy >= game.level.height - 1
					|| game.exe.isDirtRock(game.level.pixel(ix, iy))) {
				if (!attached) {
					length = game.exe.nrAttachLength;
					attached = true;
					if (game.level.inside(ix, iy)) {
						int pix = game.level.pixel(ix, iy);
						if (game.exe.isDirt(pix)) {
							for (int i = 0; i < 11; i++) {
								game.createNObject2(2, game.rand.nextInt(128), 0, 0, x, y, pix, owner);
							}
						}
					}
				}
				velX = 0;
				velY = 0;
			} else if (anchor != null) {
				if (!attached) {
					length = game.exe.nrAttachLength;
					attached = true;
				}
				if (curLen > length) {
					anchor.velX -= forceX / curLen;
					anchor.velY -= forceY / curLen;
				}
				velX = anchor.velX;
				velY = anchor.velY;
				x = game.wrapFixedX(anchor.x);
				y = anchor.y;
			} else {
				attached = false;
			}

			if (attached) {
				if (curLen > length) {
					owner.velX += forceX / curLen;
					owner.velY += forceY / curLen;
				}
			} else {
				velY += game.exe.ninjaropeGravity;
				if (curLen > length) {
					velX -= forceX / curLen;
					velY -= forceY / curLen;
				}
			}
		}
	}

	public static final class Worm {
		public static final int RF_DOWN = 0;
		public static final int RF_LEFT = 1;
		public static final int RF_UP = 2;
		public static final int RF_RIGHT = 3;

		private static final int[][][] COL_POINTS = {
			{{-1, -4}, {0, -4}, {1, -4}},
			{{1, -3}, {1, -2}, {1, -1}, {1, 0}, {1, 1}, {1, 2}, {1, 3}},
			{{-1, 4}, {0, 4}, {1, 4}},
			{{-1, -3}, {-1, -2}, {-1, -1}, {-1, 0}, {-1, 1}, {-1, 2}, {-1, 3}}
		};

		public final LieroSettings.WormSettings settings;
		public final int index;
		public final int wormSoundId;
		public Viewport viewport;

		public int x, y, velX, velY;
		public int hotspotX, hotspotY;
		public int aimingAngle, aimingSpeed;
		public boolean ableToJump, ableToDig;
		public boolean keyChangePressed;
		public boolean movable;
		public boolean animate;
		public boolean visible;
		public boolean ready;
		public boolean flag;
		public boolean makeSightGreen;
		public int health;
		public int lives;
		public int kills;
		public int timer;
		public int killedTimer;
		public int currentFrame;
		public int flags;
		public int currentWeapon;
		public boolean fireConeActive;
		public Worm lastKilledBy;
		public int fireCone;
		public int leaveShellTimer;
		public int direction;
		public final int[] reacts = new int[4];
		public final Ninjarope ninjarope = new Ninjarope();
		public final WormWeapon[] weapons = new WormWeapon[LieroSettings.SELECTABLE_WEAPONS];
		public final boolean[] aiKeys = new boolean[7];

		public Worm(LieroSettings.WormSettings settings, int index, int wormSoundId) {
			this.settings = settings;
			this.index = index;
			this.wormSoundId = wormSoundId;
			for (int i = 0; i < weapons.length; i++) {
				weapons[i] = new WormWeapon();
			}
		}

		public boolean testCtrl(LieroGame game, int ctrlIdx) {
			if (settings.controller == 1) {
				return aiKeys[ctrlIdx];
			}
			return game.input.testKey(settings.controls[ctrlIdx]);
		}

		public boolean testCtrlOnce(LieroGame game, int ctrlIdx) {
			if (settings.controller == 1) {
				boolean s = aiKeys[ctrlIdx];
				aiKeys[ctrlIdx] = false;
				return s;
			}
			return game.input.testKeyOnce(settings.controls[ctrlIdx]);
		}

		public void releaseCtrl(LieroGame game, int ctrlIdx) {
			if (settings.controller == 1) {
				aiKeys[ctrlIdx] = false;
			} else {
				game.input.releaseKey(settings.controls[ctrlIdx]);
			}
		}

		public void calculateReactionForce(LieroGame game, int newX, int newY, int dir) {
			reacts[dir] = 0;
			int[][] pts = COL_POINTS[dir];
			for (int[] pt : pts) {
				int pix = game.level.checkedPixelWrap(newX + pt[0], newY + pt[1]);
				if (!game.exe.isBackground(pix)) {
					reacts[dir]++;
				}
			}
		}

		public void processPhysics(LieroGame game) {
			if (reacts[RF_UP] > 0) {
				velX = (velX * game.exe.wormFricMult) / game.exe.wormFricDiv;
			}
			if (velX > 0) {
				if (reacts[RF_LEFT] > 0) {
					if (velX > game.exe.minBounceRight) {
						game.audio.play(14, 14, 0);
						velX = -velX / 3;
					} else {
						velX = 0;
					}
				}
			} else if (velX < 0) {
				if (reacts[RF_RIGHT] > 0) {
					if (velX < game.exe.minBounceLeft) {
						game.audio.play(14, 14, 0);
						velX = -velX / 3;
					} else {
						velX = 0;
					}
				}
			}

			if (velY > 0) {
				if (reacts[RF_UP] > 0) {
					if (velY > game.exe.minBounceDown) {
						game.audio.play(14, 14, 0);
						velY = -velY / 3;
					} else {
						velY = 0;
					}
				}
			} else if (velY < 0) {
				if (reacts[RF_DOWN] > 0) {
					if (velY < game.exe.minBounceUp) {
						game.audio.play(14, 14, 0);
						velY = -velY / 3;
					} else {
						velY = 0;
					}
				}
			}

			if (reacts[RF_UP] == 0) {
				velY += game.exe.wormGravity;
			}

			if (velX >= 0) {
				if (reacts[RF_LEFT] < 2) x += velX;
			} else {
				if (reacts[RF_RIGHT] < 2) x += velX;
			}

			if (velY >= 0) {
				if (reacts[RF_UP] < 2) y += velY;
			} else {
				if (reacts[RF_DOWN] < 2) y += velY;
			}
		}

		public void process(LieroGame game) {
			if (health > settings.health) {
				health = settings.health;
			}

			if (game.settings.gameMode != LieroSettings.GM_KILL_EM_ALL || lives > 0) {
				if (visible) {
					int nextX = x + velX;
					int nextY = y + velY;
					int iNextX = ftoi(nextX);
					int iNextY = ftoi(nextY);

					for (int i = 0; i < 4; i++) {
						calculateReactionForce(game, iNextX, iNextY, i);
						if (iNextY < 5) {
							reacts[RF_DOWN] += 5;
						} else if (iNextY > game.level.height - 6) {
							reacts[RF_UP] += 5;
						}
					}

					if (reacts[RF_DOWN] < 2 && reacts[RF_UP] > 0 && (reacts[RF_LEFT] > 0 || reacts[RF_RIGHT] > 0)) {
						y -= itof(1);
						nextY = y + velY;
						iNextY = ftoi(nextY);
						calculateReactionForce(game, iNextX, iNextY, RF_LEFT);
						calculateReactionForce(game, iNextX, iNextY, RF_RIGHT);
					}
					if (reacts[RF_UP] < 2 && reacts[RF_DOWN] > 0 && (reacts[RF_LEFT] > 0 || reacts[RF_RIGHT] > 0)) {
						y += itof(1);
						nextY = y + velY;
						iNextY = ftoi(nextY);
						calculateReactionForce(game, iNextX, iNextY, RF_LEFT);
						calculateReactionForce(game, iNextX, iNextY, RF_RIGHT);
					}

					int ix = ftoi(x);
					int iy = ftoi(y);

					// Bonus pickup check
					for (int bi = game.bonuses.size() - 1; bi >= 0; bi--) {
						Bonus b = game.bonuses.get(bi);
						if (!b.used) continue;
						int bx = ftoi(b.x);
						int by = ftoi(b.y);
						if (Math.abs(game.wrappedDeltaX(bx, ix)) < 5 && iy + 5 > by && iy - 5 < by) {
							if (b.frame == 1) {
								if (health < settings.health) {
									b.used = false;
									health += (game.rand.nextInt(game.exe.bonusHealthVar) + game.exe.bonusMinHealth) * settings.health / 100;
									if (health > settings.health) health = settings.health;
									game.audio.play(24, 24, 0);
								}
							} else if (b.frame == 0) {
								if (game.rand.nextInt(Math.max(1, game.exe.bonusExplodeRisk)) > 1) {
									WormWeapon ww = weapons[currentWeapon];
									fireConeActive = false;
									fireCone = -1;
									ww.id = b.weapon;
									ww.ammo = game.exe.weapons[ww.id].ammo;
									game.audio.play(24, 24, 0);
									b.used = false;
									ww.available = true;
									ww.loadingLeft = 0;
								} else {
									b.used = false;
									game.createSObject(0, bx, by, this);
								}
							}
						}
					}

					// CTF flag capture: carrying enemy flag back to own base (or touching enemy flag)
					if ((game.settings.gameMode == LieroSettings.GM_CTF || game.settings.gameMode == LieroSettings.GM_SIMPLE_CTF) && flag) {
						int baseX = game.flagBaseX[index];
						int baseY = game.flagBaseY[index];
						if (Math.abs(game.wrappedDeltaX(baseX, ix)) < 12 && Math.abs(iy - baseY) < 12) {
							flag = false;
							flags++;
							game.audio.play(24, 24, 0);
							int enemyIdx = index ^ 1;
							game.spawnFlag(enemyIdx);
						}
					}

					processSteerables(game);
					if (!movable && !testCtrl(game, LieroSettings.CTRL_LEFT) && !testCtrl(game, LieroSettings.CTRL_RIGHT)) {
						movable = true;
					}

					processAiming(game);
					processTasks(game);
					processWeapons(game);

					if (testCtrl(game, LieroSettings.CTRL_FIRE) && !testCtrl(game, LieroSettings.CTRL_CHANGE)
							&& weapons[currentWeapon].available && weapons[currentWeapon].delayLeft <= 0) {
						fire(game);
					} else {
						LieroExeData.Weapon cw = game.exe.weapons[weapons[currentWeapon].id];
						if (cw.loopSound) {
							game.audio.stop(cw.launchSound);
						}
					}

					processPhysics(game);
					processSight(game);

					if (testCtrl(game, LieroSettings.CTRL_CHANGE)) {
						processWeaponChange(game);
					} else {
						keyChangePressed = false;
						processMovement(game);
					}

					if (health < settings.health / 4 && health > 0) {
						if (game.rand.nextInt(health + 6) == 0) {
							if (game.rand.nextInt(3) == 0 && !game.audio.isPlaying(wormSoundId)) {
								game.audio.play(18 + game.rand.nextInt(3), wormSoundId, 0);
							}
							game.createNObject1(6, velX, velY, x, y, 0, this);
						}
					}

					if (health <= 0) {
						// Drop carried CTF flag on death
						if (flag) {
							int flagObj = (index == 0) ? 21 : 20;
							game.createNObject1(flagObj, velX, velY, x, y, 0, this);
							flag = false;
						}

						game.gotChanged = (this != game.lastKilled);
						leaveShellTimer = 0;
						makeSightGreen = false;
						if (viewport != null) viewport.bannerY = -8;

						LieroExeData.Weapon w = game.exe.weapons[weapons[currentWeapon].id];
						if (w.loopSound) {
							game.audio.stop(w.launchSound);
						}
						game.audio.play(16 + game.rand.nextInt(3), wormSoundId, 0);

						fireConeActive = false;
						ninjarope.out = false;
						lives--;
						game.lastKilled = this;

						if (lastKilledBy != null && lastKilledBy != this) {
							lastKilledBy.kills++;
						}

						visible = false;
						killedTimer = 150;

						int maxBlood = 120 * game.settings.blood / 100;
						for (int i = 1; i <= maxBlood; i++) {
							game.createNObject2(6, game.rand.nextInt(128), velX / 3, velY / 3, x, y, 0, this);
						}
						for (int ang = 7; ang <= 105; ang += 14) {
							game.createNObject2(index, ang + game.rand.nextInt(14), velX / 3, velY / 3, x, y, 0, this);
						}
						releaseCtrl(game, LieroSettings.CTRL_FIRE);
					}
				} else {
					if (testCtrlOnce(game, LieroSettings.CTRL_FIRE)) {
						ready = true;
					}
					if (killedTimer > 0) killedTimer--;
					if (killedTimer == 0 && (lives > 0 || game.worms.size() <= 2)) beginRespawn(game);
					if (killedTimer < 0) doRespawning(game);
				}
			}

			if (settings.controller == 1) {
				processLieroAI(game);
			}
		}

		public void processLieroAI(LieroGame game) {
			Worm target = null;
			int minLen = Integer.MAX_VALUE;
			for (Worm w : game.worms) {
				if (w != this) {
					int len = sqrVectorLength(game.wrappedDeltaX(ftoi(w.x), ftoi(x)), ftoi(y) - ftoi(w.y));
					if (target == null || len < minLen) {
						target = w;
						minLen = len;
					}
				}
			}
			if (target == null) return;

			if (!visible) {
				if (killedTimer < 0 && game.rand.nextInt(8) == 0) {
					aiKeys[LieroSettings.CTRL_FIRE] = true;
				}
				return;
			}

			WormWeapon ww = weapons[currentWeapon];
			LieroExeData.Weapon w = game.exe.weapons[ww.id];
			int maxDist;
			if (w.timeToExplo > 0 && w.timeToExplo < 500) {
				maxDist = (w.timeToExplo - w.timeToExploV / 2) * w.speed / 130;
			} else {
				maxDist = w.speed - w.gravity / 10;
			}
			if (maxDist < 90) maxDist = 90;

			int deltaX = game.wrappedDeltaFixedX(x, target.x);
			int deltaY = target.y - y;
			int ideltaX = ftoi(deltaX);
			int ideltaY = ftoi(deltaY);
			int realDist = vectorLength(ideltaX, ideltaY);

			if (realDist < maxDist || !target.visible) {
				if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_CHANGE] ? 1 : 0][LieroSettings.CTRL_CHANGE]) == 0) {
					aiKeys[LieroSettings.CTRL_CHANGE] = !aiKeys[LieroSettings.CTRL_CHANGE];
				}
			} else {
				aiKeys[LieroSettings.CTRL_CHANGE] = false;
			}

			boolean change = aiKeys[LieroSettings.CTRL_CHANGE];
			if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_JUMP] ? 1 : 0][LieroSettings.CTRL_JUMP]) == 0) {
				aiKeys[LieroSettings.CTRL_JUMP] = !aiKeys[LieroSettings.CTRL_JUMP];
			}

			double rad = Math.atan2(-ideltaX, ideltaY);
			// Straight down is angle 0, which is the same direction as angle 128. Rounding a
			// slightly right-of-down target yields a tiny negative angle that wraps to 0, and 0
			// compares like "far left" below: a right-facing worm would press LEFT (while walking
			// RIGHT toward the target, so it cannot turn) and hold UP, locking its aim at 64.
			// While facing right, use 128 instead so straight down reads as the bottom of the
			// right-facing arc (a left-facing worm already treats 0 as straight down).
			int dir = ((int) Math.round(rad * 64.0 / Math.PI)) & 127;
			if (dir == 0 && direction != 0) dir = 128;

			if (!change && target.visible && realDist < maxDist) {
				int aimDiff = Math.abs(dir - ftoi(aimingAngle));
				if (aimDiff < 10 && ww.available) {
					aiKeys[LieroSettings.CTRL_FIRE] = true;
				} else if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_FIRE] ? 1 : 0][LieroSettings.CTRL_FIRE]) == 0) {
					aiKeys[LieroSettings.CTRL_FIRE] = !aiKeys[LieroSettings.CTRL_FIRE];
				}
			} else {
				aiKeys[LieroSettings.CTRL_FIRE] = false;
			}

			if (change) {
				if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_LEFT] ? 1 : 0][LieroSettings.CTRL_LEFT]) == 0) {
					aiKeys[LieroSettings.CTRL_LEFT] = !aiKeys[LieroSettings.CTRL_LEFT];
				}
				if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_RIGHT] ? 1 : 0][LieroSettings.CTRL_RIGHT]) == 0) {
					aiKeys[LieroSettings.CTRL_RIGHT] = !aiKeys[LieroSettings.CTRL_RIGHT];
				}
				if (ninjarope.out && ninjarope.attached) {
					if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_UP] ? 1 : 0][LieroSettings.CTRL_UP]) == 0) {
						aiKeys[LieroSettings.CTRL_UP] = !aiKeys[LieroSettings.CTRL_UP];
					}
					if (game.rand.nextInt(game.exe.aiParams[aiKeys[LieroSettings.CTRL_DOWN] ? 1 : 0][LieroSettings.CTRL_DOWN]) == 0) {
						aiKeys[LieroSettings.CTRL_DOWN] = !aiKeys[LieroSettings.CTRL_DOWN];
					}
				} else {
					aiKeys[LieroSettings.CTRL_UP] = false;
					aiKeys[LieroSettings.CTRL_DOWN] = false;
				}
			} else {
				if (realDist > maxDist) {
					aiKeys[LieroSettings.CTRL_RIGHT] = deltaX > 0;
					aiKeys[LieroSettings.CTRL_LEFT] = deltaX <= 0;
				} else {
					aiKeys[LieroSettings.CTRL_RIGHT] = false;
					aiKeys[LieroSettings.CTRL_LEFT] = false;
				}

				if (direction != 0) {
					if (dir < 64) aiKeys[LieroSettings.CTRL_LEFT] = true;
					aiKeys[LieroSettings.CTRL_UP] = (dir + 1 < ftoi(aimingAngle));
					aiKeys[LieroSettings.CTRL_DOWN] = (dir - 1 > ftoi(aimingAngle));
				} else {
					if (dir > 64) aiKeys[LieroSettings.CTRL_RIGHT] = true;
					aiKeys[LieroSettings.CTRL_UP] = (dir - 1 > ftoi(aimingAngle));
					aiKeys[LieroSettings.CTRL_DOWN] = (dir + 1 < ftoi(aimingAngle));
				}

				if (aiKeys[LieroSettings.CTRL_LEFT] && reacts[RF_RIGHT] > 0) {
					if (reacts[RF_DOWN] > 0) aiKeys[LieroSettings.CTRL_RIGHT] = true;
					else aiKeys[LieroSettings.CTRL_JUMP] = true;
				}
				if (aiKeys[LieroSettings.CTRL_RIGHT] && reacts[RF_LEFT] > 0) {
					if (reacts[RF_DOWN] > 0) aiKeys[LieroSettings.CTRL_LEFT] = true;
					else aiKeys[LieroSettings.CTRL_JUMP] = true;
				}
			}
		}

		public void beginRespawn(LieroGame game) {
			int tempX = ftoi(x);
			int tempY = ftoi(y);
			int trials = 0;
			do {
				x = itof(game.exe.wormSpawnRectX + game.rand.nextInt(Math.max(1, game.exe.wormSpawnRectW)));
				y = itof(game.exe.wormSpawnRectY + game.rand.nextInt(Math.max(1, game.exe.wormSpawnRectH)));
				while (ftoi(y) + 4 < game.level.height && game.exe.isBackground(game.level.pixel(ftoi(x), ftoi(y) + 4))) {
					y += itof(1);
				}
				if (++trials >= 50000) break;
			} while (!game.respawnPositionAllowed(this, tempX, tempY, ftoi(x), ftoi(y), game.spawnEnemyDist(trials)));

			killedTimer = -1;
		}

		public void doRespawning(LieroGame game) {
			// Horizontally looping map: the respawn camera target is simply centred and wrapped.
			int destX = game.wrapX(ftoi(x) - ((viewport != null ? viewport.rectW : 158) >> 1));

			int vpH = viewport != null ? viewport.rectH : 158;
			int destY = ftoi(y) - (vpH >> 1);
			if (destY < 0) destY = 0;
			int maxDestY = Math.max(0, game.level.height - vpH);
			if (destY > maxDestY) destY = maxDestY;

			boolean vpClose = viewport == null || (Math.abs(game.wrappedDeltaX(destX, viewport.x)) < 5
					&& viewport.y < destY + 5 && viewport.y > destY - 5);
			if (vpClose && ready) {
				int ix = ftoi(x);
				int iy = ftoi(y);
				game.level.drawDirtEffect(0, ix - 7, iy - 7, game.exe, game.sprites, game.rand);
				game.level.correctShadow(ix - 10, iy - 10, ix + 11, iy + 11, game.exe, game.settings.shadow);

				ready = false;
				game.audio.play(21, 21, 0);
				visible = true;
				fireConeActive = false;
				velX = 0;
				velY = 0;
				health = settings.health;

				if ((game.rand.next() & 1L) != 0) {
					aimingAngle = itof(32);
					direction = 0;
				} else {
					aimingAngle = itof(96);
					direction = 1;
				}
			}
		}

		public void processWeapons(LieroGame game) {
			for (int i = 0; i < LieroSettings.SELECTABLE_WEAPONS; i++) {
				if (weapons[i].delayLeft >= 0) {
					weapons[i].delayLeft--;
				}
			}

			WormWeapon ww = weapons[currentWeapon];
			LieroExeData.Weapon w = game.exe.weapons[ww.id];

			if (ww.ammo <= 0) {
				ww.available = false;
				ww.loadingLeft = game.computedLoadingTime(w.loadingTime);
				ww.ammo = Math.max(1, w.ammo);
			}
			if (ww.loadingLeft > 0) {
				ww.loadingLeft--;
				if (ww.loadingLeft <= 0) {
					if (w.playReloadSound) {
						game.audio.play(24, 24, 0);
					}
					ww.available = true;
				}
			}
			if (fireCone >= 0) {
				fireCone--;
				if (fireCone == 0) {
					fireConeActive = false;
				}
			}
			if (leaveShellTimer > 0) {
				if (--leaveShellTimer <= 0) {
					game.createNObject1(7, game.rand.nextInt(16000) - 8000, -game.rand.nextInt(20000), x, y, 0, this);
				}
			}
		}

		public void processMovement(LieroGame game) {
			if (!movable) return;
			boolean left = testCtrl(game, LieroSettings.CTRL_LEFT);
			boolean right = testCtrl(game, LieroSettings.CTRL_RIGHT);
			boolean jump = testCtrl(game, LieroSettings.CTRL_JUMP);

			if (left && !right) {
				if (velX > game.exe.maxVelLeft) velX -= game.exe.walkVelLeft;
				if (direction != 0) {
					aimingSpeed = 0;
					if (aimingAngle >= itof(64)) aimingAngle = itof(128) - aimingAngle;
					direction = 0;
				}
				animate = true;
			}
			if (!left && right) {
				if (velX < game.exe.maxVelRight) velX += game.exe.walkVelRight;
				if (direction != 1) {
					aimingSpeed = 0;
					if (aimingAngle <= itof(64)) aimingAngle = itof(128) - aimingAngle;
					direction = 1;
				}
				animate = true;
			}

			if ((left && right) || (left && jump) || (right && jump)) {
				if (ableToDig) {
					ableToDig = false;
					int dirX = game.exe.cosTable(ftoi(aimingAngle));
					int dirY = game.exe.sinTable(ftoi(aimingAngle));
					int posX = dirX * 2 + x;
					int posY = dirY * 2 + y;

					int digX0 = ftoi(posX) - 4;
					int digX1 = ftoi(posX) + 4;
					int digY0 = Math.max(0, ftoi(posY) - 4);
					int digY1 = Math.min(game.level.height - 1, ftoi(posY) + 4);
					for (int dxi = digX0; dxi <= digX1; dxi++) {
						int dx = game.wrapX(dxi);
						for (int dy = digY0; dy <= digY1; dy++) {
							int pix = game.level.pixel(dx, dy);
							if (game.exe.isDirt(pix) && game.rand.nextInt(3) == 0) {
								game.createNObject2(2, game.rand.nextInt(128), 0, 0, itof(dx), itof(dy), pix, this);
							}
						}
					}

					posX -= itof(7);
					posY -= itof(7);
					int ix = ftoi(posX);
					int iy = ftoi(posY);
					game.level.drawDirtEffect(7, ix, iy, game.exe, game.sprites, game.rand);
					game.level.correctShadow(ix - 3, iy - 3, ix + 18, iy + 18, game.exe, game.settings.shadow);

					posX += dirX << 1;
					posY += dirY << 1;
					ix = ftoi(posX);
					iy = ftoi(posY);
					game.level.drawDirtEffect(7, ix, iy, game.exe, game.sprites, game.rand);
					game.level.correctShadow(ix - 3, iy - 3, ix + 18, iy + 18, game.exe, game.settings.shadow);
				}
			} else {
				ableToDig = true;
			}

			if (!left && !right) {
				animate = false;
			}
		}

		public void processTasks(LieroGame game) {
			if (testCtrl(game, LieroSettings.CTRL_CHANGE)) {
				if (ninjarope.out) {
					if (testCtrl(game, LieroSettings.CTRL_UP)) ninjarope.length -= game.exe.nrPullVel;
					if (testCtrl(game, LieroSettings.CTRL_DOWN)) ninjarope.length += game.exe.nrReleaseVel;
					if (ninjarope.length < game.exe.nrMinLength) ninjarope.length = game.exe.nrMinLength;
					if (ninjarope.length > game.exe.nrMaxLength) ninjarope.length = game.exe.nrMaxLength;
				}
				if (testCtrlOnce(game, LieroSettings.CTRL_JUMP)) {
					ninjarope.out = true;
					ninjarope.attached = false;
					game.audio.play(5, 5, 0);
					ninjarope.x = x;
					ninjarope.y = y;
					ninjarope.velX = game.exe.cosTable(ftoi(aimingAngle)) << game.exe.nrThrowVelX;
					ninjarope.velY = game.exe.sinTable(ftoi(aimingAngle)) << game.exe.nrThrowVelY;
					ninjarope.length = game.exe.nrInitialLength;
				}
			} else {
				if (testCtrl(game, LieroSettings.CTRL_JUMP)) {
					ninjarope.out = false;
					ninjarope.attached = false;
					if (reacts[RF_UP] > 0 && ableToJump) {
						velY -= game.exe.jumpForce;
						ableToJump = false;
					}
				} else {
					ableToJump = true;
				}
			}
		}

		public void processAiming(LieroGame game) {
			boolean up = testCtrl(game, LieroSettings.CTRL_UP);
			boolean down = testCtrl(game, LieroSettings.CTRL_DOWN);

			if (aimingSpeed != 0) {
				aimingAngle += aimingSpeed;
				if (!up && !down) {
					aimingSpeed = (aimingSpeed * game.exe.aimFricMult) / game.exe.aimFricDiv;
				}
				if (direction == 1) {
					if (ftoi(aimingAngle) > game.exe.aimMaxRight) {
						aimingSpeed = 0;
						aimingAngle = itof(game.exe.aimMaxRight);
					}
					if (ftoi(aimingAngle) < game.exe.aimMinRight) {
						aimingSpeed = 0;
						aimingAngle = itof(game.exe.aimMinRight);
					}
				} else {
					if (ftoi(aimingAngle) < game.exe.aimMaxLeft) {
						aimingSpeed = 0;
						aimingAngle = itof(game.exe.aimMaxLeft);
					}
					if (ftoi(aimingAngle) > game.exe.aimMinLeft) {
						aimingSpeed = 0;
						aimingAngle = itof(game.exe.aimMinLeft);
					}
				}
			}

			if (movable && (!ninjarope.out || !testCtrl(game, LieroSettings.CTRL_CHANGE))) {
				if (up) {
					if (direction == 0) {
						if (aimingSpeed < game.exe.maxAimVelLeft) aimingSpeed += game.exe.aimAccLeft;
					} else {
						if (aimingSpeed > game.exe.maxAimVelRight) aimingSpeed -= game.exe.aimAccRight;
					}
				}
				if (down) {
					if (direction == 1) {
						if (aimingSpeed < game.exe.maxAimVelLeft) aimingSpeed += game.exe.aimAccLeft;
					} else {
						if (aimingSpeed > game.exe.maxAimVelRight) aimingSpeed -= game.exe.aimAccRight;
					}
				}
			}
		}

		public void processWeaponChange(LieroGame game) {
			if (!keyChangePressed) {
				releaseCtrl(game, LieroSettings.CTRL_LEFT);
				releaseCtrl(game, LieroSettings.CTRL_RIGHT);
				keyChangePressed = true;
			}
			fireConeActive = false;
			animate = false;

			LieroExeData.Weapon w = game.exe.weapons[weapons[currentWeapon].id];
			if (w.loopSound) {
				game.audio.stop(w.launchSound);
			}

			if (weapons[currentWeapon].available || game.settings.loadChange) {
				if (testCtrlOnce(game, LieroSettings.CTRL_LEFT)) {
					if (--currentWeapon < 0) currentWeapon = LieroSettings.SELECTABLE_WEAPONS - 1;
					hotspotX = ftoi(x);
					hotspotY = ftoi(y);
				}
				if (testCtrlOnce(game, LieroSettings.CTRL_RIGHT)) {
					if (++currentWeapon >= LieroSettings.SELECTABLE_WEAPONS) currentWeapon = 0;
					hotspotX = ftoi(x);
					hotspotY = ftoi(y);
				}
			}
		}

		public void fire(LieroGame game) {
			WormWeapon ww = weapons[currentWeapon];
			LieroExeData.Weapon w = game.exe.weapons[ww.id];

			ww.ammo--;
			ww.delayLeft = w.delay;
			fireCone = w.fireCone;
			if (fireCone > 0) fireConeActive = true;

			int ang = ftoi(aimingAngle) & 127;
			int firingX = game.exe.cosTable(ang) * (w.detectDistance + 5) + x;
			int firingY = game.exe.sinTable(ang) * (w.detectDistance + 5) + y - itof(1);

			if (w.leaveShells > 0 && game.rand.nextInt(w.leaveShells) == 0) {
				leaveShellTimer = w.leaveShellDelay;
			}

			if (w.launchSound >= 0) {
				if (w.loopSound) {
					if (!game.audio.isPlaying(w.launchSound)) {
						game.audio.play(w.launchSound, w.launchSound, -1);
					}
				} else {
					game.audio.play(w.launchSound, w.launchSound, 0);
				}
			}

			if (w.affectByWorm) {
				int speed = Math.max(100, w.speed);
				int firingVelX = velX * 100 / speed;
				int firingVelY = velY * 100 / speed;
				for (int i = 0; i < w.parts; i++) {
					game.fireWeapon(w, ang, firingVelX, firingVelY, speed, firingX, firingY, this);
				}
			} else {
				for (int i = 0; i < w.parts; i++) {
					game.fireWeapon(w, ang, 0, 0, w.speed, firingX, firingY, this);
				}
			}

			int recoil = w.recoil;
			velX -= (game.exe.cosTable(ang) * recoil) / 100;
			velY -= (game.exe.sinTable(ang) * recoil) / 100;
		}

		public void processSight(LieroGame game) {
			WormWeapon ww = weapons[currentWeapon];
			LieroExeData.Weapon w = game.exe.weapons[ww.id];
			if (ww.available && (w.laserSight || ww.id == game.exe.laserWeapon - 1)) {
				int ang = ftoi(aimingAngle) & 127;
				int dirX = game.exe.cosTable(ang);
				int dirY = game.exe.sinTable(ang);
				int tempX = x + dirX * 6;
				int tempY = y + dirY * 6 - itof(1);
				int steps = 0;
				do {
					tempX += dirX;
					tempY += dirY;
					makeSightGreen = game.checkForWormHit(ftoi(tempX), ftoi(tempY), 0, this);
					tempX = game.wrapFixedX(tempX);
				} while (tempY >= 0
						&& tempY < itof(game.level.height)
						&& game.exe.isBackground(game.level.pixel(ftoi(tempX), ftoi(tempY)))
						&& !makeSightGreen
						&& ++steps < 600);
				hotspotX = ftoi(tempX);
				hotspotY = ftoi(tempY);
			} else {
				makeSightGreen = false;
			}
		}

		public void processSteerables(LieroGame game) {
			WormWeapon ww = weapons[currentWeapon];
			if (game.exe.weapons[ww.id].shotType == LieroExeData.ST_STEERABLE) {
				for (WObject obj : game.wobjects) {
					if (obj.used && obj.id == ww.id && obj.owner == this) {
						if (testCtrl(game, LieroSettings.CTRL_LEFT)) obj.curFrame -= (game.cycles & 1) + 1;
						if (testCtrl(game, LieroSettings.CTRL_RIGHT)) obj.curFrame += (game.cycles & 1) + 1;
						obj.curFrame &= 127;
						movable = false;
					}
				}
			}
		}
	}

	public static final class WObject {
		public boolean used;
		public int id;
		public int x, y, velX, velY;
		public int curFrame;
		public int timeLeft;
		public Worm owner;

		public void blowUpObject(LieroGame game, Worm killer) {
			LieroExeData.Weapon w = game.exe.weapons[id];
			int bx = this.x;
			int by = this.y;
			int bvx = this.velX;
			int bvy = this.velY;
			this.used = false;

			if (w.createOnExp >= 0) {
				game.createSObject(w.createOnExp, ftoi(bx), ftoi(by), killer);
			}
			if (w.exploSound >= 0) {
				game.audio.play(w.exploSound, w.exploSound, 0);
			}
			if (w.splinterAmount > 0 && w.splinterType >= 0) {
				if (w.splinterScatter == 0) {
					for (int i = 0; i < w.splinterAmount; i++) {
						game.createNObject2(w.splinterType, game.rand.nextInt(128), 0, 0, bx, by,
								w.splinterColour - game.rand.nextInt(2), killer);
					}
				} else {
					for (int i = 0; i < w.splinterAmount; i++) {
						game.createNObject1(w.splinterType, bvx, bvy, bx, by,
								w.splinterColour - game.rand.nextInt(2), killer);
					}
				}
			}
			if (w.dirtEffect >= 0) {
				int ix = ftoi(bx);
				int iy = ftoi(by);
				game.level.drawDirtEffect(w.dirtEffect, ix - 7, iy - 7, game.exe, game.sprites, game.rand);
				game.level.correctShadow(ix - 10, iy - 10, ix + 11, iy + 11, game.exe, game.settings.shadow);
			}
		}

		public void process(LieroGame game) {
			int iter = 0;
			boolean doExplode = false;
			LieroExeData.Weapon w = game.exe.weapons[id];

			do {
				iter++;
				x += velX;
				y += velY;

				if (w.shotType == LieroExeData.ST_STEERABLE) {
					int dirX = game.exe.cosTable(curFrame);
					int dirY = game.exe.sinTable(curFrame);
					int newVelX = dirX * w.speed / 100;
					int newVelY = dirY * w.speed / 100;
					if (owner != null && owner.visible && owner.testCtrl(game, LieroSettings.CTRL_UP)) {
						newVelX += w.addSpeed * dirX / 100;
						newVelY += w.addSpeed * dirY / 100;
					}
					velX = ((velX * 8) + newVelX) / 9;
					velY = ((velY * 8) + newVelY) / 9;
				} else if (w.shotType == LieroExeData.ST_DTYPE2) {
					int dirX = game.exe.cosTable(curFrame);
					int dirY = game.exe.sinTable(curFrame);
					velX += dirX * w.addSpeed / 100;
					velY += dirY * w.addSpeed / 100;
					if (w.distribution > 0) {
						velX += game.rand.nextInt(w.distribution * 2) - w.distribution;
						velY += game.rand.nextInt(w.distribution * 2) - w.distribution;
					}
				}

				if (w.bounce > 0) {
					int ix = ftoi(x);
					int iy = ftoi(y);
					int inewX = ftoi(x + velX);
					int inewY = ftoi(y + velY);
					if (!game.insideY(iy) || game.exe.isDirtRock(game.level.pixel(inewX, iy))) {
						if (w.bounce != 100) {
							velX = -velX * w.bounce / 100;
							velY = (velY * 4) / 5;
						} else {
							velX = -velX;
						}
					}
					if (!game.insideY(inewY) || game.exe.isDirtRock(game.level.pixel(ix, inewY))) {
						if (w.bounce != 100) {
							velY = -velY * w.bounce / 100;
							velX = (velX * 4) / 5;
						} else {
							velY = -velY;
						}
					}
				}

				if (w.multSpeed != 100) {
					velX = velX * w.multSpeed / 100;
					velY = velY * w.multSpeed / 100;
				}

				if (w.objTrailType >= 0 && w.objTrailDelay > 0 && (game.cycles % w.objTrailDelay) == 0) {
					game.createSObject(w.objTrailType, ftoi(x), ftoi(y), owner);
				}

				if (w.partTrailObj >= 0 && w.partTrailDelay > 0 && (game.cycles % w.partTrailDelay) == 0) {
					if (w.partTrailType == 1) {
						game.createNObject1(w.partTrailObj, velX / Math.max(1, game.exe.splinterLarpaVelDiv),
								velY / Math.max(1, game.exe.splinterLarpaVelDiv), x, y, 0, owner);
					} else {
						game.createNObject2(w.partTrailObj, game.rand.nextInt(128),
								velX / Math.max(1, game.exe.splinterCracklerVelDiv),
								velY / Math.max(1, game.exe.splinterCracklerVelDiv), x, y, 0, owner);
					}
				}

				if (w.collideWithObjects) {
					for (WObject o : game.wobjects) {
						if (!o.used) continue;
						if (o.id != id || o.owner != owner) {
							if (Math.abs(game.wrappedDeltaFixedX(o.x, x)) <= itof(2) && y >= o.y - itof(2) && y <= o.y + itof(2)) {
								o.velX += velX * w.blowAway / 100;
								o.velY += velY * w.blowAway / 100;
							}
						}
					}
					for (NObject o : game.nobjects) {
						if (!o.used) continue;
						if (o.id != id || o.owner != owner) {
							if (Math.abs(game.wrappedDeltaFixedX(o.x, x)) <= itof(2) && y >= o.y - itof(2) && y <= o.y + itof(2)) {
								o.velX += velX * w.blowAway / 100;
								o.velY += velY * w.blowAway / 100;
							}
						}
					}
				}

				int inewX = ftoi(x + velX);
				int inewY = ftoi(y + velY);
				if (inewY < 0) y = 0;
				if (inewY >= game.level.height) y = itof(game.level.height - 1);

				if (!game.insideY(inewY) || game.exe.isDirtRock(game.level.pixel(inewX, inewY))) {
					if (w.bounce == 0) {
						if (w.explGround) {
							doExplode = true;
						} else {
							velX = 0;
							velY = 0;
						}
					}
				} else {
					velY += w.gravity;
					if (w.numFrames > 0 && (game.cycles & 7) == 0) {
						if (!w.loopAnim) {
							if (++curFrame > w.numFrames) curFrame = 0;
						} else {
							if (velX < 0) {
								if (--curFrame < 0) curFrame = w.numFrames;
							} else if (velX > 0) {
								if (++curFrame > w.numFrames) curFrame = 0;
							}
						}
					}
				}

				if (w.timeToExplo > 0 && --timeLeft < 0) {
					doExplode = true;
				}

				for (Worm worm : game.worms) {
					if ((w.hitDamage > 0 || w.blowAway > 0 || w.bloodOnHit > 0 || w.wormCollide)
							&& game.checkForSpecWormHit(ftoi(x), ftoi(y), w.detectDistance, worm)) {
						worm.velX += (velX * w.blowAway) / 100;
						worm.velY += (velY * w.blowAway) / 100;
						worm.health -= w.hitDamage;
						if (worm.health <= 0) {
							worm.lastKilledBy = owner;
						}
						int bloodAmount = w.bloodOnHit * game.settings.blood / 100;
						for (int bi = 0; bi < bloodAmount; bi++) {
							game.createNObject2(6, game.rand.nextInt(128), velX / 3, velY / 3, x, y, 0, worm);
						}
						if (w.hitDamage > 0 && worm.health > 0 && game.rand.nextInt(3) == 0) {
							if (!game.audio.isPlaying(worm.wormSoundId)) {
								game.audio.play(game.rand.nextInt(3) + 18, worm.wormSoundId, 0);
							}
						}
						if (w.wormCollide) {
							if (w.wormExplode) {
								doExplode = true;
							} else {
								used = false;
							}
						}
					}
				}

				if (doExplode) {
					blowUpObject(game, owner);
				}
			} while (w.shotType == LieroExeData.ST_LASER && used && (iter < 8 || w.id == 28));
		}
	}

	public static final class NObject {
		public boolean used;
		public int id;
		public int x, y, velX, velY;
		public int curFrame;
		public int timeLeft;
		public Worm owner;

		public void process(LieroGame game) {
			boolean bounced = false;
			boolean doExplode = false;
			x += velX;
			y += velY;

			int inewX = ftoi(x + velX);
			int inewY = ftoi(y + velY);
			int ix = ftoi(x);
			int iy = ftoi(y);
			if (id >= 20 && id <= 21) inewY += 2;

			LieroExeData.NObjectType t = game.exe.nObjects[id];
			if (t.bounce > 0) {
				if (!game.insideY(iy) || game.exe.isDirtRock(game.level.pixel(inewX, iy))) {
					velX = -velX * t.bounce / 100;
					velY = (velY * 4) / 5;
					bounced = true;
				}
				if (!game.insideY(inewY) || game.exe.isDirtRock(game.level.pixel(ix, inewY))) {
					velY = -velY * t.bounce / 100;
					velX = (velX * 4) / 5;
					bounced = true;
				}
			}

			if (t.bloodTrail && t.bloodTrailDelay > 0 && (game.cycles % t.bloodTrailDelay) == 0) {
				game.createBObject(x, y, velX / 4, velY / 4);
			}

			inewX = ftoi(x + velX);
			inewY = ftoi(y + velY);
			if (id >= 20 && id <= 21) inewY += 2;

			if (inewY < 0) y = 0;
			if (inewY >= game.level.height) y = itof(game.level.height - 1);

			if (!game.insideY(inewY) || game.exe.isDirtRock(game.level.pixel(inewX, inewY))) {
				velX = 0;
				velY = 0;
				if (t.explGround) {
					if (t.startFrame > 0 && t.drawOnMap) {
						game.level.blitImageOnMap(game.sprites.small[t.startFrame + curFrame], ix - 3, iy - 3, 7, 7, game.exe);
						game.level.correctShadow(ix - 8, iy - 8, ix + 9, iy + 9, game.exe, game.settings.shadow);
					}
					doExplode = true;
				}
			} else {
				if (!bounced && t.leaveObjDelay != 0 && t.leaveObj >= 0 && (game.cycles % t.leaveObjDelay) == 0) {
					game.createSObject(t.leaveObj, ftoi(x), ftoi(y), owner);
				}
				velY += t.gravity;
			}

			if (t.numFrames > 0 && (game.cycles & 7) == 0) {
				if (velX > 0) {
					if (++curFrame > t.numFrames) curFrame = 0;
				} else if (velX < 0) {
					if (--curFrame < 0) curFrame = t.numFrames;
				}
			}

			if (t.timeToExplo > 0 && --timeLeft <= 0) {
				doExplode = true;
			}

			if (!doExplode && (t.hitDamage > 0 || (id >= 20 && id <= 21))) {
				for (Worm w : game.worms) {
					if (game.checkForSpecWormHit(ftoi(x), ftoi(y), t.detectDistance, w)) {
						w.velX += t.blowAway * velX / 100;
						w.velY += t.blowAway * velY / 100;
						w.health -= t.hitDamage;

						// CTF flag pickup (id 20 = P1's flag, id 21 = P2's flag)
						if (id == 20 && w.index == 1 && !w.flag) {
							if (game.settings.gameMode == LieroSettings.GM_SIMPLE_CTF
									|| (game.settings.gameMode == LieroSettings.GM_CTF && game.lastKilled == game.worms.get(0))) {
								used = false;
								w.flag = true;
								game.audio.play(24, 24, 0);
								return;
							}
						} else if (id == 21 && w.index == 0 && !w.flag) {
							if (game.settings.gameMode == LieroSettings.GM_SIMPLE_CTF
									|| (game.settings.gameMode == LieroSettings.GM_CTF && game.lastKilled == game.worms.get(1))) {
								used = false;
								w.flag = true;
								game.audio.play(24, 24, 0);
								return;
							}
						}

						if (w.health <= 0) w.lastKilledBy = owner;
						if (t.hitDamage > 0 && w.health > 0 && game.rand.nextInt(3) == 0 && !game.audio.isPlaying(w.wormSoundId)) {
							game.audio.play(18 + game.rand.nextInt(3), w.wormSoundId, 0);
						}
						int blood = t.bloodOnHit * game.settings.blood / 100;
						for (int bi = 0; bi < blood; bi++) {
							game.createNObject2(6, game.rand.nextInt(128), velX / 3, velY / 3, x, y, 0, owner);
						}
						if (t.wormExplode) doExplode = true;
						if (t.wormDestroy && !doExplode) {
							used = false;
							return;
						}
					}
				}
			}

			if (doExplode) {
				if (t.createOnExp >= 0) {
					game.createSObject(t.createOnExp, ftoi(x), ftoi(y), owner);
				}
				if (t.dirtEffect >= 0) {
					int fx = ftoi(x);
					int fy = ftoi(y);
					game.level.drawDirtEffect(t.dirtEffect, fx - 7, fy - 7, game.exe, game.sprites, game.rand);
					game.level.correctShadow(fx - 10, fy - 10, fx + 11, fy + 11, game.exe, game.settings.shadow);
				}
				if (t.splinterAmount > 0 && t.splinterType >= 0) {
					for (int i = 0; i < t.splinterAmount; i++) {
						game.createNObject2(t.splinterType, game.rand.nextInt(128), 0, 0, x, y,
								t.splinterColour - game.rand.nextInt(2), owner);
					}
				}
				used = false;
			}
		}
	}

	public static final class SObject {
		public boolean used;
		public int id;
		public int x, y;
		public int curFrame;
		public int animDelay;

		public void process(LieroGame game) {
			LieroExeData.SObjectType t = game.exe.sObjects[id];
			if (--animDelay <= 0) {
				animDelay = t.animDelay;
				curFrame++;
				if (curFrame > t.numFrames) {
					used = false;
				}
			}
		}
	}

	public static final class BObject {
		public boolean used;
		public int x, y, velX, velY;
		public int colour;

		public void process(LieroGame game) {
			x = game.wrapFixedX(x + velX);
			y += velY;
			int ix = ftoi(x);
			int iy = ftoi(y);
			if (!game.insideY(iy)) {
				used = false;
				return;
			}
			int c = game.level.pixel(ix, iy);
			if (game.exe.isBackground(c)) {
				velY += game.exe.bObjGravity;
			}
			if ((c >= 1 && c <= 2) || (c >= 77 && c <= 79)) {
				game.level.setPixel(ix, iy, 77 + game.rand.nextInt(3));
				used = false;
			} else if (game.exe.isDirt(c)) {
				game.level.setPixel(ix, iy, 82 + game.rand.nextInt(3));
				used = false;
			} else if (game.exe.isRock(c)) {
				game.level.setPixel(ix, iy, 85 + game.rand.nextInt(3));
				used = false;
			}
		}
	}

	public static final class Bonus {
		public boolean used;
		public int x, y, velY;
		public int frame; // 0 = weapon, 1 = health
		public int timer;
		public int weapon;

		public void process(LieroGame game) {
			y += velY;
			int ix = ftoi(x);
			int iy = ftoi(y);
			if (game.level.inside(ix, iy + 1) && game.exe.isBackground(game.level.pixel(ix, iy + 1))) {
				velY += game.exe.bonusGravity;
			}
			int inewY = ftoi(y + velY);
			if (inewY < 0 || inewY >= game.level.height - 1 || game.exe.isDirtRock(game.level.pixel(ix, inewY))) {
				velY = -(velY * game.exe.bonusBounceMul) / Math.max(1, game.exe.bonusBounceDiv);
				if (Math.abs(velY) < 100) velY = 0;
			}
			if (--timer <= 0) {
				game.createSObject(game.exe.bonusSObjects[frame], ix, iy, null);
				used = false;
			}
		}
	}

	public static final class Viewport {
		public int rectX1, rectY1;
		public final int rectW;
		public int rectH;
		public int inGameX;
		public final int maxX, maxY;
		public final Worm worm;
		public int x, y;
		public int shake;
		public int bannerY = -8;

		public Viewport(int x1, int y1, int w, int h, int inGameX, Worm worm, int levelW, int levelH) {
			this.rectX1 = x1;
			this.rectY1 = y1;
			this.rectW = w;
			this.rectH = h;
			this.inGameX = inGameX;
			this.worm = worm;
			this.maxX = Math.max(0, levelW - w);
			this.maxY = Math.max(0, levelH - h);
		}

		/** Screen x of a level x coordinate in this viewport, using the shortest wrapped horizontal offset. */
		int screenX(LieroGame game, int levelX, int bias) {
			return rectX1 + game.wrappedDeltaX(game.level.wrapX(x), levelX) + bias;
		}

		public void setCenter(int cx, int cy) {
			// Horizontally looping map: the camera wraps instead of clamping at the left/right edges.
			x = game0Wrap(cx - (rectW >> 1));
			y = cy - (rectH >> 1);
		}

		static int game0Wrap(int v) {
			return ((v % LieroLevel.WIDTH) + LieroLevel.WIDTH) % LieroLevel.WIDTH;
		}

		public void scrollTo(int destX, int destY, int iter) {
			int targetX = game0Wrap(destX - (rectW >> 1));
			for (int c = 0; c < iter; c++) {
				// Step along the shortest wrapped horizontal path toward the target.
				int dx = targetX - x;
				dx = game0Wrap(dx);
				if (dx >= LieroLevel.WIDTH / 2) dx -= LieroLevel.WIDTH;
				if (dx > 0) x = game0Wrap(x + 1);
				else if (dx < 0) x = game0Wrap(x - 1);
				if (y < destY - (rectH >> 1)) y++;
				else if (y > destY - (rectH >> 1)) y--;
			}
		}

		public void process(LieroGame game) {
			if (worm.killedTimer <= 0) {
				if (worm.visible) {
					int sumX = 0;
					int sumY = 0;
					int objectsFound = 0;
					WormWeapon ww = worm.weapons[worm.currentWeapon];
					if (game.exe.weapons[ww.id].shotType == LieroExeData.ST_STEERABLE) {
						for (WObject o : game.wobjects) {
							if (o.used && o.id == ww.id && o.owner == worm) {
								objectsFound++;
								sumX += ftoi(o.x);
								sumY += ftoi(o.y);
							}
						}
					}
					if (objectsFound > 0) {
						setCenter(sumX / objectsFound, sumY / objectsFound);
					} else {
						setCenter(ftoi(worm.x), ftoi(worm.y));
					}
				} else {
					scrollTo(ftoi(worm.x), ftoi(worm.y), 4);
				}
			} else if (worm.health < 0) {
				setCenter(ftoi(worm.x), ftoi(worm.y));
			}

			int realShake = ftoi(shake);
			if (realShake > 0) {
				x += game.rand.nextInt(realShake * 2) - realShake;
				y += game.rand.nextInt(realShake * 2) - realShake;
			}
			x = game0Wrap(x);
			if (y < 0) y = 0;
			if (y > maxY) y = maxY;

			if (worm.health <= 0 && (game.cycles & 1) == 0) {
				if (worm.killedTimer > 16) {
					if (bannerY < 2) bannerY++;
				} else {
					if (bannerY > -8) bannerY--;
				}
			}
		}

		public void draw(LieroGame game, LieroVga vga) {
			draw(game, vga, true);
		}

		/**
		 * Draws this viewport. In game ({@code overlayHud}) the world fills the full cell height and the
		 * health/ammo/kills/lives readout is a compact overlay on top of the playfield; the menu / weapon
		 * select backdrop passes {@code false} to keep the classic 158px view with the bottom HUD bar.
		 */
		public void draw(LieroGame game, LieroVga vga, boolean overlayHud) {
			if (!overlayHud) {
				drawClassicHud(game, vga);
			}

			// Viewport clipped world rendering
			vga.setClip(rectX1, rectY1, rectW, rectH);
			int offsY = rectY1 - y;

			// Terrain blit, wrapping the source x across the left/right seam (possibly in two pieces).
			int lw = game.level.width;
			int vx = game.level.wrapX(x);
			for (int row = 0; row < rectH; row++) {
				int sy = y + row;
				if (sy < 0 || sy >= game.level.height) continue;
				int srcPos = sy * lw + vx;
				int dstPos = (rectY1 + row) * vga.width + rectX1;
				int first = Math.min(rectW, lw - vx);
				vga.blitIndexed(game.level.data, srcPos, dstPos, first);
				if (first < rectW) {
					vga.blitIndexed(game.level.data, sy * lw, dstPos + first, rectW - first);
				}
			}

			// Respawn cursor if dead and scrolling
			if (!worm.visible && worm.killedTimer < 0) {
				int rx = screenX(game, ftoi(worm.x), 0);
				int ry = ftoi(worm.y) + offsY;
				vga.drawLine(rx - 3, ry, rx + 3, ry, 50);
				vga.drawLine(rx, ry - 3, rx, ry + 3, 50);
			}

			// Banners (You're 'IT' now!, Killed X, X committed suicide). Positioned relative to this
			// viewport's top (the compact HUD overlay strip sits at the bottom, so the top is free).
			int bannerOffsY = rectY1;
			if (bannerY > -8 && worm.health <= 0 && game.settings.gameMode == LieroSettings.GM_GAME_OF_TAG && game.gotChanged) {
				vga.drawText(game.exe, game.exe.strYoureIt, rectX1 + 3, bannerOffsY + bannerY + 1, 0);
				vga.drawText(game.exe, game.exe.strYoureIt, rectX1 + 2, bannerOffsY + bannerY, 50);
			}
			for (Viewport v : game.viewports) {
				if (v != this && v.worm.health <= 0 && v.bannerY > -8) {
					String msg = (v.worm.lastKilledBy == worm)
							? (game.exe.strKilled + v.worm.settings.name)
							: (v.worm.settings.name + game.exe.strCommittedSuicide);
					vga.drawText(game.exe, msg, rectX1 + 3, bannerOffsY + v.bannerY + 1, 0);
					vga.drawText(game.exe, msg, rectX1 + 2, bannerOffsY + v.bannerY, 50);
				}
			}

			// Bonuses
			for (Bonus b : game.bonuses) {
				if (!b.used) continue;
				if (b.timer > game.exe.bonusFlickerTime || (game.cycles & 3) == 0) {
					int f = game.exe.bonusFrames[b.frame];
					int bx = screenX(game, ftoi(b.x), 0);
					int by = ftoi(b.y) + offsY;
					vga.blitImage(game.sprites.small[f], bx - 3, by - 3, 7, 7);
					if (game.settings.shadow) {
						vga.blitShadowImage(game.sprites.small[f], bx - 5, by - 1, 7, 7, game.exe);
					}
					if (game.settings.namesOnBonuses && b.frame == 0) {
						String name = game.exe.weapons[b.weapon].name;
						vga.drawTextSmall(game.sprites, name, bx - (name.length() * 4) / 2, by - 10);
					}
				}
			}

			// SObjects (explosions / flashes)
			for (SObject s : game.sobjects) {
				if (!s.used) continue;
				LieroExeData.SObjectType t = game.exe.sObjects[s.id];
				int frame = Math.min(game.sprites.large.length - 1, s.curFrame + t.startFrame);
				int sx0 = screenX(game, s.x, 0);
				vga.blitImage(game.sprites.large[frame], sx0, s.y + offsY, 16, 16);
				if (game.settings.shadow && t.shadow) {
					vga.blitShadowImage(game.sprites.large[frame], sx0 - 3, s.y + offsY + 3, 16, 16, game.exe);
				}
			}

			// WObjects (projectiles)
			for (WObject o : game.wobjects) {
				if (!o.used) continue;
				LieroExeData.Weapon w = game.exe.weapons[o.id];
				if (w.startFrame > -1) {
					int cf = o.curFrame;
					if (w.shotType == LieroExeData.ST_STEERABLE) {
						cf = (cf + 4) >> 3;
						if (cf < 0) cf = 15;
						else if (cf > 15) cf -= 16;
					} else if (w.shotType == LieroExeData.ST_DTYPE2) {
						if (cf > 64) cf--;
						cf = (cf - 12) >> 3;
						if (cf < 0) cf = 0;
						else if (cf > 12) cf = 12;
					}
					int frameIdx = Math.max(0, Math.min(game.sprites.small.length - 1, w.startFrame + cf));
					int px = screenX(game, ftoi(o.x), -3);
					int py = ftoi(o.y) - 3 + offsY;
					if (game.settings.shadow && w.shadow) {
						vga.blitShadowImage(game.sprites.small[frameIdx], px - 3, py + 3, 7, 7, game.exe);
					}
					vga.blitImage(game.sprites.small[frameIdx], px, py, 7, 7);
				} else if (o.curFrame > 0) {
					int px = screenX(game, ftoi(o.x), 0);
					int py = ftoi(o.y) + offsY;
					vga.putPixel(px, py, o.curFrame);
					if (game.settings.shadow) {
						int sx = px - 3;
						int sy = py + 3;
						if (vga.isInsideClip(sx, sy)) {
							int pix = vga.getPixel(sx, sy);
							if (game.exe.isSeeShadow(pix)) vga.putPixel(sx, sy, pix + 4);
						}
					}
				}
			}

			// NObjects (gibs, shells, dirt, flags)
			for (NObject o : game.nobjects) {
				if (!o.used) continue;
				LieroExeData.NObjectType t = game.exe.nObjects[o.id];
				if (t.startFrame > 0) {
					int px = screenX(game, ftoi(o.x), -3);
					int py = ftoi(o.y) - 3 + offsY;
					if (o.id >= 20 && o.id <= 21) {
						py -= 2;
						px += 3;
					}
					int frameIdx = Math.max(0, Math.min(game.sprites.small.length - 1, t.startFrame + o.curFrame));
					if (game.settings.shadow) {
						vga.blitShadowImage(game.sprites.small[frameIdx], px - 3, py + 3, 7, 7, game.exe);
					}
					vga.blitImage(game.sprites.small[frameIdx], px, py, 7, 7);
				} else if (o.curFrame > 1) {
					int px = screenX(game, ftoi(o.x), 0);
					int py = ftoi(o.y) + offsY;
					vga.putPixel(px, py, o.curFrame);
					if (game.settings.shadow) {
						int sx = px - 3;
						int sy = py + 3;
						if (vga.isInsideClip(sx, sy)) {
							int pix = vga.getPixel(sx, sy);
							if (game.exe.isSeeShadow(pix)) vga.putPixel(sx, sy, pix + 4);
						}
					}
				}
			}

			// Worms (laser sight, ninja rope, fire cone, upright worm sprite + shadow)
			for (Worm w : game.worms) {
				if (!w.visible) continue;
				int tempX = screenX(game, ftoi(w.x), -7);
				int tempY = ftoi(w.y) - y - 5 + rectY1;
				int tempAng = ftoi(w.aimingAngle) - 12;
				if (w.direction != 0) tempAng -= 49;
				tempAng >>= 3;
				if (tempAng < 0) tempAng = 0;
				else if (tempAng > 6) tempAng = 6;
				if (w.direction != 0) tempAng = 6 - tempAng;

				WormWeapon www = w.weapons[w.currentWeapon];
				LieroExeData.Weapon weap = game.exe.weapons[www.id];
				if (www.available) {
					int hsX = screenX(game, w.hotspotX, 0);
					int hsY = w.hotspotY + offsY;
					if (weap.laserSight) {
						vga.drawLaserSight(hsX, hsY, tempX + 7, tempY + 4, game.rand::nextInt);
					}
					if (www.id == game.exe.laserWeapon - 1 && w.testCtrl(game, LieroSettings.CTRL_FIRE)) {
						vga.drawLine(hsX, hsY, tempX + 7, tempY + 4, weap.colourBullets);
					}
				}

				if (w.ninjarope.out) {
					int nrX = screenX(game, ftoi(w.ninjarope.x), 0);
					int nrY = ftoi(w.ninjarope.y) + offsY;
					vga.drawNinjarope(nrX, nrY, tempX + 7, tempY + 4, game.exe);
					vga.blitImage(game.sprites.large[84], nrX - 1, nrY - 1, 16, 16);
					if (game.settings.shadow) {
						vga.drawShadowLine(nrX - 3, nrY + 3, tempX + 4, tempY + 7, game.exe);
						vga.blitShadowImage(game.sprites.large[84], nrX - 4, nrY + 2, 16, 16, game.exe);
					}
				}

				if (weap.fireCone > -1 && w.fireConeActive) {
					int fcX = LieroVga.FIRE_CONE_OFFSET[w.direction][tempAng][0] + tempX;
					int fcY = LieroVga.FIRE_CONE_OFFSET[w.direction][tempAng][1] + tempY;
					vga.blitFireCone(game.sprites.fireCone[w.direction][tempAng], fcX, fcY, 16, 16);
				}

				if (w.animate) {
					w.currentFrame = tempAng + LieroSettings.WORM_ANIM_TAB[(game.cycles & 31) >> 3];
				} else {
					w.currentFrame = tempAng + LieroSettings.WORM_ANIM_TAB[0];
				}

				byte[] wormSpr = game.sprites.worm[Math.max(0, Math.min(game.sprites.worm.length - 1, w.index))][w.direction][w.currentFrame];
				vga.blitWormSprite(wormSpr, tempX, tempY, 16, 16, w.index);
				if (game.settings.shadow) {
					vga.blitShadowImage(wormSpr, tempX - 3, tempY + 3, 16, 16, game.exe);
				}
			}

			// Own worm crosshair & weapon-change label
			if (worm.visible) {
				int ang = ftoi(worm.aimingAngle) & 127;
				int cx = screenX(game, ftoi(worm.x), -1 + ftoi(game.exe.cosTable(ang) * 16));
				int cy = ftoi(worm.y) - y - 2 + ftoi(game.exe.sinTable(ang) * 16) + rectY1;
				vga.blitImage(game.sprites.small[worm.makeSightGreen ? 44 : 43], cx, cy, 7, 7);

				if (worm.testCtrl(game, LieroSettings.CTRL_CHANGE)) {
					String name = game.exe.weapons[worm.weapons[worm.currentWeapon].id].name;
					vga.drawTextSmall(game.sprites, name, screenX(game, ftoi(worm.x), -(name.length() * 4) / 2 + 1), ftoi(worm.y) + offsY - 10);
				}
			}

			// BObjects (blood particles)
			for (BObject b : game.bobjects) {
				if (!b.used) continue;
				int px = screenX(game, ftoi(b.x), 0);
				int py = ftoi(b.y) + offsY;
				vga.putPixel(px, py, b.colour);
				if (game.settings.shadow) {
					int sx = px - 3;
					int sy = py + 3;
					if (vga.isInsideClip(sx, sy)) {
						int pix = vga.getPixel(sx, sy);
						if (game.exe.isSeeShadow(pix)) vga.putPixel(sx, sy, pix + 4);
					}
				}
			}

			// Localized explosion flashes light the world around each blast (clipped to this viewport).
			if (overlayHud) {
				game.drawLocalFlashes(vga, this);
			}

			vga.resetClip();

			if (overlayHud) {
				drawOverlayHud(game, vga);
			}
		}

		/** Classic Liero HUD in the 42px black bar under a 158px viewport (menu / weapon select backdrop). */
		private void drawClassicHud(LieroGame game, LieroVga vga) {
			// 1. Health bar
			if (worm.visible) {
				int lifebarW = Math.max(0, Math.min(100, worm.health * 100 / Math.max(1, worm.settings.health)));
				if (lifebarW > 0) {
					vga.drawBar(inGameX, rectY1 + 161, lifebarW, 4, lifebarW / 10 + 234);
				}
			} else {
				int lifebarW = 100 - (worm.killedTimer * 25) / 37;
				if (lifebarW > 0) {
					if (lifebarW > 100) lifebarW = 100;
					vga.drawBar(inGameX, rectY1 + 161, lifebarW, 4, lifebarW / 10 + 234);
				}
			}

			// 2. Ammo / reload bar
			WormWeapon ww = worm.weapons[worm.currentWeapon];
			LieroExeData.Weapon cw = game.exe.weapons[ww.id];
			if (ww.available) {
				if (ww.ammo > 0) {
					int ammoW = Math.max(1, Math.min(100, ww.ammo * 100 / Math.max(1, cw.ammo)));
					vga.drawBar(inGameX, rectY1 + 166, ammoW, 4, ammoW / 10 + 245);
				}
			} else {
				int compLoad = game.computedLoadingTime(cw.loadingTime);
				int ammoW = 100 - ww.loadingLeft * 100 / Math.max(1, compLoad);
				if (ammoW > 0) {
					vga.drawBar(inGameX, rectY1 + 166, Math.min(100, ammoW), 4, Math.min(100, ammoW) / 10 + 245);
				}
				if ((game.cycles % 20) > 10 && worm.visible) {
					vga.drawText(game.exe, "Reloading...", inGameX, rectY1 + 164, 50);
				}
			}

			// 3. Kills / Lives / GOT Timer / CTF Flags
			vga.drawText(game.exe, "Kills: " + worm.kills, inGameX, rectY1 + 171, 10);
			switch (game.settings.gameMode) {
				case LieroSettings.GM_KILL_EM_ALL ->
					vga.drawText(game.exe, "Lives: " + Math.max(0, worm.lives), inGameX, rectY1 + 178, 6);
				case LieroSettings.GM_GAME_OF_TAG -> {
					int[] stateCols = {6, 10, 79, 4};
					int state = 0;
					for (Worm other : game.worms) {
						if (other != worm && other.timer >= worm.timer) state = 1;
					}
					int col = (game.lastKilled == worm) ? stateCols[state] : stateCols[state + 2];
					vga.drawText(game.exe, timeToString(worm.timer), game.isClassicSplit() ? 106 + 84 * worm.index : rectX1 + 106, rectY1 + 161, col);
				}
				case LieroSettings.GM_CTF, LieroSettings.GM_SIMPLE_CTF ->
					vga.drawText(game.exe, "Flags: " + worm.flags, inGameX, rectY1 + 178, 10);
				default -> {}
			}
		}

		/**
		 * Compact HUD overlay in the bottom-left corner of the viewport: a ~14px tall dark strip holding the
		 * health bar, the ammo / reload bar and a short "K:n L:n" readout, plus the weapon name at the
		 * bottom-right, just above the strip, while the worm holds CHANGE. Drawn after the world so it sits
		 * on the playfield.
		 */
		private void drawOverlayHud(LieroGame game, LieroVga vga) {
			final int barW = 52;
			final int stripW = 104;
			final int stripH = 14;
			int ox = rectX1 + 2;
			// Bottom-left, 2px in from the viewport's bottom edge.
			int oy = rectY1 + rectH - stripH - 2;
			vga.setClip(rectX1, rectY1, rectW, rectH);
			try {
				// Dark backdrop: black on a checkerboard of pixels keeps a hint of the terrain underneath.
				for (int py = oy; py < oy + stripH; py++) {
					for (int px = ox; px < ox + stripW; px++) {
						if (((px + py) & 1) == 0 || px == ox || py == oy || px == ox + stripW - 1 || py == oy + stripH - 1) {
							vga.putPixel(px, py, 0);
						}
					}
				}

				// Health bar (red -> green as it fills)
				int lifebarW = 0;
				if (worm.visible) {
					lifebarW = Math.max(0, Math.min(100, worm.health * 100 / Math.max(1, worm.settings.health)));
				} else {
					lifebarW = 100 - (worm.killedTimer * 25) / 37;
					if (lifebarW > 100) lifebarW = 100;
					if (lifebarW < 0) lifebarW = 0;
				}
				int hw = lifebarW * barW / 100;
				if (hw > 0) {
					vga.drawBar(ox + 2, oy + 2, hw, 4, lifebarW / 10 + 234);
				}

				// Ammo / reload bar (blue -> yellow as it fills)
				WormWeapon ww = worm.weapons[worm.currentWeapon];
				LieroExeData.Weapon cw = game.exe.weapons[ww.id];
				int ammoW = 0;
				boolean reloading = false;
				if (ww.available) {
					if (ww.ammo > 0) {
						ammoW = Math.max(1, Math.min(100, ww.ammo * 100 / Math.max(1, cw.ammo)));
					}
				} else {
					reloading = true;
					int compLoad = game.computedLoadingTime(cw.loadingTime);
					ammoW = 100 - ww.loadingLeft * 100 / Math.max(1, compLoad);
					ammoW = Math.max(0, Math.min(100, ammoW));
				}
				int aw = ammoW * barW / 100;
				if (aw > 0) {
					vga.drawBar(ox + 2, oy + 8, aw, 4, ammoW / 10 + 245);
				}

				// Kills and lives / flags / tag timer
				int tx = ox + barW + 6;
				vga.drawText(game.exe, "K:" + worm.kills, tx, oy + 3, 10);
				switch (game.settings.gameMode) {
					case LieroSettings.GM_KILL_EM_ALL ->
						vga.drawText(game.exe, "L:" + Math.max(0, worm.lives), tx + 22, oy + 3, 6);
					case LieroSettings.GM_GAME_OF_TAG -> {
						int[] stateCols = {6, 10, 79, 4};
						int state = 0;
						for (Worm other : game.worms) {
							if (other != worm && other.timer >= worm.timer) state = 1;
						}
						int col = (game.lastKilled == worm) ? stateCols[state] : stateCols[state + 2];
						vga.drawText(game.exe, timeToString(worm.timer), tx + 22, oy + 3, col);
					}
					case LieroSettings.GM_CTF, LieroSettings.GM_SIMPLE_CTF ->
						vga.drawText(game.exe, "F:" + worm.flags, tx + 22, oy + 3, 10);
					default -> {}
				}
				if (reloading && (game.cycles % 20) > 10 && worm.visible) {
					vga.drawText(game.exe, "RELOAD", ox + 4, oy + 3, 50);
				}

				// Weapon name at the bottom-right, just above the HUD strip, while changing weapons
				if (worm.visible && worm.testCtrl(game, LieroSettings.CTRL_CHANGE)) {
					String name = cw.name.toUpperCase();
					int nw = name.length() * 4;
					int nx = rectX1 + rectW - nw - 4;
					// Label box spans ny-2 .. ny+5; keep its bottom 2px above the strip.
					int ny = oy - 8;
					vga.fillRect(nx - 2, ny - 2, nw + 3, 8, 0);
					vga.drawTextSmall(game.sprites, name, nx, ny);
				}
			} finally {
				vga.resetClip();
			}
		}
	}

	public final LieroExeData exe;
	public final LieroSprites sprites;
	public final LieroAudio audio;
	public final LieroInput input;
	public final LieroVga vga;
	public final LieroSettings settings;
	public final LieroLevel level = new LieroLevel();
	public final LieroRand rand = new LieroRand();

	public final List<Worm> worms = new ArrayList<>();
	public final List<Viewport> viewports = new ArrayList<>();
	public final List<WObject> wobjects = new ArrayList<>();
	public final List<NObject> nobjects = new ArrayList<>();
	public final List<SObject> sobjects = new ArrayList<>();

	// ---- Localized explosion flashes (world space, drawn per viewport) ---------------------------

	/** Upper bound on simultaneously active local explosion flashes. */
	public static final int MAX_LOCAL_FLASHES = 64;
	/** Smallest / largest local flash radius in world pixels. */
	static final int LOCAL_FLASH_MIN_RADIUS = 40;
	static final int LOCAL_FLASH_MAX_RADIUS = 140;
	/** Warm white explosion light. */
	static final int LOCAL_FLASH_RGB = 0xFFF4DC;

	/** A radial explosion flash anchored at a world position; fades out over its duration. */
	static final class LocalFlash {
		int x, y;
		int intensity, maxIntensity;
		int radius;
		int ticksLeft, duration;
	}

	private final LocalFlash[] localFlashes = new LocalFlash[MAX_LOCAL_FLASHES];
	private int localFlashCount = 0;
	{
		for (int i = 0; i < MAX_LOCAL_FLASHES; i++) localFlashes[i] = new LocalFlash();
	}
	public final List<BObject> bobjects = new ArrayList<>();
	public final List<Bonus> bonuses = new ArrayList<>();

	public int cycles;
	public Worm lastKilled;
	public boolean gotChanged;
	public boolean gameStarted;
	public boolean gameOver;
	public final int[] flagBaseX = new int[LieroSettings.MAX_WORMS];
	public final int[] flagBaseY = new int[LieroSettings.MAX_WORMS];

	private int wobjCursor = 0;
	private int nobjCursor = 0;
	private int sobjCursor = 0;
	private int bobjCursor = 0;
	private int bonusCursor = 0;

	public LieroGame(LieroExeData exe, LieroSprites sprites, LieroAudio audio, LieroInput input, LieroVga vga, LieroSettings settings, long seed) {
		this.exe = exe;
		this.sprites = sprites;
		this.audio = audio;
		this.input = input;
		this.vga = vga;
		this.settings = settings;
		this.rand.seed(seed);

		resizeObjectPools(2);
		for (int i = 0; i < MAX_BONUSES; i++) bonuses.add(new Bonus());

		initWorms();
	}

	/** Largest object-pool multiplier: 64 worms get 32x the classic capacities. */
	public static final int MAX_POOL_SCALE = 32;

	/**
	 * Object-pool multiplier for a worm count: classic capacities for 2 worms, growing proportionally
	 * (worms / 2) up to {@link #MAX_POOL_SCALE}, so large matches do not starve projectiles or effects.
	 */
	public static int objectPoolScale(int wormCount) {
		return Math.min(MAX_POOL_SCALE, Math.max(1, wormCount / 2));
	}

	/** Grows or shrinks the wobject / nobject / sobject / bobject pools to the capacity for {@code wormCount} worms. */
	private void resizeObjectPools(int wormCount) {
		int scale = objectPoolScale(wormCount);
		resizePool(wobjects, MAX_WOBJECTS * scale, WObject::new, o -> o.used);
		resizePool(nobjects, MAX_NOBJECTS * scale, NObject::new, o -> o.used);
		resizePool(sobjects, MAX_SOBJECTS * scale, SObject::new, o -> o.used);
		resizePool(bobjects, MAX_BOBJECTS * scale, BObject::new, o -> o.used);
	}

	/** Resizes a pool; when shrinking, used objects from the removed tail are moved into free kept slots. */
	private static <T> void resizePool(List<T> pool, int target, java.util.function.Supplier<T> factory,
			java.util.function.Predicate<T> used) {
		while (pool.size() < target) pool.add(factory.get());
		if (pool.size() <= target) return;
		int free = 0;
		for (int i = target; i < pool.size(); i++) {
			T o = pool.get(i);
			if (!used.test(o)) continue;
			while (free < target && used.test(pool.get(free))) free++;
			if (free >= target) break;
			pool.set(free, o);
		}
		while (pool.size() > target) pool.remove(pool.size() - 1);
	}

	/** Grid the current worms/viewports were built for. */
	private int builtCols = -1;
	private int builtRows = -1;

	private void initWorms() {
		worms.clear();
		viewports.clear();
		int cols = Math.max(1, Math.min(LieroSettings.MAX_SPLIT, settings.splitCols));
		int rows = Math.max(1, Math.min(LieroSettings.MAX_SPLIT, settings.splitRows));
		int count = settings.wormCount();
		builtCols = cols;
		builtRows = rows;
		resizeObjectPools(count);
		for (int i = 0; i < count; i++) {
			// wormSoundId is a mixer sound tag (not a channel index); 22/23 stay as in classic 2x1.
			Worm w = new Worm(settings.wormSettings[i], i, 22 + i);
			worms.add(w);
			int col = i % cols;
			int row = i / cols;
			int vx = col * 160 + (col == 0 ? 0 : 2);
				// Full-height cell: 1px top border, 198px of playfield, 1px bottom border (2px between rows).
			int vy = row * 200 + 1;
			int hudX = vx + (col == 0 ? 3 : 55);
			Viewport vp = new Viewport(vx, vy, 158, 198, hudX, w, level.width, level.height);
			w.viewport = vp;
			viewports.add(vp);
		}
	}

	/** Rebuilds worms and viewports if the splitscreen grid changed since they were built. */
	public void syncSplitGrid() {
		int cols = Math.max(1, Math.min(LieroSettings.MAX_SPLIT, settings.splitCols));
		int rows = Math.max(1, Math.min(LieroSettings.MAX_SPLIT, settings.splitRows));
		if (cols != builtCols || rows != builtRows || worms.size() != settings.wormCount()) {
			initWorms();
		}
	}

	public boolean isClassicSplit() {
		return builtCols == 2 && builtRows == 1;
	}

	/**
	 * Sizes the framebuffer for the in-game splitscreen: cols*160 wide and rows*200 tall, plus the dedicated
	 * minimap band underneath the grid (320 x (200 + band) for classic 2x1).
	 */
	public void resizeForGame() {
		syncSplitGrid();
		vga.resize(builtCols * 160, builtRows * 200 + minimapBandHeight());
	}

	/** Restores the classic 320x200 framebuffer used by menus and weapon select. */
	public void resizeForMenus() {
		vga.resize(LieroVga.WIDTH, LieroVga.HEIGHT);
	}

	public void applyWormColours() {
		vga.origpal.setWormColours(32, settings.wormSettings[0].rgb);
		vga.origpal.setWormColours(41, settings.wormSettings[1].rgb);
		// Every worm gets its own exact 5-shade 32-bit RGB ramp for the RGB framebuffer.
		int[][] ramps = new int[LieroSettings.MAX_WORMS][];
		for (int i = 0; i < LieroSettings.MAX_WORMS; i++) {
			ramps[i] = settings.wormRampRgb(i);
		}
		vga.setWormRamps(ramps);
		vga.pal.copyFrom(vga.origpal);
		vga.activatePalette();
	}

	public int computedLoadingTime(int rawLoadingTime) {
		int v = (rawLoadingTime * settings.loadingTime) / 100;
		return v <= 0 ? 1 : v;
	}

	public void generateOrLoadLevel(Path assetsDir) {
		boolean loaded = false;
		if (!settings.randomLevel && settings.levelFile != null && !settings.levelFile.isEmpty() && assetsDir != null) {
			Path lev = assetsDir.resolve(settings.levelFile + ".LEV");
			loaded = level.load(lev, vga);
		}
		if (!loaded) {
			level.generateRandom(exe, sprites, rand, vga, settings);
		}
		if (settings.shadow) {
			level.makeShadow(exe);
		}
		applyWormColours();
	}

	public void startNewGame(Path assetsDir) {
		syncSplitGrid();
		clearEntities();
		cycles = 0;
		lastKilled = null;
		gotChanged = false;
		gameOver = false;
		gameStarted = true;
		scoreboardVisible = false;

		if (settings.regenerateLevel || !hasLevelTerrain()) {
			generateOrLoadLevel(assetsDir);
		} else {
			applyWormColours();
		}

		for (Worm w : worms) {
			w.lives = settings.lives;
			w.kills = 0;
			w.timer = 0;
			w.flags = 0;
			w.flag = false;
			w.health = w.settings.health;
			w.visible = false;
			w.ready = true;
			w.killedTimer = 0;
			w.currentWeapon = 0;
			w.ninjarope.out = false;
			w.ninjarope.attached = false;
			for (int i = 0; i < LieroSettings.SELECTABLE_WEAPONS; i++) {
				int wid = w.settings.weapons[i];
				if (wid < 0 || wid >= 40) wid = 0;
				w.weapons[i].id = wid;
				w.weapons[i].ammo = Math.max(1, exe.weapons[wid].ammo);
				w.weapons[i].delayLeft = 0;
				w.weapons[i].loadingLeft = 0;
				w.weapons[i].available = true;
			}
			w.beginRespawn(this);
			w.viewport.setCenter(ftoi(w.x), ftoi(w.y));
			w.viewport.process(this);
			w.doRespawning(this);
			w.viewport.process(this);
		}

		if (settings.gameMode == LieroSettings.GM_GAME_OF_TAG) {
			lastKilled = worms.get(rand.nextInt(worms.size()));
		} else if (settings.gameMode == LieroSettings.GM_CTF || settings.gameMode == LieroSettings.GM_SIMPLE_CTF) {
			spawnFlag(0);
			spawnFlag(1);
		}
	}

	private boolean hasLevelTerrain() {
		for (int i = 0; i < level.data.length; i += 97) {
			if (level.data[i] != 0) return true;
		}
		return false;
	}

	public void spawnFlag(int teamIdx) {
		int fx = teamIdx == 0 ? 60 : (level.width - 60);
		int fy = 40;
		while (fy + 4 < level.height - 10 && exe.isBackground(level.pixel(fx, fy + 4))) {
			fy++;
		}
		if (teamIdx < 0 || teamIdx >= flagBaseX.length) return;
		flagBaseX[teamIdx] = fx;
		flagBaseY[teamIdx] = fy;
		level.drawDirtEffect(0, fx - 7, fy - 7, exe, sprites, rand);
		createNObject1(20 + teamIdx, 0, 0, itof(fx), itof(fy - 4), 0, null);
	}

	public void clearEntities() {
		clearLocalFlashes();
		for (WObject o : wobjects) o.used = false;
		for (NObject o : nobjects) o.used = false;
		for (SObject o : sobjects) o.used = false;
		for (BObject o : bobjects) o.used = false;
		for (Bonus o : bonuses) o.used = false;
	}

	public void processFrame() {
		cycles++;
		// Local explosion flashes from earlier ticks fade; flashes spawned later in this tick stay at full strength.
		decayLocalFlashes();

		// Tab toggles the live scoreboard overlay during active gameplay.
		if (input.testKeyOnce(LieroInput.DOS_TAB) && !gameOver) {
			scoreboardVisible = !scoreboardVisible;
		}

		// Colour cycling animations on active palette
		if ((cycles & 7) == 0) {
			for (int i = 0; i < 4; i++) {
				vga.origpal.rotate(vga.colourAnim[i][0], vga.colourAnim[i][1]);
			}
		}

		// Game of Tag 1-second timer (70 ticks = 1 sec)
		if (settings.gameMode == LieroSettings.GM_GAME_OF_TAG && (cycles % 70) == 0 && lastKilled != null) {
			lastKilled.timer++;
		}

		// Process all simulation entities in exact Liero 1.33 order
		for (WObject o : wobjects) {
			if (o.used) {
				o.process(this);
				o.x = wrapFixedX(o.x);
			}
		}
		for (NObject o : nobjects) {
			if (o.used) {
				o.process(this);
				o.x = wrapFixedX(o.x);
			}
		}
		for (SObject o : sobjects) {
			if (o.used) o.process(this);
		}
		for (BObject o : bobjects) {
			if (o.used) o.process(this);
		}
		for (Bonus b : bonuses) {
			if (b.used) b.process(this);
		}
		for (Worm w : worms) {
			w.ninjarope.process(this, w);
			w.process(this);
			// Horizontally looping map: worms wrap across the left/right seam instead of hitting a wall.
			w.x = wrapFixedX(w.x);
			w.ninjarope.x = wrapFixedX(w.ninjarope.x);
		}
		for (Viewport v : viewports) {
			v.process(this);
			if (v.shake > 0) {
				v.shake = Math.max(0, v.shake - 4000);
			}
		}

		// Bonus crate drops
		if (settings.maxBonuses > 0 && rand.nextInt(Math.max(1, exe.bonusDropChance)) == 0) {
			createBonus();
		}

		// Explosion flashes are local (world space, per viewport); the global palette is never lit up by them.
		vga.screenFlash = 0;
		vga.pal.copyFrom(vga.origpal);
		vga.activatePalette();

		if (isGameOver()) {
			gameOver = true;
		}
	}

	public void renderInGame() {
		resizeForGame();
		vga.clear();
		// Thin black dividers between split-screen cells (the screen is cleared to black, so these
		// only matter if something drew there); each cell's viewport spans the full 198px cell height.
		for (int col = 1; col < builtCols; col++) {
			vga.fillRect(col * 160 - 2, 0, 4, builtRows * 200, 0);
		}
		for (int row = 1; row < builtRows; row++) {
			vga.fillRect(0, row * 200 - 1, vga.width, 2, 0);
		}

		for (Viewport v : viewports) {
			v.draw(this, vga, true);
		}

		// Dedicated minimap band underneath the splitscreen grid (nothing is drawn over the viewports).
		drawMinimapBand();

		// Live scoreboard (Tab) and the game-over scoreboard share one multi-column panel over the grid.
		if (gameOver || scoreboardVisible) {
			drawScoreboard();
		}
	}

	// ---- Scoreboard ------------------------------------------------------------------------------------------------

	/** True while the player has toggled the live scoreboard on with Tab. */
	private boolean scoreboardVisible;
	private int lastScoreboardColumns = 1;
	private int[] lastScoreboardPanel;
	private final List<int[]> lastScoreboardRows = new ArrayList<>();

	/** True when the scoreboard is on screen: toggled on with Tab during play, or always at game over. */
	public boolean isScoreboardVisible() {
		return scoreboardVisible || gameOver;
	}

	/** Shows or hides the live scoreboard (the game-over scoreboard always shows). */
	public void setScoreboardVisible(boolean visible) {
		scoreboardVisible = visible;
	}

	/** Toggles the live scoreboard, as pressing Tab does. */
	public void toggleScoreboard() {
		scoreboardVisible = !scoreboardVisible;
	}

	/**
	 * Worms ranked for the active game mode, best first:
	 * Kill'em All by lives, Game of Tag by lowest tag time (the worm that reaches timeToLose loses, so less
	 * tag time ranks higher), CTF / Simple CTF by flags; ties break by kills (descending), then worm index.
	 */
	public List<Worm> rankedWorms() {
		List<Worm> ranked = new ArrayList<>(worms);
		final int mode = settings.gameMode;
		ranked.sort((a, b) -> {
			int c;
			if (mode == LieroSettings.GM_GAME_OF_TAG) {
				c = Integer.compare(a.timer, b.timer);
			} else if (mode == LieroSettings.GM_CTF || mode == LieroSettings.GM_SIMPLE_CTF) {
				c = Integer.compare(b.flags, a.flags);
			} else {
				c = Integer.compare(b.lives, a.lives);
			}
			if (c != 0) return c;
			c = Integer.compare(b.kills, a.kills);
			if (c != 0) return c;
			return Integer.compare(a.index, b.index);
		});
		return ranked;
	}

	/** Number of columns the scoreboard used the last time it was drawn (1 before the first draw). */
	public int scoreboardColumns() {
		return lastScoreboardColumns;
	}

	/** Panel rectangle {x, y, w, h} of the last drawn scoreboard, or null if it has not been drawn. */
	public int[] scoreboardPanelRect() {
		return lastScoreboardPanel == null ? null : lastScoreboardPanel.clone();
	}

	/** Row rectangles {x, y, w, h} in rank order from the last drawn scoreboard. */
	public List<int[]> scoreboardRowRects() {
		List<int[]> out = new ArrayList<>();
		for (int[] r : lastScoreboardRows) out.add(r.clone());
		return out;
	}

	private String gameModeName() {
		return switch (settings.gameMode) {
			case LieroSettings.GM_GAME_OF_TAG -> "GAME OF TAG";
			case LieroSettings.GM_CTF -> "CAPTURE THE FLAG";
			case LieroSettings.GM_SIMPLE_CTF -> "SIMPLE CTF";
			default -> "KILL'EM ALL";
		};
	}

	private String scoreboardScore(Worm w) {
		return switch (settings.gameMode) {
			case LieroSettings.GM_GAME_OF_TAG -> "T:" + w.timer + "s K:" + w.kills;
			case LieroSettings.GM_CTF, LieroSettings.GM_SIMPLE_CTF -> "F:" + w.flags + " K:" + w.kills;
			default -> "K:" + w.kills + " L:" + Math.max(0, w.lives);
		};
	}

	private boolean isEliminated(Worm w) {
		return settings.gameMode == LieroSettings.GM_KILL_EM_ALL && w.lives <= 0;
	}

	/** Truncates text (adding "..") so it fits within maxWidth pixels. */
	private String fitText(String text, int maxWidth) {
		if (text == null) return "";
		if (vga.getTextWidth(exe, text) <= maxWidth) return text;
		String t = text;
		while (!t.isEmpty() && vga.getTextWidth(exe, t + "..") > maxWidth) {
			t = t.substring(0, t.length() - 1);
		}
		return t.isEmpty() ? "" : t + "..";
	}

	private static final int SB_ROW_H = 10;
	private static final int SB_HEADER_H = 22;
	private static final int SB_PAD = 6;
	private static final int SB_COL_GAP = 8;
	private static final int SB_MARGIN = 4;
	private static final int SB_LIGHT = 7;
	private static final int SB_WHITE = 168;
	private static final int SB_DIM = 8;
	private static final int SB_GOLD = 50;

	/**
	 * Column count for n worms on a gridW x gridH splitscreen grid: 1 column for up to 16 worms, 2 up to 32,
	 * 3 up to 48 and 4 beyond, raised if the rows would not fit the grid height and lowered if the columns
	 * would not fit the grid width.
	 */
	int chooseScoreboardColumns(int n, int gridW, int gridH) {
		int cols = n <= 16 ? 1 : n <= 32 ? 2 : n <= 48 ? 3 : 4;
		int availH = gridH - 2 * SB_MARGIN;
		while (cols < 4 && SB_PAD * 2 + SB_HEADER_H + ((n + cols - 1) / cols) * SB_ROW_H > availH) cols++;
		int availW = gridW - 2 * SB_MARGIN;
		while (cols > 1 && cols * 96 + (cols - 1) * SB_COL_GAP + SB_PAD * 2 > availW) cols--;
		return cols;
	}

	/** Draws the translucent multi-column scoreboard centred over the splitscreen grid (never over the minimap band). */
	private void drawScoreboard() {
		List<Worm> ranked = rankedWorms();
		int n = ranked.size();
		if (n == 0) return;
		int gridW = builtCols * 160;
		int gridH = builtRows * 200;
		int cols = chooseScoreboardColumns(n, gridW, gridH);
		int rows = (n + cols - 1) / cols;

		// Column width: enough for rank, swatch, a name and the score, capped by the grid width.
		int scoreW = 0;
		int nameW = 0;
		for (Worm w : ranked) {
			scoreW = Math.max(scoreW, vga.getTextWidth(exe, scoreboardScore(w)));
			nameW = Math.max(nameW, vga.getTextWidth(exe, w.settings.name));
		}
		int wantColW = Math.max(120, 20 + 6 + 4 + Math.min(nameW, 70) + 6 + scoreW + 2);
		int maxColW = (gridW - 2 * SB_MARGIN - SB_PAD * 2 - (cols - 1) * SB_COL_GAP) / cols;
		int colW = Math.min(wantColW, maxColW);
		int panelW = SB_PAD * 2 + cols * colW + (cols - 1) * SB_COL_GAP;

		String title = gameModeName() + " SCOREBOARD";
		String sub = gameOver ? ranked.get(0).settings.name + " WINS!" : "TAB TO CLOSE";
		int headW = Math.max(vga.getTextWidth(exe, title), vga.getTextWidth(exe, sub)) + SB_PAD * 2 + 2;
		if (headW > panelW && headW <= gridW - 2 * SB_MARGIN) {
			panelW = headW;
			colW = (panelW - SB_PAD * 2 - (cols - 1) * SB_COL_GAP) / cols;
		}

		int rowH = SB_ROW_H;
		int panelH = SB_PAD * 2 + SB_HEADER_H + rows * rowH;
		int availH = gridH - 2 * SB_MARGIN;
		if (panelH > availH) {
			rowH = Math.max(8, (availH - SB_PAD * 2 - SB_HEADER_H) / Math.max(1, rows));
			panelH = Math.min(availH, SB_PAD * 2 + SB_HEADER_H + rows * rowH);
		}
		int px = (gridW - panelW) / 2;
		int py = (gridH - panelH) / 2;

		lastScoreboardColumns = cols;
		lastScoreboardPanel = new int[] {px, py, panelW, panelH};
		lastScoreboardRows.clear();

		vga.setClip(0, 0, gridW, gridH);
		try {
			// Translucent dark panel: checkerboard black keeps a hint of the playfield, 1px light border.
			for (int y = py; y < py + panelH; y++) {
				for (int x = px; x < px + panelW; x++) {
					boolean border = x == px || y == py || x == px + panelW - 1 || y == py + panelH - 1;
					if (border) {
						vga.putPixel(x, y, SB_LIGHT);
					} else if (((x + y) & 1) == 0) {
						vga.putPixel(x, y, 0);
					}
				}
			}

			// Header: mode + SCOREBOARD, then TAB TO CLOSE (live) or the winner (game over).
			String t = fitText(title, panelW - 4);
			vga.drawText(exe, t, px + (panelW - vga.getTextWidth(exe, t)) / 2, py + SB_PAD - 1, SB_WHITE);
			String sb = fitText(sub, panelW - 4);
			int subWorm = gameOver ? ranked.get(0).index : -1;
			if (subWorm >= 0) {
				vga.drawTextWorm(exe, sb, px + (panelW - vga.getTextWidth(exe, sb)) / 2, py + SB_PAD + 9, subWorm, 3);
			} else {
				vga.drawText(exe, sb, px + (panelW - vga.getTextWidth(exe, sb)) / 2, py + SB_PAD + 9, SB_LIGHT);
			}
			int sepY = py + SB_PAD + SB_HEADER_H - 3;
			vga.fillRect(px + 2, sepY, panelW - 4, 1, SB_LIGHT);

			int rowsTop = py + SB_PAD + SB_HEADER_H;
			for (int i = 0; i < n; i++) {
				Worm w = ranked.get(i);
				int col = i / rows;
				int row = i % rows;
				int cx = px + SB_PAD + col * (colW + SB_COL_GAP);
				int ry = rowsTop + row * rowH;
				lastScoreboardRows.add(new int[] {cx, ry, colW, rowH});
				boolean leader = i == 0;
				boolean out = isEliminated(w);

				if (leader) {
					// Highlight the leader / winner with a solid dark band and a light outline.
					vga.fillRect(cx - 2, ry - 1, colW + 4, rowH, 0);
					vga.fillRect(cx - 2, ry - 1, colW + 4, 1, SB_GOLD);
					vga.fillRect(cx - 2, ry + rowH - 2, colW + 4, 1, SB_GOLD);
				}

				int textY = ry + Math.max(0, (rowH - 8) / 2);
				int textCol = out ? SB_DIM : (leader ? SB_WHITE : -1);
				String rank = "#" + (i + 1);
				vga.drawText(exe, rank, cx, textY, leader ? SB_GOLD : (out ? SB_DIM : SB_LIGHT));

				// 6x6 colour swatch with a 1px dark border.
				int sx = cx + 20;
				int sy = ry + Math.max(0, (rowH - 6) / 2);
				vga.fillRect(sx, sy, 6, 6, 0);
				vga.fillRectWorm(sx + 1, sy + 1, 4, 4, w.index, 2);

				int scoreX = cx + colW - scoreW;
				int nameX = sx + 10;
				String name = fitText(w.settings.name + (out ? " (OUT)" : ""), scoreX - 4 - nameX);
				if (textCol < 0) vga.drawTextWorm(exe, name, nameX, textY, w.index, 3);
				else vga.drawText(exe, name, nameX, textY, textCol);
				if (textCol < 0) vga.drawTextWorm(exe, scoreboardScore(w), scoreX, textY, w.index, 3);
				else vga.drawText(exe, scoreboardScore(w), scoreX, textY, textCol);
			}
		} finally {
			vga.resetClip();
		}
	}

	/**
	 * Draws the frozen backdrop used by the main menu and weapon select on the classic 320x200 screen.
	 * For classic 2x1 this is exactly the in-game view; for larger grids the first two worms' views are
	 * drawn side by side.
	 */
	public void renderMenuBackdrop() {
		syncSplitGrid();
		resizeForMenus();
		vga.clear();
		vga.fillRect(158, 0, 4, 158, 0);
		vga.fillRect(0, 158, LieroVga.WIDTH, 42, 0);
		int[] saved = new int[viewports.size() * 4];
		for (int i = 0; i < viewports.size(); i++) {
			Viewport v = viewports.get(i);
			saved[i * 4] = v.rectX1;
			saved[i * 4 + 1] = v.rectY1;
			saved[i * 4 + 2] = v.inGameX;
			saved[i * 4 + 3] = v.rectH;
		}
		try {
			for (int i = 0; i < Math.min(2, viewports.size()); i++) {
				Viewport v = viewports.get(i);
				v.rectX1 = i == 0 ? 0 : 162;
				v.rectY1 = 0;
				v.rectH = 158;
				v.inGameX = i == 0 ? 3 : 217;
				v.draw(this, vga, false);
			}
		} finally {
			for (int i = 0; i < viewports.size(); i++) {
				Viewport v = viewports.get(i);
				v.rectX1 = saved[i * 4];
				v.rectY1 = saved[i * 4 + 1];
				v.inGameX = saved[i * 4 + 2];
				v.rectH = saved[i * 4 + 3];
			}
		}
		if (settings.map) {
			int mapX = 109;
			int mapY = 160;
			drawMinimapAt(mapX, mapY, 102, 38);
		}
	}

	/** Vertical margin (including the 1px frame) above and below the minimap inside its band. */
	static final int MINIMAP_BAND_MARGIN = 4;

	/** Largest minimap width on wide grids (about 320x222, keeping the level aspect ratio). */
	static final int MINIMAP_MAX_WIDTH_WIDE = 320;

	/**
	 * Width of the dedicated minimap: 40% of the framebuffer width, clamped to 126..252 (half of 504) for grids
	 * up to 640px wide; wider grids (5..8 columns) grow linearly from 252 up to 320 at 1280px.
	 */
	public int minimapWidth() {
		int fbW = builtCols * 160;
		int base = Math.min(252, Math.max(126, (fbW * 4) / 10));
		if (fbW <= 640) return base;
		int grown = 252 + (fbW - 640) * (MINIMAP_MAX_WIDTH_WIDE - 252) / (8 * 160 - 640);
		return Math.min(MINIMAP_MAX_WIDTH_WIDE, Math.max(252, grown));
	}

	/** Height of the dedicated minimap, keeping the level's 504x350 aspect ratio (at least 88px). */
	public int minimapHeight() {
		return Math.max(88, (minimapWidth() * level.height + level.width / 2) / level.width);
	}

	/** Height of the minimap band below the splitscreen grid: the minimap plus a 4px margin top and bottom. */
	public int minimapBandHeight() {
		return minimapHeight() + 2 * MINIMAP_BAND_MARGIN;
	}

	/**
	 * Tiled minimap content rectangle {x, y, w, h} in the band underneath the splitscreen grid, or {@code null}
	 * when the map is disabled. Because the map loops left <-> right, the minimap tiles horizontally across the
	 * whole framebuffer width: x = 0, w = fbWidth, y = splitRows * 200 + 4. {@code w} / {@link #minimapWidth()}
	 * is the width of one tile (the level drawn once), and h keeps the level aspect ratio for one tile.
	 */
	public int[] minimapBandRect() {
		if (!settings.map) return null;
		int mapH = minimapHeight();
		int mapY = builtRows * 200 + MINIMAP_BAND_MARGIN;
		return new int[] {0, mapY, builtCols * 160, mapH};
	}

	/** Fills the band below the grid black and draws the minimap tiled across its full width, with 1px top/bottom frames. */
	private void drawMinimapBand() {
		int bandTop = builtRows * 200;
		vga.fillRect(0, bandTop, vga.width, vga.height - bandTop, 0);
		int[] m = minimapBandRect();
		if (m == null) return;
		final int frame = 7;
		vga.fillRect(0, m[1] - 1, vga.width, 1, frame);
		vga.fillRect(0, m[1] + m[3], vga.width, 1, frame);
		drawTiledMinimap(m[1], m[3]);
	}

	private void drawMinimapAt(int mapX, int mapY, int mapW, int mapH) {
		drawMinimapAt(mapX, mapY, mapW, mapH, false);
	}

	/**
	 * Draws the level terrain scaled into the minimap rectangle plus a dot per living worm (classic menu /
	 * weapon select bottom-bar minimap, a single copy of the level).
	 */
	private void drawMinimapAt(int mapX, int mapY, int mapW, int mapH, boolean large) {
		for (int my = 0; my < mapH; my++) {
			int ly = (my * level.height) / mapH;
			for (int mx = 0; mx < mapW; mx++) {
				int lx = (mx * level.width) / mapW;
				vga.putPixel(mapX + mx, mapY + my, level.pixel(lx, ly));
			}
		}
		for (Worm w : worms) {
			if (!w.visible) continue;
			int wx = mapX + (ftoi(w.x) * mapW) / level.width;
			int wy = mapY + (ftoi(w.y) * mapH) / level.height;
			vga.fillRectWorm(wx - 1, wy - 1, 2, 2, w.index, 2);
		}
	}

	/**
	 * Draws the horizontally looping level tiled across the full framebuffer width of the bottom band. One tile
	 * is {@link #minimapWidth()} px wide; column mx samples levelX = (mx * level.width / tileW) mod level.width.
	 * Every living worm, CTF flag base and loose flag is stamped at each tiled copy whose screen x is inside
	 * [0, fbWidth).
	 */
	private void drawTiledMinimap(int mapY, int mapH) {
		int fbW = vga.width;
		int tileW = minimapWidth();
		for (int my = 0; my < mapH; my++) {
			int ly = (my * level.height) / mapH;
			for (int mx = 0; mx < fbW; mx++) {
				int lx = level.wrapX((mx * level.width) / tileW);
				vga.putPixel(mx, mapY + my, level.pixel(lx, ly));
			}
		}
		int dot = tileW >= 200 ? 3 : 2;
		boolean ctf = settings.gameMode == LieroSettings.GM_CTF || settings.gameMode == LieroSettings.GM_SIMPLE_CTF;
		if (ctf) {
			// Flag bases: hollow outlined squares in the owning worm's colour, repeated on every tile.
			for (int t = 0; t < Math.min(2, worms.size()); t++) {
				int by = mapY + (flagBaseY[t] * mapH) / level.height;
				int half = dot + 2;
				int col = worms.get(t).index;
				for (int bx : tiledMinimapXs(flagBaseX[t], tileW, fbW)) {
					int y0 = Math.max(mapY, by - half), y1 = Math.min(mapY + mapH - 1, by + half);
					for (int x = bx - half; x <= bx + half; x++) {
						if (x < 0 || x >= fbW) continue;
						vga.setPixelWorm(x, y0, col, 2);
						vga.setPixelWorm(x, y1, col, 2);
					}
					for (int y = y0; y <= y1; y++) {
						if (bx - half >= 0) vga.setPixelWorm(bx - half, y, col, 2);
						if (bx + half < fbW) vga.setPixelWorm(bx + half, y, col, 2);
					}
				}
			}
			// Loose flags (id 20 / 21) lying on the ground, in their owner's colour.
			for (NObject o : nobjects) {
				if (!o.used || o.id < 20 || o.id > 21) continue;
				int t = o.id - 20;
				if (t >= worms.size()) continue;
				int fy = mapY + (ftoi(o.y) * mapH) / level.height;
				for (int fx : tiledMinimapXs(level.wrapX(ftoi(o.x)), tileW, fbW)) {
					drawTiledMinimapDot(mapY, mapH, fbW, fx, fy, dot, t, 3);
				}
			}
		}
		for (Worm w : worms) {
			if (!w.visible) continue;
			int wy = mapY + (ftoi(w.y) * mapH) / level.height;
			for (int wx : tiledMinimapXs(level.wrapX(ftoi(w.x)), tileW, fbW)) {
				drawTiledMinimapDot(mapY, mapH, fbW, wx, wy, dot, w.index, 2);
			}
		}
	}

	/** Screen x positions of every tiled copy of level column {@code lx} on the full-width tiled minimap. */
	private int[] tiledMinimapXs(int lx, int tileW, int fbW) {
		int base = (lx * tileW) / level.width;
		List<Integer> xs = new ArrayList<>();
		for (int k = 0; ; k++) {
			int x = base + (int) Math.round((double) k * tileW);
			// Copies whose tile starts beyond the right edge can still show a marker clipped at the edge only if x < fbW.
			if (x >= fbW) break;
			xs.add(x);
			if (k > fbW) break;
		}
		int[] out = new int[xs.size()];
		for (int i = 0; i < out.length; i++) out[i] = xs.get(i);
		return out;
	}

	/** Marker dot on the tiled minimap with a 1px black outline, clipped to the band content and [0, fbW). */
	private void drawTiledMinimapDot(int mapY, int mapH, int fbW, int cx, int cy, int size, int worm, int shade) {
		int x0 = cx - size / 2;
		int y0 = Math.max(mapY, Math.min(mapY + mapH - size, cy - size / 2));
		int ox0 = Math.max(0, x0 - 1), oy0 = Math.max(mapY, y0 - 1);
		int ox1 = Math.min(fbW, x0 + size + 1), oy1 = Math.min(mapY + mapH, y0 + size + 1);
		if (ox1 > ox0 && oy1 > oy0) vga.fillRect(ox0, oy0, ox1 - ox0, oy1 - oy0, 0);
		int cx0 = Math.max(0, x0), cx1 = Math.min(fbW, x0 + size);
		if (cx1 > cx0) vga.fillRectWorm(cx0, y0, cx1 - cx0, size, worm, shade);
	}

	public boolean isGameOver() {
		if (settings.gameMode == LieroSettings.GM_KILL_EM_ALL) {
			if (worms.size() > 2) {
				// Multi-worm matches end when at most one worm still has lives.
				int alive = 0;
				for (Worm w : worms) {
					if (w.lives > 0) alive++;
				}
				return alive <= 1;
			}
			for (Worm w : worms) {
				if (w.lives <= 0) return true;
			}
		} else if (settings.gameMode == LieroSettings.GM_GAME_OF_TAG) {
			for (Worm w : worms) {
				if (w.timer >= settings.timeToLose) return true;
			}
		} else if (settings.gameMode == LieroSettings.GM_CTF || settings.gameMode == LieroSettings.GM_SIMPLE_CTF) {
			for (Worm w : worms) {
				if (w.flags >= settings.flagsToWin) return true;
			}
		}
		return false;
	}

	public void createBonus() {
		int active = 0;
		for (Bonus b : bonuses) {
			if (b.used) active++;
		}
		if (active >= settings.maxBonuses) return;

		int bx = 0;
		int by = 0;
		boolean found = false;
		for (int tries = 0; tries < 50; tries++) {
			bx = rand.nextInt(Math.max(1, exe.bonusSpawnRectW));
			by = rand.nextInt(Math.max(1, exe.bonusSpawnRectH));
			if (level.inside(bx, by) && exe.isBackground(level.pixel(bx, by))) {
				found = true;
				break;
			}
		}
		if (!found) return;

		Bonus b = allocBonus();
		b.used = true;
		b.x = itof(bx);
		b.y = itof(by);
		b.velY = 0;
		b.frame = rand.nextInt(2);
		int baseTimer = exe.bonusRandTimer[b.frame][0];
		int varTimer = Math.max(1, exe.bonusRandTimer[b.frame][1]);
		b.timer = baseTimer + rand.nextInt(varTimer);
		if (b.frame == 0) {
			int wIdx = rand.nextInt(40);
			for (int t = 0; t < 40; t++) {
				int cand = (wIdx + t) % 40;
				if (settings.weapTable[cand] != 2) {
					wIdx = cand;
					break;
				}
			}
			b.weapon = wIdx;
		}
	}

	public void fireWeapon(LieroExeData.Weapon w, int angle, int velX, int velY, int speed, int x, int y, Worm owner) {
		WObject obj = allocWObject();
		obj.used = true;
		obj.id = w.id;
		obj.x = x;
		obj.y = y;
		obj.owner = owner;

		if (w.distribution > 0) {
			obj.velX = exe.cosTable(angle) * speed / 100 + velX + rand.nextInt(w.distribution * 2) - w.distribution;
			obj.velY = exe.sinTable(angle) * speed / 100 + velY + rand.nextInt(w.distribution * 2) - w.distribution;
		} else {
			obj.velX = exe.cosTable(angle) * speed / 100 + velX;
			obj.velY = exe.sinTable(angle) * speed / 100 + velY;
		}

		if (w.startFrame >= 0) {
			if (w.shotType == LieroExeData.ST_NORMAL) {
				if (w.loopAnim) {
					obj.curFrame = w.numFrames > 0 ? rand.nextInt(w.numFrames + 1) : rand.nextInt(2);
				} else {
					obj.curFrame = 0;
				}
			} else if (w.shotType == LieroExeData.ST_DTYPE1) {
				int a = angle > 64 ? angle - 1 : angle;
				int cf = (a - 12) >> 3;
				obj.curFrame = Math.max(0, Math.min(12, cf));
			} else if (w.shotType == LieroExeData.ST_DTYPE2 || w.shotType == LieroExeData.ST_STEERABLE) {
				obj.curFrame = angle;
			} else {
				obj.curFrame = 0;
			}
		} else {
			obj.curFrame = w.colourBullets - rand.nextInt(2);
		}

		obj.timeLeft = w.timeToExplo;
		if (w.timeToExploV > 0) {
			obj.timeLeft -= rand.nextInt(w.timeToExploV);
		}
	}

	public void createNObject1(int id, int velX, int velY, int x, int y, int colour, Worm owner) {
		if (id < 0 || id >= exe.nObjects.length) return;
		LieroExeData.NObjectType t = exe.nObjects[id];
		NObject obj = allocNObject();
		obj.used = true;
		obj.id = id;
		obj.owner = owner;
		obj.x = x;
		obj.y = y;
		obj.velX = velX;
		obj.velY = velY;
		if (t.distribution > 0) {
			obj.velX += t.distribution - rand.nextInt(t.distribution * 2);
			obj.velY += t.distribution - rand.nextInt(t.distribution * 2);
		}
		if (t.startFrame > 0) {
			obj.curFrame = rand.nextInt(t.numFrames + 1);
		} else if (colour != 0) {
			obj.curFrame = colour;
		} else {
			obj.curFrame = t.colourBullets;
		}
		obj.timeLeft = t.timeToExplo;
		if (t.timeToExploV > 0) {
			obj.timeLeft -= rand.nextInt(t.timeToExploV);
		}
	}

	public void createNObject2(int id, int angle, int velX, int velY, int x, int y, int colour, Worm owner) {
		if (id < 0 || id >= exe.nObjects.length) return;
		LieroExeData.NObjectType t = exe.nObjects[id];
		NObject obj = allocNObject();
		obj.used = true;
		obj.id = id;
		obj.owner = owner;
		obj.x = x;
		obj.y = y;
		int realSpeed = t.speed - (t.speedV > 0 ? rand.nextInt(t.speedV) : 0);
		obj.velX = (exe.cosTable(angle) * realSpeed) / 100 + velX;
		obj.velY = (exe.sinTable(angle) * realSpeed) / 100 + velY;
		if (t.distribution > 0) {
			obj.velX += rand.nextInt(t.distribution * 2) - t.distribution;
			obj.velY += rand.nextInt(t.distribution * 2) - t.distribution;
		}
		obj.x += obj.velX;
		obj.y += obj.velY;
		if (t.startFrame > 0) {
			obj.curFrame = rand.nextInt(t.numFrames + 1);
		} else if (colour != 0) {
			obj.curFrame = colour;
		} else {
			obj.curFrame = t.colourBullets;
		}
		obj.timeLeft = t.timeToExplo;
		if (t.timeToExploV > 0) {
			obj.timeLeft -= rand.nextInt(t.timeToExploV);
		}
	}

	// ---- Localized explosion flashes ------------------------------------------------------------------------

	/** Radius in world pixels of a local flash for an explosion with flash strength {@code flash} and blast range. */
	static int localFlashRadius(int flash, int detectRange) {
		int r = 28 + flash * 9 + Math.max(0, detectRange);
		return Math.max(LOCAL_FLASH_MIN_RADIUS, Math.min(LOCAL_FLASH_MAX_RADIUS, r));
	}

	/** Number of local explosion flashes currently active. */
	public int activeLocalFlashCount() {
		return localFlashCount;
	}

	/** Removes every active local explosion flash. */
	public void clearLocalFlashes() {
		localFlashCount = 0;
	}

	/**
	 * Spawns a localized explosion flash at world ({@code worldX}, {@code worldY}) with the given flash
	 * strength (Liero sObject flash values are 3..8). Does not touch the global screen flash / palette.
	 */
	public void triggerLocalFlash(int worldX, int worldY, int intensity) {
		spawnLocalFlash(worldX, worldY, intensity, Math.max(0, intensity) * 2);
	}

	void spawnLocalFlash(int worldX, int worldY, int flash, int detectRange) {
		if (flash <= 0) return;
		LocalFlash f;
		if (localFlashCount < MAX_LOCAL_FLASHES) {
			f = localFlashes[localFlashCount++];
		} else {
			// Pool full: recycle the weakest (then oldest) flash.
			f = localFlashes[0];
			for (int i = 1; i < localFlashCount; i++) {
				if (localFlashes[i].intensity <= f.intensity) f = localFlashes[i];
			}
		}
		f.x = wrapX(worldX);
		f.y = worldY;
		f.maxIntensity = flash;
		f.intensity = flash;
		f.duration = Math.max(3, flash);
		f.ticksLeft = f.duration;
		f.radius = localFlashRadius(flash, detectRange);
	}

	/** Fades every local flash by one tick and drops the ones that have finished. */
	void decayLocalFlashes() {
		int w = 0;
		for (int i = 0; i < localFlashCount; i++) {
			LocalFlash f = localFlashes[i];
			f.ticksLeft--;
			if (f.ticksLeft <= 0) continue;
			f.intensity = Math.max(1, (f.maxIntensity * f.ticksLeft + f.duration / 2) / f.duration);
			if (w != i) {
				LocalFlash tmp = localFlashes[w];
				localFlashes[w] = f;
				localFlashes[i] = tmp;
			}
			w++;
		}
		localFlashCount = w;
	}

	/** Centre strength (0..255) of a flash at its current intensity. */
	static int localFlashPeak(LocalFlash f) {
		if (f.maxIntensity <= 0) return 0;
		int full = Math.min(255, 150 + f.maxIntensity * 13);
		return full * f.intensity / f.maxIntensity;
	}

	/**
	 * Draws all active local explosion flashes into one viewport: smooth quadratic radial falloff
	 * {@code (1 - d/r)^2 * peak}, horizontal distance measured across the left/right seam, clipped strictly
	 * to the viewport rectangle. Viewports whose visible world rectangle misses a flash are untouched.
	 */
	void drawLocalFlashes(LieroVga vga, Viewport v) {
		if (localFlashCount == 0) return;
		int lw = level.width;
		int vx = level.wrapX(v.x);
		int rx1 = v.rectX1, ry1 = v.rectY1;
		int rx2 = v.rectX1 + v.rectW, ry2 = v.rectY1 + v.rectH;
		rx1 = Math.max(0, rx1);
		ry1 = Math.max(0, ry1);
		rx2 = Math.min(vga.width, rx2);
		ry2 = Math.min(vga.height, ry2);
		if (rx1 >= rx2 || ry1 >= ry2) return;
		vga.setClip(rx1, ry1, rx2 - rx1, ry2 - ry1);
		for (int i = 0; i < localFlashCount; i++) {
			LocalFlash f = localFlashes[i];
			int r = f.radius;
			if (r <= 0) continue;
			int peak = localFlashPeak(f);
			if (peak <= 0) continue;
			// Vertical quick reject against the viewport's visible world rows [v.y, v.y + rectH).
			if (f.y + r <= v.y || f.y - r >= v.y + v.rectH) continue;
			// Horizontal quick reject: wrapped distance from the viewport centre to the flash.
			int centreToFlash = wrappedDeltaX(vx + (v.rectW >> 1), f.x);
			if (Math.abs(centreToFlash) >= (v.rectW >> 1) + r + 1 && lw > v.rectW) continue;

			int py0 = Math.max(ry1, ry1 + (f.y - r + 1 - v.y));
			int py1 = Math.min(ry2, ry1 + (f.y + r - v.y));
			int r2 = r * r;
			for (int py = py0; py < py1; py++) {
				int dy = (v.y + (py - ry1)) - f.y;
				int dy2 = dy * dy;
				if (dy2 >= r2) continue;
				int halfW = (int) Math.sqrt(r2 - dy2 - 1) + 1;
				// Screen x of the flash centre in this viewport (shortest wrapped offset).
				int cx = v.rectX1 + wrappedDeltaX(vx, f.x);
				// cx uses the shortest wrapped offset, so it is the flash image nearest this viewport; the
				// copies one level width to either side only matter if the viewport is wider than the level.
				for (int k = -1; k <= 1; k++) {
					if (k != 0 && lw >= v.rectW + 2 * r) continue;
					int ccx = cx + k * lw;
					int px0 = Math.max(rx1, ccx - halfW + 1);
					int px1 = Math.min(rx2, ccx + halfW);
					for (int px = px0; px < px1; px++) {
						int dx = px - ccx;
						int d2 = dx * dx + dy2;
						if (d2 >= r2) continue;
						double t = 1.0 - Math.sqrt(d2) / r;
						int amount = (int) Math.round(t * t * peak);
						if (amount > 0) vga.addLightRgb(px, py, LOCAL_FLASH_RGB, amount);
					}
				}
			}
		}
	}

	public void createSObject(int id, int x, int y, Worm owner) {
		if (id < 0 || id >= exe.sObjects.length) return;
		LieroExeData.SObjectType t = exe.sObjects[id];
		SObject obj = allocSObject();
		obj.used = true;
		obj.id = id;
		obj.x = x - 8;
		obj.y = y - 8;
		obj.curFrame = 0;
		obj.animDelay = t.animDelay;

		if (t.startSound >= 0 && t.numSounds > 0) {
			audio.play(rand.nextInt(t.numSounds) + t.startSound, t.startSound, 0);
		}
		for (Viewport v : viewports) {
			int vdx = wrappedDeltaX(v.x, x);
			if (vdx > 0 && vdx < v.rectW && y > v.y && y < v.y + v.rectH) {
				if (itof(t.shake) > v.shake) v.shake = itof(t.shake);
			}
		}
		if (t.flash > 0) {
			spawnLocalFlash(x, y, t.flash, t.detectRange);
		}

		if (t.damage > 0) {
			for (Worm w : worms) {
				int wix = ftoi(w.x);
				int wiy = ftoi(w.y);
				int wdx = wrappedDeltaX(x, wix);
				if (wdx < t.detectRange && wdx > -t.detectRange
						&& wiy < y + t.detectRange && wiy > y - t.detectRange) {
					int delta = wdx;
					int power = t.detectRange - Math.abs(delta);
					int powerSum = power;
					if (Math.abs(w.velX) < itof(2)) {
						w.velX += (delta > 0 ? t.blowAway : -t.blowAway) * power;
					}
					delta = wiy - y;
					power = t.detectRange - Math.abs(delta);
					powerSum = (powerSum + power) / 2;
					if (Math.abs(w.velY) < itof(2)) {
						w.velY += (delta > 0 ? t.blowAway : -t.blowAway) * power;
					}
					int dmg = t.damage * powerSum;
					if (t.detectRange > 0) dmg /= t.detectRange;
					if (w.health > 0) {
						w.health -= dmg;
						if (w.health <= 0) w.lastKilledBy = owner;
						int bloodAmount = settings.blood * powerSum / 100;
						for (int bi = 0; bi < bloodAmount; bi++) {
							createNObject2(6, rand.nextInt(128), w.velX / 3, w.velY / 3, w.x, w.y, 0, w);
						}
						if (rand.nextInt(3) == 0 && !audio.isPlaying(w.wormSoundId)) {
							audio.play(18 + rand.nextInt(3), w.wormSoundId, 0);
						}
					}
				}
			}

			int objBlowAway = t.blowAway / 3;
			for (WObject o : wobjects) {
				if (!o.used) continue;
				if (exe.weapons[o.id].affectByExplosions) {
					int ix = ftoi(o.x);
					int iy = ftoi(o.y);
					int odx = wrappedDeltaX(x, ix);
					if (odx < t.detectRange && odx > -t.detectRange && iy < y + t.detectRange && iy > y - t.detectRange) {
						int dx = odx;
						int px = t.detectRange - Math.abs(dx);
						if (px > 0) o.velX += (dx > 0 ? objBlowAway : (dx < 0 ? -objBlowAway : 0)) * px;
						int dy = iy - y;
						int py = t.detectRange - Math.abs(dy);
						if (py > 0) o.velY += (dy > 0 ? objBlowAway : (dy < 0 ? -objBlowAway : 0)) * py;
						if (o.id == 34) {
							o.blowUpObject(this, owner);
						}
					}
				}
			}

			for (NObject o : nobjects) {
				if (!o.used) continue;
				if (exe.nObjects[o.id].affectByExplosions) {
					int ix = ftoi(o.x);
					int iy = ftoi(o.y);
					int odx = wrappedDeltaX(x, ix);
					if (odx < t.detectRange && odx > -t.detectRange && iy < y + t.detectRange && iy > y - t.detectRange) {
						int dx = odx;
						int px = t.detectRange - Math.abs(dx);
						if (px > 0) o.velX += (dx > 0 ? objBlowAway : (dx < 0 ? -objBlowAway : 0)) * px;
						int dy = iy - y;
						int py = t.detectRange - Math.abs(dy);
						if (py > 0) o.velY += (dy > 0 ? objBlowAway : (dy < 0 ? -objBlowAway : 0)) * py;
					}
				}
			}

			int half = t.detectRange / 2;
			int ry1 = Math.max(0, y - half);
			int ry2 = Math.min(level.height, y + half + 1);
			for (int cy = ry1; cy < ry2; cy++) {
				for (int cxi = x - half; cxi < x + half + 1; cxi++) {
					int cx = wrapX(cxi);
					int pix = level.pixel(cx, cy);
					if (exe.isDirt(pix) && rand.nextInt(8) == 0) {
						createNObject2(2, rand.nextInt(128), 0, 0, itof(cx), itof(cy), pix, owner);
					}
				}
			}
		}

		if (t.dirtEffect >= 0) {
			level.drawDirtEffect(t.dirtEffect, x - 7, y - 7, exe, sprites, rand);
			level.correctShadow(x - 10, y - 10, x + 11, y + 11, exe, settings.shadow);
		}

		for (Bonus b : bonuses) {
			if (!b.used) continue;
			int ix = ftoi(b.x);
			int iy = ftoi(b.y);
			int bdx = wrappedDeltaX(x, ix);
			if (bdx > -t.detectRange && bdx < t.detectRange && iy > y - t.detectRange && iy < y + t.detectRange) {
				b.used = false;
				createSObject(0, ix, iy, owner);
			}
		}
	}

	public void createBObject(int x, int y, int velX, int velY) {
		BObject obj = allocBObject();
		obj.used = true;
		obj.colour = rand.nextInt(Math.max(1, exe.numBloodColours)) + exe.firstBloodColour;
		obj.x = x;
		obj.y = y;
		obj.velX = velX;
		obj.velY = velY;
	}

	public boolean checkForWormHit(int x, int y, int dist, Worm ownWorm) {
		for (Worm w : worms) {
			if (w != ownWorm) {
				return checkForSpecWormHit(x, y, dist, w);
			}
		}
		return false;
	}

	public boolean checkForSpecWormHit(int x, int y, int dist, Worm w) {
		if (!w.visible) return false;
		byte[] spr = sprites.worm[0][w.direction][w.currentFrame];
		int deltaX = wrappedDeltaX(ftoi(w.x), x) + 7;
		int deltaY = y - ftoi(w.y) + 5;
		int x1 = Math.max(0, deltaX - dist);
		int y1 = Math.max(0, deltaY - dist);
		int x2 = Math.min(16, deltaX + dist + 1);
		int y2 = Math.min(16, deltaY + dist + 1);
		for (int cy = y1; cy < y2; cy++) {
			for (int cx = x1; cx < x2; cx++) {
				if (exe.isWorm(spr[cy * 16 + cx] & 0xFF)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Unified respawn check for 2..16 worms: rejects candidates within {@code wormMinSpawnDistLast}
	 * of this worm's previous position ({@code oldX}, {@code oldY}), within {@code wormMinSpawnDistEnemy}
	 * of any other worm's position (including worms that are respawning, as in the classic 2-worm game),
	 * or with rock in the spawn footprint [x-3..x+3) x [y-4..y+4) clamped to the level bounds.
	 */
	public boolean checkRespawnPosition(Worm self, int oldX, int oldY, int x, int y) {
		return respawnPositionAllowed(self, oldX, oldY, x, y, exe.wormMinSpawnDistEnemy);
	}

	/**
	 * Enemy spawn distance used by {@code beginRespawn} after {@code trials} attempts. Up to 4 worms keep the
	 * classic {@code wormMinSpawnDistEnemy}. For more worms it scales by sqrt(4 / worms) (never below 8), and
	 * relaxes further after 500 trials (half) and 2000 trials (a quarter, at least 4) so crowded levels still
	 * respawn quickly instead of exhausting the 50,000-trial limit.
	 */
	int spawnEnemyDist(int trials) {
		int n = worms.size();
		int base = exe.wormMinSpawnDistEnemy;
		if (n <= 4) return base;
		int dist = Math.max(8, (int) Math.round(base * Math.sqrt(4.0 / n)));
		if (trials > 2000) return Math.max(4, dist / 4);
		if (trials > 500) return Math.max(4, dist / 2);
		return dist;
	}

	private boolean respawnPositionAllowed(Worm self, int oldX, int oldY, int x, int y, int enemyDist) {
		int deltaX = wrappedDeltaX(x, oldX);
		int deltaY = oldY - y;
		if (Math.abs(deltaX) <= exe.wormMinSpawnDistLast && Math.abs(deltaY) <= exe.wormMinSpawnDistLast) {
			return false;
		}
		for (Worm other : worms) {
			if (other == self) continue;
			int enemyDX = wrappedDeltaX(x, ftoi(other.x));
			int enemyDY = ftoi(other.y) - y;
			if (Math.abs(enemyDX) <= enemyDist && Math.abs(enemyDY) <= enemyDist) {
				return false;
			}
		}
		int maxY = Math.min(level.height - 1, y + 4);
		int minY = Math.max(0, y - 4);
		for (int ii = x - 3; ii < x + 3; ii++) {
			int i = wrapX(ii);
			for (int j = minY; j < maxY; j++) {
				if (exe.isRock(level.pixel(i, j))) {
					return false;
				}
			}
		}
		return true;
	}

	private WObject allocWObject() {
		for (int i = 0; i < wobjects.size(); i++) {
			WObject o = wobjects.get(i);
			if (!o.used) return o;
		}
		WObject o = wobjects.get(Math.floorMod(wobjCursor++, wobjects.size()));
		return o;
	}

	private NObject allocNObject() {
		for (int i = 0; i < nobjects.size(); i++) {
			NObject o = nobjects.get(i);
			if (!o.used) return o;
		}
		return nobjects.get(Math.floorMod(nobjCursor++, nobjects.size()));
	}

	private SObject allocSObject() {
		for (int i = 0; i < sobjects.size(); i++) {
			SObject o = sobjects.get(i);
			if (!o.used) return o;
		}
		return sobjects.get(Math.floorMod(sobjCursor++, sobjects.size()));
	}

	private BObject allocBObject() {
		for (int i = 0; i < bobjects.size(); i++) {
			BObject o = bobjects.get(i);
			if (!o.used) return o;
		}
		return bobjects.get(Math.floorMod(bobjCursor++, bobjects.size()));
	}

	private Bonus allocBonus() {
		for (int i = 0; i < MAX_BONUSES; i++) {
			Bonus b = bonuses.get(i);
			if (!b.used) return b;
		}
		return bonuses.get(bonusCursor++ % MAX_BONUSES);
	}
}
