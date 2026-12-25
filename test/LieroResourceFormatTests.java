import deltavcs.dag.DagEngine;
import studio.InMemoryJavaCompiler;
import studio.ProjectLoader;
import studio.StudioContext;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Liero 1\u2153 named-property resource files: weapons.cfg, nobjects.cfg, sobjects.cfg, misc.cfg and
 * graphics/{palette,tables,font}.cfg under projects/liero-1-third/resources/ replace the former
 * LieroEmbedded*.java sources. Verifies the files load strictly, that every LieroExeData field matches the
 * pre-migration embedded data bit-for-bit (SHA-256 of a canonical dump), and that resources are found both
 * from the working directory and through the generic Studio project-resources classpath support.
 */
final class LieroResourceFormatTests {

	private LieroResourceFormatTests() {}

	/**
	 * SHA-256 of the canonical dump of every public instance field of the pre-migration
	 * LieroExeData.embedded() (LieroEmbeddedWeapons/Objects/Graphics/Misc at Liero 1\u2153 n10).
	 */
	static final String BASELINE_SHA256 = "65be76e6d8a3d0f04aae6dcc50b209795b7ac2ca5ef687f1a2b03c3569431581";

	static final String[] RESOURCE_FILES = {
		"weapons.cfg", "nobjects.cfg", "sobjects.cfg", "misc.cfg",
		"graphics/palette.cfg", "graphics/tables.cfg", "graphics/font.cfg"
	};

	static final String[] EMBEDDED_SOURCES = {
		"LieroEmbeddedWeapons.java", "LieroEmbeddedObjects.java", "LieroEmbeddedGraphics.java", "LieroEmbeddedMisc.java"
	};

	static void canonValue(StringBuilder canon, Object v) throws Exception {
		if (v == null) {
			canon.append("null\n");
			return;
		}
		Class<?> c = v.getClass();
		if (c.isArray()) {
			int n = java.lang.reflect.Array.getLength(v);
			canon.append("[").append(n).append("]\n");
			for (int i = 0; i < n; i++) canonValue(canon, java.lang.reflect.Array.get(v, i));
		} else if (v instanceof String s) {
			canon.append("str:").append(s.length()).append(":");
			for (int i = 0; i < s.length(); i++) canon.append(String.format("%04x", (int) s.charAt(i)));
			canon.append("\n");
		} else if (v instanceof Number || v instanceof Boolean || v instanceof Character) {
			canon.append(v).append("\n");
		} else {
			for (Field f : c.getFields()) {
				if (Modifier.isStatic(f.getModifiers())) continue;
				canon.append(f.getName()).append("=");
				canonValue(canon, f.get(v));
			}
		}
	}

	static String canonicalSha256(Object exe) throws Exception {
		StringBuilder canon = new StringBuilder();
		for (Field f : exe.getClass().getFields()) {
			if (Modifier.isStatic(f.getModifiers())) continue;
			canon.append(f.getName()).append("=");
			canonValue(canon, f.get(exe));
		}
		byte[] h = MessageDigest.getInstance("SHA-256").digest(canon.toString().getBytes(StandardCharsets.UTF_8));
		StringBuilder hex = new StringBuilder();
		for (byte b : h) hex.append(String.format("%02x", b));
		return hex.toString();
	}

	static Object get(Object o, String field) throws Exception {
		return o.getClass().getField(field).get(o);
	}

	static Object weapon(Object exe, int id) throws Exception {
		return ((Object[]) get(exe, "weapons"))[id];
	}

