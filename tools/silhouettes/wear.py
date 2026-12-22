"""Armour, cloth, hair, hats and weapons for a Figure."""

from shapely.geometry import LineString
from shapely.ops import unary_union

from geo import (add, ang, angle_of, blob, chain, circ, curve, dist, ell, hull2, lerp, mid,
                 mul, norm, perp, poly, rot, tapered, v)


# ---------------------------------------------------------------- armour
def plate(center, out, down, w, h, point=0.4):
    """One curved armour plate: a dome along {out}, with a sharp lower corner at its outer end."""
    pts = [
        add(center, mul(out, -w), mul(down, 0.1 * h)),
        add(center, mul(out, -0.55 * w), mul(down, -0.9 * h)),
        add(center, mul(out, 0.35 * w), mul(down, -1.0 * h)),
        add(center, mul(out, 1.0 * w), mul(down, -0.25 * h)),
        add(center, mul(out, (1.05 + point * 0.3) * w), mul(down, (0.55 + point) * h)),
        add(center, mul(out, 0.35 * w), mul(down, 0.45 * h)),
        add(center, mul(out, -0.75 * w), mul(down, 0.4 * h)),
    ]
    # A curved dome on top, hard corners at its ends: a forged plate, not a cushion.
    return poly(curve(pts[:4], 6) + pts[4:])


def pauldron(f, s, r=12.0, plates=3, spike=0.0, lift=0.0):
    j = f.j
    sh, el = j[s + "s"], j[s + "e"]
    down = norm(v(sh, el))
    out = norm(v(j["S"], sh))
    # The plate's "out" leans along the arm so the plates follow the shoulder's curve.
    out = norm(add(out, mul(down, 0.25)))
    pieces = []
    for i in reversed(range(plates)):
        c = add(sh, mul(down, 1.5 + i * 5.2), mul(out, 1.0 + i * 1.4), mul(f.u(), lift))
        pieces.append(plate(c, out, down, r * (1 - 0.11 * i), r * 0.62 * (1 - 0.08 * i), point=0.25 + 0.12 * i))
    if spike:
        top = add(sh, mul(out, r * 0.2), mul(f.u(), r * 0.55 + lift))
        tip = add(top, mul(norm(add(f.u(), mul(out, 0.6))), spike))
        pieces.append(tapered([add(top, mul(out, -2)), tip], 7, 0.3))
    f.front += pieces


def breastplate(f, ridge=True, low=0.8, chest_k=1.0):
    j, b = f.j, f.b
    S, P, u, us = j["S"], j["P"], f.u(), f.us()
    pts = []
    for side, sh in ((-1, j["ls"]), (1, j["rs"])):
        s_pts = [
            add(S, mul(us, side * (b["neckw"] + 2.5)), mul(u, 3.5)),
            add(lerp(S, sh, 0.78), mul(u, 2.5)),
            add(sh, mul(us, side * -2.5), mul(u, -13)),
            add(lerp(S, P, 0.3), mul(us, side * (b["chest"] * chest_k + 1.2))),
            add(lerp(S, P, 0.6), mul(us, side * (b["waist"] + 2.2))),
            add(lerp(S, P, low - 0.04), mul(us, side * (b["waist"] + 1.5))),
        ]
        if side == 1:
            s_pts.reverse()
        pts += s_pts
        if side == -1:
            pts.append(lerp(S, P, low + 0.04))
    f.front.append(blob(pts, 8))
    if ridge:
        f.lines.append(LineString(curve([add(S, mul(u, -4)), lerp(S, P, 0.35), lerp(S, P, low + 0.02)], 6)))
    # The line under the pectoral plates.
    l1 = add(lerp(S, P, 0.36), mul(us, -b["chest"] * 0.9))
    r1 = add(lerp(S, P, 0.36), mul(us, b["chest"] * 0.9))
    f.lines.append(LineString(curve([l1, add(lerp(S, P, 0.42), (0, 0)), r1], 6)))


def belt(f, at=0.8, w=3.2, buckle=True):
    j, b = f.j, f.b
    S, P, uh, u = j["S"], j["P"], f.uh(), f.u()
    c = lerp(S, P, at)
    half = b["waist"] + (b["hips"] - b["waist"]) * 0.4 + 2.5
    a = add(c, mul(uh, -half))
    bb = add(c, mul(uh, half))
    f.front.append(poly([add(a, mul(u, w)), add(bb, mul(u, w)), add(bb, mul(u, -w)), add(a, mul(u, -w))]))
    if buckle:
        f.front.append(poly([add(c, mul(uh, -3.2), mul(u, 4.2)), add(c, mul(uh, 3.2), mul(u, 4.2)),
                             add(c, mul(uh, 3.2), mul(u, -4.2)), add(c, mul(uh, -3.2), mul(u, -4.2))]))


