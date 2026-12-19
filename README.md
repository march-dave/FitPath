# FitPath

**A sofa can fit through the door and still get stuck around the corner.** FitPath lets you try the move in 3D before you lift anything. Measure a floor plan, grab the sofa and try the turn. If it jams, stand the same sofa on end and check the clearance again.

FitPath is a native spatial app built for the PICO Space Program with Kotlin and the PICO Spatial SDK. A desktop simulator shares its route planning and collision calculations. All dimensions in the planner are in centimetres.

FitPath's original code and assets are available under the [MIT License](LICENSE). The PICO Spatial SDK and other third-party components retain their own licenses.

| The corner stops a 180 cm sofa | The same sofa turns on end |
| --- | --- |
| ![A red marker shows contact with the inside corner](docs/pico/l-turn.png) | ![The translucent guide demonstrates the upright carry in PICO Emulator](docs/pico/on-end.png) |

## Run on PICO

Open the repository root in Android Studio and sync Gradle. The `pico` module uses Android SDK 36, arm64 and PICO Spatial SDK 6.3.4. The tested target is PICO Emulator 6.3.1. With a running emulator, use its serial from `adb devices` in the two commands below.

```sh
./gradlew :pico:assembleDebug :pico:testDebugUnitTest
adb -s emulator-5554 install -r pico/build/outputs/apk/debug/pico-debug.apk
adb -s emulator-5554 shell am start -n com.marchdave.fitpath/.LaunchActivity
```

On the first launch, **Quick Start** asks you to drag the sofa, release it, then drag sideways to turn it. Try the door or choose **Skip tutorial**. Replay it from **Sofa → Studio → Tutorial**. The speaker button toggles cues for movement, a nearby obstacle, impact, a completed measurement and delivery. FitPath remembers the sound setting, tutorial completion and last applied home on the device.

1. In **Sofa**, select **Length**, **Depth** or **Height** and use **+** or **−** to resize the sofa. **Studio** places it on a rug. **Room** lets you check a clear area on the stage floor before placing it.
2. Choose **L-turn** and press **Try moving flat**. The 180 × 80 × 85 cm sofa clears a 90 cm door with 5 cm on each side but stops at the bend between two 115 cm halls. **Test the L-turn** from Sofa starts the same demonstration.
3. As you approach the turn, the inside wall opens to show the sofa. Its outline stays visible and collision checks remain active. The red marker shows where the sofa hits the corner. For a flat sofa touching at the front cushion, the marker follows the seat height. When the flat route stops and the upright route fits, choose **Stand on end**. The translucent sofa backs out along the attempted route, lifts in the open foyer and turns the corner. A free drag has no recorded return path, so its preview starts at the entrance.
4. After **Fits! 5.0 cm to spare**, choose **Your turn** to practise the same route. Drag the solid sofa up or right toward the translucent guide. Drag down or left to reverse. Release and grab again between steps. FitPath waits for 1.5 cm of movement from the grab point before choosing a direction. **Restart practice** returns to the beginning of the same carry. **Watch again** replays the demonstration.
5. Open **Controls** for the full panel and **Compact** to shrink it again. Choose **Move** to drag the sofa across the floor. In the emulator, drag up to push it away and down to pull it closer. Choose **Rotate** and drag horizontally to turn it, or tap **−15°** or **+15°**. In either mode, **Lift** and **Lower** switch between flat and upright. In **Tilt + turn**, drag up or down to tilt, sideways to turn or diagonally to do both. The **Turn** and **Tilt** buttons adjust each angle in 15° steps. **Reset** restores the flat starting pose.
6. **Follow** tracks the sofa during guided travel. Grab the sofa to keep the room still while you drag. Release it and the view eases back into position. **Hold view** keeps the same viewpoint across multiple moves.
7. Open **Measure → Loft → Entry** and tap the two pins in either order to measure 140 cm. **Apply plan** loads that virtual room, including its 128 cm exit hall. The same sofa can now turn flat. **Cancel** preserves the prior scene and pose.
8. Choose **Elevator** to compare flat and upright entry into a 155 × 150 cm cabin. Select **Measure** to inspect the door, width and depth.

