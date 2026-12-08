# Credits and licenses

Nyxel is licensed under the **GNU GPL v3.0 or later** (see `LICENSE`). All code in this repository is original: the terrain engine
(`dev.apex.terrain`, `dev.apex.mc`) and everything else under
`ornithe/src/main/java/dev/apex`.

## Third-party material

| Project | License | Where |
|---|---|---|
| **AMD FidelityFX SDK** | MIT (`docs/third-party/FidelityFX-SDK-license.md`) | Algorithms adapted in the GPU texture/sharpening code |

## Ideas (no code copied)

Design ideas (persisted level-of-detail data, five detail levels, GPU indirect multi-draw, cached draw batches when the camera is still,
far-distance fog blending, entity/chunk occlusion culling) were taken from the public descriptions of Voxy, Distant Horizons,
Sodium, Alloyium and Brute Force Rendering Culling, and from public descriptions of GPU-driven rendering, hierarchical-Z occlusion culling, persistent mapped
buffers and indirect multi-draw, and from the way several open-source Minecraft performance mods are described in their
documentation. No source code of any of them is included, copied or translated. Code of LGPL- or GPL-licensed projects was
not consulted for writing it.

## Required at runtime (not bundled)

- **Pylon** (https://modrinth.com/mod/pylon): provides LWJGL 3 for legacy Minecraft. Nyxel needs it installed but does not
  include or modify it.

- **Pylon** (notdevcody, LGPL-3.0, https://github.com/notdevcody/pylon): the window, input and GL platform layer, imported into `platform/` at v0.3.2.