def tassets(f, length=36.0, width=13.0, flare=5.0, rows=2, sides="lr"):
    j = f.j
    for s in sides:
        hip, kn = j[s + "h"], j[s + "k"]
        d = norm(v(hip, kn))
        sgn = -1 if s == "l" else 1
        out = (sgn * abs(perp(d)[0]), perp(d)[1] * sgn)
        out = norm(out)
        for r in reversed(range(rows)):
            top = add(hip, mul(d, -6 + r * length * 0.42), mul(out, 2))
            bot = add(top, mul(d, length * 0.62))
            f.front.append(poly([add(top, mul(out, width * 0.55)), add(top, mul(out, -width * 0.6)),
                                 add(bot, mul(out, -width * 0.55)), add(bot, mul(out, width * 0.6 + flare))]))


def greaves(f, sides="lr", knee=6.0, width=1.6):
    j, b = f.j, f.b
    for s in sides:
        kn, an = j[s + "k"], j[s + "a"]
        f.front.append(chain([lerp(kn, an, 0.08), lerp(kn, an, 0.45), lerp(an, kn, 0.05)],
                             [b["calf"][0] + width - 1, b["calf"][0] + width, b["calf"][1] + width + 0.8]))
        d = norm(v(kn, an))
        f.front.append(blob([add(kn, mul(d, -knee)), add(kn, mul(perp(d), knee * 0.95)),
                             add(kn, mul(d, knee * 0.9)), add(kn, mul(perp(d), -knee * 0.95))], 6))


def bracer(f, s, w=1.3):
    j, b = f.j, f.b
    el, wr = j[s + "e"], j[s + "w"]
    f.front.append(chain([lerp(el, wr, 0.3), lerp(el, wr, 0.95)], [b["forearm"][0] + w, b["forearm"][1] + w + 0.5]))


def boot_cuffs(f, sides="lr", at=0.18, w=3.0, h=7.0):
    """Tall boots with the tops folded over, below the knee."""
    j, b = f.j, f.b
    for s in sides:
        kn, an = j[s + "k"], j[s + "a"]
        d = norm(v(kn, an))
        n = perp(d)
        c = lerp(kn, an, at)
        r = b["calf"][0] + w
        f.front.append(poly([add(c, mul(n, -r - 1), mul(d, -h * 0.5)), add(c, mul(n, r + 1), mul(d, -h * 0.65)),
                             add(c, mul(n, r - 0.5), mul(d, h * 0.5)), add(c, mul(n, -r + 0.5), mul(d, h * 0.5))]))
        f.front.append(chain([c, lerp(c, an, 0.6), an], [r - 1, r - 1.8, b["calf"][1] + 2.2]))


# ---------------------------------------------------------------- cloth
# ---------------------------------------------------------------- hair and hats
def hat(f, brim=2.6, brim_h=0.42, tilt=-8.0, crown=0.95, plume=None, cock=0.0):
    """A wide-brimmed hat; {plume} is a curve of points in the head's frame for a feather."""
    rx, ry = f.b["head"]
    c = f.at_head(0, -0.62)
    deg = f.j["head_tilt"] + tilt
    brim_shape = ell(c, rx * brim, ry * brim_h, deg)
    if cock:
        # One side of the brim turned up.
        brim_shape = unary_union([brim_shape, ell(add(c, rot((cock * rx * brim * 0.55, -ry * 0.25), deg)),
                                                  rx * brim * 0.5, ry * brim_h * 1.4, deg + cock * 18)])
    crown_pts = [(-1.0, -0.55), (-0.9, -1.45), (-0.4, -1.75), (0.35, -1.7), (0.9, -1.45), (1.0, -0.55)]
    crown_shape = blob([add(f.j["head"], rot((x * rx, y * ry * crown), deg)) for x, y in crown_pts] +
                       [add(f.j["head"], rot((0, -0.5 * ry), deg))], 6)
    f.front.append(brim_shape)
    f.front.append(crown_shape)
    band = [add(f.j["head"], rot((x * rx, -0.82 * ry + abs(x) * 0.05 * ry), deg)) for x in (-0.98, -0.5, 0, 0.5, 0.98)]
    f.lines.append(LineString(curve(band, 5)))
    if plume:
        f.front.append(tapered([f.at_head(x, y) for x, y in plume], 5.0, 0.6))


