"""The twelve poses, four for each class: two men and two women.

Each pose places a figure's joints by hand (neck, pelvis, shoulders, elbows, wrists, hips, knees,
ankles, in the 200 x 300 viewBox, ground at y 290) and draws on them: the body from kit, then
hair, cloth, armour and the weapon as outlines. In an outline, a point marked S is a sharp corner
(the tip of a lock of hair, a tatter, a spike); every other point is passed through smoothly.

The stances follow reference pictures the owner chose; the figures are drawn anew, not traced.
The order in each class's list is the number stored in app_user.silhouette.
"""
from shapely.geometry import LineString

from geo import add, blob, circ, curve, ell, lerp, outline, stroke, tapered
import kit
import wear as w

S = "s"


def fighter_1():
    """A man in a wide, low stance, his sword thrust out to one side, the other hand a claw."""
    f = kit.pose("m", head=(121, 68), head_tilt=-10, S=(128, 90), P=(131, 166),
                 ls=(98, 99), rs=(160, 99), le=(79, 126), re=(182, 128), lw=(61, 150), rw=(195, 160),
                 lh=(115, 168), rh=(148, 168), lk=(88, 222), rk=(176, 218), la=(84, 268), ra=(190, 268))
    f.back.append(stroke([(138, 88), (158, 74), (176, 60), (196, 50)], 9, 0.3))
    f.back.append(stroke([(140, 93), (162, 86), (180, 74), (199, 68)], 7, 0.3))
    # The coat's skirt: a flap flung out to one side, a ragged panel hanging between the legs.
    f.back.append(outline([(118, 158), (100, 176), (72, 193), (38, 212, S), (66, 210), (92, 206), (100, 238, S),
                           (110, 222), (116, 262, S), (125, 236), (134, 256, S), (139, 232), (152, 246, S),
                           (154, 222), (168, 236, S), (163, 212), (157, 188), (150, 158)]))
    f.head()
    kit.torso(f, chest=1.0, waist=0.86, hips=1.1, neck=8)
    kit.leg(f, "l", k=1.25, boot=2.5, toe=(-1, 0.6))
    kit.leg(f, "r", k=1.25, boot=2.5, toe=(1, 0.5))
    kit.arm(f, "l", k=1.3, hand="fist", toward=(40, 140))
    kit.arm(f, "r", k=1.3, hand="claw", toward=(202, 182), spread=1.3, curl=0.35)
    kit.hair(f, [(-1.0, 0.1), (-1.05, -0.6), (-0.4, -1.85, S), (-0.3, -1.1), (0.45, -2.05, S), (0.4, -1.1),
                 (1.3, -1.75, S), (0.95, -0.85), (1.95, -1.05, S), (1.1, -0.4), (1.85, -0.2, S), (1.05, 0.15),
                 (1.0, 0.35)])
    w.greaves(f, knee=7)
    w.tassets(f, length=28, width=15, flare=6)
    w.breastplate(f)
    w.belt(f)
    w.bracer(f, "l", w=2.0)
    w.bracer(f, "r", w=2.0)
    w.gorget(f, h=8)
    w.pauldron(f, "l", r=19, plates=3, spike=11)
    w.pauldron(f, "r", r=20, plates=3, spike=13)
    with f.part("weapon"):
        w.sword(f, (61, 150), 206, blade=66, width=8.5, guard=24, handle=14, pommel=3.6, point=13, z="front")
    f.grip["hand"] = "l"
    return kit.transform(f, 0.86, dx=-14)


