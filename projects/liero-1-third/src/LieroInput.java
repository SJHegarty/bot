package project;

import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Hardware Shim #3: DOS keyboard scancode matrix (177 scancodes) matching LIERO.EXE's IRQ1 handler.
 * Maps Java Swing KeyEvent VK_* codes into Liero's exact DOS scancode indices.
 */
public final class LieroInput {

	public static final int DOS_ESC = 1;
	public static final int DOS_BACKSPACE = 14;
	public static final int DOS_TAB = 15;
	public static final int DOS_Q = 16;
	public static final int DOS_W = 17;
	public static final int DOS_E = 18;
	public static final int DOS_R = 19;
	public static final int DOS_T = 20;
	public static final int DOS_Y = 21;
	public static final int DOS_U = 22;
	public static final int DOS_I = 23;
	public static final int DOS_O = 24;
	public static final int DOS_P = 25;
	public static final int DOS_ENTER = 28;
	public static final int DOS_LCTRL = 29;
	public static final int DOS_A = 30;
	public static final int DOS_S = 31;
	public static final int DOS_D = 32;
	public static final int DOS_F = 33;
	public static final int DOS_G = 34;
	public static final int DOS_H = 35;
	public static final int DOS_J = 36;
	public static final int DOS_K = 37;
	public static final int DOS_L = 38;
	public static final int DOS_LSHIFT = 42;
	public static final int DOS_Z = 44;
	public static final int DOS_X = 45;
	public static final int DOS_C = 46;
	public static final int DOS_V = 47;
	public static final int DOS_B = 48;
	public static final int DOS_N = 49;
	public static final int DOS_M = 50;
	public static final int DOS_RSHIFT = 54;
	public static final int DOS_LALT = 56;
	public static final int DOS_SPACE = 57;
	public static final int DOS_F1 = 59;
	public static final int DOS_F2 = 60;
	public static final int DOS_F3 = 61;
	public static final int DOS_F4 = 62;
	public static final int DOS_F5 = 63;
	public static final int DOS_F6 = 64;
	public static final int DOS_F7 = 65;
	public static final int DOS_F8 = 66;
	public static final int DOS_KP_ENTER = 116;
	public static final int DOS_RCTRL = 117;
	public static final int DOS_RALT = 144;
	public static final int DOS_UP = 160;
	public static final int DOS_LEFT = 163;
	public static final int DOS_RIGHT = 165;
	public static final int DOS_DOWN = 168;

	public final boolean[] dosKeys = new boolean[177];
	public final ArrayDeque<Integer> pressedQueue = new ArrayDeque<>();
	private int lastDosKey = 0;

	public void onJavaKey(int keyCode, boolean pressed) {
		int dos = javaToDos(keyCode);
		if (dos > 0 && dos < dosKeys.length) {
			if (pressed && !dosKeys[dos]) {
				pressedQueue.addLast(dos);
				lastDosKey = dos;
			}
			dosKeys[dos] = pressed;
		}
	}

	public boolean testKey(int dosKey) {
		if (dosKey <= 0 || dosKey >= dosKeys.length) return false;
		return dosKeys[dosKey];
	}

	public boolean testKeyOnce(int dosKey) {
		if (dosKey <= 0 || dosKey >= dosKeys.length) return false;
		boolean state = dosKeys[dosKey];
		dosKeys[dosKey] = false;
		return state;
	}

	public void releaseKey(int dosKey) {
		if (dosKey > 0 && dosKey < dosKeys.length) {
			dosKeys[dosKey] = false;
		}
	}

	public void pressKey(int dosKey) {
		if (dosKey > 0 && dosKey < dosKeys.length) {
			dosKeys[dosKey] = true;
			pressedQueue.addLast(dosKey);
			lastDosKey = dosKey;
		}
	}

	public void clearKeys() {
		Arrays.fill(dosKeys, false);
		pressedQueue.clear();
	}

	public int pollKey() {
		Integer k = pressedQueue.pollFirst();
		return k == null ? 0 : k;
	}

	public int lastDosKey() {
		return lastDosKey;
	}

