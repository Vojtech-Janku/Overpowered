"""A figure: one of the owner's traced silhouettes, with the joints the items are fitted to.

The joints ({j}) are marked by hand on each silhouette (poses.py): S, P, head, and ls, le, lw, lh, la and
their r twins; "l" and "r" are the picture's left and right.
"""
from dataclasses import dataclass, field

from shapely.geometry import LineString, Polygon
from shapely.ops import unary_union

GROUND = 290.0


@dataclass
class Figure:
    name: str
    j: dict
    head: tuple                          # the head's radii, across and down
    scale: float                         # 1 for a figure whose head is 13 units high
    look: int                            # where the face turns: -1 left, 1 right, 0 at the viewer
    shape: Polygon                       # the whole silhouette
    weapon: Polygon                      # what it holds, kept apart so a bought weapon can take its place
    mend: Polygon                        # what its own weapon hides
    grip: dict                           # where a hand holds a weapon, which way it points, which hand
    hands: dict = field(default_factory=dict)   # each hand, painted again over the weapon it grips

    @property
    def body(self):
        """The silhouette without its own weapon."""
        return self.shape.difference(self.weapon)

    def arm(self, side, width=7.0):
        """The arm on the picture's {side}, "l" or "r", from the shoulder to the hand, cut out of the
        silhouette: to keep an arm that crosses the trunk in front of what is worn on it."""
        line = LineString([self.j[side + "s"], self.j[side + "e"], self.j[side + "w"]]).buffer(width * self.scale)
        return unary_union([self.body.intersection(line), self.hands[side]])
