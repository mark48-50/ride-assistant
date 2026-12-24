Icon artwork is from Lucide Static v1.94.0 (`https://cdn.jsdelivr.net/npm/lucide-static@1.94.0/icons/`).
The bundled `LICENSE` is the upstream ISC license. SVG files preserve Lucide's
license comments. Animated JSONs in `../useanimations/*-loop.json` are derived
from those SVGs with `scripts/generate-semantic-icons.mjs` after SVG conversion
with `svg2lottie.py` from the locally installed Lottie Animator skill.

Each animation moves a meaningful SVG part (needle, hand, arrow, bar, eye,
pin, or map crease). The app uses the still first frame when reduced motion
or Android animation scaling is disabled.
