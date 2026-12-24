"""The fifteen figures, traced from the owner's sheet (trace.py), and where on each the items go.

Every figure's joints are marked here by hand, in the 200 x 300 picture: the head (centre, radii
across and down, tilt), the shoulders (s), elbows (e), wrists (w), hips (h) and ankles (a), and the
middle of each hand. "l" and "r" are the picture's left and right. {look} is where the face turns.
{grip} is the hand a weapon is held in, the way the weapon points (degrees: 0 right, 90 down) and
whether it is held in front of the body or behind it. A figure that holds its own weapon or
instrument marks it with {weapon}, areas of the picture that are cut out of the silhouette as its
own weapon (except where {keep} says), so that a bought weapon can take its place. {fist} draws the
hand that holds it where the silhouette shows none, and {mend} what the figure's own weapon hides:
both are only seen with a bought one.
"""
import re
from pathlib import Path

from shapely.geometry import LineString, Point, Polygon, box
from shapely.ops import unary_union

from figure import GROUND, Figure
from geo import lerp

SILHOUETTES = Path(__file__).resolve().parents[2] / "src/main/resources/static/img/silhouettes"


def strip(a, b, half):
    """A band {half} wide on each side of the line from {a} to {b}: a staff or a blade."""
    return LineString([a, b]).buffer(half, cap_style="flat")


