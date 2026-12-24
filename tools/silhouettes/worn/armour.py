"""Armour: the trunk's plate bent to the figure's trunk, and a shoulder plate turned with each arm.

All five pictures show the same thing from the front, so the same places are marked on each of them
({MARKS}) and on each figure ({FIGURES}), and any armour fits any figure by joining the two. The
trunk's plate is bent like rubber; the shoulder plates are cut off and moved whole, as steel is.
"""
from shapely.geometry import LineString, Polygon
from shapely.ops import unary_union

from geo import angle_of, ell, lerp, v
from raster import BLACK, art, bend, outside, piece, place, region, stack, without
from worn import Worn

SIDES = ("l", "r")      # the order of every pair below: the picture's left and right

# The places marked on every cut-out, in its pixels. "top" is the collar's corners and "neck" its foot,
# "chest" the sides under the arms, "crest" the upper corners of the skirt's plates, "hips" and "hem" the
# outer tips of its upper and lower plates; "throat", "belt" and "tip" are the middle line; and
# "shoulders" the joints the shoulder plates turn about.
MARKS = {
    "gold-trim-plate": dict(
        top=((166, 13), (288, 12)), neck=((160, 63), (296, 62)), chest=((133, 245), (330, 245)),
        waist=((159, 300), (309, 300)), crest=((144, 317), (324, 318)),
        hips=((98, 403), (360, 402)), hem=((62, 518), (390, 518)),
        throat=(243, 105), belt=(257, 385), tip=(254, 597), shoulders=((100, 118), (357, 118))),
    "obsidian-armour": dict(
        top=((149, 13), (270, 13)), neck=((145, 62), (283, 62)), chest=((112, 238), (314, 238)),
        waist=((141, 292), (286, 292)), crest=((108, 330), (318, 330)),
        hips=((68, 400), (351, 400)), hem=((48, 533), (361, 532)),
        throat=(217, 108), belt=(226, 385), tip=(224, 582), shoulders=((95, 122), (337, 122))),
    "silver-scale-armour": dict(
        top=((137, 10), (264, 14)), neck=((132, 62), (273, 62)), chest=((113, 250), (283, 250)),
        waist=((127, 300), (268, 300)), crest=((112, 317), (285, 316)),
        hips=((68, 398), (324, 398)), hem=((42, 540), (344, 543)),
        throat=(216, 122), belt=(212, 375), tip=(212, 577), shoulders=((85, 118), (322, 118))),
    "beast-bone-armour": dict(
        top=((133, 12), (255, 17)), neck=((122, 62), (262, 62)), chest=((99, 243), (298, 243)),
        waist=((131, 315), (280, 310)), crest=((107, 333), (296, 327)),
        hips=((67, 415), (335, 410)), hem=((57, 530), (345, 522)),
        throat=(210, 105), belt=(227, 380), tip=(233, 603), shoulders=((75, 115), (322, 115))),
    "wolf-pelt": dict(
        top=((181, 10), (305, 17)), neck=((185, 50), (300, 58)), chest=((130, 253), (333, 245)),
        waist=((156, 318), (316, 318)), crest=((150, 327), (322, 328)),
        hips=((107, 415), (360, 410)), hem=((84, 523), (381, 512)),
        throat=(262, 130), belt=(257, 365), tip=(262, 605), shoulders=((120, 110), (370, 110))),
}

# The line between each shoulder plate and the trunk, from the top down.
CUTS = {
    "gold-trim-plate": (
        [(108, -5), (110, 20), (113, 42), (126, 70), (152, 97), (140, 118),
         (129, 146), (118, 172), (110, 220), (100, 300)],
        [(337, -5), (337, 20), (334, 45), (330, 68), (315, 98), (328, 115),
         (343, 145), (346, 170), (333, 240), (340, 300)]),
    "obsidian-armour": (
        [(126, -5), (128, 40), (134, 53), (144, 85), (158, 126), (130, 128),
         (105, 150), (99, 175), (97, 213), (90, 300)],
        [(292, -5), (291, 40), (286, 54), (283, 85), (273, 126), (300, 128),
         (328, 150), (326, 180), (321, 223), (332, 300)]),
    "silver-scale-armour": (
        [(95, -5), (92, 50), (104, 68), (131, 122), (110, 140), (98, 168), (92, 228), (85, 300)],
        [(307, -5), (310, 58), (305, 92), (292, 120), (306, 135), (310, 160), (293, 228), (300, 300)]),
    "beast-bone-armour": (
        [(105, -5), (111, 50), (104, 80), (102, 100), (111, 122), (101, 150), (96, 175), (88, 225), (80, 300)],
        [(262, -5), (264, 35), (272, 62), (274, 97), (300, 126), (310, 145), (314, 170), (303, 230), (310, 300)]),
    "wolf-pelt": (
        [(168, -5), (174, 28), (185, 44), (203, 75), (222, 108), (222, 140),
         (215, 165), (150, 205), (133, 222), (130, 250), (95, 405)],
        [(310, -5), (302, 62), (303, 90), (300, 130), (310, 160), (342, 195), (340, 225), (333, 243), (355, 372)]),
}