def fighter_2():
    """A hooded man, head bowed, his sword held low, a long scarf and sash streaming out behind him."""
    f = kit.pose("m", head=(80, 68), head_tilt=-16, S=(89, 90), P=(94, 165),
                 ls=(72, 99), rs=(108, 99), le=(70, 134), re=(124, 132), lw=(64, 171), rw=(111, 151),
                 lh=(85, 166), rh=(104, 166), lk=(82, 216), rk=(114, 220), la=(87, 266), ra=(123, 266))
    f.back.append(stroke([(94, 86), (114, 92), (134, 99), (152, 102), (174, 110)], 9, 0.4))
    f.back.append(stroke([(94, 90), (112, 100), (128, 111), (144, 116), (162, 126)], 7, 0.4))
    f.back.append(stroke([(108, 152), (130, 162), (150, 160), (166, 168), (180, 162), (190, 146)], 8, 0.3))
    f.back.append(stroke([(108, 158), (128, 170), (148, 176), (160, 186), (166, 194)], 6, 0.3))
    f.back.append(stroke([(110, 156), (134, 166), (156, 168), (176, 176)], 5, 0.3))
    f.head()
    kit.torso(f, chest=1.4, waist=1.25, hips=0.9, neck=6)
    kit.baggy_leg(f, "l", k=1.05, toe=(-1, 0.65))
    kit.baggy_leg(f, "r", k=1.05, toe=(0.7, 0.45))
    kit.arm(f, "l", k=1.05, hand="fist", toward=(60, 186))
    kit.arm(f, "r", k=1.05, hand="fist", toward=(104, 160))
    # Wrappings round the shins.
    for s in "lr":
        kn, an = f.j[s + "k"], f.j[s + "a"]
        for t in (0.3, 0.48, 0.66, 0.84):
            c = lerp(kn, an, t)
            f.lines.append(LineString([add(c, (-7, -1.5)), add(c, (7, 1.5))]))
    w.belt(f, at=0.86)
    with f.part("head"):
        kit.hair(f, [(-1.05, 0.55), (-1.3, -0.3), (-1.0, -1.15), (-0.2, -1.6), (0.75, -1.75, S), (1.25, -1.0),
                     (1.55, -0.1), (1.75, 0.9), (2.05, 1.7), (2.3, 2.6, S), (1.6, 2.4), (0.6, 2.55), (-0.5, 2.4),
                     (-1.6, 2.6, S), (-1.4, 1.9), (-0.9, 1.25)], layer="front")
    w.bracer(f, "l", w=1.6)
    with f.part("weapon"):
        w.sword(f, (64, 172), 116, blade=100, width=6.5, guard=18, handle=13, pommel=3.0, point=10, z="front")
    f.grip["hand"] = "l"
    return f


def fighter_3():
    """A woman walking towards you, one foot before the other, her sword trailing low behind her."""
    f = kit.pose("f", head=(100, 66), head_tilt=8, S=(101, 89), P=(105, 165),
                 ls=(81, 97), rs=(122, 99), le=(70, 128), re=(131, 127), lw=(68, 164), rw=(137, 148),
                 lh=(94, 168), rh=(117, 168), lk=(99, 222), rk=(117, 216), la=(102, 270), ra=(108, 264))
    kit.hair(f, [(-0.05, -1.14), (0.8, -0.98), (1.22, -0.42), (1.55, 0.45), (1.95, 1.5), (2.35, 2.6),
                 (2.55, 3.55, S), (2.12, 2.95), (1.98, 3.75, S), (1.66, 2.7), (1.42, 3.3, S), (1.18, 1.9),
                 (0.98, 0.9), (0.9, 0.25), (-0.88, 0.25), (-1.02, 0.95), (-0.95, 1.7, S), (-1.2, 0.7),
                 (-1.14, -0.3), (-0.82, -0.95)], layer="back")
    kit.hair(f, [(-1.06, -0.05), (-0.98, -0.82), (-0.4, -1.16), (0.4, -1.16), (0.98, -0.82), (1.06, -0.05),
                 (0.7, -0.5), (-0.2, -0.62, S), (-0.75, -0.42)])
    f.head()
    kit.torso(f, chest=1.0, waist=0.72, hips=1.25, neck=4.8)
    kit.leg(f, "l", k=1.05, boot=1.5, toe=(0, 0.4))
    kit.leg(f, "r", k=1.05, boot=1.5, toe=(0.1, 0.4))
    kit.arm(f, "l", k=1.0, hand="claw", toward=(64, 190), spread=1.1, curl=0.4)
    kit.arm(f, "r", k=1.0, hand="fist", toward=(128, 160))
    w.breastplate(f, chest_k=1.0)
    w.belt(f, at=0.86)
    w.greaves(f, width=1.2)
    w.bracer(f, "l", w=2.2)
    w.bracer(f, "r", w=1.2)
    w.pauldron(f, "l", r=14, plates=3, spike=15)
    w.spikes(f, [(66, 140), (65, 148), (66, 132)], [(-1, -0.3), (-1, 0), (-1, -0.6)], size=6, width=3.5)
    with f.part("weapon"):
        w.sword(f, (139, 138), 122, blade=128, width=6.5, guard=22, handle=13, pommel=3.2, point=10, z="back")
    return f