POSES = {
    # A woman, her sword lowered in one hand, her coat torn in the wind.
    "fighter-1": dict(
        head=(100, 86, 9, 12, 0), look=0,
        ls=(77, 112), rs=(123, 112), le=(67, 150), re=(131, 149), lw=(63, 178), rw=(134, 176),
        lh=(88, 175), rh=(112, 175), la=(60, 281), ra=(145, 281), hands=dict(l=(64, 182), r=(136, 183)),
        grip=("l", 120, "front"),
        weapon=[Polygon([(40, 183.5), (58, 187.8), (69, 197), (66, 204), (44, 235), (14, 300), (-5, 300), (-5, 270),
                         (36, 190)])]),
    # A brawler, hunched, fists ready.
    "fighter-2": dict(
        head=(133, 84, 9.5, 12.5, 10), look=1,
        ls=(80, 92), rs=(140, 108), le=(42, 112), re=(160, 160), lw=(33, 135), rw=(174, 188),
        lh=(80, 180), rh=(115, 185), la=(18, 284), ra=(152, 284), hands=dict(l=(30, 142), r=(178, 195)),
        grip=("r", 75, "front")),
    # A woman, her blade resting across her shoulders.
    "fighter-3": dict(
        head=(101, 26, 10.5, 14, 0), look=0,
        ls=(74, 56), rs=(118, 57), le=(49, 93), re=(131, 109), lw=(38, 48), rw=(141, 156),
        lh=(78, 152), rh=(112, 152), la=(78, 278), ra=(165, 278), hands=dict(l=(37, 41), r=(144, 163)),
        grip=("l", 7, "back"),
        weapon=[Polygon([(2, 36), (31, 33), (47, 31), (85, 33), (119, 37), (160, 47), (198, 56), (198, 65), (160, 57),
                         (119, 48), (85, 46), (47, 48), (31, 46), (2, 45)])],
        keep=[Polygon([(82, 0), (121, 0), (121, 50), (82, 50)])],
        fist=[(32.5, 50), (31.5, 45), (31.3, 40), (32, 36.5), (33.3, 34.6), (35, 35.4), (36.2, 34), (38, 34.9),
              (39.3, 33.8), (41, 35), (42.3, 34.3), (44, 36), (45.2, 39), (44.8, 43), (43.5, 46), (43.5, 50)],
        mend=[Polygon([(81.8, 35), (100, 35), (100, 54), (83, 54), (80, 51), (80.8, 44)]),
              Polygon([(119, 32), (121, 37), (127, 43.5), (135, 49), (147, 54.5), (121, 52)])]),
    # A man, one foot on a rock, his sword planted beside him.
    "fighter-4": dict(
        head=(105, 44, 11, 13, 0), look=-1,
        ls=(45, 80), rs=(131, 86), le=(34, 114), re=(137, 112), lw=(40, 139), rw=(140, 135),
        lh=(62, 192), rh=(118, 190), la=(50, 285), ra=(156, 228), hands=dict(l=(40, 145), r=(140, 138)),
        grip=("l", 102.6, "front"),
        weapon=[Polygon([(-2, 143), (29.5, 143), (31, 145.5), (35.5, 146.5), (40.5, 145), (53, 145), (53, 157), (41, 162), (17, 297), (-2, 297)])]),
    # A crouching lunge, claws out.
    "fighter-5": dict(
        head=(148, 152, 10, 12.5, 20), look=1,
        ls=(97, 147), rs=(134, 172), le=(62, 144), re=(135, 205), lw=(34, 156), rw=(118, 250),
        lh=(80, 205), rh=(110, 205), la=(20, 284), ra=(172, 284), hands=dict(l=(28, 158), r=(113, 262)),
        grip=("l", -95, "front")),
    # A woman calling a spell into her raised hand, her robe blown back.
    "sorcerer-1": dict(
        head=(72, 52, 10, 12, 0), look=1,
        ls=(53, 79), rs=(100, 75), le=(39, 123), re=(122, 82), lw=(28, 145), rw=(140, 64),
        lh=(62, 150), rh=(92, 152), la=(70, 284), ra=(84, 276), hands=dict(l=(22, 151), r=(145, 54)),
        grip=("l", 95, "front")),
    # A man in a high collar, one hand open at his side, the other raised.
    "sorcerer-2": dict(
        head=(90, 33, 10, 13, 0), look=0,
        ls=(64, 67), rs=(109, 67), le=(47, 116), re=(131, 94), lw=(28, 134), rw=(150, 90),
        lh=(72, 170), rh=(100, 170), la=(44, 272), ra=(94, 272), hands=dict(l=(17, 145), r=(165, 78)),
        grip=("l", 95, "front")),
    # A hooded woman with a tall staff.
    "sorcerer-3": dict(
        head=(88, 72, 10, 13, 0), look=1,
        ls=(58, 98), rs=(112, 101), le=(58, 118), re=(120, 130), lw=(30, 118), rw=(124, 150),
        lh=(70, 165), rh=(105, 165), la=(68, 283), ra=(102, 272), hands=dict(l=(23, 118), r=(126, 152)),
        grip=("l", -98.5, "front"),
        weapon=[Polygon([(-2, 30), (28, 30), (28, 110), (-2, 110)]), strip((26, 129), (47, 283), 3.5)]),
    # A man leaning back, one arm flung out.
    "sorcerer-4": dict(
        head=(105, 64, 10.5, 13, 10), look=1,
        ls=(68, 84), rs=(122, 99), le=(47, 87), re=(131, 131), lw=(19, 90), rw=(150, 162),
        lh=(92, 158), rh=(124, 158), la=(50, 282), ra=(115, 284), hands=dict(l=(10, 92), r=(155, 173)),
        grip=("r", 85, "front")),
    # A woman in a long gown with a crooked staff.
    "sorcerer-5": dict(
        head=(113, 58, 10, 12.5, 0), look=-1,
        ls=(91, 91), rs=(122, 88), le=(75, 135), re=(138, 135), lw=(64, 160), rw=(155, 150),
        lh=(82, 162), rh=(108, 162), la=(60, 284), ra=(105, 283), hands=dict(l=(57, 170), r=(160, 146)),
        grip=("r", -59.4, "front"),
        weapon=[Polygon([(150, 141), (166, 106), (176, 80), (200, 76), (200, 118), (181, 123), (169, 140), (164, 146)]),
                Polygon([(132, 189), (137, 189), (129.5, 203), (125.5, 201.5)])]),
    # A man in a long coat, one hand raised as he speaks.
    "bard-1": dict(
        head=(124, 23, 10.5, 13, 0), look=0,
        ls=(94, 47), rs=(150, 47), le=(78, 78), re=(160, 80), lw=(67, 47), rw=(160, 100),
        lh=(100, 165), rh=(128, 165), la=(55, 283), ra=(125, 283), hands=dict(l=(62, 34), r=(160, 104)),
        grip=("r", 95, "front"),
        fist=[(155.5, 99), (158, 97.5), (162, 97.8), (164.5, 99), (165.8, 100.5), (165, 102), (166.3, 103.6),
              (165.3, 105.2), (166, 107), (164.6, 108.4), (163.5, 110.4), (160, 111), (156.5, 110), (154.6, 106.5),
              (154.5, 102)]),
    # A woman dancing on one foot, one arm flung up.
    "bard-2": dict(
        head=(121, 56, 10, 12.5, 0), look=0,
        ls=(103, 95), rs=(135, 103), le=(90, 48), re=(152, 125), lw=(58, 25), rw=(148, 147),
        lh=(100, 172), rh=(124, 172), la=(105, 284), ra=(121, 248), hands=dict(l=(47, 15), r=(146, 152)),
        grip=("r", 95, "front")),
    # A man with a lute, one hand in his hair.
    "bard-3": dict(
        head=(100, 24, 10.5, 13, 0), look=1,
        ls=(70, 48), rs=(112, 58), le=(40, 62), re=(137, 72), lw=(30, 84), rw=(118, 30),
        lh=(80, 150), rh=(108, 150), la=(66, 283), ra=(108, 283), hands=dict(l=(28, 87), r=(112, 17)),
        grip=("l", 100, "front")),
    # A man sitting on a rock, chin on his hand, thinking.
    "bard-4": dict(
        head=(98, 118, 10, 12, 15), look=1,
        ls=(66, 124), rs=(112, 131), le=(85, 170), re=(126, 152), lw=(118, 186), rw=(115, 140),
        lh=(60, 190), rh=(85, 190), la=(97, 272), ra=(145, 240), hands=dict(l=(123, 190), r=(110, 136)),
        grip=("l", 95, "front")),
    # A woman with a fiddle in one hand, the other held out.
    "bard-5": dict(
        head=(95, 52, 10.5, 13, 0), look=-1,
        ls=(75, 79), rs=(122, 81), le=(62, 114), re=(147, 104), lw=(47, 95), rw=(175, 90),
        lh=(85, 165), rh=(108, 165), la=(68, 256), ra=(92, 284), hands=dict(l=(35, 86), r=(187, 87)),
        grip=("l", -62, "front"),
        weapon=[Polygon([(32, 60), (50, 60), (49, 78), (40, 80), (35, 78)]),
                Polygon([(8, 82), (28, 82), (30, 88), (33.5, 90.5), (37.2, 93), (40.7, 96.5), (43, 101), (40, 113), (8, 113)])],
        fist=[(42, 84), (39, 79.5), (36, 78.6), (33.5, 79.2), (31.3, 80), (30.4, 82), (29, 83), (29.3, 85),
              (28.6, 86.7), (29.6, 88.4), (29.6, 90), (31.5, 91.5), (34.5, 92.3), (37, 92.5), (41, 91)]),
}


