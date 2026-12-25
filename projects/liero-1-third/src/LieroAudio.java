package project;

import compactui.CompactAudio;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.util.Arrays;

/**
 * Hardware Shim #2: SMIX 8-channel 22,050 Hz software mixer playing LIERO.SND samples
 * into CompactUi's shared CompactAudio 44,100 Hz 16-bit stereo PCM output.
 * Gracefully stays silent in headless mode while still allowing deterministic PCM mixing tests.
 */
public final class LieroAudio implements AutoCloseable {

	public static final int CHANNELS = 8;

	private static final class Channel {
		boolean active;
		int soundIdx;
		int id;
		int loopsRemaining; // -1 = infinite loop
		long posFixed; // 16.16 fixed-point index into 22,050 Hz sample (64-bit so samples longer than 32,768 bytes cannot overflow)
	}

	private final LieroSoundBank bank;
	private final Channel[] channels = new Channel[CHANNELS];
	private final CompactAudio output;
	private volatile boolean running;
	private Thread mixerThread;
	private long totalPlayed;

	public LieroAudio(LieroSoundBank bank) {
		this.bank = bank;
		for (int i = 0; i < CHANNELS; i++) {
			channels[i] = new Channel();
		}
		this.output = new CompactAudio("Liero 1⅓");
	}

	public void start() {
		if (running) return;
		if (GraphicsEnvironment.isHeadless() || output.isHeadless()) {
			return;
		}
		output.start();
		if (!output.isActive()) {
			return;
		}
		running = true;
		mixerThread = new Thread(this::mixerLoop, "Liero-SMIX-Audio");
		mixerThread.setDaemon(true);
		mixerThread.start();
	}

	public void play(int sound) {
		play(sound, -1, 0);
	}

	public void play(int sound, int id, int loops) {
		if (bank == null || sound < 0 || sound >= bank.samples.length) return;
		synchronized (channels) {
			for (int i = 0; i < CHANNELS; i++) {
				if (!channels[i].active) {
					playOnLocked(i, sound, id, loops);
					return;
				}
			}
		}
	}

	public void playOn(int channel, int sound, int id, int loops) {
		if (bank == null || sound < 0 || sound >= bank.samples.length) return;
		if (channel < 0 || channel >= CHANNELS) return;
		synchronized (channels) {
			playOnLocked(channel, sound, id, loops);
		}
	}

	private void playOnLocked(int channel, int sound, int id, int loops) {
		byte[] pcm = bank.samples[sound];
		if (pcm == null || pcm.length == 0) return;
		Channel ch = channels[channel];
		ch.active = true;
		ch.soundIdx = sound;
		ch.id = id;
		ch.loopsRemaining = loops;
		ch.posFixed = 0;
		totalPlayed++;
	}

	public void stop(int id) {
		synchronized (channels) {
			for (int i = 0; i < CHANNELS; i++) {
				if (channels[i].active && channels[i].id == id) {
					channels[i].active = false;
				}
			}
		}
	}

	public void stopAll() {
		synchronized (channels) {
			for (int i = 0; i < CHANNELS; i++) {
				channels[i].active = false;
			}
		}
	}

	public boolean isPlaying(int id) {
		synchronized (channels) {
			for (int i = 0; i < CHANNELS; i++) {
				if (channels[i].active && channels[i].id == id) {
					return true;
				}
			}
		}
		return false;
	}

	public long totalPlayed() {
		return totalPlayed;
	}

	/**
	 * Renders {@code frames} stereo 44,100 Hz 16-bit signed LE PCM frames by mixing
	 * all 8 SMIX 22,050 Hz channels (2x linear interpolation).
	 */
	public void renderFrames(byte[] stereo44k, int frames) {
		Arrays.fill(stereo44k, 0, frames * 4, (byte) 0);
		if (bank == null) return;
		synchronized (channels) {
			for (int f = 0; f < frames; f++) {
				int mix = 0;
				for (int c = 0; c < CHANNELS; c++) {
					Channel ch = channels[c];
					if (!ch.active) continue;
					byte[] pcm = bank.samples[ch.soundIdx];
					int idx = (int) (ch.posFixed >> 16);
					if (idx >= pcm.length) {
						if (ch.loopsRemaining == -1) {
							ch.posFixed = 0;
							idx = 0;
						} else if (ch.loopsRemaining > 0) {
							ch.loopsRemaining--;
							ch.posFixed = 0;
							idx = 0;
						} else {
							ch.active = false;
							continue;
						}
					}
					int s0 = pcm[idx];
					int s1 = (idx + 1 < pcm.length) ? pcm[idx + 1] : s0;
					int frac = (int) (ch.posFixed & 0xFFFF);
					int interp = s0 + (((s1 - s0) * frac) >> 16);
					// Authentic SMIX 8-bit signed PCM scaled for 16-bit stereo headroom
					mix += interp * 96;
					// 22,050 Hz -> 44,100 Hz = +0.5 source samples per output frame
					ch.posFixed += 32768;
				}
				if (mix > 32767) mix = 32767;
				else if (mix < -32768) mix = -32768;
				byte lo = (byte) (mix & 0xFF);
				byte hi = (byte) ((mix >> 8) & 0xFF);
				int o = f * 4;
				stereo44k[o] = lo;
				stereo44k[o + 1] = hi;
				stereo44k[o + 2] = lo;
				stereo44k[o + 3] = hi;
			}
		}
	}

	private void mixerLoop() {
		final int frames = 512;
		final byte[] buf = new byte[frames * 4];
		while (running && !output.isClosed()) {
			renderFrames(buf, frames);
			try {
				output.write(buf);
			} catch (IOException ex) {
				output.markFailed(ex);
				break;
			}
		}
	}

	@Override
	public void close() {
		running = false;
		if (mixerThread != null) {
			mixerThread.interrupt();
			mixerThread = null;
		}
		output.close();
	}
}
