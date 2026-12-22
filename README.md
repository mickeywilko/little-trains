# Little Trains

Ride-able narrow gauge steam trains for Minecraft 26.3 (Fabric), running on ordinary rails.

- The mod id and package stay `narrowgauge`; changing the id would remove trains and stations from existing worlds.
- Build: `sh gw.sh build` (from Git Bash), then copy `build/libs/littletrains-<version>.jar` to the game's `mods` folder.
- Tests: `sh gw.sh runGameTest` checks the train rules; `sh gw.sh runClientGameTest` plays the game and saves screenshots in `build/run/clientGameTest/screenshots`.
- Two players: run `sh gw.sh --no-daemon --project-cache-dir .gradle/client-tests runHostGameTest` and `sh gw.sh runGuestGameTest` at the same time. Two game windows join one world and ride one train.
- Multiplayer: the same jar goes in the `mods` folder of the server and of every player, along with Fabric API.
- Models, textures, icons and sounds come from `python tools/make_assets.py`. Change shapes and colours there, not in the generated `*Mesh.java` files.
- `track/` reads rails; `entity/Locomotive.java` drives the train, with speeds and limits at the top.
- `track/Lineside.java` finds signals and stations beside the track; the station screen's messages are in `network/`.
- `block/PointsBlock.java` is the switchable junction rail. Signals only watch the way the points are set.