	static void verifyLoadedData(Object exe, String how) throws Exception {
		Object[] weapons = (Object[]) get(exe, "weapons");
		TestSupport.check(weapons.length == 40, how + ": 40 weapons loaded");
		TestSupport.check(((Object[]) get(exe, "nObjects")).length == 24, how + ": 24 nObject types loaded");
		TestSupport.check(((Object[]) get(exe, "sObjects")).length == 14, how + ": 14 sObject types loaded");
		TestSupport.check(((String[]) get(exe, "soundNames")).length == 30, how + ": 30 sound names loaded");
		TestSupport.check(((Object[]) get(exe, "font")).length == 250, how + ": 250 font glyphs loaded");

		Object bazooka = weapon(exe, 3);
		TestSupport.check("BAZOOKA".equals(get(bazooka, "name")) && (Integer) get(bazooka, "parts") == 1,
				how + ": BAZOOKA parts=1");
		Object chaingun = weapon(exe, 1);
		TestSupport.check("CHAINGUN".equals(get(chaingun, "name")) && (Integer) get(chaingun, "delay") == 3,
				how + ": CHAINGUN delay=3");
		Object minigun = weapon(exe, 14);
		TestSupport.check("MINIGUN".equals(get(minigun, "name")) && (Integer) get(minigun, "delay") == 0,
				how + ": MINIGUN delay=0");

		Method cos = exe.getClass().getMethod("cosTable", int.class);
		Method sin = exe.getClass().getMethod("sinTable", int.class);
		int[][] expect = {{0, 0, 65536}, {32, -65536, 0}, {64, 0, -65536}, {96, 65536, 0}};
		for (int[] e : expect) {
			int c = (Integer) cos.invoke(exe, e[0]);
			int s = (Integer) sin.invoke(exe, e[0]);
			TestSupport.check(c == e[1] && s == e[2],
					how + ": cos/sin at angle " + e[0] + " = (" + c + ", " + s + "), expected (" + e[1] + ", " + e[2] + ")");
		}

		int[][] ai = (int[][]) get(exe, "aiParams");
		int[] aiFlat = {120, 120, 50, 50, 80, 300, 400, 20, 20, 20, 20, 80, 60, 1};
		boolean aiOk = ai.length == 2 && ai[0].length == 7 && ai[1].length == 7;
		for (int i = 0; aiOk && i < 2; i++) {
			for (int j = 0; j < 7; j++) aiOk &= ai[i][j] == aiFlat[i * 7 + j];
		}
		TestSupport.check(aiOk, how + ": aiParams match LIERO.EXE");

		Object[] font = (Object[]) get(exe, "font");
		Object g0 = font[0];
		byte[] px = (byte[]) get(g0, "pixels");
		TestSupport.check(px.length == 56 && (Integer) get(g0, "width") == 6, how + ": font glyph 0 is 7x8 with width 6");
		StringBuilder row0 = new StringBuilder();
		for (int i = 0; i < 7; i++) row0.append(Integer.toHexString(px[i] & 0xff));
		TestSupport.check("0888000".contentEquals(row0), how + ": font glyph 0 first pixel row is 0888000 (" + row0 + ")");

		String hash = canonicalSha256(exe);
		TestSupport.check(BASELINE_SHA256.equals(hash),
				how + ": SHA-256 of all LieroExeData fields matches pre-migration embedded data (" + hash + ")");
	}

