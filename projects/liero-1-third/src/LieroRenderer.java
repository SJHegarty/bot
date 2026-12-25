package project;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * Authentic 320x200 8-bit paletted VGA Mode 13h renderer for Liero 1⅓.
 * Renders dual 158x158 split-screen viewports (or full-arena overview), upright LIERO.CHR sprites,
 * ninja ropes, crosshairs, laser sights, explosions, blood, and bottom HUD using LIERO.EXE's
 * original 256-color palette and 8x8 bitmap font.
 */
public final class LieroRenderer {

	public static final int SCREEN_W = 320;
	public static final int SCREEN_H = 200;
	public static final int VIEW_W = 158;
	public static final int VIEW_H = 158;

	private final LieroExeData exe;
	private final LieroSprites sprites;
	private final byte[] fb = new byte[SCREEN_W * SCREEN_H];
	private final int[] rgbBuf = new int[SCREEN_W * SCREEN_H];
	private final int[] activePal = new int[256];
	private final BufferedImage screen = new BufferedImage(SCREEN_W, SCREEN_H, BufferedImage.TYPE_INT_RGB);
	private final int[] camX = new int[2];
	private final int[] camY = new int[2];

	public LieroRenderer(LieroExeData exe, LieroSprites sprites) {
		this.exe = exe;
		this.sprites = sprites;
		System.arraycopy(exe.paletteRgb, 0, activePal, 0, 256);
		// Classic Liero worm palette colors: P1 vibrant blue (30..34), P2 vibrant crimson/orange (39..43)
		applyWormPalette(30, 56, 130, 248);
		applyWormPalette(39, 238, 72, 54);
	}

	private void applyWormPalette(int baseIdx, int r, int g, int b) {
		double[] scales = {0.42, 0.65, 0.85, 1.0, 1.25};
		for (int i = 0; i < 5; i++) {
			int cr = Math.min(255, (int) (r * scales[i]));
			int cg = Math.min(255, (int) (g * scales[i]));
			int cb = Math.min(255, (int) (b * scales[i]));
			activePal[baseIdx + i] = (cr << 16) | (cg << 8) | cb;
		}
	}

	public void render(Graphics2D g, int outW, int outH, LieroEngine eng, boolean overviewMode) {
		Arrays.fill(fb, (byte) 0);

		if (overviewMode) {
			drawOverview(eng);
		} else {
			updateCamera(eng, 0);
			updateCamera(eng, 1);
			int shakeX = eng.screenShake > 0 ? (eng.rng.nextInt(eng.screenShake * 2 + 1) - eng.screenShake) / 2 : 0;
			int shakeY = eng.screenShake > 0 ? (eng.rng.nextInt(eng.screenShake * 2 + 1) - eng.screenShake) / 2 : 0;
			drawViewport(eng, 0, 0, 0, VIEW_W, VIEW_H, clampCamX(camX[0] + shakeX), clampCamY(camY[0] + shakeY));
			drawViewport(eng, 1, 162, 0, VIEW_W, VIEW_H, clampCamX(camX[1] + shakeX), clampCamY(camY[1] + shakeY));
			// Center divider line
			fillRect(158, 0, 4, VIEW_H, 0);
			fillRect(159, 0, 2, VIEW_H, 8);
		}

		drawHud(eng, overviewMode);

		// Convert 8-bit paletted framebuffer to RGB with optional explosion flash
		int flash = Math.min(8, eng.screenFlash);
		for (int i = 0; i < fb.length; i++) {
			int rgb = activePal[fb[i] & 0xFF];
			if (flash > 0) {
				int r = Math.min(255, ((rgb >> 16) & 0xFF) + flash * 18);
				int gr = Math.min(255, ((rgb >> 8) & 0xFF) + flash * 18);
				int b = Math.min(255, (rgb & 0xFF) + flash * 16);
				rgb = (r << 16) | (gr << 8) | b;
			}
			rgbBuf[i] = rgb;
		}
		screen.setRGB(0, 0, SCREEN_W, SCREEN_H, rgbBuf, 0, SCREEN_W);

		// Letterbox-fit 320x200 with crisp nearest-neighbor scaling
		g.setColor(Color.BLACK);
		g.fillRect(0, 0, outW, outH);
		double scale = Math.min((double) outW / SCREEN_W, (double) outH / SCREEN_H);
		int dw = Math.max(1, (int) Math.round(SCREEN_W * scale));
		int dh = Math.max(1, (int) Math.round(SCREEN_H * scale));
		int dx = (outW - dw) / 2;
		int dy = (outH - dh) / 2;
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.drawImage(screen, dx, dy, dw, dh, null);
	}

