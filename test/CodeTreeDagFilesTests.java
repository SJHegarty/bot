import compactui.CompactUi;
import deltavcs.dag.DagEngine;
import deltavcs.model.NodeId;
import deltavcs.model.RepoState;
import deltavcs.store.RepoStore;
import studio.CompactUiStudio;
import studio.ProjectLoader;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * CODE tab file tree: every project's {@code .deltavcs/} directory and files (FEATURES.idx, FEATURE_DAG.dvcs,
 * features/*.dvcs, ...) are listed next to src/ and resources/ files, open in the code editor with their real
 * content and 4-space tab stops, save back to disk, and never leak into workingFiles, DAG materialization or commits.
 */
public final class CodeTreeDagFilesTests {

	private CodeTreeDagFilesTests() {}

	public static void verifyDeltaVcsFilesInCodeTree(Path workspaceRoot) throws Exception {
		System.out.println("--- CODE tree: project .deltavcs/ files browsable, openable and editable ---");

		// 1. ProjectLoader exposes .deltavcs files separately from the working tree.
		for (Path dir : List.of(workspaceRoot, workspaceRoot.resolve("projects").resolve("liero-1-third"))) {
			Map<String, String> meta = ProjectLoader.readDeltaVcsFiles(dir);
			Map<String, String> work = ProjectLoader.readWorkingTree(dir);
			TestSupport.check(meta.containsKey(".deltavcs/FEATURES.idx") && meta.containsKey(".deltavcs/FEATURE_DAG.dvcs"),
					dir.getFileName() + ": readDeltaVcsFiles lists FEATURES.idx and FEATURE_DAG.dvcs");
			TestSupport.check(meta.keySet().stream().anyMatch(k -> k.startsWith(".deltavcs/features/") && k.endsWith(".dvcs")),
					dir.getFileName() + ": readDeltaVcsFiles lists features/*.dvcs");
			TestSupport.check(work.keySet().stream().noneMatch(ProjectLoader::isDeltaVcsKey),
					dir.getFileName() + ": readWorkingTree (DAG working tree) still excludes .deltavcs files");
			TestSupport.check(meta.get(".deltavcs/FEATURE_DAG.dvcs").equals(Files.readString(dir.resolve(".deltavcs/FEATURE_DAG.dvcs"), StandardCharsets.UTF_8)),
					dir.getFileName() + ": .deltavcs content read verbatim");
		}
		TestSupport.check(ProjectLoader.deltaVcsPath(workspaceRoot, ".deltavcs/../project.properties") == null,
				"deltaVcsPath rejects keys escaping .deltavcs/");
		TestSupport.check(!ProjectLoader.isDeltaVcsKey("studio/CompactUiStudio.java") && !ProjectLoader.isDeltaVcsKey("resources/.deltavcs/x"),
				"Only .deltavcs/ keys are DeltaVCS metadata keys");

		// 2. Root Studio project and the liero-1-third subproject in the CODE tree.
		CompactUiStudio studio = new CompactUiStudio(workspaceRoot, workspaceRoot);
		JPanel[] rootHolder = new JPanel[1];
		SwingUtilities.invokeAndWait(() -> rootHolder[0] = studio.buildStudioUi());
		JPanel root = rootHolder[0];
		for (Path dir : List.of(workspaceRoot, workspaceRoot.resolve("projects").resolve("liero-1-third"))) {
			String label = dir.equals(workspaceRoot) ? "root Studio" : "projects/liero-1-third";
			SwingUtilities.invokeAndWait(() -> {
				try {
					studio.openProject(dir);
					studio.switchTab("CODE");
				} catch (Exception ex) {
					throw new RuntimeException(ex);
				}
				root.setSize(1360, 820);
				CompactUi.layoutTree(root);
			});
			TestSupport.check(studio.isExplorerVisible(), label + ": CODE shows the project file tree");

			List<String> treeKeys = treeFileKeys(studio.fileTree().roots());
			List<String> expectedMeta = new ArrayList<>(ProjectLoader.readDeltaVcsFiles(dir).keySet());
			TestSupport.check(treeKeys.contains(".deltavcs/FEATURES.idx"), label + ": CODE tree lists .deltavcs/FEATURES.idx");
			TestSupport.check(treeKeys.contains(".deltavcs/FEATURE_DAG.dvcs"), label + ": CODE tree lists .deltavcs/FEATURE_DAG.dvcs");
			List<String> featureFiles = expectedMeta.stream().filter(k -> k.startsWith(".deltavcs/features/") && k.endsWith(".dvcs")).toList();
			TestSupport.check(!featureFiles.isEmpty() && treeKeys.containsAll(featureFiles),
					label + ": CODE tree lists every .deltavcs/features/*.dvcs (" + featureFiles.size() + " files)");
			TestSupport.check(treeKeys.containsAll(expectedMeta), label + ": CODE tree lists every .deltavcs file " + expectedMeta.size());
			TestSupport.check(treeKeys.containsAll(studio.workingFiles().keySet()), label + ": CODE tree still lists every src/working-tree file");
			TestSupport.check(treeDirLabels(studio.fileTree().roots()).contains(".deltavcs/") && treeDirLabels(studio.fileTree().roots()).contains("features/"),
					label + ": CODE tree shows .deltavcs/ and .deltavcs/features/ folders");
			TestSupport.check(studio.workingFiles().keySet().stream().noneMatch(ProjectLoader::isDeltaVcsKey),
					label + ": workingFiles stays free of .deltavcs keys");
			if (dir.equals(workspaceRoot)) {
				TestSupport.check(studio.lastCompile() != null && studio.lastCompile().success(), label + ": project still compiles with .deltavcs files shown");
			} else {
				// Another worker may be mid-edit on a subproject; only require that showing .deltavcs files adds no compile inputs.
				TestSupport.check(studio.workingFiles().keySet().stream().noneMatch(k -> k.startsWith(".deltavcs")),
						label + ": compile inputs (workingFiles) contain no .deltavcs files");
			}

			// Opening .deltavcs files loads their real content into the editor.
			for (String key : List.of(".deltavcs/FEATURES.idx", ".deltavcs/FEATURE_DAG.dvcs", featureFiles.get(featureFiles.size() - 1))) {
				String disk = Files.readString(ProjectLoader.deltaVcsPath(dir, key), StandardCharsets.UTF_8);
				SwingUtilities.invokeAndWait(() -> studio.openCodeFile(key));
				TestSupport.check(key.equals(studio.activeFile()), label + ": opening " + key + " makes it the active file, got " + studio.activeFile());
				TestSupport.check(disk.equals(studio.codeEditorText()), label + ": editor shows the real content of " + key);
				JTextComponent ed = (JTextComponent) studio.codeEditorWidget();
				TestSupport.check(disk.equals(ed.getText().replace("\r\n", "\n")), label + ": editor widget text equals disk for " + key);
			}
			CompactUi.TextArea area = findTextArea(root);
			TestSupport.check(area != null && area.tabSize() == 4 && area.tabStopsApplied(),
					label + ": code editor renders tabs as 4 spaces while showing .deltavcs files");
			TestSupport.check(studio.workingFiles().keySet().stream().noneMatch(ProjectLoader::isDeltaVcsKey),
					label + ": opening .deltavcs files does not add them to workingFiles");

			// Switching back to a source file restores its content.
			String src = studio.workingFiles().keySet().iterator().next();
			SwingUtilities.invokeAndWait(() -> studio.openCodeFile(src));
			TestSupport.check(src.equals(studio.activeFile()) && studio.workingFiles().get(src).equals(studio.codeEditorText()),
					label + ": switching back to " + src + " shows the source again");

			// Checkout keeps .deltavcs files listed and does not materialize them.
			NodeId head = studio.checkedOutNode();
			SwingUtilities.invokeAndWait(() -> studio.checkout(head));
			TestSupport.check(treeFileKeys(studio.fileTree().roots()).containsAll(expectedMeta), label + ": .deltavcs files still listed after checkout");
			Map<String, String> materialized = DagEngine.materialize(studio.repo(), head).files();
			TestSupport.check(materialized.keySet().stream().noneMatch(ProjectLoader::isDeltaVcsKey),
					label + ": DAG materialization contains no .deltavcs files");
		}

		// 3. Editing a .deltavcs file in a scratch copy saves cleanly to disk and survives a later commit.
		Path scratch = Files.createTempDirectory("code-tree-dvcs-");
		Path proj = scratch.resolve("proj");
		ProjectLoader.createBlankProject(proj, "Scratch");
		CompactUiStudio s2 = new CompactUiStudio(scratch, proj);
		SwingUtilities.invokeAndWait(s2::buildStudioUi);
		String idxKey = ".deltavcs/FEATURES.idx";
		TestSupport.check(s2.codeTreeFiles().contains(idxKey), "Scratch project CODE tree lists " + idxKey);
		SwingUtilities.invokeAndWait(() -> s2.openCodeFile(idxKey));
		String original = Files.readString(proj.resolve(".deltavcs/FEATURES.idx"), StandardCharsets.UTF_8);
		TestSupport.check(original.equals(s2.codeEditorText()), "Scratch FEATURES.idx opened with real content");
		JTextComponent ed2 = (JTextComponent) s2.codeEditorWidget();
		SwingUtilities.invokeAndWait(() -> {
			try {
				s2.editActiveCode(s2.codeEditorText() + "# edited in CODE tab\n");
			} catch (Exception ex) {
				throw new RuntimeException(ex);
			}
		});
		TestSupport.check(s2.workingFiles().keySet().stream().noneMatch(ProjectLoader::isDeltaVcsKey), "Editing a .deltavcs file does not touch workingFiles");
		String srcKey = s2.workingFiles().keySet().iterator().next();
		SwingUtilities.invokeAndWait(() -> s2.openCodeFile(srcKey));
		String saved = Files.readString(proj.resolve(".deltavcs/FEATURES.idx"), StandardCharsets.UTF_8);
		TestSupport.check(saved.equals(original + "# edited in CODE tab\n"), "Leaving an edited .deltavcs file writes it back to disk verbatim, got: " + saved.replace("\n", "\\n"));

		// A normal source edit + commit afterwards must not record .deltavcs files.
		SwingUtilities.invokeAndWait(() -> {
			try {
				s2.editActiveCode(s2.codeEditorText() + "// scratch edit\n");
			} catch (Exception ex) {
				throw new RuntimeException(ex);
			}
		});
		RepoState before = RepoStore.load(proj);
		SwingUtilities.invokeAndWait(() -> s2.commitFeature("scratch/edit", "Scratch edit"));
		RepoState after = RepoStore.load(proj);
		TestSupport.check(after.features().size() == before.features().size() + 1, "Scratch commit recorded");
		boolean anyMetaPatch = after.features().values().stream()
				.flatMap(f -> f.commits().stream())
				.flatMap(c -> c.patches().stream())
				.anyMatch(p -> ProjectLoader.isDeltaVcsKey(p.file()));
		TestSupport.check(!anyMetaPatch, "Commits never contain patches to .deltavcs files (no self-referential DAG)");
		TestSupport.check(s2.workingFiles().get(srcKey).endsWith("// scratch edit\n"), "Source edit landed in workingFiles");
		Map<String, String> mat = DagEngine.materialize(after, after.headFeatureId()).files();
		TestSupport.check(mat.keySet().stream().noneMatch(ProjectLoader::isDeltaVcsKey), "Materialized scratch HEAD has no .deltavcs files");
		System.out.println("CODE tree .deltavcs checks passed");
	}