In **Tilt + turn**, the vertical arrow indicates tilt and the curved arrow indicates rotation. FitPath uses the first 1.5 cm of travel to distinguish a straight drag from a diagonal one. When you release the sofa within 3° of a right angle or the flat position, FitPath aligns it if the entire adjustment clears the room. If a lift stops at the ceiling, lower the sofa and check the room height in **My Home**.

**Loose cushions.** In **L-turn**, choose **Tilt + turn** and press **Tilt +** three times. The gold and striped cushions slide over the front edge, tumble to the floor and land with individual sounds. Drag a fallen cushion to move it and release to drop it. A tap picks it up and a second tap on the cushion drops it. To put it back, lower the sofa flat, tap the cushion, then tap the sofa. **Reset** puts both cushions back on the seat.

The cushions use a simplified slide with friction, gravity, and one damped bounce. The two slip angles are animation settings. Loose cushions stay in the room when the sofa moves. They do not change the sofa's collision box or the clearance reported for the route.

During a demonstration or guided practice, the translucent blue area on the floor and map shows the space the sofa sweeps through, including its raised end. Yellow marks the smallest gap along a clear route. Red marks the first predicted contact on a blocked route. The result uses the planner's minimum clearance over the whole move. Taking over manually hides the planned footprint and minimum because the sofa can now follow a different path.

The floating tag shows the current gap in centimetres or the rotation in degrees. The floor outline turns red at a stop and green on delivery. Friction follows the sofa's feet and changes with speed. The Studio rug gives a soft brushing sound, while hard floors produce a rougher scrape. A wall strike combines the padded frame's thud with a brief wall resonance. FitPath synthesizes these sounds offline with [Python](pico/tools/sounds.py). The impact and measurement cues play at the contact point and the middle of the measured span. If PICO object audio is unavailable, FitPath uses stereo panning and distance attenuation.

### Check your own doorway and bend

| Edit the room in centimetres | Compare the two carries |
| --- | --- |
| ![A 90 cm door and two 130 cm halls](docs/pico/my-home.png) | ![The turn leaves 5.7 cm flat and 25 cm on end. Door width limits both routes to 5 cm.](docs/pico/fit-report.png) |

Open **My Home**. Tap a number to use the keypad or adjust it by 1 cm with **+** and **−**. The doorway, two halls and ceiling change in the 3D preview. The model centres the opening in the entry hall and reserves 10 cm of wall above the door. **Apply plan** saves the dimensions and restarts the move. **Cancel** keeps the previous plan.

Try the default sofa and door with both halls set to 120 cm. The flat carry stops at the corner. Change both widths to 121 cm and the calculated flat route has only 0.46 cm to spare. **Fit Report** compares the smallest gap on each guided route, including the highest point of a lift. It also shows an approximate flat length limit when one exists. Touching a surface counts as blocked. A gap under 2 cm prompts a recheck.

The planner uses the available turning space. The **Door gap** is the distance on each side of the centred sofa. The **Corner gap** is the smallest horizontal gap while pivoting. **Min gap** covers the entire guided move, including the door height and ceiling. **Tightest at** identifies the limiting surface or the obstacle that stops a blocked route.

**My Home** and **Fit Report** favour carrying flat when at least 2 cm remains. They recommend standing the sofa on end only when that route fits and either clears a blockage or improves a flat gap under 2 cm. You can play either route that fits.

| Both hall widths | Flat corner gap | Flat minimum gap | Tightest at |
| --- | --- | --- | --- |
| 120 cm | — | Blocked | Corner |
| 121 cm | 0.46 cm | 0.46 cm | Corner |
| 130 cm | 5.7 cm | 5.0 cm | Door width |
| 200 cm | 46.7 cm | 5.0 cm | Door width |

