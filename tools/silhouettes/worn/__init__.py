"""How each item of the Agora is worn: one module to a kind of item.

Each module has {ITEMS}: the item's art name and the function that fits its picture to a figure. The
function gets the Figure and returns a {Worn}. All fifteen figures go through the same function,
which reads their joints; a figure that needs its own numbers has them in the module's tables.
"""
from dataclasses import dataclass

import numpy as np


@dataclass
class Worn:
    """An item on a figure: canvases (raster.py), each painted at its own depth."""
    back: np.ndarray | None = None    # behind the body
    coat: np.ndarray | None = None    # right over the body, under everything else worn: cloth that
                                      # takes the place of the coat the figure has on
    front: np.ndarray | None = None   # over the body, at the item's place among the others
    svg: str = ""                     # more SVG painted over {front}: things that move
    move: tuple | None = None         # how far {back} is moved from where it is painted, across and down