def fighter_4():
    """A woman seen from the side, her greatsword planted point down before her, both hands on it."""
    f = kit.pose("f", head=(111, 68), head_tilt=-12, S=(113, 95), P=(114, 166),
                 ls=(114, 102), rs=(110, 101), le=(105, 128), re=(100, 133), lw=(71, 121), rw=(73, 131),
                 lh=(118, 170), rh=(110, 170), lk=(121, 216), rk=(110, 216), la=(124, 268), ra=(114, 270))
    # Hair: close over the skull, falling straight down the back to the waist in long points.
    kit.hair(f, [(-0.55, -0.98), (0.2, -1.16), (0.95, -0.85), (1.25, -0.2), (1.25, 0.7), (1.32, 1.9),
                 (1.42, 3.1), (1.56, 4.3), (1.62, 5.25, S), (1.3, 4.55), (1.24, 5.4, S), (1.0, 4.3),
                 (0.88, 4.95, S), (0.72, 3.6), (0.62, 2.2), (0.55, 1.0), (0.3, 0.2), (-0.2, -0.45),
                 (-0.85, -0.42, S)], layer="back")
    f.head_profile(facing=-1, nose=0.7, jaw=-0.2)
    kit.hair(f, [(-0.95, -0.25, S), (-0.85, -0.85), (-0.2, -1.14), (0.7, -0.95), (1.05, -0.3), (0.9, 0.3),
                 (0.4, -0.35), (-0.35, -0.55)])
    # Torso in profile: chest forward, a straight back, the hips swaying back.
    f.torso_shape = outline([(106, 94), (120, 95), (124, 106), (123, 122), (120, 136), (121, 148), (127, 160),
                             (129, 172), (123, 182), (108, 182), (103, 172), (102, 160), (101, 148), (100, 138),
                             (96, 128), (91, 118), (95, 108), (101, 101)])
    f.body.append(f.torso_shape)
    kit.leg(f, "l", k=1.0, boot=2.0, toe=(1, 0.2))
    kit.leg(f, "r", k=1.0, boot=2.0, toe=(-1, 0.75))
    kit.arm(f, "l", k=1.0, hand="fist", toward=(62, 116))
    kit.arm(f, "r", k=1.05, hand="fist", toward=(64, 128))
    # Armour: a spiked pauldron, vambraces, plated hips, spikes down the backs of the legs, a spur.
    f.front.append(outline([(104, 99), (114, 95, S), (126, 90, S), (122, 99), (128, 103, S), (121, 107),
                            (124, 114, S), (116, 115), (108, 110)]))
    for s_ in "lr":
        el, wr = f.j[s_ + "e"], f.j[s_ + "w"]
        a, b = lerp(el, wr, 0.25), lerp(el, wr, 0.85)
        f.front.append(outline([add(a, (0, -6)), add(b, (0, -5)), add(b, (0, 5)), add(a, (2, 7, )), add(a, (8, 4), ) + ("s",)]))
    f.front.append(outline([(101, 164), (126, 158), (132, 172, S), (124, 169), (120, 182, S), (112, 172),
                            (104, 180, S), (101, 172)]))
    w.spikes(f, [(129, 194), (128, 206), (131, 240), (130, 252), (121, 244), (120, 256)],
             (1, 0.55), size=6.5, width=4)
    f.front.append(w.radiant((128, 284), 1.3, rays=6, long=3.6, short=3.6, seed=1))
    with f.part("weapon"):
        w.sword(f, (68, 127), 72, blade=136, width=11, guard=30, handle=19, pommel=4.5, point=13, z="front")
    f.grip["hand"] = "lr"
    f.facing = -1
    # Seen from the side, the shoulders overlap; the cracks go on the chest instead.
    f.torso_box = dict(x=101, y=104, w=20, h=44)
    return f