Use these results to plan a trial. The model uses a rigid box and straight walls. Measure the clear opening after allowing for trim, hardware, packing and other obstacles. Manual movement stops just before contact and can stop sooner than a calculated route with a fraction of a millimetre to spare.

### Place the sofa in Room

| Check the floor area | Place the sofa |
| --- | --- |
| ![The outline shows a 220 by 140 cm area and four foot positions](docs/pico/room-area.png) | ![A 170 cm sofa stands on the confirmed patch of floor](docs/pico/room-placed.png) |

1. In PICO Emulator, choose **Environment Preview → Livingroom Day** for an example with open floor. The default bedroom has a bed in front of you.
2. Select **Sofa → Room**. The mint rectangle is the area you are checking. The dashed white line shows the sofa footprint and the four dots mark its feet. Drag the centre handle to empty floor and turn the area with the 15° buttons. **Compact** leaves 5 cm on each side. **Standard** allows some translation and turning. **Full turn** allows the centred sofa to rotate a full circle.
3. Check the whole rectangle for obstacles before pressing **Place sofa**. The app does not detect furniture. The distance shown is measured to your marked boundary. A misplaced rectangle can still overlap objects in the background.
4. Move and rotate the sofa within the confirmed area. At the edge the outline returns. Use **Reset** to centre the sofa or **Edit area** to move the boundary. If resizing would move the sofa outside the area, check the new outline again. Recheck after changing the emulator background.

The presets and **My Home** use life-size virtual rooms. The markers measure known points on those models. FitPath does not scan a physical room. Hand tracking on a physical headset is unverified. The standalone **Doorway** guide and Mac webcam controls described below are desktop features.

### Rebuild the scene assets

Run the following commands with Python 3 from the repository root to rebuild the [3D models](pico/src/main/assets) and [sound effects](pico/src/main/res/raw). The scene exporters reuse the [two wall prints](pico/tools/prints/README.md) included in the repository.

```sh
for asset in sofa corridor elevator studio furnishings shadow guidance sounds; do python3 -B "pico/tools/$asset.py"; done
```

The [geometry module](geometry/build.gradle.kts) shares the pure Kotlin files with Android while keeping Swing and macOS code out of the APK.

## Run on desktop

![Desktop simulation showing the upright turn with two hand cursors and 2 cm of clearance](docs/hands-turn.png)

Install JDK 17 for the Kotlin toolchain. The [Gradle daemon configuration](gradle/gradle-daemon-jvm.properties) selects JDK 25, which Gradle can download on first use. Open this project in Android Studio and select **FitPath 3D**, or use the wrapper from the project directory.

```sh
./gradlew studio
```

For a quick tour, select **Hands → Watch hand demo**. To see why lifting helps, select **L-turn → Move My Sofa Upright**. The 180 cm sofa fits through the 90 cm doorway lengthwise but needs to stand on end to turn in the sample hallway.

For webcam control, build the local app on macOS 12 or later with JDK 17 and Xcode Command Line Tools. The packaged app includes Java and a native Vision bridge.

```sh
./gradlew macApp
open "build/mac/FitPath Hands.app"
```

The app image uses the build Mac's architecture. It is intended for local development. Rebuild it after changes. `./gradlew studio` runs the current source directly.

## Hands

The app opens in **Hands** with the camera off. Choose **Watch hand demo** for a guided tutorial with simulated grips. It works offline without a camera. Select **Reset** to put the sofa back at the start. To use a different space, edit the dimensions under **L-turn** or **Elevator**, then select **Hands** again. A change of scene or dimensions starts a new move with the sofa flat.