# Where the trunk's own picture ends under the shoulder plates, if not at that line: the fur goes on
# under the fur, so that no gap opens when the arm is lifted.
UNDER = {"wolf-pelt": (
    [(180, -5), (186, 44), (150, 66), (150, 205), (133, 222), (130, 250), (95, 405)],
    [(312, -5), (312, 54), (335, 75), (335, 190), (340, 225), (333, 243), (355, 372)])}

# The same places on the figures, in units, and how far apart shoulder plates of the right "size" for the
# figure have their joints. Where the figure's own joints and the general rule do not do: "shoulders",
# the joints the plates sit on; "turn", the degrees a plate is turned (None: the rule); and "clear", an
# area no armour may cover.
FIGURES = {
    "fighter-1": dict(
        top=((89, 96), (111, 96)), neck=((88, 106), (112, 106)), chest=((81, 133), (112, 133)),
        waist=((83, 143), (109, 143)), hips=((76, 163), (122, 163)), hem=((69, 184), (129, 184)),
        throat=(100, 115), belt=(98, 159), tip=(100, 198), size=44),
    "fighter-2": dict(
        top=((112, 81), (142, 97)), neck=((104, 88), (139, 109)), chest=((88, 128), (133, 143)),
        waist=((83, 143), (121, 155)), hips=((64, 166), (135, 176)), hem=((55, 194), (142, 203)),
        throat=(127, 111), belt=(106, 170), tip=(101, 216), size=56,
        shoulders=((86, 93), (142, 109)), turn=(28, None)),
    "fighter-3": dict(
        top=((90, 39), (112, 39)), neck=((86, 51), (111, 51)), chest=((78, 87), (117, 90)),
        waist=((81, 99), (113, 99)), hips=((65, 124), (123, 124)), hem=((59, 151), (132, 151)),
        throat=(99, 61), belt=(96, 119), tip=(95, 169), size=48),
    "fighter-4": dict(
        top=((90, 55), (120, 56)), neck=((82, 63), (121, 67)), chest=((54, 122), (118, 124)),
        waist=((61, 138), (113, 138)), hips=((47, 168), (129, 168)), hem=((44, 200), (135, 200)),
        throat=(102, 82), belt=(87, 163), tip=(88, 222), size=80,
        shoulders=((56, 80), (131, 86))),
    "fighter-5": dict(
        top=((126, 140), (143, 157)), neck=((117, 142), (135, 163)), chest=((93, 160), (126, 180)),
        waist=((87, 173), (113, 187)), hips=((68, 185), (113, 205)), hem=((62, 205), (120, 217)),
        throat=(126, 165), belt=(96, 193), tip=(94, 222), size=45),
    "sorcerer-1": dict(
        top=((63, 63), (83, 63)), neck=((61, 73), (86, 71)), chest=((54, 100), (88, 98)),
        waist=((50, 118), (80, 118)), hips=((42, 139), (92, 139)), hem=((36, 162), (104, 162)),
        throat=(77, 82), belt=(69, 134), tip=(74, 178), size=46),
    "sorcerer-2": dict(
        top=((79, 45), (101, 45)), neck=((77, 56), (103, 56)), chest=((77, 97), (111, 97)),
        waist=((78, 109), (113, 109)), hips=((70, 132), (128, 132)), hem=((63, 157), (138, 157)),
        throat=(90, 70), belt=(97, 128), tip=(98, 174), size=47),
    "sorcerer-3": dict(
        top=((77, 84), (100, 84)), neck=((74, 93), (104, 93)), chest=((74, 121), (113, 121)),
        waist=((74, 136), (112, 136)), hips=((64, 157), (122, 157)), hem=((57, 181), (128, 181)),
        throat=(91, 103), belt=(94, 153), tip=(92, 199), size=52),
    "sorcerer-4": dict(
        top=((92, 75), (114, 79)), neck=((88, 84), (112, 87)), chest=((85, 111), (121, 114)),
        waist=((97, 131), (126, 128)), hips=((85, 153), (140, 148)), hem=((77, 178), (146, 180)),
        throat=(103, 96), belt=(113, 146), tip=(112, 193), size=52),
    "sorcerer-5": dict(
        top=((101, 71), (121, 71)), neck=((99, 83), (117, 82)), chest=((89, 104), (109, 105)),
        waist=((85, 120), (104, 119)), hips=((78, 138), (114, 138)), hem=((71, 160), (120, 160)),
        throat=(104, 92), belt=(94, 133), tip=(94, 176), size=38),
    "bard-1": dict(
        top=((112, 35), (135, 35)), neck=((109, 44), (139, 44)), chest=((103, 84), (152, 84)),
        waist=((117, 101), (151, 101)), hips=((104, 126), (161, 126)), hem=((95, 152), (167, 152)),
        throat=(124, 58), belt=(133, 121), tip=(130, 172), size=51),
    "bard-2": dict(
        top=((110, 69), (132, 69)), neck=((109, 84), (131, 85)), chest=((101, 111), (137, 111)),
        waist=((99, 127), (123, 128)), hips=((89, 148), (135, 147)), hem=((82, 171), (141, 170)),
        throat=(119, 97), belt=(111, 143), tip=(112, 189), size=38,
        shoulders=((102, 86), (135, 103)), turn=(92, None)),
    "bard-3": dict(
        top=((86, 35), (108, 36)), neck=((82, 45), (104, 50)), chest=((68, 92), (115, 92)),
        waist=((71, 116), (116, 116)), hips=((60, 138), (126, 138)), hem=((56, 161), (131, 161)),
        throat=(98, 62), belt=(97, 134), tip=(98, 181), size=48,
        shoulders=((67, 49), (114, 66))),
    # The hand at the chin and the gap under it are what makes him think: they stay clear.
    "bard-4": dict(
        top=((86, 120), (102, 131)), neck=((78, 123), (99, 133)), chest=((60, 145), (101, 146)),
        waist=((57, 165), (93, 167)), hips=((45, 180), (97, 181)), hem=((46, 196), (105, 190)),
        throat=(92, 138), belt=(79, 178), tip=(84, 201), size=43,
        shoulders=((66, 124), (119, 135)), clear=[(95, 126), (113, 131), (116, 150), (100, 152)]),
    "bard-5": dict(
        top=((85, 64), (106, 64)), neck=((83, 74), (108, 74)), chest=((81, 101), (117, 101)),
        waist=((81, 112), (115, 112)), hips=((72, 133), (125, 133)), hem=((66, 156), (130, 156)),
        throat=(94, 87), belt=(97, 129), tip=(97, 173), size=47),
}