def outline(name):
    """The traced silhouette, read back from the picture trace.py wrote."""
    d = re.search(r' d="([^"]+)"', (SILHOUETTES / f"{name}.svg").read_text()).group(1)
    rings = []
    for ring in re.findall(r"M([^MZ]+)Z", d):
        n = [float(x) for x in ring.split()]
        rings.append(Polygon(list(zip(n[0::2], n[1::2]))).buffer(0))
    shape = Polygon()
    for r in sorted(rings, key=lambda p: -p.area):
        shape = shape.symmetric_difference(r)
    return shape.buffer(0)


def figure(name):
    """The figure {name} ("bard-2"), its own weapon cut out, ready to be dressed."""
    p = POSES[name]
    hx, hy, rx, ry, tilt = p["head"]
    j = {k: p[k] for k in ("ls", "rs", "le", "re", "lw", "rw", "lh", "rh", "la", "ra")}
    j["S"], j["P"] = lerp(j["ls"], j["rs"], 0.5), lerp(j["lh"], j["rh"], 0.5)
    j["head"], j["head_tilt"] = (hx, hy), tilt
    scale = ry / 13.0
    shape = outline(name).intersection(box(-50, -50, 250, GROUND))
    own, fist = Polygon(), Polygon(p.get("fist", ())).buffer(0.5).buffer(-1).buffer(0.5)
    if p.get("weapon"):
        own = shape.intersection(unary_union(p["weapon"])).difference(unary_union([*p.get("keep", ()), fist]))
        # Slivers of the weapon left along the cut go with it.
        rest = shape.difference(own)
        own = own.union(rest.difference(rest.buffer(-0.7).buffer(0.8)).intersection(own.buffer(1.5)))
    hand, angle, z = p["grip"]
    hands = {side: shape.intersection(Point(c).buffer(7.5 * scale)) for side, c in p["hands"].items()}
    if not fist.is_empty:
        hands[hand] = shape.intersection(fist)
    gx, gy = p["hands"][hand]
    return Figure(name, j, (rx, ry), scale, p["look"], shape, own, unary_union(p.get("mend", ())),
                  dict(x=gx, y=gy, angle=angle, z=z, hand=hand), hands)


NAMES = list(POSES)