- **Enable camera** starts local tracking in the packaged Mac app. Allow access in macOS when prompted. Hold your palm toward the camera, keeping your thumb and index fingertips visible. A mirrored hand cursor indicates detection. If access was denied, allow FitPath Hands in System Settings → Privacy & Security → Camera and reopen the app.
- **Free move** uses one pinch to translate the sofa across the floor. Pinch anywhere, move, release and regrip as needed. Pinch with both hands and twist the line between them to turn. Choose **Stand upright** to lift the sofa before the door. **Lay flat** reverses the lift. Use the small turn buttons for 5° adjustments. The sample 180 cm sofa needs an upright carry through the 115 cm corner.
- **Follow route** starts over. One pinch moving up or down controls the planned move, including tilt and turn. Opening your fingers pauses. A blocked plan stops at the obstacle. Changing modes or starting the demo resets the sofa.
- **Mouse** controls work in both views. Drag on the model or floor, Shift-drag horizontally, right-drag, or scroll to rotate. In Follow route mode, drag up to advance and down to reverse.
- **Keyboard** controls include W/A/S/D or arrows for movement, Q/E for turning, Shift for fine steps, T for tilt, V for plan view, R for reset, H for help and Space for the demo. Esc stops tracking or the demo. Leaving Hands, opening Controls or minimizing the window also ends capture.
- **Privacy**. Apple Vision estimates up to two hands locally using AVFoundation. Only transient pinch positions, pinch ratios and status cross to the Kotlin UI. Camera images are never saved or sent over a network. The demo uses illustrative cursors on a planned path. The plain Gradle desktop launcher can use mouse, keyboard and demo controls. Camera input needs the Mac app bundle and its permission description.

Hand motion is relative to the simulated floor. The webcam does not measure a real room or track metric depth. Free movement checks swept poses against the model, prevents passing through walls, allows sliding, and includes the edges of the simulated floor in the live clearance. An upright turn uses the same rigid box as the other tabs. The result is a planning aid only.

## L-turn and Elevator

Select **L-turn** to open the first contact in the corner demo. The 180 × 80 × 85 cm sofa fits through the 90 cm door and stops at the inside corner of a 115 cm hall. Press the play button at the bottom to see how it got there.

- Choose **Move My Sofa Upright**. The sofa retraces the blocked path, stands on one end in the open area, passes through the door, turns, and reaches the exit. This recommendation appears only when the other orientation can complete the route. Choose **Try a 150 cm sofa** to compare a smaller model. **Restore 180 cm sofa** brings back the original.
- **Guide** displays a blue preview and the next movement, remaining distance or angle, and current clearance. Drag the sofa up or right to advance along the route, or down or left to reverse. Scrub the timeline to examine a specific pose. Space controls playback, V changes views, G toggles guidance, T changes carry mode, and R resets the scene.
- Choose **Elevator**, then **Reset** to try the 155 × 150 cm cabin. The original sofa reaches the back wall while part of it still extends outside. Moving the same sofa upright clears the opening and fits inside the cabin.
- Click a number to enter a whole number of centimeters. You can also use the plus or minus buttons or drag the number horizontally. **Entry hall** and **Exit hall** are independent. The L-turn and elevator share the sofa dimensions and carry mode. **Doorway** is a separate fixed scene.

### Measure and recalculate

1. Choose **L-turn** and **Reset**, then **Measure** (M). **My plan** shows the current virtual model. **Studio** and **Loft** provide independent example drawings.
2. Select **Loft** and click the two blue dots marked **Entry hall**. Check the proposed change from 115 to 140 cm and click **Apply**. The result changes to **Turn clears** while the original 180 cm sofa is still flat. The exit hall stays at 115 cm until you change it.
3. Measure and apply the **Exit hall** at 128 cm. Click **Play full route** to watch, or **View in 3D** to inspect the turn. Only the dimensions you applied are changed.
4. The sample plans include the door and the top and front views of a sofa. In **Elevator** the plans have cabin width and depth instead of the halls. Free measurements between arbitrary points have a field selector with accepted ranges. Distances are shown to one decimal place and each applied value rounds to the nearest whole centimeter. An out-of-range value cannot be applied.

The ruler uses virtual coordinates. Live room scanning and headset tracking are future work.

### Calculation and limits