	private void updateCamera(LieroEngine eng, int idx) {
		LieroEngine.Worm w = eng.worms[idx];
		int targetX = (w.x >> LieroEngine.FIXED_SHIFT) - VIEW_W / 2;
		int targetY = (w.y >> LieroEngine.FIXED_SHIFT) - VIEW_H / 2;
		camX[idx] = clampCamX(targetX);
		camY[idx] = clampCamY(targetY);
	}

	private static int clampCamX(int x) {
		return Math.max(0, Math.min(LieroLevel.WIDTH - VIEW_W, x));
	}

	private static int clampCamY(int y) {
		return Math.max(0, Math.min(LieroLevel.HEIGHT - VIEW_H, y));
	}

	private void drawOverview(LieroEngine eng) {
		for (int sy = 0; sy < VIEW_H; sy++) {
			int ly = (sy * LieroLevel.HEIGHT) / VIEW_H;
			int sRow = sy * SCREEN_W;
			int lRow = ly * LieroLevel.WIDTH;
			for (int sx = 0; sx < SCREEN_W; sx++) {
				int lx = (sx * LieroLevel.WIDTH) / SCREEN_W;
				fb[sRow + sx] = eng.level.pixels[lRow + lx];
			}
		}
		for (LieroEngine.Worm w : eng.worms) {
			if (!w.visible) continue;
			int sx = ((w.x >> LieroEngine.FIXED_SHIFT) * SCREEN_W) / LieroLevel.WIDTH;
			int sy = ((w.y >> LieroEngine.FIXED_SHIFT) * VIEW_H) / LieroLevel.HEIGHT;
			blitClipped(sprites.worm[w.index][w.direction][w.currentFrame], 16, 16, sx - 8, sy - 8, 0, 0, SCREEN_W, VIEW_H);
		}
		for (LieroEngine.WObject o : eng.wObjects) {
			int sx = ((o.x >> LieroEngine.FIXED_SHIFT) * SCREEN_W) / LieroLevel.WIDTH;
			int sy = ((o.y >> LieroEngine.FIXED_SHIFT) * VIEW_H) / LieroLevel.HEIGHT;
			putPixelClipped(sx, sy, 15, 0, 0, SCREEN_W, VIEW_H);
		}
		for (LieroEngine.SObject s : eng.sObjects) {
			LieroExeData.SObjectType st = exe.sObjects[s.id];
			int sx = (s.x * SCREEN_W) / LieroLevel.WIDTH;
			int sy = (s.y * VIEW_H) / LieroLevel.HEIGHT;
			int f = Math.min(sprites.large.length - 1, st.startFrame + s.curFrame);
			blitClipped(sprites.large[f], 16, 16, sx - 8, sy - 8, 0, 0, SCREEN_W, VIEW_H);
		}
	}

