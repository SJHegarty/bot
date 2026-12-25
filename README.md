# CompactUi Studio (Java 21, Zero Dependencies)

A pure-Java, self-hosted IDE and workbench, built with no external libraries. It contains:

- **CompactUi Studio** (`src/studio/`): a generic IDE with a live in-memory `javac` compiler (`InMemoryJavaCompiler`), a Visual UI Builder (`UiBuilderPanel`, `UiBuilderModel`), a CODE editor, a DELTA-DAG view (`DagPanel`) and a FEATURES page (`FeaturesPanel`). The Studio itself has no project-specific code.
- **CompactUi** (`src/compactui/`): a Winamp-inspired widget and layout framework with beveled chrome, dockable panels, split panes and scroll views.
- **DeltaVCS** (`src/deltavcs/`): a DAG-based version control system with typed feature nodes, keypress-level edit history, bisect and replay.
- **Execution prototypes** (`src/deltavcs/exec/`, `src/deltavcs/dag/IndentTree.java`): `ExecutionDag`, `ConstraintMapping`, `SignatureResolver`, `CastRegistry` and an indent-tree AST for diff and 3-way merge.
- **Generically discovered projects** (`projects/`): standalone apps that `ProjectLoader` finds from their `project.properties`.

The IDE is itself a self-hosted project. The repo root has its own `project.properties` (`name=CompactUi Studio (Self-Hosted)`) and its own `.deltavcs/` history.

## Quick Start (Build, Run, Test)

Requires JDK 21 or newer. Run these from the repository root:

```bash
mkdir -p out
javac -Xlint:all -d out $(find src -name '*.java')

# Launch the interactive GUI
java -cp out Main

# Open a specific project directly
java -cp out Main --open projects/winamp

# Render a headless preview PNG of any project
java -Djava.awt.headless=true -cp out Main --render projects/liero preview-liero.png

# Build and run the automated verification suites (they live under test/, separate from src/)
javac -Xlint:all -cp out -d out-test $(find test -name '*.java')
java -Djava.awt.headless=true -cp out:out-test TestRunner
```

`java -cp out:out-test Main --test` hands off to `TestRunner`. Without `out-test` on the classpath, `Main --test` prints the commands above.

## Architecture Map

```
.
├── project.properties          # Self-hosted Studio project
├── .deltavcs/                  # Studio's own DeltaVCS history (HEAD, FEATURE_DAG.dvcs, FEATURES.idx, features/*.dvcs)
├── src/
│   ├── Main.java               # CLI: GUI, --open, --render, --test
│   ├── compactui/              # CompactUi framework + platform layer
│   ├── deltavcs/               # DeltaVCS: model, dag, replay, bisect, store, exec
│   └── studio/                 # Generic Studio shell, ProjectLoader, compiler, UI builder
├── test/                       # TestRunner + focused *Tests suites
├── projects/                   # Generically discovered projects
└── media/                      # Recorded demo videos
```

### CompactUi (`src/compactui/`)

`CompactUi` is the Swing-based widget set: `Window`, `DockDesktop` with draggable, shadeable, magnetically dockable `DockPanel`s, `Panel`, `SplitPane`, `ScrollView`, `TabBar`, `TreeView`, `TextArea`, `TextField`, `Dropdown`, `Button`, `Slider`, `Label`, `Readout` and `Canvas`. Widgets are placed at absolute `(x, y, w, h)` coordinates and drawn with the shared bevel and palette helpers.

- **Layout transitions:** `CompactUi.LayoutTransitionHook` is an app-driven hook installed with `setLayoutTransitionHook` (or `Panel.transitionHook`). The app calls `runLayoutTransition` once per frame, and the hook interpolates child bounds, slides split seams, or drives a close/expand wipe. `transitionProgress` (smoothstep) and `interpolateBounds` are helpers for this.
- **Platform layer:** `UiSurface` (drawing and text measurement), `UiNode` (widget base), `UiEvent` (input), `UiScrollView` and `UiSplitPane` are pure Java with no AWT or Swing types. `SwingUiHost` adapts them to `Graphics2D` and a `JComponent`.
- **Audio:** `CompactAudio` is the shared 44.1 kHz 16-bit stereo PCM output. It prefers the OS sound server (`paplay`, `pw-cat`, `aplay -D pulse`) and falls back to Java Sound `SourceDataLine`.

