# Costs

Every GPU pass (`glDraw*`, `glMultiDraw*`, `glDispatch*`), buffer allocation (`glBufferStorage/Data`) and thread (`new Thread`, executors) must be justified here with a measured number (Rule 1). A file listed in the first column is exempt from the baseline check in `analysis/cost-baseline.txt`. Files not listed are unjustified: the baseline only stops the count from growing.

| file | cost | measured cost | measured gain | how measured |
|---|---|---|---|---|
