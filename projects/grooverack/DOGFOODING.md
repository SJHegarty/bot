# CompactRack Lo-Fi Groovebox — CompactUi dogfooding notes

CompactRack is a standalone CompactUi Studio project built only against the public
`compactui.CompactUi` and `studio.StudioApp` APIs. The goal was to use what the
framework already provides, and to write down where building a real interactive
audio instrument felt awkward or impossible without project-side workarounds.

## What CompactUi already handles well

- **Dockable panels.** `DockDesktop.addPanel(...)` plus `dockRight` / `dockBelow`
  produced the three-panel rack (master anchor, groove grid, chord pads) in a few
  lines. Titles automatically show `[ANCHOR]` / `[DOCKED]`, secondary panels get a
  close button and shading, and panels can be dragged, re-docked and resized with
  the 7px edge/corner grips. Nothing project-specific was needed for window chrome.
- **Consistent retro styling.** `button`, `slider`, `label`, `readout`, `canvas`
  and `tree` on `DockPanel` share the same bevels, fonts and palette, so the rack
  looks like the rest of the studio without custom painting of controls.
- **TreeView for presets.** Grouping presets into folders ("Lo-Fi Keys",
  "Arpeggios"), `expandAll()` and `highlightValue(...)` worked directly, and both
  selection and activation callbacks were available.
- **Canvas.** `DockPanel.canvas(..., Painter)` was enough to build the custom
  widgets the framework lacks: the oscilloscope + spectrum display, the clickable
  16-step grid and the chord pads. Adding a Swing `MouseListener` to the returned
  canvas worked.
- **Generic hosting.** `StudioApp.createView()` returning the `DockDesktop` was
  mounted by the studio runtime pane with no studio changes, and the project was
  discovered purely from `project.properties`.
- **Generic pause contract.** `playbackActive()` plus the `play` / `pause`
  controls let DELTA-DAG pause and restore audio without any studio knowledge of
  this project.

## Fundamental gaps and awkward spots

1. **Absolute-coordinate layout only.** Every widget is placed with fixed
   `(x, y, w, h)` inside its `DockPanel`. `DockPanel` is resizable (n17), but
   children do not reflow, stretch or anchor: enlarging the groove-grid panel
   leaves the grid at 292x128 with empty space, and shrinking it clips the CLEAR /
   RESET buttons. There is no layout manager, anchor, or resize callback on
   `DockPanel` for content, so a responsive rack would need project-side
   `ComponentListener` code that repositions every child.
2. **No shared audio-output utility.** `SynthAudio` in this project duplicates
   roughly 300 lines of CompactAmp's `SynthAudio`: the `paplay` -> `pw-cat` ->
   `aplay -D pulse` -> `SourceDataLine` fallback chain, mixer scoring, output
   cycling and mono/22050 Hz conversion. The generic tests even look up the class
   by the literal name `project.SynthAudio` and call `scoreMixerInfo` /
   `openWithFallback` reflectively, which nudges every audio project to copy the
   same class name and helpers. A `CompactUi.AudioOutput` (or a small audio
   package) with a PCM callback would remove this duplication.
3. **No toggle/pad button with a lit state for momentary presses.**
   `Button.toggle` is a latch; chord pads that light briefly while held had to be
   drawn on a `Canvas`. There is no `Pad`/momentary button, and no pressed/released
   callback on `Button` (only click), so velocity or hold-to-sustain pads are not
   expressible.
4. **No rotary knob.** A groovebox traditionally uses knobs for BPM, warmth,
   space and swing; only linear `Slider` exists, so the master panel is a stack of
   horizontal sliders.
5. **No dropdown / combo box.** Preset selection needed a whole `TreeView`; for
   three presets a compact dropdown would fit better.
6. **No general scroll container.** Only `TreeView` and `TextArea` scroll. A
   longer preset list or a 32/64-step grid would need a custom scroll solution.
7. **No tooltips.** Sliders show no value; the BPM readout had to be built
   separately in the transport LCD, and there is no hover help for SWING, WARMTH
   or SPACE.
8. **No keyboard-focus routing for playable keys.** `StudioApp.onKey` exists, but
   inside a `createView()` Swing tree the studio's key dispatch does not route to
   project widgets in a documented way, and `Canvas` is not focusable by default.
   Playing pads from the computer keyboard (e.g. A S D F) would need manual focus
   handling and key bindings.
9. **Canvas repaint is manual.** The playhead and scope are animated by calling
   `repaint()` on each canvas from `step()`. There is no framework animation clock
   or "invalidate all" helper for project views.
10. **Grid/pad hit-testing is hand written.** `Canvas` has no cell model, so the
    16x5 grid and 4x2 pads compute cell rectangles twice (paint and click). A
    `StepGrid` or `ButtonMatrix` widget would be a natural framework addition for
    sequencers.
11. **DeltaVCS tracks only `src/*.java`.** `project.properties` and this
    `DOGFOODING.md` are not part of the project DAG, so documentation and metadata
    changes are unversioned.

## Demo vs. missing functionality

CompactRack mostly demonstrates existing capability: docking, sliders, buttons,
readouts, TreeView and Canvas. The parts that required custom code (grid, pads,
scope, audio output plumbing, fixed layout) are exactly the gaps listed above, and
are the best candidates for framework work if CompactUi wants to support
instrument-style apps directly.