	static URLClassLoader compileDisk(Path proj) throws Exception {
		Path outDir = Files.createTempDirectory("liero13-resources");
		List<String> args = new ArrayList<>(List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path")));
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) args.add(p.toString());
		}
		JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
		TestSupport.check(jc != null, "system Java compiler available for Liero 1\u2153 sources");
		int rc = jc.run(null, null, null, args.toArray(new String[0]));
		TestSupport.check(rc == 0, "Liero 1\u2153 sources compile for resource format tests");
		return new URLClassLoader(new URL[] {outDir.toUri().toURL()}, LieroResourceFormatTests.class.getClassLoader());
	}

	static Path copyResources(Path from) throws Exception {
		Path to = Files.createTempDirectory("liero13-res-copy").resolve("resources");
		try (Stream<Path> s = Files.walk(from)) {
			for (Path p : s.toList()) {
				Path dst = to.resolve(from.relativize(p).toString());
				if (Files.isDirectory(p)) Files.createDirectories(dst);
				else {
					Files.createDirectories(dst.getParent());
					Files.copy(p, dst);
				}
			}
		}
		return to;
	}

	static String failureOf(Method fromResources, Path dir) throws Exception {
		try {
			fromResources.invoke(null, dir);
			return null;
		} catch (java.lang.reflect.InvocationTargetException e) {
			return String.valueOf(e.getCause());
		}
	}

	static void verifyLieroResources(Path workspaceRoot) throws Exception {
		Path proj = workspaceRoot.resolve("projects").resolve("liero-1-third");
		Path res = proj.resolve("resources");
		for (String f : RESOURCE_FILES) {
			TestSupport.check(Files.isRegularFile(res.resolve(f)), "resource file exists: resources/" + f);
		}
		for (String f : EMBEDDED_SOURCES) {
			TestSupport.check(!Files.exists(proj.resolve("src").resolve(f)), f + " removed from src/");
		}
		try (Stream<Path> s = Files.walk(proj.resolve("src"))) {
			for (Path p : s.filter(p -> p.toString().endsWith(".java")).toList()) {
				String text = Files.readString(p);
				for (String f : EMBEDDED_SOURCES) {
					TestSupport.check(!text.contains(f.replace(".java", "")), p.getFileName() + " no longer references " + f);
				}
			}
		}

		// 1. Disk sources compiled to a temp dir, loaded through embedded() (working-directory lookup).
		URLClassLoader loader = compileDisk(proj);
		Class<?> exeCls = Class.forName("project.LieroExeData", true, loader);
		Object exe = exeCls.getMethod("embedded").invoke(null);
		verifyLoadedData(exe, "disk sources");

		// 2. Explicit resources directory.
		Method fromResources = exeCls.getMethod("fromResources", Path.class);
		verifyLoadedData(fromResources.invoke(null, res), "explicit resources dir");

		// 3. DeltaVCS replay: materialize the HEAD select and compile in memory, as Studio does.
		ProjectLoader.LoadedProject lp = ProjectLoader.load(proj);
		DagEngine.MaterializedState mat = DagEngine.materialize(lp.repo(), lp.repo().headFeatureId());
		for (String f : EMBEDDED_SOURCES) {
			TestSupport.check(!mat.files().containsKey(f), "DeltaVCS HEAD materialization no longer contains " + f);
		}
		TestSupport.check(mat.conflicts().isEmpty(), "DeltaVCS HEAD materialization has no conflicts");
		InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(mat.files());
		TestSupport.check(cr.success(), "DeltaVCS HEAD materialization compiles in memory: " + cr.firstErrorSummary());
		Class<?> memExe = Class.forName("project.LieroExeData", true, cr.classLoader());

		// Before any StudioContext exists, classpath lookup cannot see the project; afterwards it can.
		new StudioContext(proj, 1337L);
		TestSupport.check(StudioContext.projectResourceRoots().contains(res.toAbsolutePath().normalize()),
				"StudioContext registers <projectDir>/resources as a project resource root");
		URL viaLoader = cr.classLoader().getResource("weapons.cfg");
		String viaLoaderText = null;
		if (viaLoader != null) {
			try (java.io.InputStream in = viaLoader.openStream()) {
				viaLoaderText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
		TestSupport.check(viaLoaderText != null && viaLoaderText.equals(Files.readString(res.resolve("weapons.cfg"))),
				"in-memory compiled classes find resources/weapons.cfg on their classpath (" + viaLoader + ")");
		verifyLoadedData(memExe.getMethod("embedded").invoke(null), "DeltaVCS replay in-memory compile");

		// Every DAG node still compiles (older nodes keep their embedded sources).
		for (var fn : lp.repo().features().values()) {
			DagEngine.MaterializedState m = DagEngine.materialize(lp.repo(), fn.id());
			InMemoryJavaCompiler.CompileResult c = InMemoryJavaCompiler.compile(m.files());
			TestSupport.check(c.success(), "Liero 1\u2153 DAG node " + fn.id().value() + " compiles: " + c.firstErrorSummary());
		}

		// 4. Strict parser: unknown, missing, duplicate and malformed properties fail fast.
		Path tmp = copyResources(res);
		Path weapons = tmp.resolve("weapons.cfg");
		String original = Files.readString(weapons);

		Files.writeString(weapons, original.replaceFirst("(?m)^parts = ", "partz = "));
		String err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("unknown property 'partz'"),
				"unknown weapon property name is rejected (" + err + ")");

		Files.writeString(weapons, original.replaceFirst("(?m)^delay = 57\n", ""));
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("missing required property 'delay'"),
				"missing weapon property is rejected (" + err + ")");

		Files.writeString(weapons, original.replaceFirst("(?m)^ammo = 5$", "ammo = 5\nammo = 6"));
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("duplicate property 'ammo'"),
				"duplicate weapon property is rejected (" + err + ")");

		Files.writeString(weapons, original.replaceFirst("(?m)^shadow = true$", "shadow = yes"));
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("must be true or false"),
				"malformed boolean is rejected (" + err + ")");

		Files.writeString(weapons, original.replaceFirst("(?m)^\\[weapon 39\\].*\\n", ""));
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null, "removing a weapon section is rejected (" + err + ")");
		Files.writeString(weapons, original);

		Path nobj = tmp.resolve("nobjects.cfg");
		String norig = Files.readString(nobj);
		Files.writeString(nobj, norig.replaceFirst("(?m)^bloodTrail = ", "bloodTrailX = "));
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("unknown property 'bloodTrailX'"),
				"unknown nobject property name is rejected (" + err + ")");
		Files.writeString(nobj, norig);

		Path misc = tmp.resolve("misc.cfg");
		String morig = Files.readString(misc);
		Files.writeString(misc, morig.replaceFirst("(?m)^wormGravity = ", "wormGravitee = "));
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("unknown property 'wormGravitee'"),
				"unknown misc constant name is rejected (" + err + ")");
		Files.writeString(misc, morig + "\n[extra]\nfoo = 1\n");
		err = failureOf(fromResources, tmp);
		TestSupport.check(err != null && err.contains("unknown section [extra]"),
				"unknown misc section is rejected (" + err + ")");
		Files.writeString(misc, morig);

		verifyLoadedData(fromResources.invoke(null, tmp), "restored copy");
		System.out.println("Liero 1\u2153 named resource format: parity with pre-migration embedded data and strict parsing verified");
	}
}