POSES = {"fighter": [fighter_1, fighter_2, fighter_3, fighter_4]}


# ================================================================ Sorcerer
EYES = "#d9ccff"


def sorcerer_1():
    """A tall gaunt man in a horned cowl and a high-winged collar, his long clawed hands spread low."""
    f = kit.pose("m", head=(100, 77), S=(100, 99), P=(100, 160),
                 ls=(81, 108), rs=(119, 108), le=(72, 140), re=(128, 140), lw=(60, 166), rw=(140, 166),
                 lh=(93, 160), rh=(107, 160), lk=(95, 222), rk=(105, 222), la=(95, 276), ra=(105, 276))
    # The robe: narrow at the chest, falling wide to the ground in two long points, open over the feet.
    f.back.append(outline([(87, 110), (85, 150), (73, 208), (54, 258), (32, 289, S), (60, 285), (80, 281),
                           (90, 271, S), (95, 260), (100, 256), (105, 260), (110, 271, S), (120, 281), (140, 285),
                           (168, 289, S), (146, 258), (127, 208), (115, 150), (113, 110)]))
    for x0, d in ((96, -1), (104, 1)):
        f.body.append(outline([(x0 - 3, 258), (x0 + 3, 258), (x0 + 3.5, 280), (x0 + d * 12, 289, S),
                               (x0 - 4 * d if d < 0 else x0 - 4, 289), (x0 - 3.5, 280)]))
    kit.torso(f, chest=0.9, waist=0.7, hips=0.7, neck=5.5)
    kit.arm(f, "l", k=0.8, hand="claw", toward=(46, 196), spread=1.7, curl=0.55)
    kit.arm(f, "r", k=0.8, hand="claw", toward=(154, 196), spread=1.7, curl=0.55, thumb=-1)
    # A head under the cowl, shown only when a bought hat takes the cowl's place.
    with f.part("spare"):
        f.head()
    # Horned cowl with a tall crest, and a pointed chin.
    with f.part("head"):
        f.body.append(outline([(*f.at_head(*p[:2]), *p[2:]) for p in
                               [(-0.72, 0.85), (-1.0, 0.1), (-1.05, -0.55), (-1.75, -1.2, S), (-0.7, -0.86),
                                (-0.32, -1.18), (0, -2.15, S), (0.32, -1.18), (0.7, -0.86), (1.75, -1.2, S),
                                (1.05, -0.55), (1.0, 0.1), (0.72, 0.85), (0, 1.12, S)]]))
        for sgn in (-1, 1):
            eye = outline([f.at_head(sgn * 0.12, 0.05), f.at_head(sgn * 0.55, -0.2) + ("s",), f.at_head(sgn * 0.45, 0.12)])
            f.accents.append(("glow", eye, (EYES, 0.9)))
    # The winged collar, rising behind the head to two sharp points.
    for sgn in (-1, 1):
        f.front.append(outline([(100 + sgn * 6, 100), (100 + sgn * 15, 103), (100 + sgn * 22, 94),
                                (100 + sgn * 31, 70, S), (100 + sgn * 18, 84), (100 + sgn * 12, 93)]))
    f.front.append(outline([(88, 103), (112, 103), (100, 122, S)]))
    # Spines along the shoulders and cuffs.
    for sgn in (-1, 1):
        w.spikes(f, [(100 + sgn * 22, 105), (100 + sgn * 25, 109), (100 + sgn * 26, 114)],
                 [(sgn, -0.4), (sgn, 0), (sgn, 0.4)], size=11, width=4.5)
        el, wr = f.j[("l" if sgn < 0 else "r") + "e"], f.j[("l" if sgn < 0 else "r") + "w"]
        w.spikes(f, [lerp(el, wr, 0.15), lerp(el, wr, 0.35)], (sgn, -0.5), size=8, width=4)
    for y in (126, 136, 146):
        f.lines.append(circ((100, y), 1.4).boundary)
    f.grip = dict(x=60, y=166, angle=110, z="front")
    return f


