# CompactUi Studio (Java 21, Zero Dependencies)

A self-contained, zero-dependency **Java 21** IDE, Visual UI Builder, live in-memory `javac` compiler, and Delta-DAG workbench — with **zero specialized project integration** in the Studio itself.

Even the IDE itself is a self-hosted project with its own `project.properties` and `.deltavcs/` Delta-DAG history!

## Architecture

```
.                              # Self-hosted Studio IDE project (project.properties + .deltavcs/)
├── project.properties         # name=CompactUi Studio (Self-Hosted)
├── .deltavcs/                 # 7-node Delta-DAG of the IDE's own source code
├── src/
│   ├── Main.java              # Generic CLI (--open, --test, --render) & GUI launcher
├── test/                      # Automated verification suites (TestRunner + focused *Tests classes)
│   ├── compactui/             # Reusable CompactUi Swing framework
│   ├── deltavcs/              # Modular Delta-DAG VCS (model, dag, replay, bisect, store)
│   └── studio/                # Generic Studio framework (0 references to any specific demo)
│       ├── StudioApp.java
│       ├── StudioContext.java
│       ├── ProjectLoader.java
│       ├── InMemoryJavaCompiler.java
│       ├── UiBuilderModel.java
│       ├── UiBuilderPanel.java
│       ├── DagPanel.java
│       ├── CompactUiStudio.java
│       └── SelfHostedStudioApp.java
└── projects/
    ├── liero/                 # Standalone disk project (project.properties + src/ + assets/ + .deltavcs/)
    └── winamp/                # Standalone disk project (project.properties + src/ + .deltavcs/)
```

## Generic Project Format

Any directory containing:
- `project.properties` (`name`, `entryClass`, `layoutClass`)
- `src/*.java` (plain Java classes implementing `studio.StudioApp`)
- `assets/` (optional project-owned assets accessed via `StudioContext.assetPath(rel)`)
- `.deltavcs/` (optional persisted Delta-DAG history)

can be opened directly in the Studio UI via **OPEN PROJECT** or the left **PROJECTS** picker.

## Build & Run (JDK 21+)

```bash
mkdir -p out
javac -Xlint:all -d out $(find src -name '*.java')

# Launch interactive GUI (switch between projects/liero, projects/winamp, . (Studio IDE), or create a new project)
java -cp out Main

# Open a specific project directly
java -cp out Main --open projects/winamp

# Run generic automated verification across all discovered projects + blank project scaffold
# (test suites live under test/, separate from the production sources in src/)
javac -Xlint:all -cp out -d out-test $(find test -name '*.java')
java -Djava.awt.headless=true -cp out:out-test TestRunner

# Render headless preview PNG of any project
java -Djava.awt.headless=true -cp out Main --render projects/liero preview-liero.png
java -Djava.awt.headless=true -cp out Main --render projects/winamp preview-winamp.png
```