All dimensions in the solver are centimeters. A rigid box represents the sofa and contact counts as blocked. The walls appear cut away in 3D to keep the sofa visible. A 210 cm door head, 260 cm lifting ceiling and 230 cm cabin ceiling are part of the collision model.

For perpendicular halls with entry width A, exit width B and sofa depth D, each width must exceed D. The solver minimizes (A cos θ + B sin θ − D) / (sin θ cos θ) over angles strictly between 0° and 90°. The tightest angle depends on both widths. For two equal halls of width H, the flat length must be strictly below 2√2 H − 2D. The solver calculates a continuous path that translates while turning. In the equal-width case, at the 45° bottleneck the two outer walls limit the distance to the inner corner. A blocked route stops at the first contact along the demonstration path. The default limit is about 165.27 cm. A 160 cm model can clear, but the suggested 150 cm option rounds down to a 10 cm size targeting a 2 cm corner margin where possible. The live clearance is the shortest distance to the modeled walls, frame and ceilings at the current pose. Floor contact and decorative objects are excluded. These estimates do not certify a real move.

Elevator entry is straight with a centered sofa. The upright option turns the sofa through 90° in an open staging area and checks its swept height, including the peak at the diagonal. It remains upright afterward. Diagonal parking, partial carrying angles through openings, lifting labor, loose parts, other objects and real-world scans are outside this model.

## Doorway · Find a path

1. Push the sofa straight into the doorway by dragging it up. The first push measures the virtual opening. The sofa stops at contact.
2. Click **Find a path** or press **G**. The blue sofa shows the proposed alignment, and the inset shows the same move from overhead. The guide lists only the moves the current pose requires.
3. Choose **Play route** or drag the real or blue sofa one move at a time. Pull down, shift toward the center if prompted, drag right to turn, then drag up to pass through. Release between moves.
4. Scrub the timeline to examine a tricky moment, or use the Left and Right keys while in the guide. Space pauses, resumes or replays. Use **Exit guide** or Esc to keep the current pose. Press R to reset the scene.

In the default broadside collision the guide allows 61 cm to back out. It accounts for the sweeping outer corner, then turns to 90° and leaves 5 cm on each side of the door. A 6 cm side shift at 90° gives a different route. The sofa backs out 2 cm and shifts back to the center before going through. This is a feasible plan for the virtual doorway, not a search for the shortest possible path.

## Doorway · Manual controls

Select the two markers on the inner edges of the doorway in either order. **Auto-measure** selects both. The clear width is 90 cm. The white dimension labels follow the sofa in both 3D and Plan views. They show its fixed width (180 cm) and depth (80 cm). **Projected width** is the span across the doorway at the current angle. At 90° it equals the depth, 80 cm. All controls, instructions and results appear in English.

| Pose | Expected result |
| --- | --- |
| 0°, centered | Blocked. The projected width is 180 cm. |
| 87°, centered | Tight. About 0.34 cm remains on each side. |
| 90°, centered | Clear. Each side has 5 cm of space. |
| 90°, shifted right 6 cm | Blocked. The right side overlaps the frame by 1 cm. |

Choose **Side 90°** and **Center**, then drag the sofa up through the door. The first push measures the opening automatically. Release to pause, drag down to pull back, or choose **Continue** to finish. A vertical drag locks the side shift so a small amount of sideways mouse movement cannot spoil the alignment.

For automatic movement, measure the door and choose **Move through**. A blocked pose offers **Test passage** and stops at the first contact with the frame. The selected view stays active. In 3D, the camera turns toward the opening as the sofa passes. Choose **Return to start** to try again. Changing the angle or side shift resets the sofa to its starting position.

| Control | Effect |
| --- | --- |
| Drag sofa up / down or press W / S | Push through the doorway or pull back. Each key press moves 10 cm. |
| Drag sofa sideways at the start or press Left / Right | Shift in 1 cm increments, up to 30 cm either way |
| Rotation slider or Up / Down | Change angle in degrees |
| 1 / 2 / 3 | Set angle to 0° / 87° / 90° |
| Drag background, scroll, V | Orbit, zoom, or switch between perspective and plan |
| Space / Enter | Measure, start, continue, interrupt, or return |
| Esc | Return to the start |
| R / H | Reset scene / show controls |

