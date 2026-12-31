# myrelib

Standalone FTC robot framework written in Kotlin, with Pedro Pathing integration
and a sibling JVM KSP processor. This repository contains only the reusable
library, processor, tests, packaged web assets, and a separate TeamCode consumer
sandbox. It has no real season robot, Robot Controller app, or Sloth runtime.

## Build

Use JDK 17 or newer and an Android SDK with platform 36 installed. Open this
folder in Android Studio, or set `ANDROID_HOME` / `ANDROID_SDK_ROOT`. A local
`local.properties` containing `sdk.dir=...` also works and is ignored by Git.

```sh
./gradlew :myrelib:testDebugUnitTest
./gradlew :myrelib:assembleRelease :processor:jar
./gradlew :testbot:testDebugUnitTest :testbot:assembleRelease
```

On Windows use `gradlew.bat` (or `.\gradlew.bat` in PowerShell).

The AAR is written to `myrelib/build/outputs/aar/myrelib-release.aar`; the
processor JAR is written under `processor/build/libs/`. The Maven publications
include metadata so Gradle can resolve their transitive dependencies.

SDK, Pedro, and KSP API versions have one source in root `gradle.properties`.
Keep the consuming robot application's SDK and Pedro dependencies aligned.

## Use a published release

After the first Maven Central release, add these dependencies to your FTC
module. Apply the KSP plugin to generate the robot registrar and alliance wrappers.

```groovy
def myrelibVersion = '0.+'
dependencies {
    implementation "io.github.gentoo-37006:myrelib:${myrelibVersion}"
    ksp "io.github.gentoo-37006:myrelib-processor:${myrelibVersion}"
}
```

Keep `mavenCentral()` and `google()` in your repositories. For Pedro Pathing,
also keep `maven { url 'https://repo.dairy.foundation/releases/' }`. The AAR
contains the viewer, so consumers can build without GitHub credentials.

`0.+` follows minor releases within major version `0`. Change the
selector to opt into a new major, or use the same exact version for both
dependencies to pin a build. Gradle caches dynamic versions for 24 hours by
default. Use `--refresh-dependencies` to check for a new release immediately.

## YB Gradle tasks and run configurations

Projects using Sloth can add the YB plugin to their root `build.gradle`.
After the plugin is available on Maven Central, add `mavenCentral()` to
`buildscript.repositories`, add the classpath dependency to
`buildscript.dependencies`, and apply the plugin after the `plugins` block.

```groovy
buildscript {
    repositories { mavenCentral() }
    dependencies { classpath 'io.github.gentoo-37006:myrelib-yb:4.+' }
}

apply plugin: 'io.github.gentoo-37006.myrelib.yb'
```

Open the project in Android Studio or sync it with Gradle. The plugin creates
local Gradle run configurations for **Sloth Push** (`ybPush --type sloth`) and
**Full Push** (`ybPush --type full`). The **yb → genYbRuns** task is also available
in the Gradle panel for regenerating the local files. YB's console output appears
live in Gradle, including Wi-Fi connection progress, push status, and logcat.
Use `ybPush --verbose` to see the nested Gradle build output during a push.

The Gradle tasks appear in the **yb** group. Run them from the project root.

| Task | Options |
| --- | --- |
| `ybPush` | `--type sloth` (default) or `--type full`, plus `--usb`, `--adb`, `--verbose`, or `--no-launch` |
| `ybLog` | Streams logs by default. Use `--dump` for buffered logs, `--crash` for the crash buffer, or `--usb` for a cable. |
| `ybConfig` | Shows the saved Wi-Fi settings. Pass both `--ssid` and `--password` to update them. |

```sh
./gradlew ybConfig --ssid='Robot Wi-Fi' --password='<PASSWORD>'
./gradlew ybPush
./gradlew ybPush --type full
./gradlew ybLog --dump --usb
```

Use `./gradlew help --task ybPush` to list the options for a task.

**Full Push** tries the Control Hub's built-in HTTP updater over Wi-Fi. It falls
back to ADB if the updater is unavailable before uploading. Both paths require
the installed app's signing key and leave the existing app installed if the
signatures conflict.