# ---------------------------------------------------------------- weapons
def sword(f, grip, deg, blade=110.0, width=7.0, guard=24.0, handle=14.0, pommel=3.4, point=12.0, fuller=True,
          guard_curve=3.0, z="back"):
    d = ang(deg)
    n = perp(d)
    g0 = add(grip, mul(d, handle * 0.5 + 1))
    base = add(g0, mul(d, 2.5))
    tip = add(base, mul(d, blade))
    shoulder = add(base, mul(d, blade - point))
    blade_shape = poly([add(base, mul(n, width / 2)), add(shoulder, mul(n, width / 2 * 0.82)), tip,
                        add(shoulder, mul(n, -width / 2 * 0.82)), add(base, mul(n, -width / 2))])
    guard_shape = unary_union([
        tapered([add(g0, mul(n, -guard / 2), mul(d, -guard_curve)), g0, add(g0, mul(n, guard / 2), mul(d, -guard_curve))], 4.2, 4.2),
        circ(add(g0, mul(n, -guard / 2), mul(d, -guard_curve)), 2.6), circ(add(g0, mul(n, guard / 2), mul(d, -guard_curve)), 2.6),
        hull2(g0, 3.8, add(g0, mul(d, 4)), 2.5)])
    handle_shape = hull2(add(grip, mul(d, -handle * 0.5)), 2.3, g0, 2.5)
    pommel_shape = circ(add(grip, mul(d, -handle * 0.5 - pommel)), pommel)
    f.weapon += [blade_shape, guard_shape, handle_shape, pommel_shape]
    if fuller:
        f.weapon_lines.append(LineString([add(base, mul(d, 5)), add(base, mul(d, blade * 0.72))]))
    f.weapon_lines.append(LineString([add(g0, mul(n, -guard / 2 + 2), mul(d, 2.2 - guard_curve * 0.4)),
                                      add(g0, mul(d, 2.6)),
                                      add(g0, mul(n, guard / 2 - 2), mul(d, 2.2 - guard_curve * 0.4))]))
    f.grip = dict(x=grip[0], y=grip[1], angle=deg, z=z)


def rapier(f, grip, deg, blade=100.0, z="back", cup=7.5, quillon=13.0):
    d = ang(deg)
    n = perp(d)
    g0 = add(grip, mul(d, 6.5))
    tip = add(g0, mul(d, blade))
    f.weapon.append(poly([add(g0, mul(n, 1.6)), add(lerp(g0, tip, 0.85), mul(n, 0.9)), tip,
                          add(lerp(g0, tip, 0.85), mul(n, -0.9)), add(g0, mul(n, -1.6))]))
    # A cup guard round the hand, long thin quillons and a knuckle bow.
    cup_c = add(g0, mul(d, -1))
    cupshape = ell(cup_c, cup, cup * 0.55, angle_of(n))
    cupshape = cupshape.difference(ell(add(cup_c, mul(d, -2.5)), cup * 0.8, cup * 0.45, angle_of(n)).buffer(0))
    f.weapon.append(unary_union([cupshape, ell(add(cup_c, mul(d, 0.8)), cup * 0.9, cup * 0.32, angle_of(n))]))
    f.weapon.append(tapered([add(g0, mul(n, -quillon), mul(d, 1.5)), add(g0, mul(d, 0.5)), add(g0, mul(n, quillon), mul(d, -3))], 1.8, 1.8))
    f.weapon.append(circ(add(g0, mul(n, -quillon), mul(d, 1.5)), 1.6))
    f.weapon.append(circ(add(g0, mul(n, quillon), mul(d, -3)), 1.6))
    pom = add(grip, mul(d, -7.5))
    f.weapon.append(hull2(pom, 2.0, g0, 2.0))
    f.weapon.append(circ(pom, 2.8))
    f.weapon.append(tapered(curve([add(g0, mul(n, cup * 0.7)), add(grip, mul(n, cup * 0.85)), add(pom, mul(n, 1.5))], 5), 1.4, 1.4))
    f.weapon_lines.append(LineString(curve([add(cup_c, mul(n, -cup * 0.85), mul(d, 0.3)), add(cup_c, mul(d, 2.0)),
                                            add(cup_c, mul(n, cup * 0.85), mul(d, 0.3))], 5)))
    f.grip = dict(x=grip[0], y=grip[1], angle=deg, z=z)


