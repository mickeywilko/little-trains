# Little Trains

Ride-able narrow gauge steam trains for Minecraft 26.3, running on ordinary rails. For Fabric, Forge and NeoForge.

![Villagers riding in the carriages](gallery/modrinth/villagers-aboard.png)

## Playing

Download the file for your mod loader from [Releases](https://github.com/mickeywilko/little-trains/releases) and put it in your `mods` folder. Fabric also needs [Fabric API](https://modrinth.com/mod/fabric-api). In multiplayer, the server and every player need Little Trains for the same loader.

## Building

- The mod id and package stay `narrowgauge`; changing the id would remove trains and stations from existing worlds.
- Fabric: `sh gw.sh build` (from Git Bash) makes `build/libs/littletrains-fabric-<version>.jar`.
- NeoForge: `sh gw.sh -p neoforge build`. Forge: `sh gw.sh -p forge build`. The jars land in each folder's `build/libs`.
- `src/main` and `src/client` are shared by all three. Only `src/fabric`, `src/fabricClient`, `forge/` and `neoforge/` know about a loader; `Platform.java` lists what each must provide.
- The same train tests run on every loader: `sh gw.sh -p neoforge runGameTestServer` and `sh gw.sh -p forge runLoadertestGameTestServer`. `Tour.java` plays the real game on Forge and NeoForge.
- Tests: `sh gw.sh runGameTest` checks the train rules; `sh gw.sh runClientGameTest` plays the game and saves screenshots in `build/run/clientGameTest/screenshots`.
- Two players: run `sh gw.sh --no-daemon --project-cache-dir .gradle/client-tests runHostGameTest` and `sh gw.sh runGuestGameTest` at the same time. Two game windows join one world and ride one train.
- Models, textures, icons and sounds come from `python tools/make_assets.py`. Change shapes and colours there, not in the generated `*Mesh.java` files.
- `track/` reads rails; `entity/Locomotive.java` drives the train, with speeds and limits at the top.
- `track/Lineside.java` finds signals and stations beside the track; the station screen's messages are in `network/`.
- `block/PointsBlock.java` is the switchable junction rail. Signals only watch the way the points are set.