#### Known CompactUi Limitations / Next Steps

- The Swing widget set in `CompactUi.java` still depends on AWT/Swing. Only the `UiSurface`/`UiNode` layer is platform-neutral, so a web `<canvas>` host is designed for but not implemented.
- Widgets use absolute-coordinate placement. There is no general layout manager, anchor or reflow, so resizable panels need app-side repositioning (noted in `projects/grooverack/DOGFOODING.md`).
- There are no tooltips, rotary knobs or momentary pad buttons. Apps draw these on a `Canvas` themselves.
- Some gaps listed in the older `DOGFOODING.md` have since been closed: `CompactAudio`, `Dropdown` and the general `ScrollView` now exist.

### DeltaVCS (`src/deltavcs/`)

- **DAG model (`model/`):** `FeatureNode`s are typed with `FeatureType` (`FOUNDATION`, `FEATURE`, `UI`, `ENGINE`, `TOOLING`, `REFACTOR`, `BUG_FIX`). A `BUG_FIX` is a subfeature whose `parentFeatureId` points at the feature that introduced the bug. `DagEngine` materializes a node as a *DAG select*: the node's dependencies plus every subfeature those features own, recursively. Fixes are therefore incorporated automatically. `BisectEngine` probes the same selects, so a bug already fixed on its originating feature is never rediscovered.
- **Keypress-level history (`replay/`):** each `DeltaCommit` stores structured `LinePatch`es and the full timestamped `KeystrokeEvent` stream. `KeystrokeRecorder` captures it, and `CommitReplayer` reconstructs the file state at any event index or millisecond.
- **Storage (`store/RepoStore.java`):** human-readable files under `.deltavcs/` (`HEAD`, `FEATURE_DAG.dvcs`, `features/<id>.dvcs`). Legacy `fixes/` directories are still read as `BUG_FIX` subfeatures.
- **Planned features:** `FeatureDag` and `PlannedFeature` hold the project's feature plan, which the FEATURES page displays.
- **Browsable history:** every project's `.deltavcs/` directory and files appear in the Studio's CODE tab file tree and can be opened in the editor.

### Execution and AST Prototypes

- **`ExecutionDag`** (`src/deltavcs/exec/`): dispatches events to handlers in registration order. A handler can declare a *lifecycle gate*, so it is active only between an opening event (for example `level:constructed`) and a closing event (for example `level:disposed`). A lifecycle event opened with no closing bound starts a long-lived *daemon* scope that keeps receiving recurring tick events until it is stopped.
- **`ConstraintMapping`**: projects a live object of one feature set's type into another feature set's view while enforcing the target's invariants, for example wrapping a position around a level.
- **`SignatureResolver`**: named-argument dispatch. A signature keeps a frozen positional core of required parameters, and features can add optional named parameters later without breaking existing call sites.
- **`CastRegistry`**: method-defined casts. When a feature changes a parameter's type, older callers can keep passing the old type.
- **`IndentTree`** (`src/deltavcs/dag/IndentTree.java`): turns tab- or space-indented source into a structural tree, where deeper lines are children of the preceding line. It supports structural diff, apply and 3-way merge, reports overlapping edits as structured conflicts, and round-trips exactly (`parse(s).render()` equals `s`). Files that mix tabs and spaces are rejected. `PatchEngine` provides the line-based LCS diff.

## Generically Discovered Projects (`projects/`)

`ProjectLoader.discoverProjects` finds the workspace root itself, if it has a `project.properties`, plus every subdirectory of `projects/` that has one. Each project has `src/*.java` classes in `package project` implementing `studio.StudioApp`, a `UiLayout`, and optionally `assets/`, `resources/` and `.deltavcs/`.

