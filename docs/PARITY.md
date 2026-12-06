# Feature parity

What a terrain-and-frame optimiser for 1.8.9 is expected to have (the feature set of Sodium and its 1.8.9 ports, as far as
it applies to 1.8.9), and where Nyxel stands. "Look" means the picture is identical to vanilla's with the option on.

| Feature | Nyxel | Notes |
| --- | --- | --- |
| Multi-draw / indirect chunk rendering | Yes | One arena, vertex pulling, indirect commands from a compute shader |
| Frustum culling | Yes | CPU path and GPU path |
| Occlusion culling | Yes | Depth pyramid on the GPU (instead of a cave-visibility graph) |
| Hidden-face culling | Yes | At meshing time |
| Multi-threaded chunk meshing | Yes | Thread count setting; GPU meshing for plain blocks |
| Translucency sorting | Yes | Per section back to front, re-sorted as you move |
| Smooth lighting / AO | Yes | Same maths as vanilla; also on the GPU mesher |
| Compact vertex format | Yes | 64-byte quads in a shared arena |
| Entity and block-entity culling | Yes | Asynchronous, never hides something that is visible |
| Instanced entity drawing | Yes | Legion |
| Particle culling and limits | Yes | Per-type sliders on the Performance Engine page |
| Animated textures | Yes | Uploaded from the GPU; each animation has a switch |
| Sky, sun, moon, stars, clouds, rain toggles | Yes | Default: vanilla |
| Fast GUI and text | Yes | Batched |
| Frame pacing / frame cap when unfocused | Yes | |
| Searchable settings | Yes | Type on any page |
| Live status of GPU paths | Yes | Status page |
| Frame-time overlay | Yes | Off by default |
| Distant terrain beyond the render distance | Yes | Not in Sodium |
| Map-change-safe distant terrain for servers | Yes | Not in Sodium |
| Fog-distance chunk culling | **No, on purpose** | In 1.8.9 the sky behind fully fogged terrain is not exactly the fog colour at the horizon, so removing that terrain would change the picture |
| Biome blend radius option | No | Changes the picture; vanilla's blend is kept |
| Chunk fade-in | No | Changes the picture |
| Zoom, extra HUD items | No | Not performance features |

Not measured: frame rates against Sodium-family mods. The claims above are about features, not speed.