HANGING = (100, 80)     # the way the arms hang on the pictures: degrees, 90 straight down
FOLLOW = 0.75           # how much of the arm's turn a shoulder plate takes part in


def plate_areas(img, lines):
    """The two areas of a cut-out outside the lines {lines}: from each line to the picture's edge."""
    edges = -5, img.shape[1] + 5
    return [Polygon([*line, (x, line[-1][1]), (x, line[0][1])]).buffer(0) for line, x in zip(lines, edges)]


def without_plates(img, area):
    """The trunk alone, darkening to the figure's black along the cut: the shoulder plates' shadow."""
    out = without(img, area)
    light = 1 - region(area, img.shape[:2], soft=16)
    black = BLACK * out[..., 3:]
    out[..., :3] = black + (out[..., :3] - black) * light
    return out


def crest(marks, places, i):
    """Where on the figure the skirt's upper corner goes: as it lies between waist and hips on the item."""
    waist, hips, corner = (complex(*marks[k][i]) for k in ("waist", "hips", "crest"))
    to_waist, to_hips = (complex(*places[k][i]) for k in ("waist", "hips"))
    to = to_waist + (corner - waist) / (hips - waist) * (to_hips - to_waist)
    return to.real, to.imag


def trunk(img, marks, places, shoulders):
    pairs = [(marks[k], places[k]) for k in ("throat", "belt", "tip")]
    for k in ("top", "neck", "chest", "waist", "hips", "hem"):
        pairs += zip(marks[k], places[k])
    pairs += zip(marks["shoulders"], shoulders)
    pairs += [(marks["crest"][i], crest(marks, places, i)) for i in (0, 1)]
    return bend(img, pairs)


def swing(f, i):
    """How far the upper arm is turned from the way it hangs on the pictures: degrees, -180 to 180."""
    shoulder, elbow = f.j[SIDES[i] + "s"], f.j[SIDES[i] + "e"]
    return (angle_of(v(shoulder, elbow)) - HANGING[i] + 180) % 360 - 180


def arm(f, side):
    """The arm below the shoulder plate, which stays in front of the trunk's armour."""
    shoulder, elbow, wrist = (f.j[side + k] for k in "sew")
    return LineString([lerp(shoulder, elbow, .4), elbow, wrist]).buffer(5.5 * f.scale).union(f.hands[side])


def fitted(name):
    marks = MARKS[name]

    def fit(f):
        img, places = art(name), FIGURES[f.name]
        shoulders = places.get("shoulders", (f.j["ls"], f.j["rs"]))
        turns = [swing(f, i) * FOLLOW if t is None else t for i, t in enumerate(places.get("turn", (None, None)))]
        scale = places["size"] / (marks["shoulders"][1][0] - marks["shoulders"][0][0])

        under = unary_union(plate_areas(img, UNDER.get(name, CUTS[name])))
        body = trunk(without_plates(img, under), marks, places, shoulders)
        body = outside(body, unary_union([arm(f, side) for side in SIDES]))
        plates = [place(piece(img, area), marks["shoulders"][i], shoulders[i], scale, turns[i])
                  for i, area in enumerate(plate_areas(img, CUTS[name]))]
        head = ell(f.j["head"], *f.head, f.j["head_tilt"])
        return Worn(front=outside(stack(body, *plates), head.union(Polygon(places.get("clear")))))
    return fit


ITEMS = {name: fitted(name) for name in MARKS}