| Path | Name (`project.properties`) | Summary |
|---|---|---|
| `.` | CompactUi Studio (Self-Hosted) | The IDE opened as its own project (`studio.SelfHostedStudioApp`). |
| `projects/blank-app/` | Blank App | Minimal starter: an empty `DockDesktop` to build from. |
| `projects/grooverack/` | CompactRack Lo-Fi Groovebox | Dockable rack with master controls, a 16-step groove grid, Rhodes chord pads and a Bolero arrangement. Includes `DOGFOODING.md`. |
| `projects/liero/` | Liero 1.33 Mockup | Small Liero-style arena demo (`LieroGame`, `Arena`, `Physics`, `Weapons`, `WormAi`). |
| `projects/liero-1-third/` | Liero 1⅓ | 1:1 translation of the decompiled Liero 1.33 (see `decompiled/DECOMPILATION_NOTES.md`), running on the `LieroVga`, `LieroAudio` and `LieroInput` shims. Supports arbitrary `X×Y` splitscreen grids (up to 8×8), Kill'em All points ranking (points = kills − suicides), a full-level zoom on the left, and bordered `CompactUi.Panel` worm viewports whose sliding-seam close/expand wipes merge panels as worms are eliminated. `LieroAudio` plays the original `LIERO.SND` samples live. CPU AI skips eliminated worms when choosing a target (`n32`), so 1-life Kill'em All matches play down to a single winner. |
| `projects/winamp/` | CompactAmp Media Player | Winamp-style player with `Playlist`, `Visualizer` and synthesized `SynthAudio`. |
| `projects/actor-compositor/` | Perspective Actor Compositor | 8 programmable actors across 4 classes (`Actor.Scout`, `Turret`, `Forager`, `Hunter`). Each owns its AI (`think(PerspectiveView, dt)`) and its procedural animation (`renderActor`). Each `PerspectiveView` is limited to the actor's own vision cone and range, with obstacle occlusion. `RadianceCascades` adds 4-level 2D Sannikov Radiance Cascades GI on a 160×96 grid, with view modes GI + Cones, Radiance GI, Cascade Probes and Cones Only. Hunters fire specular wall-bouncing lasers that ricochet off obstacles and arena bounds and feed crimson light into the cascades (`n2`). Radiance-driven AI (`n3`) lets hunters with no visible prey stalk non-red cascaded glow leaking around corners (`GLOW_STALK`, including probing bank shots near walls), while foragers and scouts duck into shadow (`SHADOW_DUCK`) when red hunter glow spikes; `Arena.step` runs `sensor:sweep` → think → `combat:resolve` in order so combat intents resolve. |

## Media & Previews

Videos in `media/`:

- [`media/liero-8x4-worm-war.mp4`](media/liero-8x4-worm-war.mp4): Liero 1⅓, 8×4 (32-worm) Kill'em All match with 1 life. 92.7 s, 1280×720, 30 fps, with `LieroAudio` sound. The bordered viewports merge as worms are eliminated, until one winner remains.
- [`media/actor-compositor-radiance.mp4`](media/actor-compositor-radiance.mp4): Perspective Actor Compositor cycling through the Radiance Cascades view modes and the Perspective Inspector. 30 s, 1280×720, 30 fps.

Tracked preview screenshots:

- [`preview-actor-compositor.png`](preview-actor-compositor.png): the compositor arena and Perspective Inspector.
- [`preview-radiance-cascades.png`](preview-radiance-cascades.png): Radiance Cascades GI in the compositor.
- [`preview-hunter-lasers.png`](preview-hunter-lasers.png): Hunter wall-bouncing lasers lighting the Radiance Cascades.
- [`preview-liero-bordered-viewports.png`](preview-liero-bordered-viewports.png): Liero 1⅓ bordered worm viewport panels.
- [`preview-liero-compactui-panels.png`](preview-liero-compactui-panels.png): Liero 1⅓ match hosted in CompactUi panels.
- [`preview-liero-full-level-zoom.png`](preview-liero-full-level-zoom.png): Liero 1⅓ full-level zoom panel.