def sorcerer_2():
    """An old wizard seen from the side, in a tall bent hat, leaning on a gnarled staff."""
    f = kit.pose("m", head=(104, 110), head_tilt=-6, S=(108, 126), P=(110, 190),
                 ls=(98, 130), rs=(118, 130), le=(74, 146), re=(128, 160), lw=(51, 136), rw=(120, 180),
                 lh=(104, 190), rh=(116, 190), lk=(100, 240), rk=(118, 240), la=(98, 284), ra=(120, 284))
    f.head_profile(facing=-1, nose=1.2)
    w.beard(f, length=3.1, width=0.85, facing=-0.4, sway=-0.2)
    # The robe, wide at the hem, its far sleeve hanging long behind.
    f.body.append(outline([(90, 122), (118, 120), (134, 128), (142, 146), (147, 176), (156, 204, S),
                           (146, 202), (149, 236), (158, 270), (168, 289, S), (132, 290), (98, 290),
                           (70, 290, S), (68, 280), (76, 246), (80, 208), (82, 170), (84, 140)]))
    kit.arm(f, "l", k=1.0, hand="fist", toward=(44, 134))
    # The near sleeve hangs from the forearm that holds the staff.
    f.front.append(outline([(92, 126), (74, 136), (58, 130), (52, 138), (53, 160), (60, 206, S), (72, 190),
                            (84, 168), (94, 150)]))
    with f.part("head"):
        w.wizard_hat(f, brim=2.9, height=4.0, bend=1.3, tilt=-2)
    with f.part("weapon"):
        w.staff_curl(f, (47, 289), (44, 70), hand=(51, 136))
    f.grip["z"] = "front"
    f.grip["hand"] = "l"
    f.facing = -1
    for line in ([(84, 168), (110, 172), (140, 172)], [(112, 196), (110, 240), (106, 288)]):
        f.lines.append(LineString(curve(line, 4)))
    return f


def sorcerer_3():
    """A hooded woman raising a burning orb high in one hand, a staff in the other."""
    f = kit.pose("f", head=(102, 136), head_tilt=4, S=(102, 152), P=(104, 208),
                 ls=(86, 158), rs=(119, 158), le=(64, 140), re=(142, 182), lw=(50, 114), rw=(171, 199),
                 lh=(96, 208), rh=(112, 208), lk=(96, 250), rk=(112, 250), la=(96, 284), ra=(112, 284))
    f.back.append(outline([(88, 158), (82, 182), (70, 228), (56, 268), (46, 289, S), (156, 289, S), (148, 262),
                           (138, 224), (128, 186), (118, 158)]))
    f.head()
    kit.torso(f, chest=1.0, waist=0.8, hips=1.0, neck=5)
    kit.arm(f, "l", k=0.95, hand="open", toward=(44, 96), spread=1.5, curl=0.2)
    kit.arm(f, "r", k=0.95, hand="fist", toward=(178, 199))
    # The sleeve of the raised arm falls back from the forearm into a long point.
    f.front.append(outline([(56, 122), (66, 138), (82, 150), (92, 160), (86, 172), (72, 194), (52, 214, S),
                            (57, 176), (56, 146)]))
    f.front.append(outline([(126, 168), (150, 184), (170, 196), (178, 206), (172, 244, S), (160, 222),
                            (146, 204), (130, 188)]))
    with f.part("head"):
        # A deep hood, darkness where the face should be.
        f.front.append(outline([(84, 160), (86, 142), (90, 120), (98, 106), (106, 105), (116, 114), (121, 132),
                                (120, 150), (122, 162), (102, 176, S)]))
        f.lines.append(LineString(curve([(94, 156), (91, 138), (96, 122), (104, 118), (112, 126), (114, 142),
                                         (110, 158)], 6)))
    orb = w.radiant((38, 82), 9, rays=12, long=15, short=8, seed=5)
    f.front.append(orb)
    f.accents.append(("ring", circ((38, 82), 7), "#b7a2ff"))
    with f.part("weapon"):
        w.staff(f, (176, 289), (179, 146), head="orb", hand=(171, 199))
    f.grip["z"] = "front"
    f.grip["hand"] = "r"
    return f


