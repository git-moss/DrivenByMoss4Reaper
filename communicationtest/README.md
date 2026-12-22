# Communication test

Automatic tests of the communication between the Java part, the C++ backend and Reaper. They run in a real
Reaper and call the methods which are used by the controllers. The tests are not part of the release.

| Folder | Content |
|---|---|
| `java` | The test controller, is built into its own JAR file |
| `reaper` | The test runner script and the test project |
| `reaper/DrivenByMoss4Reaper-Containers.RPP` | Project with nested FX containers and modulated parameters for manual tests |
| `reaper/suites` | The tests, functions used by several suites are in `common.lua` |
| `reaper/Exchange` | Is created when running, contains the results (`result-*.txt`) |
| `reaper/Work` | Is created when running, contains copies of the test project |

## Installation

1. Close Reaper.
2. Build and install the backend if it has changed.
3. Run `gradlew installCommunicationTest`. It installs the main JAR and
   `DrivenByMoss4Reaper-CommunicationTest.jar` into the folder `drivenbymoss-libs`. Repeat this after each change
   of the Java code.
4. Start Reaper, load `reaper/DrivenByMoss4Reaper-TestRunner.lua` with *Actions - Show action list - New action -
   Load ReaScript* and run it.
5. Restart Reaper if the script asks for it and run the script again.

## Running the tests

- Close the MIDI editor and press `R` in the window of the test runner. Do not use Reaper while the tests are
  running.
- The tests open copies of the test project in their own project tab. Other projects are not changed.
- The tests of the preset name, the track and the project parameters need the plugins *Acid V* (Arturia) and
  *Ozone 12 Maximizer* (iZotope). They are skipped if the plugin is not installed.
- To run a single suite, copy its file into the folder `Exchange`.

## Removal

Press `D` in the window of the test runner, close Reaper and delete `DrivenByMoss4Reaper-CommunicationTest.jar`
from the folder `drivenbymoss-libs`.

## Not tested automatically

- Adding a device from a favourite and with the browser
- Quantize with a docked MIDI editor in the background
- Display of the preset name on the hardware
- Switching projects, restarting Reaper and the speed with large projects
