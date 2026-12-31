# myrelib

This is the standalone reusable framework repository. It contains the Android
`:myrelib` library, JVM `:processor` KSP module, `:yb` Gradle tooling module,
and Android library `:testbot` consumer sandbox. Keep sample robots and opmodes in
`:testbot` only. Do not add real season code, an RC app, or dependencies
on an external consuming robot project. The library and processor must never
depend on the sandbox.

Build with JDK 17 or newer and Android SDK platform 36. Keep Gradle's current-JDK
behavior; target bytecode versions instead of pinning `jvmToolchain`. Android
library and sandbox bytecode target Java 8; the processor targets Java 17.

Commands:

```sh
./gradlew :myrelib:testDebugUnitTest
./gradlew :myrelib:assembleRelease :processor:jar
./gradlew :testbot:testDebugUnitTest :testbot:assembleRelease
python3 -B -m unittest discover -s yb/src/test/python
```

FTC SDK, Pedro, and KSP API versions live in root `gradle.properties`. Use those
properties in module dependencies instead of duplicating version strings.
Consumers must align their FTC SDK and Pedro versions with the library.
The sandbox applies the real KSP plugin using `kspVersion` and consumes
`:processor` through `ksp`. Keep its fixtures season-neutral and hardwareless
desktop tests runnable without a Robot Controller. Its motion component stays
disabled until a real follower factory is supplied; path tests check authoring
and scheduling, not simulated drivetrain motion.

Publish the Android AAR, KSP JAR, and `myrelib-yb` Gradle plugin at the same
version through the manual Maven Central workflow. The workflow starts each
new major at minor `0` and increments the minor from Maven Central's published
versions. Consumers can use a major-version selector such as `0.+`.
The workflow uses `-PverifyPublication` to stage artifacts in a local Maven
repository and run the sandbox against the library and processor before publishing.

Keep this file synchronized with framework architecture and extension contracts.
Test stable, general behaviors and shared contracts: scheduling, lifecycle,
hardware scoping, coordinates, persistence, configuration, and file protocols.
Do not require a test per component or action, or pin changing season behavior.
Regression tests should fail against the previous implementation.

The consumer supplies one `object Robot : BaseRobot()`. Declare components
directly on it with `val turret by component(::Turret)`. The singleton registers
factories once. Each `RobotSession` owns a fresh registry. Use `Component()` or
`StatefulComponent<State>()` to consume the factory's thread-local hardware and
disabled flag before subclass property initialization. Clear the context even
on failure. Explicit `(HardwareAccess, Boolean)` constructors remain supported.
Register motion with `component(::MotionController)`. Only MotionController
reads `BaseRobot.INSTANCE.followerFactory`, and only when its scoped hardware
map is available. Registered constructors run only during FTC INIT in declaration
order, using the current hardware and a snapshot of the configuration. Each
opmode gets fresh component objects and FSM state. `Robot.turret` resolves
through the active session. Early and idle reads fail without constructing
anything. Each concrete component class can be declared and registered only
once per robot session. Registry lookups use `Robot.components[Turret::class]`.
Configuration accepts `Turret::class` or `Robot::turret` before INIT.
In `bind`, true enables and false disables. Unbound components remain enabled
unless `disabledByDefault` is true.

The KSP processor generates an FTC `@OpModeRegistrar` beside the visible
top-level season robot object in the consuming module. This loads the singleton
when opmodes are registered. Opmode constructors can pass `alliance` directly.
A fresh `RobotSession` owns each run's FTC opmode reference and alliance.
`session.opMode` exposes its telemetry, gamepads, timing, and other FTC data.
The viewer and recordings derive the opmode name from its class's simple name.
`startOpMode(...)` derives hardware access from the opmode's map and constructs
the components at each FTC INIT. Robot and session state follow the framework's
INIT/PLAY phase, with IDLE after reset. `start()` signals PLAY for bare FTC
opmodes. Hardwareless tests supply a lightweight FTC opmode stub to the
protected `startOpMode` seam.

Components resolve devices through their protected `hardware` property. Built-in
`Motor`, `Servo`, and `CrServo` wrappers look up their SDK device and apply
configuration when constructed. Command getters expose the latest requested
value. Hardware writes compare that value with the last write, so a series of
small requests sends an update once the total change exceeds the threshold.
First commands and motor or continuous-servo stops bypass throttling when
needed. Disabled components receive empty hardware
access, never query hardware, and must remain safe to call. Do not retain
components, hardware handles, sessions, or opmodes beyond the run. Reset cancels
running and queued actions, calls `release()` on every component, including
disabled ones, and discards the session. Attempt every cleanup and preserve
later failures as suppressed. If construction fails, release components already
registered for the run.

`RobotOpMode` ticks components once per loop, clears bulk caches before
initialization and loops, and guarantees cleanup after user hook failures.
`Teleop` owns per-opmode inputs, configures them through the member extensions
`GamepadTriggers.driverBindings()` and `GamepadTriggers.operatorBindings()`
during INIT, and polls them before the component tick
at PLAY. Consumers override the public lifecycle hooks, not FTC methods.
Bare FTC opmodes must call startOpMode/start/reset and manage inputs/caches
themselves.