## Doorway · What the result means

Manual passage uses a fixed yaw. The guide can combine a retreat, lateral shift, rotation and straight pass. The virtual jambs are 90 cm apart in a 15 cm wall. A negative gap denotes overlap. Touching either edge counts as blocked. Positive clearance under 1 cm on either side is tight. Larger gaps are clear in the model only. The planner checks how far the front corner can reach during the rotation. It maximizes 90 sin(a) + 40 cos(a) over the actual angle interval, adds a 2 cm stand-off from the wall, and rounds the retreat up to whole centimeters. A partially completed clear pass can continue straight. The 2 cm value is a prototype setting. This model omits height, tilting, irregular shapes, trim, obstacles, and the available room before and after the door. It cannot guarantee real-world clearance.

## Verification and shared geometry

```sh
./gradlew :test :pico:testDebugUnitTest :pico:assembleDebug :pico:lintDebug
./gradlew run
```

The original console demo remains available under `run`. Tests exercise distances, gap thresholds, manual and automatic travel, exact first contact across 1,911 poses against an independent collision check, the mesh footprint and simulated mouse input in 3D and Plan views.

- `Pivot.kt`, `Corner.kt` and `Elevator.kt` describe a route with normalized playback, the limiting dimension, a first contact and an alternative length when one is available. These are pure Kotlin.
- `FreeMove.kt` handles direct manipulation and collision response. `desktop/HandMove.kt`, `desktop/GripTracker.kt` and `desktop/HandCamera.kt` handle movement, pinch input and the optional `packaging/macos/HandVision.mm` bridge. Tests use synthetic hand samples without camera access.
- `Clearance.kt` computes the gap to the closest modeled surface. `desktop/MoveCoach.kt` derives instructions from the current route phase and pose.
- `desktop/PlanRuler.kt` and `desktop/SurveySheet.kt` convert plan clicks into world coordinates, measure distances and apply selected dimensions.
- `Geometry.kt` measures two points and computes the projected width and gaps in centimetres.
- `Simulation.kt` holds the virtual scene dimensions, two-point selection and fixed-angle motion. It clips the footprint at the opening to find the first blocked position.
- `PassageGuide.kt` computes the approach and turn. `GuidedRoute.kt` provides the same motion for playback, practice and timeline scrubbing.
- `desktop/` contains the 3D meshes, camera, depth and shadow passes, English UI and input handling. These desktop classes depend on Java AWT and Swing.

### Project origins

FitPath began with a Kotlin desktop simulation of moving furniture through a doorway. The native PICO experience adds life-size rooms, direct manipulation and guided rehearsals. My earlier app, ARMeasureToolbox, informed the two-point measurement interaction. In FitPath, the [PICO scene](pico/src/main/kotlin/com/marchdave/fitpath/FitPathApp.kt) attaches two markers to a virtual room. [RoomPlan](pico/src/main/kotlin/com/marchdave/fitpath/RoomPlan.kt) calculates the distance between them and supplies the dimensions to the route solver.

## Development and AI-assisted testing

The first Git snapshot captures the working desktop prototype. During development, three OpenAI Codex agents worked in parallel on [camera input](packaging/macos/HandVision.mm), [collision checks](src/main/kotlin/fitpath/FreeMove.kt) and [pinch detection](src/main/kotlin/fitpath/desktop/GripTracker.kt). The development session listed `gpt-6.3-astra` for these agents.

After integration, a [round-trip test](src/test/kotlin/fitpath/desktop/HandMoveTest.kt) used simulated pinches to move the sofa through the corner and back. It caught a tiny residual tilt at the starting position. [The movement code](src/main/kotlin/fitpath/desktop/HandMove.kt) now uses the exact target pose on the last step. The original equality check stayed in place. All 100 desktop tests passed in a fresh build of the first snapshot.

