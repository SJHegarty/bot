package project;

/**
 * 1:1 translation of Liero 1.33's 32-bit LCG PRNG (rand.hpp).
 */
public final class LieroRand {

	private static final long A = 69069L;
	private static final long B = 1L;

	private long curSeed;

	public LieroRand() {
		this.curSeed = 0L;
	}

	public LieroRand(long seed) {
		seed(seed);
	}

	public void seed(long newSeed) {
		this.curSeed = ((newSeed & 0xFFFFFFFFL) * 2654435761L) & 0xFFFFFFFFL;
	}

	public long next() {
		curSeed = (A * curSeed + B) & 0xFFFFFFFFL;
		return curSeed;
	}

	/** Current generator state (for saving / restoring around extra draws). */
	public long state() {
		return curSeed;
	}

	/** Restores a generator state previously returned by {@link #state()}. */
	public void restore(long state) {
		this.curSeed = state & 0xFFFFFFFFL;
	}

	public int nextInt(int max) {
		if (max <= 0) return 0;
		long v = next() * (max & 0xFFFFFFFFL);
		return (int) (v >>> 32);
	}

	public int nextInt(int min, int max) {
		if (max <= min) return min;
		return nextInt(max - min) + min;
	}
}