`StatefulComponent` owns a protected enum FSM. Keep transitions behind component
methods. FSM callback registration and `changeState` share the
`from(...) to ...` transition builder. FSM callback keys are `Transition`
values. Callbacks register for each source. `any` is a `from(...)` with every
state.
`changeState` selects the first rule matching the entry state and commits after
the block. Disabled components skip the block.

myrelib poses use centered field inches, +x right, +y up, clockwise degrees, and
heading zero along +y. Pedro uses corner-origin inches and counterclockwise
radians from +x. Use `toPedro` / `toPose` and `FieldCoordinateSystem`; do not
duplicate the 144-inch field size or 72-inch shift. `normalizeAngle` returns
[-180, 180). Alliance inversion rotates 180 degrees around field center.

The action controller owns scheduling and ticks once per component loop.
Action types are stable identities, each accepted submission creates a fresh
action, and requirements/conflict policies belong to instances. Group actions
must preserve cancellation, reentrant callbacks, and all-child cleanup.
`BakedAutonSequence.Builder.path(path, timeoutSeconds)` uses the scheduled Follow action's
timeout. Interrupting that path stops the follower and lets the sequence advance.
`Segment` is the sealed base for Linear and Spline. Path holds a flat list
of segments. Heading types live in `Heading.kt`. Path owns `submitAt` and
`removeAt` callbacks. Use Pedro's `path.curve.pathCompletion(pathT)` with
the compound parameter and retain the highest distance fraction reached per run of the path.
Only Path defines heading interpolation. It spans the full path and defaults to a constant 0°.
Path and segment modifier blocks use the active follower's ForesightConfig
receiver and the infix `gentoo.myrelib.pathing.at` for any Pedro `ConfigVar`.
Collect native Pedro modifiers at path build time, skipping blocks when motion
is disabled. Pass path modifiers before segment modifiers and let Pedro apply
and revert them. Preserve both when mirroring.

Initialization has one lifecycle path. Disabling every component is ordinary
initialization with `ComponentConfig.disableAll()`, not a separate mode.
During INIT, `configureRecording` registers cached state suppliers for the live
viewer and match recording. `RobotOpMode` starts disk recording during INIT
when enabled, forces a sample after initialization, samples after INIT and PLAY
loops, and forces a final sample before the stop hook. Bare FTC opmodes start
disk recording with `startRecording()` and sample with `recordState(force = ...)`.
Framework loops and bare FTC component ticks refresh the live feed at the sample
interval. A sample sent to both destinations reads each supplier once. Phase
comes from the active session (`INIT`/`PLAY`). Reset closes the writer and clears
the suppliers for the run.
State suppliers run on the opmode thread. The live feed and background writer
receive detached bounded data. `pose` defaults to cached localization and
`motionPath` is reserved. Path events preserve bounded geometry between samples.
Recording filenames use UTC creation timestamps with UUID suffixes; legacy
epoch filenames remain readable. Match timing uses a monotonic clock.

The viewer serves HTML and live JSON from `/visualizer/`. Its browser code
requests JSON explicitly with `Accept: application/json`. The read-only
handlers, immutable feed bridge, recording file
manager, and assets live in this library. Do not retain robot objects, Pedro
paths, or callbacks in app-lifetime bridges. Do not put this library in Sloth's
replacement packages; framework or asset changes need a full consumer APK push.
The optional `/yb/sloth` receiver is separate from the viewer. Enable it only
when Sloth is on the runtime classpath. It has no pairing or signature: the
robot's Wi-Fi password is the only lock. Check that each upload matches its
SHA-256 and contains classes.dex before Sloth can see it.
YB Full Push uses the Control Hub's built-in HTTP updater when available.
ADB fallback is allowed before an HTTP upload starts. Cancel updater prompts
and use in-place ADB installs so Full Push never uninstalls the app.
The YB plugin exposes `ybPush`, `ybLog`, and `ybConfig` with Gradle task
options. The IDE run configurations use `ybPush` with the selected push type.
YB streams its own messages through Gradle. `ybPush --verbose` also streams
nested Gradle build output. Builds started by `ybPush` use a separate Gradle
project cache.
The viewer source is in the `visualizer` repository under `src/tracker`.
The manual visualizer workflow publishes numbered ZIP releases to Maven Central
as `io.github.gentoo-37006:visualizer`. Online Gradle builds check for the latest
`0.x` release and package it into the myrelib AAR. If package resolution fails,
reuse the last successfully resolved archive from the project Gradle cache.
Fail when there is no cached archive.
Keep the built viewer out of the repository.

`@Auton` and `@Teleop` mark base classes. The processor generates blue/red FTC
wrappers for the first concrete, open subclass on each branch, in that
subclass's own package. Set the generated groups to `!Blue` and `!Red` so they
sort ahead of ordinary group names on the Driver Station. Auton wrappers
preselect `Blue_Default` or `Red_Default` for TeleOp. Follow abstract classes
between the concrete subclass and the annotated base. The annotated bases can
come from a dependency, including myrelib's `opmode.Auton` and `opmode.Teleop`.
The processor must not depend on a season
project. Derive qualified names and alliance constants from class references
when building the processor so its JVM runtime can run without Android AARs on
its classpath.

Never modify the original `biobuzz-2027` project as part of work in this repository.
