# Nyxel

A performance engine for Minecraft 1.8.9 (Ornithe, Fabric). Vanilla's picture, drawn by a GPU-driven engine.

This is the minimal tree: optimisations are always on. Options > Video Settings opens a small Nyxel screen with 13 switches (saved to `config/nyxel.properties`) and a button to the game's own video settings.

## What it does

- Terrain: sections in one GPU arena, compute-shader culling, one indirect multi-draw per layer, GPU meshing of plain cubes.
- Entities: instanced GPU path for players, mobs, armour stands and block entities; asynchronous hidden-entity culling.
- The rest of the frame: GUI and text batching, particles, lighting, sound, resource reload, frame pacing, input smoothing.
- Motion between ticks: other players and mobs on the arrival times of their packets; your camera one tick ahead with the game's own movement code, fading out near other players.
- Multiplayer: chunk packets unpacked off the main thread; lighting and packet work spread over frames.

## Requirements

- Minecraft 1.8.9 on Ornithe with Fabric Loader, Java 25+
- [Pylon](https://modrinth.com/mod/pylon) 0.2.7 or newer
- OpenGL 4.3 for the GPU-driven paths (the CPU paths draw on older drivers)

## Build

```
./gradlew :ornithe:1.8.9:assemble
```

The mod jar is `build/libs/1.8.9/nyxel1.8.9.jar`.

## License

GPL-3.0-or-later, see `LICENSE` and [CREDITS.md](CREDITS.md). Rules for changes: [docs/RULES.md](docs/RULES.md).
