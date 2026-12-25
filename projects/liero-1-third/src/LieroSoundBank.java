package project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads the 30 authentic 22,050 Hz signed 8-bit PCM sound effects from LIERO.SND (471,754 bytes).
 */
public final class LieroSoundBank {

	public final String[] names;
	public final byte[][] samples;

	private LieroSoundBank(byte[] snd) {
		int count = (snd[0] & 0xFF) | ((snd[1] & 0xFF) << 8);
		this.names = new String[count];
		this.samples = new byte[count][];
		for (int i = 0; i < count; i++) {
			int entry = 2 + i * 16;
			int nameLen = 8;
			while (nameLen > 0 && snd[entry + nameLen - 1] == 0) {
				nameLen--;
			}
			names[i] = new String(snd, entry, nameLen, StandardCharsets.US_ASCII);
			int off = (snd[entry + 8] & 0xFF)
					| ((snd[entry + 9] & 0xFF) << 8)
					| ((snd[entry + 10] & 0xFF) << 16)
					| ((snd[entry + 11] & 0xFF) << 24);
			int len = (snd[entry + 12] & 0xFF)
					| ((snd[entry + 13] & 0xFF) << 8)
					| ((snd[entry + 14] & 0xFF) << 16)
					| ((snd[entry + 15] & 0xFF) << 24);
			if (off >= 0 && len >= 0 && off + len <= snd.length) {
				byte[] pcm = new byte[len];
				System.arraycopy(snd, off, pcm, 0, len);
				samples[i] = pcm;
			} else {
				samples[i] = new byte[0];
			}
		}
	}

	public static LieroSoundBank load(Path sndPath) throws IOException {
		return new LieroSoundBank(Files.readAllBytes(sndPath));
	}

	public int count() {
		return samples.length;
	}
}