	private void drawViewport(LieroEngine eng, int ownerIdx, int vx, int vy, int vw, int vh, int cx, int cy) {
		// 1. Copy destructible level slice
		for (int y = 0; y < vh; y++) {
			int srcRow = (cy + y) * LieroLevel.WIDTH + cx;
			int dstRow = (vy + y) * SCREEN_W + vx;
			System.arraycopy(eng.level.pixels, srcRow, fb, dstRow, vw);
		}

		// 2. Blood / BObjects
		for (LieroEngine.BObject b : eng.bObjects) {
			int px = (b.x >> LieroEngine.FIXED_SHIFT) - cx + vx;
			int py = (b.y >> LieroEngine.FIXED_SHIFT) - cy + vy;
			putPixelClipped(px, py, b.colour, vx, vy, vx + vw, vy + vh);
		}

		// 3. Bonuses
		for (LieroEngine.Bonus b : eng.bonuses) {
			int px = (b.x >> LieroEngine.FIXED_SHIFT) - cx + vx - 3;
			int py = (b.y >> LieroEngine.FIXED_SHIFT) - cy + vy - 3;
			int sprIdx = (b.frame == 1) ? 105 : 104;
			blitClipped(sprites.small[sprIdx], 7, 7, px, py, vx, vy, vx + vw, vy + vh);
		}

		// 4. Worms + Ninja Ropes + Laser Sights + Crosshairs
		for (LieroEngine.Worm w : eng.worms) {
			if (!w.visible) continue;
			int wx = (w.x >> LieroEngine.FIXED_SHIFT) - cx + vx;
			int wy = (w.y >> LieroEngine.FIXED_SHIFT) - cy + vy;

			// Ninja rope
			if (w.rope.out) {
				int rx = (w.rope.x >> LieroEngine.FIXED_SHIFT) - cx + vx;
				int ry = (w.rope.y >> LieroEngine.FIXED_SHIFT) - cy + vy;
				drawRopeLine(wx, wy, rx, ry, vx, vy, vx + vw, vy + vh);
				blitClipped(sprites.large[84], 16, 16, rx - 8, ry - 8, vx, vy, vx + vw, vy + vh);
			}

			// Upright worm sprite with subtle drop shadow
			byte[] wSpr = sprites.worm[w.index][w.direction][w.currentFrame];
			blitShadowClipped(wSpr, 16, 16, wx - 10, wy - 5, vx, vy, vx + vw, vy + vh);
			blitClipped(wSpr, 16, 16, wx - 7, wy - 8, vx, vy, vx + vw, vy + vh);

			// Muzzle flash fire cone
			if (w.fireConeActive) {
				int angIdx = eng.aimToSpriteAngle(w);
				blitClipped(sprites.fireCone[w.direction][angIdx], 16, 16, wx - 7, wy - 8, vx, vy, vx + vw, vy + vh);
			}

			// Crosshair & laser sight for this viewport's owner worm
			if (w.index == ownerIdx) {
				int ang = (w.aimingAngle >> LieroEngine.FIXED_SHIFT) & 127;
				int cosA = exe.cosTable(ang);
				int sinA = exe.sinTable(ang);
				LieroExeData.Weapon weap = exe.weapons[w.weapons[w.currentWeapon].id];
				if (weap.laserSight) {
					for (int step = 6; step < 96; step += 2) {
						int lx = (w.x >> LieroEngine.FIXED_SHIFT) + ((cosA * step) >> LieroEngine.FIXED_SHIFT);
						int ly = (w.y >> LieroEngine.FIXED_SHIFT) + ((sinA * step) >> LieroEngine.FIXED_SHIFT);
						if (eng.level.isDirtRock(lx, ly)) break;
						putPixelClipped(lx - cx + vx, ly - cy + vy, 80, vx, vy, vx + vw, vy + vh);
					}
				}
				int chX = wx + ((cosA * 16) >> LieroEngine.FIXED_SHIFT);
				int chY = wy + ((sinA * 16) >> LieroEngine.FIXED_SHIFT);
				int chCol = (w.index == 0) ? 33 : 42;
				putPixelClipped(chX - 2, chY, chCol, vx, vy, vx + vw, vy + vh);
				putPixelClipped(chX + 2, chY, chCol, vx, vy, vx + vw, vy + vh);
				putPixelClipped(chX, chY - 2, chCol, vx, vy, vx + vw, vy + vh);
				putPixelClipped(chX, chY + 2, chCol, vx, vy, vx + vw, vy + vh);
			}
		}

		// 5. NObjects (secondary projectiles, splinters, shells)
		for (LieroEngine.NObject n : eng.nObjects) {
			LieroExeData.NObjectType nt = exe.nObjects[n.id];
			int px = (n.x >> LieroEngine.FIXED_SHIFT) - cx + vx;
			int py = (n.y >> LieroEngine.FIXED_SHIFT) - cy + vy;
			if (nt.startFrame > 0 && nt.startFrame < sprites.small.length) {
				blitClipped(sprites.small[nt.startFrame], 7, 7, px - 3, py - 3, vx, vy, vx + vw, vy + vh);
			} else {
				int col = n.colour != 0 ? n.colour : 15;
				putPixelClipped(px, py, col, vx, vy, vx + vw, vy + vh);
				putPixelClipped(px + 1, py, col, vx, vy, vx + vw, vy + vh);
			}
		}

		// 6. WObjects (weapon projectiles)
		for (LieroEngine.WObject o : eng.wObjects) {
			LieroExeData.Weapon w = exe.weapons[o.id];
			int px = (o.x >> LieroEngine.FIXED_SHIFT) - cx + vx;
			int py = (o.y >> LieroEngine.FIXED_SHIFT) - cy + vy;
			if (w.startFrame >= 0 && w.startFrame + o.curFrame < sprites.small.length) {
				byte[] spr = sprites.small[w.startFrame + o.curFrame];
				if (w.shadow) {
					blitShadowClipped(spr, 7, 7, px - 5, py - 1, vx, vy, vx + vw, vy + vh);
				}
				blitClipped(spr, 7, 7, px - 3, py - 3, vx, vy, vx + vw, vy + vh);
			} else {
				int col = w.colourBullets != 0 ? w.colourBullets : 15;
				putPixelClipped(px, py, col, vx, vy, vx + vw, vy + vh);
				putPixelClipped(px + 1, py, col, vx, vy, vx + vw, vy + vh);
				putPixelClipped(px, py + 1, col, vx, vy, vx + vw, vy + vh);
			}
		}

		// 7. SObjects (explosions, smoke, flashes)
		for (LieroEngine.SObject s : eng.sObjects) {
			LieroExeData.SObjectType st = exe.sObjects[s.id];
			int f = Math.min(sprites.large.length - 1, st.startFrame + s.curFrame);
			int px = s.x - cx + vx - 8;
			int py = s.y - cy + vy - 8;
			blitClipped(sprites.large[f], 16, 16, px, py, vx, vy, vx + vw, vy + vh);
		}
	}