	/** Types text at the end of the editor the way a user does: one KEY_TYPED event per character. */	private static void typeText(JTextComponent ed, String text) {
		ed.setCaretPosition(ed.getDocument().getLength());
		for (char c : text.toCharArray()) {
			ed.dispatchEvent(new java.awt.event.KeyEvent(ed, java.awt.event.KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0,
					java.awt.event.KeyEvent.VK_UNDEFINED, c));
		}
	}

	private static List<String> treeFileKeys(List<CompactUi.TreeNode<String>> nodes) {
		List<String> out = new ArrayList<>();
		for (CompactUi.TreeNode<String> n : nodes) {
			if (n.value != null) out.add(n.value);
			out.addAll(treeFileKeys(n.children()));
		}
		return out;
	}

	private static List<String> treeDirLabels(List<CompactUi.TreeNode<String>> nodes) {
		List<String> out = new ArrayList<>();
		for (CompactUi.TreeNode<String> n : nodes) {
			if (n.value == null) out.add(n.label);
			out.addAll(treeDirLabels(n.children()));
		}
		return out;
	}

	private static CompactUi.TextArea findTextArea(java.awt.Container c) {
		for (java.awt.Component ch : c.getComponents()) {
			if (ch instanceof CompactUi.TextArea ta) return ta;
			if (ch instanceof java.awt.Container cc) {
				CompactUi.TextArea found = findTextArea(cc);
				if (found != null) return found;
			}
		}
		return null;
	}
}
