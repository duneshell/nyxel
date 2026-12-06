# Hard rules

## Rule 1: render the least, justify every cost

As long as the picture stays visually identical to vanilla, the game must render, compute and upload as little as humanly possible, and above all in the parts of the world the player cannot see (behind the camera, outside the frustum, behind opaque terrain, behind other layers, past opaque fog, facing away).

- Every cost needs a justification. A cost is GPU time, CPU time, memory traffic, a draw, a dispatch, a barrier, a copy, an upload, a state change, a buffer or a thread. The justification is a measured number that shows what the picture or the frame time gains from it, in the PATCHES file next to the change.
- A cost without a justification is cut. The same goes for a cost whose justification no longer holds after a later change: it is cut in that later change.
- "It might help", "it is cheap", "it is only diagnostics" and "it was there before" are not justifications. Diagnostics are costs too: they run on sampled frames only, or not at all.
- Work that decides what is visible (culling, merging, level of detail) is held to the same rule: it stays only while the work it saves is larger than the work it costs, measured on the slow case (4 cores, Zink).
- Nothing may change the look to save work. Merges are exact (no tolerance on light or colour), culls only drop what the pass would not have shown, level of detail only where the result is the same picture.
- Every new feature is on by default. If a path is faster, it is the path; it is not an option.
- Each PATCHES entry for a speed change states: what was cut or what is new, what it costs now, what it saves, how it was measured, and, if it was not measured, says so in as many words.