	private void drawHud(LieroEngine eng, boolean overviewMode) {
		fillRect(0, VIEW_H, SCREEN_W, SCREEN_H - VIEW_H, 0);
		fillRect(0, VIEW_H, SCREEN_W, 1, 8);

		drawWormHud(eng, eng.worms[0], 4, VIEW_H + 3, 33);
		drawWormHud(eng, eng.worms[1], 164, VIEW_H + 3, 42);

		// Bottom bar: event banner or controls hint
		String bottom = eng.bannerTimer > 0
				? eng.eventBanner
				: ("WASD+SPC FIRE  Q/E WEAP  R ROPE  C DIG  TAB " + (overviewMode ? "SPLIT" : "MAP"));
		drawText(bottom, 4, SCREEN_H - 9, 7);
	}

	private void drawWormHud(LieroEngine eng, LieroEngine.Worm w, int x, int y, int accentCol) {
		LieroEngine.WormWeapon ww = w.weapons[w.currentWeapon];
		LieroExeData.Weapon weap = exe.weapons[ww.id];
		String tag = w.name + (w.cpu ? " [AI]" : "");
		drawText(tag, x, y, accentCol);
		drawText("K:" + w.kills + " L:" + w.lives, x + 98, y, 7);

		// Health bar
		int barW = 100;
		fillRect(x, y + 9, barW, 4, 1);
		int hpW = Math.max(0, Math.min(barW, (w.health * barW) / Math.max(1, w.maxHealth)));
		int hpCol = (w.health > 50) ? 10 : (w.health > 25 ? 14 : 12);
		if (hpW > 0) fillRect(x, y + 9, hpW, 4, hpCol);
		drawText(String.valueOf(w.health), x + barW + 4, y + 8, 7);

		// Weapon name + ammo/reload bar
		fillRect(x, y + 16, barW, 4, 1);
		if (ww.loadingLeft > 0) {
			int total = Math.max(1, weap.loadingTime);
			int prog = ((total - ww.loadingLeft) * barW) / total;
			fillRect(x, y + 16, Math.max(1, prog), 4, 14);
			drawText("RELOAD", x + barW + 4, y + 15, 14);
		} else {
			int maxA = Math.max(1, weap.ammo);
			int ammoW = (ww.ammo * barW) / maxA;
			fillRect(x, y + 16, Math.max(1, ammoW), 4, 11);
			drawText(String.valueOf(ww.ammo), x + barW + 4, y + 15, 11);
		}
		drawText((w.currentWeapon + 1) + ":" + weap.name, x, y + 22, 15);
	}