def sorcerer_4():
    """A witch floating above the ground, leaning into the wind, wild-haired and ragged, a curved blade raised."""
    f = kit.pose("f", head=(124, 100), head_tilt=-14, S=(124, 122), P=(110, 178),
                 ls=(110, 127), rs=(139, 133), le=(96, 112), re=(152, 152), lw=(86, 96), rw=(156, 134),
                 lh=(101, 178), rh=(121, 180), lk=(96, 220), rk=(118, 222), la=(92, 250), ra=(114, 252))
    # The ragged skirt, streaming down and back into long tatters; she floats, no feet on the ground.
    hem = kit.hem((28, 238), (150, 256), (-0.45, 1), 9, 22, seed=4, lean=-0.3)
    f.back.append(outline([(122, 170), (98, 170), (84, 192), (62, 214), (40, 230), *hem, (150, 230), (140, 200), (132, 176)]))
    w.wisps(f, (34, 252), (140, 270), (-0.4, 1), 8, 14, width=2.5, seed=8)
    kit.torso(f, chest=0.95, waist=0.75, hips=0.9, neck=4.5)
    kit.arm(f, "l", k=0.85, hand="fist", toward=(78, 84))
    kit.arm(f, "r", k=0.85, hand="fist", toward=(160, 118))
    f.head()
    kit.hair(f, [(-0.95, 0.3), (-1.05, -0.5), (-0.5, -1.2), (0.2, -1.95, S), (0.5, -1.15), (1.4, -1.85, S),
                 (1.0, -0.85), (2.3, -1.05, S), (1.2, -0.35), (2.5, 0.15, S), (1.25, 0.25), (2.1, 1.0, S),
                 (1.05, 0.7), (1.4, 1.6, S), (0.8, 0.9)], layer="back")
    kit.hair(f, [(-1.05, 0.0), (-0.98, -0.82), (-0.4, -1.16), (0.4, -1.16), (0.98, -0.82), (1.05, 0.0),
                 (0.5, -0.45), (-0.5, -0.45)])
    # Rags hanging from the arms.
    w.wisps(f, (100, 118), (92, 106), (0.3, 1), 4, 18, width=3.5, seed=3, layer="back")
    w.wisps(f, (146, 146), (154, 140), (0.4, 1), 4, 16, width=3.5, seed=4, layer="back")
    with f.part("weapon"):
        w.sickle_blade(f, (86, 96), -118, length=58, curve_k=-0.55, width=10, z="front")
        f.grip["hand"] = "l"
        w.staff_curl(f, (136, 268), (176, 50), hand=(156, 134), z="front")
    return f


POSES["sorcerer"] = [sorcerer_1, sorcerer_2, sorcerer_3, sorcerer_4]


# ================================================================ Bard
def bard_hat(f, brim=2.5, tilt=-10, plume=((0.6, -1.5), (1.7, -2.2), (2.9, -2.3), (3.8, -1.7))):
    w.hat(f, brim=brim, brim_h=0.38, tilt=tilt, crown=0.95, cock=0.6, plume=plume)


