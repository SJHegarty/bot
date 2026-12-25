import studio.CompactUiStudio;

import java.nio.file.Path;

/**
 * Generic entry point for CompactUi Studio (Java 21, zero external dependencies).
 *
 * Modes:
 *   java -cp out Main                                Launch interactive Swing GUI
 *   java -cp out Main --open <projectDir>            Open a specific project directory in GUI
 *   java -cp out Main --test                         Point to the test runner (suites live under test/, run via TestRunner)
 *   java -cp out Main --render <projectDir> <out.png> Render headless preview PNG of any project
 */
public final class Main {

	private Main() {}

	public static void main(String[] args) throws Exception {
		Path workspaceRoot = Path.of(".").toAbsolutePath().normalize();

		if (args.length > 0 && "--test".equals(args[0])) {
			runTestsIfAvailable(args);
			return;
		}

		if (args.length >= 3 && "--render".equals(args[0])) {
			Path projDir = Path.of(args[1]).toAbsolutePath().normalize();
			Path out = Path.of(args[2]);
			CompactUiStudio studio = new CompactUiStudio(workspaceRoot, projDir);
			studio.renderPreviewPng(out);
			System.out.println("Rendered preview for " + studio.project().name() + " -> " + out.toAbsolutePath());
			return;
		}

		Path openDir = (args.length >= 2 && "--open".equals(args[0]))
				? Path.of(args[1]).toAbsolutePath().normalize()
				: null;
		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, openDir);
		studio.launchGui();
	}

	/**
	 * Test suites live under test/ and are not part of the production sources. If TestRunner is on the
	 * classpath (e.g. java -cp out:out-test Main --test) delegate to it; otherwise explain how to run it.
	 */
	private static void runTestsIfAvailable(String[] args) {
		try {
			Class<?> runner = Class.forName("TestRunner");
			String[] rest = java.util.Arrays.copyOfRange(args, 1, args.length);
			runner.getMethod("main", String[].class).invoke(null, (Object) rest);
		} catch (ClassNotFoundException missing) {
			System.err.println("Tests are kept outside src/ under test/. Compile and run them with:");
			System.err.println("  javac -Xlint:all -d out $(find src -name '*.java')");
			System.err.println("  javac -Xlint:all -cp out -d out-test $(find test -name '*.java')");
			System.err.println("  java -Djava.awt.headless=true -cp out:out-test TestRunner");
			System.exit(2);
		} catch (ReflectiveOperationException ex) {
			ex.printStackTrace();
			System.exit(1);
		}
	}
}