	public static int javaToDos(int vk) {
		return switch (vk) {
			case KeyEvent.VK_ESCAPE -> DOS_ESC;
			case KeyEvent.VK_1 -> 2;
			case KeyEvent.VK_2 -> 3;
			case KeyEvent.VK_3 -> 4;
			case KeyEvent.VK_4 -> 5;
			case KeyEvent.VK_5 -> 6;
			case KeyEvent.VK_6 -> 7;
			case KeyEvent.VK_7 -> 8;
			case KeyEvent.VK_8 -> 9;
			case KeyEvent.VK_9 -> 10;
			case KeyEvent.VK_0 -> 11;
			case KeyEvent.VK_MINUS -> 12;
			case KeyEvent.VK_EQUALS -> 13;
			case KeyEvent.VK_BACK_SPACE -> DOS_BACKSPACE;
			case KeyEvent.VK_TAB -> DOS_TAB;
			case KeyEvent.VK_Q -> DOS_Q;
			case KeyEvent.VK_W -> DOS_W;
			case KeyEvent.VK_E -> DOS_E;
			case KeyEvent.VK_R -> DOS_R;
			case KeyEvent.VK_T -> DOS_T;
			case KeyEvent.VK_Y -> DOS_Y;
			case KeyEvent.VK_U -> DOS_U;
			case KeyEvent.VK_I -> DOS_I;
			case KeyEvent.VK_O -> DOS_O;
			case KeyEvent.VK_P -> DOS_P;
			case KeyEvent.VK_OPEN_BRACKET -> 26;
			case KeyEvent.VK_CLOSE_BRACKET -> 27;
			case KeyEvent.VK_ENTER -> DOS_ENTER;
			case KeyEvent.VK_CONTROL -> DOS_LCTRL;
			case KeyEvent.VK_A -> DOS_A;
			case KeyEvent.VK_S -> DOS_S;
			case KeyEvent.VK_D -> DOS_D;
			case KeyEvent.VK_F -> DOS_F;
			case KeyEvent.VK_G -> DOS_G;
			case KeyEvent.VK_H -> DOS_H;
			case KeyEvent.VK_J -> DOS_J;
			case KeyEvent.VK_K -> DOS_K;
			case KeyEvent.VK_L -> DOS_L;
			case KeyEvent.VK_SEMICOLON -> 39;
			case KeyEvent.VK_QUOTE -> 40;
			case KeyEvent.VK_BACK_QUOTE -> 41;
			case KeyEvent.VK_SHIFT -> DOS_LSHIFT;
			case KeyEvent.VK_BACK_SLASH -> 43;
			case KeyEvent.VK_Z -> DOS_Z;
			case KeyEvent.VK_X -> DOS_X;
			case KeyEvent.VK_C -> DOS_C;
			case KeyEvent.VK_V -> DOS_V;
			case KeyEvent.VK_B -> DOS_B;
			case KeyEvent.VK_N -> DOS_N;
			case KeyEvent.VK_M -> DOS_M;
			case KeyEvent.VK_COMMA -> 51;
			case KeyEvent.VK_PERIOD -> 52;
			case KeyEvent.VK_SLASH -> 53;
			case KeyEvent.VK_ALT -> DOS_LALT;
			case KeyEvent.VK_SPACE -> DOS_SPACE;
			case KeyEvent.VK_F1 -> DOS_F1;
			case KeyEvent.VK_F2 -> DOS_F2;
			case KeyEvent.VK_F3 -> DOS_F3;
			case KeyEvent.VK_F4 -> DOS_F4;
			case KeyEvent.VK_F5 -> DOS_F5;
			case KeyEvent.VK_F6 -> DOS_F6;
			case KeyEvent.VK_F7 -> DOS_F7;
			case KeyEvent.VK_F8 -> DOS_F8;
			case KeyEvent.VK_F9 -> 67;
			case KeyEvent.VK_F10 -> 68;
			case KeyEvent.VK_UP -> DOS_UP;
			case KeyEvent.VK_DOWN -> DOS_DOWN;
			case KeyEvent.VK_LEFT -> DOS_LEFT;
			case KeyEvent.VK_RIGHT -> DOS_RIGHT;
			case KeyEvent.VK_HOME -> 159;
			case KeyEvent.VK_PAGE_UP -> 161;
			case KeyEvent.VK_END -> 167;
			case KeyEvent.VK_PAGE_DOWN -> 169;
			case KeyEvent.VK_INSERT -> 170;
			case KeyEvent.VK_DELETE -> 171;
			default -> 0;
		};
	}

	public static String dosKeyName(int dos) {
		return switch (dos) {
			case DOS_ESC -> "ESC";
			case DOS_BACKSPACE -> "BACKSPACE";
			case DOS_TAB -> "TAB";
			case DOS_ENTER, DOS_KP_ENTER -> "ENTER";
			case DOS_LCTRL -> "L-CTRL";
			case DOS_RCTRL -> "R-CTRL";
			case DOS_LSHIFT -> "L-SHIFT";
			case DOS_RSHIFT -> "R-SHIFT";
			case DOS_LALT -> "L-ALT";
			case DOS_RALT -> "R-ALT";
			case DOS_SPACE -> "SPACE";
			case DOS_UP -> "UP";
			case DOS_DOWN -> "DOWN";
			case DOS_LEFT -> "LEFT";
			case DOS_RIGHT -> "RIGHT";
			case DOS_Q -> "Q";
			case DOS_W -> "W";
			case DOS_E -> "E";
			case DOS_R -> "R";
			case DOS_T -> "T";
			case DOS_Y -> "Y";
			case DOS_U -> "U";
			case DOS_I -> "I";
			case DOS_O -> "O";
			case DOS_P -> "P";
			case DOS_A -> "A";
			case DOS_S -> "S";
			case DOS_D -> "D";
			case DOS_F -> "F";
			case DOS_G -> "G";
			case DOS_H -> "H";
			case DOS_J -> "J";
			case DOS_K -> "K";
			case DOS_L -> "L";
			case DOS_Z -> "Z";
			case DOS_X -> "X";
			case DOS_C -> "C";
			case DOS_V -> "V";
			case DOS_B -> "B";
			case DOS_N -> "N";
			case DOS_M -> "M";
			case DOS_F1 -> "F1";
			case DOS_F2 -> "F2";
			case DOS_F3 -> "F3";
			case DOS_F4 -> "F4";
			case DOS_F5 -> "F5";
			case DOS_F6 -> "F6";
			case DOS_F7 -> "F7";
			case DOS_F8 -> "F8";
			default -> "KEY " + dos;
		};
	}
}