For the native PICO app, Codex agents worked in parallel on the sofa mesh, the three floor models and the native input APIs. The shared solver drove the 3D scene. Checks in the emulator revealed a clipped preview and an occluded measurement marker. Those checks informed the final stage placement. [CoachTest](pico/src/test/kotlin/com/marchdave/fitpath/CoachTest.kt) covers switching carry orientation, manual input, pause and replay, measurement confirmation and the fit results in each room.

After the first tabletop prototype, the walkthrough moved the room and sofa onto the same full-scale floor. The PICO emulator was used to check drag rotation, the cutaway at the bend, marker visibility and the switch between fixed and following views. [WalkViewTest](pico/src/test/kotlin/com/marchdave/fitpath/WalkViewTest.kt) checks that camera movement preserves distances, that the inside corner still blocks the sofa and that holding the view survives a change of carry angle.

In the emulator bedroom, the first Room preview placed the sofa over the bed. A diagnostic build reported zero plane and mesh anchors in that scene. Room now asks the user to mark clear floor before placing the sofa. [RoomPlacementTest](pico/src/test/kotlin/com/marchdave/fitpath/RoomPlacementTest.kt) checks the four corners while dragging, the intermediate angles of a half turn and the need to confirm a larger area after resizing.

For **My Home**, Codex agents worked in parallel on clearance calculations, adjustable room meshes, synthesized cues and interaction tests. The first integrated APK passed its unit tests but showed an empty scene in PICO Emulator 6.3.1. Attaching the main stage before loading the adjustable room restored the scene. [FitReportTest](src/test/kotlin/fitpath/FitReportTest.kt) checks the height reached while lifting and the 120 to 121 cm change at the bend. [HomeJourneyTest](pico/src/test/kotlin/com/marchdave/fitpath/HomeJourneyTest.kt) covers the tutorial, plan edits, saved settings, route suggestions and replay.

A later review found that the guide aimed for a 2 cm gap even in wide halls. The planner now searches for the largest feasible turning margin. Tests compare it with actual poses along the path. [DragViewTest](pico/src/test/kotlin/com/marchdave/fitpath/DragViewTest.kt) checks a 50 cm push with the view fixed, release and cancellation, and panel visibility near narrow doorways. Emulator checks in an 80 cm entry and 88 cm exit exposed partially hidden marker buttons. Moving the labels inward preserved both measured spans.

For guided practice, Codex agents checked the carry recommendation, contact marker and floor arrows in parallel. [GuidanceTest](pico/src/test/kotlin/com/marchdave/fitpath/GuidanceTest.kt) reproduces a 1 mm movement in the wrong direction before a 50 cm drag. In PICO Emulator, a 200 cm exit hall exposed a second problem. The corner outline crossed the clearance label. [WalkViewTest](pico/src/test/kotlin/com/marchdave/fitpath/WalkViewTest.kt) now checks that the label stays in front of that outline and below low ceilings.

Discord feedback prompted the swept-path display and the question of tilting while turning. Codex agents worked on locating the tightest point and displaying the clearance. The first emulator run revealed that the floor image was reversed along the hallway. Correcting the texture coordinates aligned the footprint with the turn. [RoutePinchTest](src/test/kotlin/fitpath/RoutePinchTest.kt) checks the measured locations. [FloorSweepTest](pico/src/test/kotlin/com/marchdave/fitpath/FloorSweepTest.kt) covers the footprint, taking over manually and a diagonal drag under a low ceiling.

### AI-generated wall art

I used OpenAI’s built-in image generator through Codex to create the mountain lake and birch grove paintings. The original PNG files identify the tool as ChatGPT and the model as `gpt-image`. FitPath embeds the paintings as static textures in its 3D scenes. The [wall art notes](pico/tools/prints/README.md) include both prompts and the JPEGs used in the app.