**Sloth Push** sends the payload to the robot app over HTTP. It needs no pairing:
anyone on the robot's Wi-Fi can push, so the Wi-Fi password is the only lock. It
falls back to ADB if the robot app has no upload page yet; one full push adds it.

## Publish a release

1. Verify the `GROUP` namespace from `gradle.properties` in the [Central Portal](https://central.sonatype.com/).
   Generate a [publisher token](https://central.sonatype.org/publish/generate-portal-token/)
   and create a [GPG signing key](https://central.sonatype.org/publish/requirements/gpg/).
   Publish the public half of the signing key so Maven Central can verify signatures.
2. In the myrelib repository's **Settings → Secrets and variables → Actions**,
   add the secrets below. You can share these secrets with `visualizer` at
   the organization level.

   | Secret | Value |
   | --- | --- |
   | `MAVEN_CENTRAL_USERNAME` | Central Portal token username |
   | `MAVEN_CENTRAL_PASSWORD` | Central Portal token password |
   | `MAVEN_SIGNING_KEY` | ASCII-armored GPG private key |
   | `MAVEN_SIGNING_PASSWORD` | Passphrase for the signing key |

3. Publish `io.github.gentoo-37006:visualizer` to Maven Central first. Once
   the myrelib workflow is in the default branch, open **Actions → Publish
   myrelib to Maven Central → Run workflow**. Select the branch to publish.
   The workflow stages the library, processor, and YB plugin locally, builds
   and tests `testbot` against the library and processor, and sends one signed
   deployment named `myrelib-<version>` to Maven Central.

`releaseMajor` in `gradle.properties` sets the major version. Each successful
release increments the minor, starting at `0.0` for major `0`. Change
`releaseMajor` to start a new major at `.0`, for example `1.0`, then `1.1`.
The workflow uses Maven Central's published versions to select the next minor.

To check the Maven packages locally without uploading them, run both commands
in order:

```sh
./gradlew -PverifyPublication :myrelib:publishAllPublicationsToVerificationRepository :processor:publishAllPublicationsToVerificationRepository :yb:publishAllPublicationsToVerificationRepository
./gradlew -PverifyPublication :testbot:testDebugUnitTest :testbot:assembleRelease
```

## Layout

- `myrelib/src/main/java/gentoo/myrelib/`: reusable framework.
- `myrelib/src/test/`: framework JVM tests.
- `processor/`: KSP auton wrapper generator, built as a JVM JAR.
- `testbot/`: standalone consumer sandbox with sample robot and opmodes.
- `yb/`: Gradle plugin and launcher for YB in Android Studio.

The sandbox depends on `:myrelib` and applies `:processor` through KSP. The YB
plugin is used by the consumer's Gradle build. See [the sandbox guide](testbot/README.md) for its setup
and examples.

## Component lifetime

Declare components directly on `object Robot : BaseRobot()`. myrelib's KSP
processor generates an FTC `@OpModeRegistrar` beside a visible top-level robot
object. The registrar loads the singleton during opmode registration, so
`Teleop(alliance)` and `Auton(alliance, ...)` can use it. Projects without KSP
can load the robot from their own FTC registrar.

Loading the singleton registers the component factories. Each FTC INIT takes
a snapshot of the configuration and calls those factories in declaration
order with the current hardware. Hardware wrappers resolve the SDK device when constructed.
Disabled components receive an empty hardware scope and must remain safe to call.

```kotlin
class Turret : Component() {
    private val motor = Motor(hardware, "turret")
    var angleTicks = motor.position
        private set

    override fun tick() {
        if(disabled) return
        angleTicks = motor.position
    }

    override fun release() {
        motor.power = 0.0
    }
}

object Robot : BaseRobot() {
    val turret by component(::Turret)

    override val WIDTH = 16.0
    override val LENGTH = 16.0
    override val config = object : ComponentConfig() {
        override fun componentBindings() = bind(Robot::motion to false)
    }
    override val followerFactory: FollowerFactory = {
        error("Supply a Pedro follower before enabling motion")
    }
}
```

`Component()` and `StatefulComponent<State>()` supply protected `hardware` and
public `disabled` before your property initializers run. Construct these classes
through `component(::Turret)`. Calling `Turret()` directly outside its factory
throws. Existing constructors that accept `(HardwareAccess, Boolean)` still work.

The built-in `MotionController` reads your robot's `followerFactory` during INIT.
It skips follower creation when motion is disabled or no hardware map is available.

Each run gets a fresh `RobotSession` with its own component registry. Declare
each concrete class once. Two properties using `component(::Turret)` would
fail at declaration time, even if their names differ. `Robot.components[Turret::class]`
and `Robot.turret` return the same component. Reading
components before construction finishes or after reset fails. Configuration
accepts both `Robot::motion` and `MotionController::class` before INIT.
In `bind`, `true` enables a component and `false` disables it. Unlisted components
are enabled unless you set `disabledByDefault = true`. When migrating from the
previous convention, invert each existing binding value.
Use `Robot.session.alliance` for the
alliance and `Robot.session.opMode` for telemetry, gamepads, runtime, and other
FTC data. Keep components, devices, and the session scoped to that run.

Reset cancels running and queued actions, calls `release()` on every component,
and discards the session. Ordinary component fields and FSM
states start fresh on the next INIT. A failed INIT releases components that
were registered before the failure. Cleanup attempts every component and
preserves later failures as suppressed exceptions.

The FSM callback map and the component's `changeState` block both use
`from(...) to ...` for transitions with one or more sources.

```kotlin
override val fsm = FSM(State.READY) {
    transition[from(State.READY, State.PAUSED) to State.RUNNING] = { onStartTransition() }
}

fun advance() = changeState {
    from(State.READY, State.PAUSED) to State.RUNNING
    from(State.RUNNING) to State.DONE
}
```

Inside the FSM builder, `transition[from(...) to ...]` registers the callback
for every source in the transition. Inside `changeState { from(...) to ... }`,
the first matching rule applies after the block. `changeState` skips disabled
components.

Use `any` in place of `from(...)` for every state:

```kotlin
transition[any to State.DONE] = { onFinish() }
```

Changing to the current state never runs a callback, so `any` is safe to use
with its own destination. A callback registered later replaces an earlier one
for the same source and destination, so put `any` before its exceptions.

Extend `RobotOpMode(alliance)` and override `initStart`, `initTick`,
`playStart`, `playTick`, and `playStop`. It uses the registered robot's `config`,
refreshes bulk caches before initialization and each loop, ticks the scheduler and
components once per loop, and always attempts cleanup. Extend `Teleop(alliance)`
and override both hooks as extensions of `GamepadTriggers`. During INIT,
Teleop calls each hook with its own gamepad. During PLAY, it polls the bindings
before the component tick.

```kotlin
override fun GamepadTriggers.driverBindings() {
    rightBumper.whileTrue(ClawActions.HOLD_OPEN)
}

override fun GamepadTriggers.operatorBindings() = Unit
```

Leave scheduling and component ticks to the framework. Bare FTC opmodes must
call `Robot.startOpMode(this, alliance = ...)`, `Robot.start()`, and
`Robot.reset()` themselves and manage inputs and bulk caching.

The KSP processor follows abstract subclasses of myrelib's `Auton` or
`Teleop`. On each branch it generates `Blue_<Class>` and `Red_<Class>` in the
first concrete, `open` subclass's package. Give that subclass a single
`Alliance` constructor parameter. The generated groups are `!Blue` and `!Red`
so they sort ahead of groups like `Tuning` on the Driver Station. Generated
auton wrappers preselect `Blue_Default` or `Red_Default` for TeleOp.
To mark your own opmode base, use `@Auton` or `@Teleop` from
`gentoo.myrelib.opmode.annotation`.

## Path segments

A `Path` takes one or more `Linear` or `Spline` segments. Set heading interpolation
on the whole path. Both paths and segments accept Foresight modifier blocks.

```kotlin
import gentoo.myrelib.pathing.at

val approach = Path(
    Linear(start, turn),
    Spline(turn, control1, control2, goal).modifiers {
        maxVelocityConstraint at 10.0
    }
).linearHeading(45.0, 90.0, 0.2, 0.8)
    .modifiers {
        maxVelocityConstraint at 30.0
        pathSkip at false
    }
    .submitAt(0.5, INTAKE)
    .removeAt(0.8, INTAKE)
```

The robot rotates from 45° to 90° between 20% and 80% of the full path's
parameter range. The spline overrides the path's velocity limit of 30 with 10.
Paths default to a constant 0° in the authored alliance's coordinates.

Build paths with modifiers during INIT after the follower is initialized.
`Path.build()` evaluates each block once using the current follower's
`ForesightConfig`. Disabled motion skips the blocks. Pedro applies and reverts
the collected modifiers as it traverses the path. You can also reference settings
on another configuration explicitly. Use infix
`at` to register temporary changes. Pedro's `.at(...)` creates a modifier
without registering it, and `.set(...)` changes the configuration directly.
The old `.modifiers(...)` overload has been removed.

Callbacks use Pedro's estimated distance fraction along the full path. This
estimate can differ from exact distance on splines with unevenly spaced
control points. To follow two separate paths in
sequence, use `.path(approach).path(retreat)`.

## Autonomous path timeouts

Use `.path(approach, timeoutSeconds = 2.5)` in a `BakedAutonSequence` to limit
that path to 2.5 seconds from the start of following. If it times out, the
follower stops and the sequence advances. Each `.path(approach)` without a
timeout still waits for normal completion.

## Initialization and recording

There is one initialization path. To disable every component in framework
opmodes, set `override val config = ComponentConfig.disableAll()` on the season
robot. A bare FTC opmode can pass `config = ComponentConfig.disableAll()` to
`Robot.startOpMode(this, ...)` for its session.
The robot uses the current FTC opmode's hardware map. The viewer and recordings
use the opmode's class simple name. `startOpMode(...)` creates a session
and its components during each FTC INIT. `Robot.state` follows the framework opmode's
INIT/PLAY phase and reports IDLE when there is no active session. For bare FTC
opmodes, `Robot.start()` signals PLAY. Desktop integrations can use the protected
`startOpMode` overload with a lightweight FTC opmode stub and
`HardwareAccess.empty()`.

`RobotOpMode` starts recording during INIT. It captures a snapshot after
`initStart`, samples after each INIT and PLAY loop at the configured interval,
and captures a final snapshot before `playStop`. Override `recordingConfig` on
the robot with `RecordingConfig(enabled = false)` to disable recording to disk.
Register robot-specific cached state suppliers by overriding
`configureRecording(recorder: MatchRecorder)` on the robot. This hook runs once
per session during INIT. The same cached states feed the live viewer and
recordings, including the default `pose` and reserved `motionPath`.
Samples use the current robot session state (`INIT` or `PLAY`). A disabled
component configuration can record too. Bare FTC opmodes start disk recording
with `Robot.startRecording()` and append samples with `Robot.recordState()`.

`reset()` closes a started recording and releases its state suppliers.
Recording hooks run on the opmode thread and background writers receive
detached, bounded data. Path geometry events are captured while recording,
including an active path when recording starts.

Open `/visualizer/` on the Control Hub to see the live viewer. Its browser
code requests the same URL with `Accept: application/json` to read current
state. The response includes `states` and `errors` alongside pose, path,
and session information.

The sources were copied from the current local `biobuzz-2027/myrelib` subtree,
including its current uncommitted library changes. That project was not changed
and still uses its existing in-repository library. There is no automatic sync.

The Hub viewer source lives in the `visualizer` repository under `src/tracker`.
Online myrelib builds download the latest `0.x` ZIP of
`io.github.gentoo-37006:visualizer` from Maven Central without credentials and
pack it under `assets/field-viewer/` in the myrelib AAR. The installed Robot
Controller serves the packaged assets locally.

If Gradle cannot resolve the viewer, myrelib reuses the last downloaded archive
in `.gradle/viewer-package/`. A build fails if neither is available. The cache
survives `gradlew clean`.