def bard_1():
    """A man in mid-leap, one leg tucked, his rapier drawn back over his head, the cape flying up behind."""
    f = kit.pose("m", head=(96, 80), head_tilt=-12, S=(102, 100), P=(112, 160),
                 ls=(88, 104), rs=(118, 102), le=(70, 86), re=(136, 124), lw=(80, 64), rw=(152, 142),
                 lh=(104, 162), rh=(120, 162), lk=(62, 180), rk=(110, 222), la=(52, 214), ra=(100, 266))
    with f.part("cloak"):
        f.back.append(outline([(108, 100), (126, 92), (150, 80), (178, 64), (196, 58, S), (186, 76), (198, 86, S),
                               (180, 96), (194, 112, S), (172, 112), (182, 132, S), (160, 124), (140, 124), (122, 120)]))
    f.head()
    kit.torso(f, chest=1.05, waist=0.86, hips=0.95, neck=6)
    kit.leg(f, "l", k=1.15, boot=2.5, air=(-0.3, 1))
    kit.leg(f, "r", k=1.15, boot=2.5, toe=(-1, 0.4))
    kit.arm(f, "l", k=1.05, hand="fist", toward=(84, 54))
    kit.arm(f, "r", k=1.05, hand="open", toward=(162, 152), spread=1.4)
    w.boot_cuffs(f, at=0.2, w=3.5, h=9)
    w.belt(f, at=0.84)
    w.puffed_sleeve(f, "l", size=0.8)
    w.puffed_sleeve(f, "r", size=0.8)
    with f.part("head"):
        bard_hat(f, tilt=-12)
    with f.part("weapon"):
        w.rapier(f, (80, 64), 16, blade=110, z="back")
    f.grip["hand"] = "l"
    return f


def bard_2():
    """A woman in a deep lunge, her rapier thrust low and forward, the other hand raised behind her."""
    f = kit.pose("f", head=(116, 78), head_tilt=12, S=(112, 100), P=(122, 168),
                 ls=(98, 104), rs=(126, 100), le=(80, 128), re=(146, 86), lw=(60, 146), rw=(162, 70),
                 lh=(114, 170), rh=(130, 170), lk=(96, 214), rk=(156, 216), la=(62, 262), ra=(152, 264))
    with f.part("cloak"):
        f.back.append(outline([(116, 98), (134, 106), (152, 126), (172, 150), (194, 178, S), (182, 182),
                               (196, 214, S), (176, 206), (184, 242, S), (164, 222), (160, 252, S), (148, 216),
                               (138, 176), (124, 140), (112, 116)]))
    w.hair_strands(f, [([(0.6, 0.2), (1.2, 0.9), (1.7, 1.2)], 9), ([(0.5, 0.6), (0.9, 1.4), (1.3, 1.9)], 7)], behind=True)
    f.head()
    kit.torso(f, chest=1.0, waist=0.72, hips=1.2, neck=4.5)
    kit.leg(f, "l", k=1.05, boot=2.0, toe=(-1, 0.55))
    kit.leg(f, "r", k=1.05, boot=2.0, toe=(1, 0.4))
    kit.arm(f, "l", k=0.95, hand="fist", toward=(48, 156))
    kit.arm(f, "r", k=0.95, hand="open", toward=(172, 56), spread=1.5)
    w.boot_cuffs(f, at=0.2, w=3, h=8)
    w.belt(f, at=0.84)
    w.glove(f, "l")
    with f.part("head"):
        bard_hat(f, tilt=8, plume=((-0.4, -1.5), (0.6, -2.4), (1.9, -2.7), (3.1, -2.2)))
    with f.part("weapon"):
        w.rapier(f, (60, 146), 154, blade=100, z="front")
    f.grip["hand"] = "l"
    f.accents.append(("ring", circ((168, 60), 6), "#e8c878"))
    return f