def staff(f, bottom, top, head="orb", z="back", hand=None):
    d = norm(v(bottom, top))
    n = perp(d)
    f.weapon.append(tapered([bottom, top], 3.2, 4.0))
    deg = angle_of(d)
    if head == "orb":
        c = add(top, mul(d, 11))
        # Two prongs that cradle an orb.
        for s in (-1, 1):
            f.weapon.append(tapered(curve([add(top, mul(n, s * 1.5)), add(top, mul(n, s * 8), mul(d, 6)),
                                           add(top, mul(n, s * 9), mul(d, 15)), add(top, mul(n, s * 4.5), mul(d, 23))], 6), 3.2, 0.4))
        f.weapon.append(circ(c, 6.5))
        f.weapon.append(blob([add(top, mul(n, -3.6)), add(top, mul(d, -5)), add(top, mul(n, 3.6)), add(top, mul(d, 3))], 4))
        f.accents.append(("orb", c, 6.5))
    elif head == "crook":
        f.weapon.append(tapered(curve([top, add(top, mul(d, 10), mul(n, 3)), add(top, mul(d, 16), mul(n, 12)),
                                       add(top, mul(d, 10), mul(n, 19)), add(top, mul(d, 1), mul(n, 16))], 6), 4.0, 0.6))
    f.grip = dict(x=(hand or mid(bottom, top))[0], y=(hand or mid(bottom, top))[1], angle=deg, z=z)


def gorget(f, h=7.0):
    """A collar of plate round the base of the neck."""
    j, b = f.j, f.b
    S, u, us = j["S"], f.u(), f.us()
    f.front.append(blob([add(S, mul(us, -b["neckw"] - 4), mul(u, 1)), add(S, mul(us, -b["neckw"] - 1.5), mul(u, h)),
                         add(S, mul(us, b["neckw"] + 1.5), mul(u, h)), add(S, mul(us, b["neckw"] + 4), mul(u, 1)),
                         add(S, mul(u, -5))], 6))


def puffed_sleeve(f, s, size=0.82):
    """A doublet sleeve puffed over the upper arm."""
    j, b = f.j, f.b
    sh, el = j[s + "s"], j[s + "e"]
    d = norm(v(sh, el))
    f.front.append(ell(lerp(sh, el, 0.4), dist(sh, el) * 0.42 * size, b["arm"][0] * 1.35 * size, angle_of(d)))


def glove(f, s, cuff=4.0, length=8.0):
    """A glove with a wide flared cuff over the wrist."""
    j, b = f.j, f.b
    el, wr = j[s + "e"], j[s + "w"]
    d = norm(v(el, wr))
    n = perp(d)
    top = add(wr, mul(d, -length))
    f.front.append(poly([add(top, mul(n, b["forearm"][1] + cuff)), add(wr, mul(n, b["forearm"][1] + 1)),
                         add(wr, mul(n, -b["forearm"][1] - 1)), add(top, mul(n, -b["forearm"][1] - cuff))]))


def hair_strands(f, strands, cap=True, behind=False, tip=0.25):
    """Hair as locks, each a tapered strand ending in a point: {strands} are (points in the head's
    frame, width at the root)."""
    if cap:
        f.body.append(blob([f.at_head(x, y) for x, y in
                            ((-1.08, -0.1), (-0.97, -0.85), (-0.4, -1.16), (0.4, -1.16), (0.97, -0.85), (1.08, -0.1))], 6))
    for pts, w0 in strands:
        (f.back if behind else f.body).append(tapered([f.at_head(x, y) for x, y in pts], w0, tip))



# ---------------------------------------------------------------- pieces for the reference poses
def spikes(f, pts, out, size=6.0, width=4.0, layer="front"):
    """A row of small sharp points at {pts}, each pointing along {out} (a direction, or one per point)."""
    shapes = []
    for i, p in enumerate(pts):
        d = norm(out[i] if isinstance(out[0], (tuple, list)) else out)
        n = perp(d)
        shapes.append(poly([add(p, mul(n, width / 2)), add(p, mul(d, size)), add(p, mul(n, -width / 2))]))
    (f.front if layer == "front" else f.back if layer == "back" else f.body).extend(shapes)


def wisps(f, a, b, out, count, length, width=4.0, seed=1, layer="back", lean=0.0):
    """Long thin wisps of torn cloth hanging from the line {a}-{b} towards {out}."""
    import random
    rng = random.Random(seed)
    o = norm(out)
    n = perp(o)
    for i in range(count):
        t = (i + 0.5 + (rng.random() - 0.5) * 0.6) / count
        base = lerp(a, b, t)
        ln = length * (0.45 + rng.random() * 0.8)
        bend = (rng.random() - 0.5) * 0.6 + lean
        pts = [add(base, mul(o, -2)), add(base, mul(o, ln * 0.45), mul(n, bend * ln * 0.15)),
               add(base, mul(o, ln), mul(n, bend * ln * 0.45))]
        shape = tapered(curve(pts, 6), width * (0.6 + rng.random() * 0.6), 0.2)
        (f.back if layer == "back" else f.front).append(shape)


