import deltavcs.dag.DagEngine;
import deltavcs.dag.PatchEngine;
import deltavcs.model.FeatureComment;
import deltavcs.model.FeatureDag;
import deltavcs.model.FeatureType;
import deltavcs.model.LinePatch;
import deltavcs.model.PlannedFeature;
import deltavcs.store.RepoStore;
import deltavcs.model.BugFix;
import deltavcs.model.DeltaCommit;
import deltavcs.model.FeatureNode;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.replay.CommitReplayer;
import deltavcs.replay.KeystrokeRecorder;
import studio.CompactUiStudio;
import studio.DagPanel;
import studio.InMemoryJavaCompiler;
import studio.ProjectLoader;
import studio.StudioApp;
import studio.StudioContext;
import studio.UiBuilderModel;
import compactui.CompactUi;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Audio mixer scoring and open-fallback checks across discovered audio projects.
 * Extracted from src/Main.java so production sources ship no test code.
 */
final class CompactUiAudioTests {

	private CompactUiAudioTests() {}

	static void verifyAudioMixerScoring(Path workspaceRoot) throws Exception {
		int checkedAudioProjects = 0;
		for (Path projDir : ProjectLoader.discoverProjects(workspaceRoot)) {
			if (projDir.equals(workspaceRoot)) continue;
			ProjectLoader.LoadedProject proj = ProjectLoader.load(projDir);
			DagEngine.MaterializedState mat = DagEngine.materialize(proj.repo(), proj.repo().headFeatureId());
			InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(mat.files());
			TestSupport.check(cr.success(), "Audio/view check compile failed for " + proj.name());
			StudioApp app = cr.instantiateApp(proj.entryClass());
			app.init(new StudioContext(proj.dir(), 1337L));
			JComponent view = app.createView();
			if (view instanceof CompactUi.DockDesktop dd) {
				// Blank App is intentionally a bare, empty frame (no dock panels) when run.
				if (!"Blank App".equals(proj.name())) {
					TestSupport.check(!dd.panels().isEmpty(), "Dockable app " + proj.name() + " exposes >= 1 dockable panel");
				}
			}
			app.dispose();
			try {
				Class<?> audioCls = cr.classLoader().loadClass("project.SynthAudio");
				Method score = audioCls.getMethod("scoreMixerInfo", String.class, String.class);
				int pulseScore = (Integer) score.invoke(null, "PulseAudio Mixer", "PulseAudio Sound Server");
				int defScore = (Integer) score.invoke(null, "default [default]", "Direct Audio Device: default");
				int hwScore = (Integer) score.invoke(null, "Card0 [plughw:0,0]", "Direct Audio Device: HDA Intel");
				int portScore = (Integer) score.invoke(null, "Port PCH [hw:0]", "Port Mixer");
				TestSupport.check(pulseScore > hwScore && defScore > hwScore && hwScore > portScore,
						"Mixer scoring must prefer OS software/default mixer over raw hw: device");
				checkedAudioProjects++;
			} catch (ClassNotFoundException ignored) {
			}
		}
		TestSupport.check(checkedAudioProjects >= 1, "Verified OS system mixer preference on at least 1 audio project");
		System.out.println("[PASS] Audio system-mixer preference (Pulse/PipeWire/default > hw:/DirectAudio) & DockDesktop view verified");
		verifyAudioOpenFallback(workspaceRoot);
	}

	static void verifyAudioOpenFallback(Path workspaceRoot) throws Exception {
		boolean checked = false;
		for (Path projDir : ProjectLoader.discoverProjects(workspaceRoot)) {
			if (projDir.equals(workspaceRoot)) continue;
			ProjectLoader.LoadedProject proj = ProjectLoader.load(projDir);
			DagEngine.MaterializedState mat = DagEngine.materialize(proj.repo(), proj.repo().headFeatureId());
			InMemoryJavaCompiler.CompileResult cr = InMemoryJavaCompiler.compile(mat.files());
			TestSupport.check(cr.success(), "Audio fallback check compile failed for " + proj.name());
			Class<?> audioCls;
			try {
				audioCls = cr.classLoader().loadClass("project.SynthAudio");
			} catch (ClassNotFoundException ignored) {
				continue;
			}
			Method fallback;
			try {
				fallback = audioCls.getMethod("openWithFallback", List.class);
			} catch (NoSuchMethodException ignored) {
				continue;
			}
			Class<?> openerCls = Class.forName("project.SynthAudio$LineOpener", true, cr.classLoader());
			boolean[] secondTried = {false};
			Object failing = Proxy.newProxyInstance(cr.classLoader(), new Class<?>[]{openerCls}, (proxy, method, args) -> {
				if (method.getName().equals("open")) {
					throw new javax.sound.sampled.LineUnavailableException("candidate 1 busy");
				}
				return null;
			});
			javax.sound.sampled.SourceDataLine opened = (javax.sound.sampled.SourceDataLine) Proxy.newProxyInstance(
					cr.classLoader(),
					new Class<?>[]{javax.sound.sampled.SourceDataLine.class},
					(proxy, method, args) -> {
						if (method.getName().equals("isOpen")) return true;
						Class<?> rt = method.getReturnType();
						if (rt == boolean.class) return false;
						if (rt == int.class) return 0;
						if (rt == long.class) return 0L;
						if (rt == float.class) return 0f;
						return null;
					});
			Object succeeding = Proxy.newProxyInstance(cr.classLoader(), new Class<?>[]{openerCls}, (proxy, method, args) -> {
				if (method.getName().equals("open")) {
					secondTried[0] = true;
					return opened;
				}
				return null;
			});
			Object result = fallback.invoke(null, List.of(failing, succeeding));
			Object line = result.getClass().getMethod("line").invoke(result);
			int index = (Integer) result.getClass().getMethod("index").invoke(result);
			TestSupport.check(secondTried[0], "openWithFallback must try candidate #2 after candidate #1 throws LineUnavailableException");
			TestSupport.check(line == opened && index == 1, "openWithFallback should return candidate #2, index=" + index);
			checked = true;
		}
		TestSupport.check(checked, "Verified audio open fallback on at least 1 audio project");
		System.out.println("[PASS] Audio open fallback: candidate #1 LineUnavailableException falls through to candidate #2");
	}
}
