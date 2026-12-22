"""A figure: one of the owner's traced silhouettes, with the joints the items are fitted to.

Its shape is kept in lists: {back} is behind the body, {body} the body, {front} pieces worn over
it, and {weapon} what it holds, kept apart so a bought weapon can take its place. The joints ({j})
are marked by hand on each silhouette (poses.py); "l" and "r" are the picture's left and right.
"""
from contextlib import contextmanager
from copy import copy

from shapely.geometry import box
from shapely.ops import unary_union

from geo import add, rot

GROUND = 290.0

# The lists a figure's pieces are kept in.
PIECES = ("back", "body", "front", "weapon", "lines", "weapon_lines", "accents")


class Figure:
    def __init__(self, j, head, scale=1.0, look=0, facing=0):
        self.j = j                # the joints: S, P, head, and ls, le, lw, lh, la and their r twins
        self.b = {"head": head}   # the head's radii, across and down
        self.scale = scale        # 1 for a figure the size the items were first drawn for
        self.look = look          # where the face turns: -1 left, 1 right, 0 at the viewer
        self.facing = facing      # -1 or 1 for a body seen from the side
        self.back, self.body, self.front, self.weapon = [], [], [], []
        self.lines = []           # extra detail lines (LineStrings), drawn as they are
        self.weapon_lines = []
        self.accents = []         # SVG elements in colour, drawn on top
        self.grip = None          # where the hand holds a weapon, which way it points, which hand
        self.hand_shapes = {}     # each hand, so a hand can be drawn again over the weapon it grips
        self.parts = {}           # the figure's own pieces by name ("weapon"): ids of the pieces
        self.torso_shape = None   # the trunk, from the shoulders to the hips

    @contextmanager
    def part(self, name):
        """Marks what is added inside the block as the figure's own {name}, so that a bought item of
        that slot can be drawn in its place."""
        before = {id(x) for x in self.pieces()}
        yield
        self.parts.setdefault(name, set()).update(id(x) for x in self.pieces() if id(x) not in before)

    def pieces(self):
        return [x for name in PIECES for x in getattr(self, name)]

    def keep(self, test):
        """A copy of the figure with only the pieces whose id {test} accepts."""
        g = copy(self)
        for name in PIECES:
            setattr(g, name, [x for x in getattr(self, name) if test(id(x))])
        return g

    def only(self, part):
        return self.keep(lambda i: i in self.parts.get(part, ()))

    def bare(self):
        """The figure without its own weapon."""
        own = set().union(*self.parts.values()) if self.parts else set()
        g = self.keep(lambda i: i not in own)
        g.weapon, g.weapon_lines = [], []
        return g

    def at_head(self, x, y):
        """A point given in the head's own frame (x towards the face's right, y down, in head radii);
        a face turned to the right is drawn as the mirror of one turned to the left."""
        rx, ry = self.b["head"]
        if self.look > 0:
            x = -x
        return add(self.j["head"], rot((x * rx, y * ry), self.j["head_tilt"]))

    def silhouette(self, with_weapon=True):
        parts = self.back + self.body + self.front + (self.weapon if with_weapon else [])
        return unary_union(parts).intersection(box(-50, -50, 250, GROUND))

    def detail(self, with_weapon=True):
        """The thin inner lines drawn on the figure itself: none on a traced silhouette."""
        return unary_union([line for line in self.lines + (self.weapon_lines if with_weapon else [])])