	private void drawRopeLine(int x0, int y0, int x1, int y1, int cx1, int cy1, int cx2, int cy2) {
		int dx = Math.abs(x1 - x0);
		int dy = Math.abs(y1 - y0);
		int steps = Math.max(1, Math.max(dx, dy));
		int colSpan = Math.max(1, exe.nrColourEnd - exe.nrColourBegin + 1);
		for (int i = 0; i <= steps; i++) {
			int px = x0 + (x1 - x0) * i / steps;
			int py = y0 + (y1 - y0) * i / steps;
			int col = exe.nrColourBegin + (i % colSpan);
			putPixelClipped(px, py, col, cx1, cy1, cx2, cy2);
		}
	}

	private void blitClipped(byte[] spr, int w, int h, int dx, int dy, int cx1, int cy1, int cx2, int cy2) {
		for (int y = 0; y < h; y++) {
			int py = dy + y;
			if (py < cy1 || py >= cy2) continue;
			int row = py * SCREEN_W;
			int sRow = y * w;
			for (int x = 0; x < w; x++) {
				int px = dx + x;
				if (px < cx1 || px >= cx2) continue;
				byte c = spr[sRow + x];
				if (c != 0) fb[row + px] = c;
			}
		}
	}

	private void blitShadowClipped(byte[] spr, int w, int h, int dx, int dy, int cx1, int cy1, int cx2, int cy2) {
		for (int y = 0; y < h; y++) {
			int py = dy + y;
			if (py < cy1 || py >= cy2) continue;
			int row = py * SCREEN_W;
			int sRow = y * w;
			for (int x = 0; x < w; x++) {
				int px = dx + x;
				if (px < cx1 || px >= cx2) continue;
				if (spr[sRow + x] != 0) {
					int bg = fb[row + px] & 0xFF;
					if (exe.isSeeShadow(bg)) {
						fb[row + px] = (byte) ((bg + 4) & 0xFF);
					}
				}
			}
		}
	}

	private void putPixelClipped(int x, int y, int col, int cx1, int cy1, int cx2, int cy2) {
		if (x >= cx1 && x < cx2 && y >= cy1 && y < cy2) {
			fb[y * SCREEN_W + x] = (byte) col;
		}
	}

	private void fillRect(int x, int y, int w, int h, int col) {
		int x2 = Math.min(SCREEN_W, x + w);
		int y2 = Math.min(SCREEN_H, y + h);
		for (int py = Math.max(0, y); py < y2; py++) {
			Arrays.fill(fb, py * SCREEN_W + Math.max(0, x), py * SCREEN_W + x2, (byte) col);
		}
	}

	private void drawText(String text, int x, int y, int col) {
		int cx = x;
		for (int i = 0; i < text.length(); i++) {
			int ch = text.charAt(i) & 0xFF;
			if (ch < 2 || ch >= 252) {
				cx += 4;
				continue;
			}
			LieroExeData.FontGlyph g = exe.font[ch - 2];
			for (int py = 0; py < 8; py++) {
				int sy = y + py;
				if (sy < 0 || sy >= SCREEN_H) continue;
				for (int px = 0; px < 7; px++) {
					int sx = cx + px;
					if (sx < 0 || sx >= SCREEN_W) continue;
					if (g.pixels[py * 7 + px] != 0) {
						fb[sy * SCREEN_W + sx] = (byte) col;
					}
				}
			}
			cx += Math.max(3, g.width);
		}
	}
}