def bard_3():
    """A man in a long split-tailed coat, feet wide, rapier pointed down, his hat swept off in a flourish."""
    f = kit.pose("m", head=(96, 72), head_tilt=-4, S=(98, 95), P=(100, 166),
                 ls=(80, 101), rs=(116, 101), le=(66, 128), re=(142, 92), lw=(58, 156), rw=(166, 80),
                 lh=(90, 168), rh=(110, 168), lk=(70, 218), rk=(130, 218), la=(58, 268), ra=(142, 268))
    # The coat: fitted at the chest, its tails split and flaring wide behind the legs.
    f.back.append(outline([(82, 104), (80, 140), (78, 170), (62, 206), (44, 246, S), (64, 234), (78, 224),
                           (96, 196), (100, 178), (104, 196), (122, 224), (138, 236), (158, 250, S),
                           (138, 208), (122, 170), (118, 140), (116, 104)]))
    w.hair_strands(f, [([(0.7, 0.1), (1.0, 0.7), (1.0, 1.2)], 8), ([(-0.7, 0.1), (-1.0, 0.7), (-1.0, 1.2)], 8)], behind=True)
    f.head()
    kit.torso(f, chest=1.05, waist=0.84, hips=0.95, neck=6)
    kit.leg(f, "l", k=1.1, boot=2.5, toe=(-1, 0.5))
    kit.leg(f, "r", k=1.1, boot=2.5, toe=(1, 0.5))
    kit.arm(f, "l", k=1.0, hand="fist", toward=(54, 172))
    kit.arm(f, "r", k=1.0, hand="fist", toward=(176, 74))
    w.boot_cuffs(f, at=0.22, w=3.5, h=12)
    w.belt(f, at=0.8)
    w.puffed_sleeve(f, "l", size=0.75)
    w.puffed_sleeve(f, "r", size=0.75)
    # The hat, held out at arm's length, its plume trailing.
    hc = (176, 70)
    f.front.append(ell(hc, 21, 7, -18))
    f.front.append(blob([add(hc, p) for p in [(-11, 0), (-10, -11), (-2, -15), (8, -13), (11, -2), (0, 3)]], 6))
    f.front.append(tapered([add(hc, p) for p in [(-4, -12), (-16, -22), (-30, -24), (-42, -18)]], 5, 0.6))
    with f.part("weapon"):
        w.rapier(f, (58, 156), 104, blade=106, z="front")
    f.grip["hand"] = "l"
    return f


def bard_4():
    """A woman caught in a twirl, rapier raised high, her cape wrapping round her in a wide spiral."""
    f = kit.pose("f", head=(92, 76), head_tilt=10, S=(96, 98), P=(100, 166),
                 ls=(82, 104), rs=(110, 102), le=(68, 82), re=(128, 124), lw=(62, 56), rw=(142, 146),
                 lh=(92, 168), rh=(108, 168), lk=(98, 220), rk=(84, 216), la=(110, 270), ra=(72, 262))
    with f.part("cloak"):
        # The cape, flung out wide by the spin, its edge in deep folds.
        f.back.append(outline([(100, 100), (132, 92), (166, 98), (192, 114, S), (184, 128), (200, 150, S), (186, 160),
                               (196, 188, S), (176, 186), (176, 214, S), (158, 198), (144, 220, S), (136, 192),
                               (120, 170), (108, 140)]))
    w.hair_strands(f, [([(0.7, -0.3), (1.5, -0.1), (2.2, 0.4)], 9), ([(0.8, 0.3), (1.5, 0.8), (2.0, 1.4)], 7)], behind=True)
    f.head()
    kit.torso(f, chest=1.0, waist=0.72, hips=1.2, neck=4.5)
    kit.leg(f, "l", k=1.0, boot=2.0, toe=(1, 0.4))
    kit.leg(f, "r", k=1.0, boot=2.0, toe=(-1, 0.6))
    kit.arm(f, "l", k=0.95, hand="fist", toward=(60, 44))
    kit.arm(f, "r", k=0.95, hand="open", toward=(150, 160), spread=1.4)
    w.boot_cuffs(f, at=0.2, w=3, h=9)
    w.belt(f, at=0.82)
    w.glove(f, "l")
    with f.part("head"):
        bard_hat(f, tilt=10, brim=2.4, plume=((-0.5, -1.4), (-1.5, -2.2), (-2.8, -2.4), (-3.8, -1.8)))
    with f.part("weapon"):
        w.rapier(f, (62, 56), 290, blade=96, z="front")
    f.grip["hand"] = "l"
    return f


POSES["bard"] = [bard_1, bard_2, bard_3, bard_4]