def wizard_hat(f, brim=2.7, height=3.4, bend=0.9, tilt=-6.0):
    """A tall pointed hat with a wide brim; its tip bends over towards {bend}."""
    rx, ry = f.b["head"]
    deg = f.j["head_tilt"] + tilt
    at = lambda x, y: add(f.j["head"], rot((x * rx, y * ry), deg))
    f.front.append(ell(at(0, -0.6), rx * brim, ry * 0.3, deg))
    left = curve([at(-1.0, -0.62), at(-0.75, -1.5), at(-0.35, -0.6 - height * 0.62), at(bend * 0.6, -0.6 - height * 0.92),
                  at(bend * 1.35, -0.6 - height * 0.98)], 6)
    right = curve([at(bend * 1.35, -0.6 - height * 0.98), at(bend * 0.55, -0.6 - height * 0.78),
                   at(0.3, -0.6 - height * 0.5), at(0.85, -1.4), at(1.0, -0.62)], 6)
    f.front.append(poly(left + right[1:]))
    f.lines.append(LineString(curve([at(-0.98, -0.78), at(0, -0.86), at(0.98, -0.78)], 4)))


def beard(f, length=2.6, width=0.9, facing=0.0, sway=0.0):
    """A long beard from the chin, ending in a point."""
    pts = [f.at_head(facing * 0.35, 0.55), f.at_head(facing * 0.3 + sway * 0.3, 0.55 + length * 0.5),
           f.at_head(facing * 0.15 + sway, 0.55 + length)]
    f.body.append(tapered(pts, f.b["head"][0] * 2 * width, 0.6))


def radiant(c, r, rays=12, long=11.0, short=6.0, seed=3):
    """A burning orb: a disc with sharp rays of two lengths round it."""
    import random
    rng = random.Random(seed)
    parts = [circ(c, r)]
    for i in range(rays):
        a = 360 * i / rays + rng.uniform(-6, 6)
        d = ang(a)
        n = perp(d)
        ln = (long if i % 2 == 0 else short) * rng.uniform(0.85, 1.15)
        base = add(c, mul(d, r - 1))
        parts.append(poly([add(base, mul(n, 2.4)), add(base, mul(d, ln)), add(base, mul(n, -2.4))]))
    return unary_union(parts)


def sickle_blade(f, grip, deg, length=70.0, curve_k=0.35, width=9.0, z="front"):
    """A long curved blade on a short haft: a crescent that thickens, then ends in a point."""
    d = ang(deg)
    n = perp(d)
    haft_end = add(grip, mul(d, 12))
    f.weapon.append(hull2(add(grip, mul(d, -6)), 2.4, haft_end, 2.4))
    tip = add(haft_end, mul(d, length), mul(n, length * curve_k * 0.4))
    outer = curve([haft_end, add(haft_end, mul(d, length * 0.35), mul(n, -width * 0.9)),
                   add(haft_end, mul(d, length * 0.75), mul(n, -width * 0.2)), tip], 8)
    inner = curve([tip, add(haft_end, mul(d, length * 0.7), mul(n, width * 0.8)),
                   add(haft_end, mul(d, length * 0.3), mul(n, width * 0.3)), haft_end], 8)
    f.weapon.append(poly(outer + inner[1:]))
    f.grip = dict(x=grip[0], y=grip[1], angle=deg, z=z)


def staff_curl(f, bottom, top, z="back", hand=None, curl=1):
    """A gnarled staff whose head splits into curling, flame-like prongs."""
    d = norm(v(bottom, top))
    n = perp(d)
    f.weapon.append(tapered([bottom, lerp(bottom, top, 0.5), top], 3.0, 4.2))
    for k, (side, h, r) in enumerate(((-1, 16, 7), (1, 20, 6), (-0.3, 24, 4))):
        pts = [add(top, mul(n, side * 1)), add(top, mul(d, h * 0.4), mul(n, side * r)),
               add(top, mul(d, h * 0.8), mul(n, side * r * 0.7)), add(top, mul(d, h), mul(n, -side * r * 0.2 * curl))]
        f.weapon.append(tapered(curve(pts, 6), 3.4, 0.4))
    f.weapon.append(ell(add(top, mul(d, -3)), 3.6, 2.6, angle_of(n)))
    hp = hand or mid(bottom, top)
    f.grip = dict(x=hp[0], y=hp[1], angle=angle_of(d), z=z)
