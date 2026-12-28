"""Cloaks and robes.

A cloak comes apart into its mantle (the collar and what lies on the shoulders), bent over the shoulders in
front of the body, and its cloth, hung behind it. Many figures have a cape or a coat of their own that is part of
the silhouette: the bought cloth is painted over it too, so that it takes its place, and the body stays in front.
"""
import math

import numpy as np
from shapely.geometry import LineString, Polygon
from shapely.ops import unary_union

from geo import add, angle_of, dist, lerp, rot, v as way
from raster import art, bend, curve, drape, inside, outside, piece, shade, spread, stack, untrimmed, without
from worn import Worn

# The cut-outs, in their pixels. {shoulders}, {clasp} (its middle first), {rim} (the collar's two corners) and
# {tips} (the lowest at the shoulders) are where the mantle is pinned to the figure; {mantle} is its outline, along
# the ragged lower edge, and {mouth} the inside of the collar. {lines} run down the cloth: its left edge, its
# middle and its right edge.
CLOAKS = {
    "crimson-cloak": dict(
        shoulders=((165, 72), (402, 72)), clasp=[(315, 104), (313, 79), (320, 131), (298, 104), (333, 103)],
        rim=((240, 12), (339, 22)), tips=((115, 145), (430, 142)),
        mantle=[(90, -5), (445, -5), (445, 152), (434, 150), (416, 138), (398, 130), (391, 122), (378, 119),
                (362, 115), (345, 110), (334, 108), (328, 118), (320, 134), (312, 122), (300, 108), (290, 106),
                (270, 112), (252, 118), (238, 118), (222, 122), (205, 119), (186, 128), (176, 139), (156, 136),
                (141, 134), (109, 156), (90, 150)],
        mouth=[(234, -5), (345, -5), (344, 21), (337, 24), (326, 33), (316, 78), (308, 82), (296, 66), (284, 32),
               (256, 22), (240, 13)],
        lines=[[(142, 134), (112, 190), (88, 252), (90, 330), (45, 405), (0, 480), (0, 590), (0, 662)],
               [(285, 134), (270, 250), (262, 400), (255, 550), (255, 700)],
               [(414, 138), (425, 212), (424, 300), (450, 380), (482, 475), (464, 550), (468, 630)]]),
    "feather-cloak": dict(
        shoulders=((80, 78), (335, 78)), clasp=[(260, 80)], rim=((190, 5), (289, 19)), tips=((10, 157), (370, 200)),
        mantle=[(-5, -5), (380, -5), (380, 206), (374, 206), (355, 190), (338, 170), (331, 150), (328, 150),
                (332, 202), (318, 180), (300, 150), (289, 118), (282, 125), (280, 150), (276, 170), (262, 145),
                (244, 118), (238, 150), (228, 190), (215, 217), (211, 217), (205, 165), (203, 143), (185, 158),
                (165, 178), (140, 208), (136, 206), (146, 150), (100, 172), (66, 193), (60, 192), (75, 155), (54, 151),
                (30, 158), (-5, 160)],
        mouth=[(183, -5), (295, -5), (292, 18), (284, 24), (274, 32), (266, 68), (256, 72), (244, 50), (237, 27),
               (210, 16), (188, 5)],
        lines=[[(60, 90), (5, 158), (4, 240), (15, 360), (0, 480), (16, 560), (25, 661)],
               [(200, 90), (190, 300), (185, 500), (185, 661)],
               [(350, 90), (374, 200), (362, 280), (360, 420), (364, 570), (335, 655)]]),
    "torn-cloak": dict(
        shoulders=((135, 82), (352, 82)), clasp=[(285, 100)], rim=((193, 9), (320, 28)), tips=((112, 98), (367, 100)),
        mantle=[(90, -5), (385, -5), (385, 101), (367, 101), (350, 98), (335, 103), (322, 113), (305, 129), (290, 145),
                (272, 162), (257, 170), (264, 155), (269, 141), (255, 145), (235, 151), (210, 161), (202, 156),
                (225, 142), (250, 130), (275, 117), (297, 104), (275, 109), (250, 113), (225, 114), (210, 107),
                (190, 99), (170, 93), (150, 88), (130, 92), (111, 100), (90, 100)],
        mouth=[(188, -5), (325, -5), (322, 27), (312, 30), (302, 38), (289, 68), (278, 66), (264, 48), (250, 32),
               (225, 19), (194, 8)],
        lines=[[(112, 100), (100, 170), (28, 255), (14, 380), (0, 460), (18, 540), (0, 655)],
               [(240, 100), (230, 300), (215, 500), (205, 655)],
               [(368, 100), (376, 183), (412, 315), (433, 470), (412, 560), (400, 640)]]),
}

# How a cloak hangs from each figure: the {left} and the {right} edge of its cloth, from the shoulders down, and
# {cape}, the parts of the silhouette that are the cape or coat the figure came with, which the cloth covers. What
# else a figure may have: {wind}, the cloth blows to the right, so the picture is mirrored; {sag}, how much lower the
# hem is in the middle; {arms}, those that are in front of the cloth; {rock}, the "cape" is a rock the cloth lies on.
# And for the mantle: {size} (1 is as wide as the shoulders are marked), {shift}, and where the {clasp} and the two
# corners of the collar's {rim} are.
CLOTH = {
    "fighter-1": dict(
        wind=True,
        left=[(78, 110), (68, 150), (64, 200), (58, 245), (54, 286)],
        right=[(124, 110), (136, 150), (152, 192), (182, 222), (197, 255), (197, 289)],
        cape=[[(128, 170), (134, 188), (139, 207), (143, 230), (146, 250), (148, 268), (150, 292), (200, 292),
               (200, 190), (140, 180)],
              [(103, 202), (113, 212), (122, 232), (130, 250), (137, 266), (138, 276), (124, 276), (100, 212)],
              [(103, 202), (95, 212), (88, 225), (83, 236), (82, 258), (110, 286), (113, 250)]]),
    "fighter-2": dict(
        size=1.1, shift=(3, -1), clasp=(126, 111), rim=[(117, 86), (143, 104)], sag=14,
        left=[(74, 92), (60, 120), (40, 148), (19, 172), (6, 205), (3, 255)],
        right=[(142, 108), (156, 140), (168, 170), (184, 203), (197, 235), (197, 274)],
        cape=[[(72, 146), (64, 160), (57, 174), (40, 200), (20, 215), (10, 215), (10, 170), (45, 150)],
              [(91, 199), (80, 218), (64, 234), (50, 246), (56, 250), (82, 262), (95, 240)],
              [(91, 199), (102, 205), (116, 211), (133, 218), (146, 226), (152, 236), (140, 240), (108, 258),
               (95, 240)],
              [(177, 203), (180, 212), (181, 220), (180, 232), (197, 236), (197, 203)]]),
    "fighter-3": dict(
        wind=True,
        left=[(76, 55), (68, 100), (56, 150), (47, 200), (42, 245), (38, 276)],
        right=[(118, 56), (130, 100), (146, 150), (164, 200), (184, 245), (195, 282)]),
    "fighter-4": dict(
        size=1.0, shift=(1, -4), clasp=(98, 82),
        left=[(50, 76), (38, 115), (32, 150), (27, 200), (19, 245), (12, 284)],
        right=[(122, 76), (142, 112), (168, 145), (178, 190), (184, 230), (182, 272)]),
    "fighter-5": dict(
        size=1.1, shift=(3, 0), clasp=(123, 169), rim=[(128, 145), (137, 167)],
        left=[(98, 146), (80, 158), (58, 172), (30, 186), (10, 205), (3, 238)],
        right=[(134, 172), (115, 195), (95, 220), (72, 250), (52, 280)],
        cape=[[(72, 187), (70, 196), (66, 205), (50, 222), (20, 250), (-5, 232), (0, 205), (50, 192)]]),
    "sorcerer-1": dict(
        wind=True,
        left=[(54, 78), (46, 110), (38, 150), (16, 190), (4, 225), (6, 284)],
        right=[(98, 76), (106, 110), (122, 150), (150, 180), (182, 203), (197, 238), (197, 272)],
        cape=[[(46, 148), (50, 170), (54, 195), (60, 222), (66, 245), (70, 256), (71, 266), (60, 268), (20, 285),
               (0, 285), (0, 195), (38, 152)],
              [(85, 130), (92, 145), (98, 162), (99, 182), (95, 208), (90, 235), (87, 258), (90, 262), (100, 285),
               (160, 290), (200, 250), (200, 180), (110, 145)]]),
    "sorcerer-2": dict(
        left=[(64, 68), (62, 110), (58, 150), (42, 185), (16, 210), (2, 235), (2, 262)],
        right=[(108, 68), (118, 105), (136, 140), (154, 180), (182, 206), (197, 232), (192, 282)],
        cape=[[(79, 118), (74, 135), (66, 160), (59, 185), (54, 205), (51, 223), (30, 224), (0, 250), (0, 215),
               (50, 185), (70, 140)],
              [(97, 172), (88, 190), (80, 206), (73, 221), (87, 218), (87, 200)],
              [(111, 102), (112, 125), (117, 150), (119, 175), (118, 200), (116, 212), (113, 224), (116, 250),
               (125, 262), (165, 275), (200, 235), (200, 200), (150, 180), (130, 125)]]),
    "sorcerer-3": dict(
        wind=True, arms="l",
        left=[(60, 98), (62, 130), (56, 160), (45, 195), (40, 230), (46, 282)],
        right=[(112, 102), (124, 132), (150, 153), (180, 172), (192, 205), (197, 245), (197, 288)],
        cape=[[(68, 148), (64, 165), (61, 190), (62, 220), (69, 250), (50, 268), (38, 220), (44, 195), (60, 165)],
              [(89, 194), (87, 215), (84, 238), (82, 252), (90, 250), (99, 246), (96, 222), (92, 205)],
              [(116, 118), (113, 140), (113, 160), (116, 185), (116, 215), (113, 245), (120, 250), (138, 278),
               (200, 290), (200, 170), (130, 135)]]),
    "sorcerer-4": dict(
        wind=True,
        left=[(72, 86), (82, 120), (80, 155), (60, 185), (46, 215), (38, 262)],
        right=[(120, 98), (136, 130), (158, 165), (180, 198), (197, 226), (196, 288)],
        cape=[[(87, 158), (84, 172), (80, 184), (60, 198), (50, 190), (70, 170)],
              [(143, 168), (139, 190), (135, 215), (129, 240), (125, 256), (140, 262), (178, 285), (202, 230),
               (165, 195), (148, 178)]]),
    "sorcerer-5": dict(
        wind=True,
        left=[(93, 90), (84, 125), (74, 160), (50, 193), (18, 215), (2, 245), (8, 282)],
        right=[(121, 89), (122, 120), (124, 160), (132, 200), (150, 233), (180, 258), (194, 290)],
        cape=[[(75, 165), (72, 185), (69, 205), (45, 245), (40, 268), (0, 268), (0, 225), (50, 190), (68, 172)],
              [(85, 210), (89, 225), (94, 245), (99, 264), (101, 276), (88, 284), (86, 255)],
              [(115, 165), (119, 185), (121, 203), (118, 228), (114, 252), (113, 272), (135, 275), (200, 292),
               (200, 260), (130, 200), (118, 170)]]),
    "bard-1": dict(
        left=[(96, 46), (92, 80), (62, 110), (28, 130), (7, 153), (6, 190), (10, 218)],
        right=[(148, 48), (160, 90), (170, 125), (184, 158), (194, 195), (182, 262)],
        cape=[[(103, 72), (118, 96), (112, 112), (103, 137), (98, 150), (94, 165), (92, 171), (83, 189), (60, 197),
               (20, 210), (0, 160), (40, 120), (90, 85)],
              [(152, 124), (152, 140), (152, 165), (149, 190), (145, 212), (142, 226), (158, 245), (185, 215),
               (195, 190), (180, 140), (165, 113), (159, 119)]]),
    "bard-2": dict(
        shift=(0, -9),
        left=[(104, 94), (90, 112), (60, 120), (32, 144), (9, 168), (5, 200), (14, 254)],
        right=[(133, 104), (130, 130), (138, 153), (166, 166), (193, 178), (190, 215), (166, 258)],
        cape=[[(101, 110), (98, 135), (93, 158), (88, 180), (86, 200), (88, 220), (66, 255), (15, 255), (0, 200),
               (0, 160), (40, 130), (85, 114)],
              [(127, 146), (128, 160), (124, 174), (116, 184), (109, 190), (110, 215), (140, 255), (172, 225),
               (195, 180), (150, 165)]]),
    "bard-3": dict(
        left=[(72, 48), (60, 100), (50, 140), (26, 170), (6, 198), (8, 240)],
        right=[(112, 58), (118, 100), (130, 130), (160, 148), (190, 172), (197, 200), (178, 256)],
        cape=[[(69, 113), (67, 128), (68, 142), (72, 152), (50, 200), (0, 225), (0, 195), (40, 150), (58, 122)],
              [(116, 112), (118, 128), (118, 143), (140, 182), (150, 240), (200, 200), (200, 165), (130, 125)]]),
    "bard-4": dict(
        rock=True, shift=(-2, 5), clasp=(95, 140), rim=[(85, 122), (106, 131)],
        left=[(62, 126), (46, 150), (30, 180), (22, 205), (12, 232), (8, 266)],
        right=[(110, 132), (105, 165), (95, 200), (90, 235), (86, 270)],
        cape=[[(64, 128), (61, 150), (55, 175), (52, 196), (62, 206), (82, 211), (90, 262), (80, 285), (0, 285),
               (0, 200), (30, 180), (50, 145)]]),
    "bard-5": dict(
        left=[(76, 80), (78, 110), (56, 138), (24, 158), (6, 188), (2, 220), (8, 254)],
        right=[(120, 82), (122, 115), (140, 136), (168, 154), (190, 183), (192, 215), (170, 254)],
        cape=[[(84, 110), (85, 130), (80, 152), (76, 168), (72, 185), (72, 225), (20, 245), (0, 215), (10, 175),
               (50, 138)],
              [(114, 114), (114, 135), (111, 152), (105, 165), (101, 207), (99, 228), (118, 236), (150, 200),
               (190, 210), (190, 170), (140, 138)]]),
}


# The star robes' cut-out, marked as the cloaks are.
STAR = dict(
    shoulders=((138, 72), (334, 72)), clasp=[(264, 80), (263, 66), (269, 100), (252, 80), (277, 80)],
    rim=((191, 11), (290, 14)), tips=((126, 138), (348, 135)),
    mantle=[(115, -5), (358, -5), (358, 137), (347, 137), (335, 130), (320, 119), (300, 101), (290, 89), (284, 83),
            (277, 87), (273, 97), (269, 101), (265, 97), (258, 88), (250, 82), (238, 87), (222, 103), (200, 115),
            (175, 128), (150, 135), (127, 140), (115, 140)],
    mouth=[(185, -5), (295, -5), (292, 13), (281, 21), (274, 48), (266, 65), (258, 66), (246, 58), (238, 40),
           (230, 23), (210, 17), (191, 9)],
    lines=[[(138, 110), (120, 210), (82, 296), (75, 400), (32, 500), (0, 590), (0, 657)],
           [(268, 110), (273, 370), (273, 657)],
           [(340, 110), (355, 210), (388, 295), (385, 380), (412, 480), (438, 580), (438, 657)]])

# The Flagellant saint's robe, worn open: marked as the cloaks are, but the clasp is the middle of the chest, with
# the two lapels round it. {lines} run down its two front panels, which end at the outer ones; {opening} is what
# shows between the panels, the lining, {tails} are the ragged sides, from their outer edge to the panel, and {sleeve}
# is the left sleeve from under the cape to its cuff, its two edges.
SAINT = dict(
    shoulders=((255, 78), (478, 78)), clasp=[(385, 105), (355, 66), (408, 66), (318, 92), (453, 88), (375, 175), (420, 175)],
    rim=((322, 26), (428, 26)), tips=((192, 235), (538, 204)),
    mantle=[(270, -5), (470, -5), (470, 60), (484, 72), (490, 100), (503, 132), (522, 162), (546, 200), (540, 215),
            (508, 208), (470, 186), (476, 174), (447, 154), (440, 152), (428, 182), (419, 212), (378, 212),
            (366, 190), (345, 200), (326, 188), (319, 176), (285, 197), (264, 207), (264, 219), (243, 223), (250, 212),
            (230, 220), (187, 242), (196, 222), (206, 200), (192, 176), (215, 142), (228, 110), (240, 68), (268, 58)],
    mouth=[(333, -5), (404, -5), (405, 17), (407, 50), (408, 68), (411, 100), (410, 150), (418, 214),
           (380, 214), (375, 175), (365, 125), (356, 90), (352, 66), (340, 46), (331, 24)], stiff=True,
    lines=[[(250, 75), (262, 200), (250, 300), (228, 400), (195, 490), (165, 570), (142, 630), (150, 711)],
           [(385, 75), (397, 250), (385, 450), (362, 600), (362, 711)],
           [(478, 75), (482, 200), (497, 300), (515, 400), (528, 480), (545, 560), (556, 630), (545, 711)]],
    opening=[(357, 60), (357, 95), (366, 125), (376, 175), (380, 215), (378, 260), (370, 340), (366, 410), (363, 464),
             (343, 448), (340, 485), (306, 516), (291, 507), (284, 495), (264, 590), (256, 715), (470, 715), (466, 640), (461, 560),
             (454, 492), (449, 450), (430, 350), (418, 275), (414, 212), (411, 150), (412, 100), (406, 60)],
    sleeve=([(196, 252), (168, 305), (138, 345), (126, 378)], [(258, 252), (238, 300), (214, 340), (206, 378)]),
    tails=([(240, 75), (188, 160), (140, 290), (128, 400), (60, 495), (-3, 600), (0, 711)],
           [(486, 75), (546, 195), (540, 290), (572, 365), (690, 470), (752, 600), (752, 711)]))

# How the star robes hang from each figure: down its {spine}, from between the shoulders to the hem, and how {wide}
# they are at the shoulders, at the waist and at the hem. A hem of three quarters of the length is as the picture has
# it. {leg} is round a raised leg, which comes out in front of them. Or, for a figure that sits or crouches: the left
# edge, the middle of the panel in front and the right edge.
ROBES = {
    "fighter-1": dict(spine=[(101, 118), (96, 146), (97, 178), (100, 225), (101, 266)], wide=(42, 28, 114)),
    "fighter-2": dict(spine=[(113, 114), (107, 148), (102, 176), (98, 220), (94, 264)], wide=(58, 60, 150)),
    "fighter-3": dict(spine=[(97, 69), (97, 100), (95, 137), (104, 195), (110, 240)], wide=(42, 48, 134)),
    "fighter-4": dict(spine=[(90, 86), (94, 120), (96, 160), (92, 212), (88, 260)], wide=(66, 52, 116),
                      leg=[(116, 172), (128, 150), (142, 134), (200, 134), (200, 290), (133, 290), (130, 222),
                           (131, 192), (125, 180)]),
    "fighter-5": [[(98, 152), (90, 180), (66, 208), (40, 245), (18, 278)],
                  [(118, 168), (106, 195), (100, 222), (95, 248), (92, 268)],
                  [(134, 176), (128, 196), (150, 208), (174, 228), (172, 272)]],
    "sorcerer-1": dict(spine=[(74, 88), (68, 125), (73, 165), (80, 215), (84, 246)], wide=(36, 34, 118)),
    "sorcerer-2": dict(spine=[(87, 77), (94, 115), (92, 165), (87, 215), (82, 245)], wide=(44, 36, 122)),
    "sorcerer-3": dict(spine=[(86, 105), (92, 132), (90, 165), (90, 215), (90, 258)], wide=(48, 42, 112)),
    "sorcerer-4": dict(spine=[(100, 98), (110, 128), (111, 165), (102, 215), (95, 250)], wide=(44, 34, 112)),
    "sorcerer-5": dict(spine=[(105, 98), (93, 130), (95, 168), (94, 215), (93, 250)], wide=(30, 26, 110)),
    "bard-1": dict(spine=[(123, 58), (131, 97), (123, 160), (110, 205), (103, 238)], wide=(50, 42, 125)),
    "bard-2": dict(spine=[(118, 100), (112, 127), (110, 165), (108, 212), (108, 250)], wide=(32, 26, 112)),
    "bard-3": dict(spine=[(87, 63), (92, 111), (96, 152), (94, 205), (92, 243)], wide=(50, 48, 130)),
    "bard-4": [[(64, 134), (56, 165), (44, 192), (50, 220), (56, 252)],
               [(92, 138), (84, 172), (90, 198), (95, 228), (96, 266)],
               [(112, 142), (104, 172), (116, 200), (127, 222), (130, 254)]],
    "bard-5": dict(spine=[(99, 91), (99, 117), (96, 160), (95, 205), (94, 238)], wide=(42, 32, 112)),
}

# The figures with a hand at the head, and which.
HAND_UP = {"bard-3": "r", "bard-4": "r"}

# The saint's collar on the figures whose neck comes forward out of the shoulders. For each side of the opening: the
# tip of the collar, the outer and the inner end of its top, the notch, the tip of the lapel and its lower end. And
# where the cape goes: its two shoulders, its two tips and its top edge beside the collar.
NECK = [[(295, 58), (322, 5), (333, 4), (352, 66), (316, 92), (375, 200)],
        [(452, 48), (410, 5), (404, 4), (408, 64), (450, 90), (412, 200)],
        [(255, 78), (478, 78), (192, 235), (538, 204), (268, 58)]]
COLLAR = {
    "fighter-4": [[(70, 64), (82, 50), (87, 50), (92, 70), (79, 79), (90, 114)],
                  [(122, 68), (115, 54.5), (112, 54.5), (107, 72), (118, 81), (102, 115)],
                  [(54, 73), (124, 78), (32, 122), (142, 118), (66, 66)]],
    "fighter-5": [[(107, 143), (125, 145.5), (128.5, 147), (119, 159), (108, 160), (109.5, 186)],
                  [(141, 177), (138.5, 165), (137, 164), (127, 171), (133, 184), (114, 195)],
                  [(96, 143), (142, 188), (67, 167), (138, 208), (101, 139)]],
}

# Where the saint's robe hangs otherwise than the star robes: open, it falls narrower over a bent leg.
OPEN = {
    "fighter-5": [[(98, 152), (90, 180), (66, 208), (40, 245), (18, 278)],
                  [(118, 168), (111, 195), (108, 222), (106, 248), (104, 268)],
                  [(136, 172), (141, 196), (150, 218), (158, 244), (162, 270)]],
}


def similar(a, b, to_a, to_b, size=1.0, shift=(0, 0)):
    """The move, turn and scale that brings the points {a} and {b} to {to_a} and {to_b}, as a function; {size}
    times as large about the middle between them, and moved on by {shift}."""
    a, b, ta, tb = (complex(*p) for p in (a, b, to_a, to_b))
    k = (tb - ta) / (b - a) * size
    mid, to_mid = (a + b) / 2, (ta + tb) / 2

    def move(p):
        z = to_mid + k * (complex(*p) - mid)
        return z.real + shift[0], z.imag + shift[1]
    return move


def mirror(img, c):
    """A cut-out and its marks {c}, both seen in a mirror."""
    w = img.shape[1]

    def flip(p):
        return [flip(q) for q in p] if isinstance(p[0], (tuple, list)) else (w - 1 - p[0], p[1])
    c = {k: v if v is True else flip(v) for k, v in c.items()}
    return img[:, ::-1], c | {k: c[k][::-1] for k in ("shoulders", "rim", "tips", "lines")}   # left and right


def hand_up(f):
    """The arm from the elbow to a hand held to the head: it stays in front of what lies on the shoulders."""
    side = HAND_UP.get(f.name)
    if not side:
        return Polygon()
    line = LineString([f.j[side + "e"], f.j[side + "w"]]).buffer(6.5 * f.scale)
    return unary_union([f.body.intersection(line), f.hands[side]])


def mantle(f, img, c):
    """What lies on the shoulders, and the inside of the collar, which stands behind the neck."""
    if f.look < 0:
        img, c = mirror(img, c)
    j, own, (rx, ry) = f.j, CLOTH[f.name], f.head
    # Between as wide as the shoulders and as wide as the head asks for: some figures stand half turned.
    size = own.get("size", 0.525 + 0.525 * 3.7 * ry / dist(j["ls"], j["rs"]))
    move = similar(*c["shoulders"], j["ls"], j["rs"], size, own.get("shift", (0, 0)))
    clasp = move(c["clasp"][0])
    off = way(clasp, own.get("clasp", clasp))
    jaw = [add(j["head"], rot((x * rx, 0.95 * ry), j["head_tilt"])) for x in (-1.15, 1.15)]
    stiff = c.get("stiff", False)   # a collar that stands by itself, in the picture's own form

    def end(p, side):
        """Where a shoulder or a tip of the cape comes to lie. One that a stiff collar is moved towards makes room,
        or the lapel between them would crumple."""
        room = 0.8 if stiff and off[0] * side > 0 else 0
        return p, add(move(p), (off[0] * room, off[1] * room))
    pins = [end(p, side) for pair in (c["shoulders"], c["tips"]) for p, side in zip(pair, (-1, 1))]
    pins += [(p, add(move(p), off)) for p in c["clasp"]]   # all moved alike: the clasp keeps its form
    if stiff and f.name in COLLAR:
        pins = [pin for part in zip(NECK, COLLAR[f.name]) for pin in zip(*part)]
    elif stiff:
        pins += [(p, add(move(p), off)) for p in c["rim"]]
    else:
        pins += zip(c["rim"], own.get("rim", jaw))
    whole = piece(img, c["mantle"])
    mouth = Polygon(c["mouth"]).buffer(5 if stiff else 0)   # it goes on a little behind the front: no seam
    front, collar = bend(without(whole, c["mouth"]), pins), bend(piece(whole, mouth), pins)
    return outside(front, hand_up(f)), collar


def own_cape(f):
    """The cape or coat the figure came with, a little wider, so that no black edge is left around the new one."""
    own = CLOTH[f.name]
    loose = unary_union([Polygon(p).buffer(0) for p in own.get("cape", [])])
    arms = unary_union([f.arm(side) for side in own.get("arms", "lr")])
    return loose.intersection(f.body.buffer(0.6)).difference(arms)


def cloak(name):
    def fit(f):
        img, c, own = art(name), CLOAKS[name], CLOTH[f.name]
        front, collar = mantle(f, img, c)
        if own.get("wind"):
            img, c = mirror(img, c)
        left, right = own["left"], own["right"]
        middle = [lerp(a, b, 0.5) for a, b in zip(curve(left, 6), curve(right, 6))]
        middle[-1] = add(middle[-1], (0, own.get("sag", 0)))
        cloth = coat = drape(img, c["lines"], [left, middle, right])
        cape = own_cape(f)
        if not cape.is_empty and not own.get("rock"):
            # Below the ragged hem the own cape would show: more of the same cloth there, in its shadow.
            coat = stack(shade(drape(img, c["lines"], [left, middle, right], 0.82), 0.55), cloth)
        return Worn(back=stack(cloth, collar), coat=None if cape.is_empty else inside(coat, cape), front=front)
    return fit


def hung(own, look, lines):
    """The lines on the figure that the robes' {lines} come to lie on, in the picture's own proportions."""
    if not isinstance(own, dict):
        return own
    left, middle, right = (np.array(line, float) for line in lines)
    top, bottom = left[0][1], left[-1][1]
    share = np.linspace(0, 1, 9)
    spine = curve(own["spine"], len(share))
    y = top + share * (bottom - top)
    x0, x, x1 = (np.interp(y, line[:, 1], line[:, 0]) for line in (left, middle, right))
    wide = (x1 - x0) * np.interp(share, (0, 0.2, 1), np.array(own["wide"]) / np.interp((0, 0.2, 1), share, x1 - x0))
    # The panel is a little to the side the figure looks to.
    front = 0.5 + ((x - x0) / (x1 - x0) - 0.5) * (1 if look else 0.2)
    # Across the shoulders at a right angle to the spine; at the hem level.
    lean = math.radians(angle_of(way(spine[0], spine[1])) - 90) * np.interp(share, (0, 0.5), (1, 0))
    across = np.column_stack([np.cos(lean), np.sin(lean)])
    return [spine + across * (wide * (at - 0.5))[:, None] for at in (0 * front, front, 0 * front + 1)]


def star_robes(f):
    """Robes to the shins, the arms in front of them, and a small cape with a high collar on top."""
    img, c = art("star-robes"), STAR
    cape, collar = mantle(f, img, c)
    if f.look < 0:
        img, c = mirror(img, c)
    own = ROBES[f.name]
    limbs = [f.arm("l"), f.arm("r")]
    if "leg" in own:
        limbs.append(Polygon(own["leg"]))
    robe = outside(drape(img, c["lines"], hung(own, f.look, c["lines"])), unary_union(limbs))
    return Worn(back=collar, front=stack(robe, cape))


def sleeve(f, side):
    """A sleeve of the saint's robe on the arm on the {side}, "l" or "r", from under the short cape to below the
    elbow, or to the elbow of an arm bent sharply."""
    img, (outer, inner) = art("saint-robe"), SAINT["sleeve"]
    s, e, w = (f.j[side + k] for k in "sew")
    if side == "r":
        img, m = mirror(img, SAINT | dict(outer=outer, inner=inner))
        outer, inner = m["outer"], m["inner"]
    fold = abs((angle_of(way(e, w)) - angle_of(way(s, e)) + 180) % 360 - 180)
    end = lerp(e, w, 0.12 if fold > 75 else 0.55)
    line = curve([lerp(s, e, 0.3), lerp(s, e, 0.75), lerp(e, end, 0.4), end], 12)
    d = np.gradient(line, axis=0)
    n = np.column_stack([-d[:, 1], d[:, 0]]) / np.hypot(*d.T)[:, None]
    if side == "r":
        n = -n
    wide = np.linspace(7.0, 10.5, 12)[:, None] * f.scale
    pair = [(outer, line + n * wide), (inner, line - n * wide)][::1 if side == "l" else -1]
    return drape(img, [p[0] for p in pair], [p[1] for p in pair])


def saint_robe(f):
    """An open robe: its tails and its lining behind the body, a panel down each side of it, the arms in front of
    them, and the collar and the short cape on the shoulders on top."""
    img, c, own, robe = art("saint-robe"), SAINT, CLOTH[f.name], OPEN.get(f.name, ROBES[f.name])
    cape, collar = mantle(f, img, c)
    if f.look < 0:
        img, m = mirror(img, {k: v for k, v in c.items() if k != "tails"} | dict(outer=c["tails"][0], inner=c["tails"][1]))
        c = m | dict(tails=(m["inner"], m["outer"]))
    lines = c["lines"]
    left, middle, right = (curve(line, 24) for line in hung(robe, f.look, lines))
    limbs = [f.arm("l"), f.arm("r")]
    if "leg" in robe:
        # The panel ends at the raised leg: it does not come out again below the knee.
        leg = robe["leg"][:5]
        limbs.append(Polygon([*leg, (leg[0][0], leg[-1][1])]))
    outer = Polygon([*lines[0], *lines[2][::-1]]).buffer(0)
    panels = outside(drape(without(piece(img, outer), c["opening"]), lines, [left, middle, right]), unary_union(limbs))
    panels = panels * (1 - collar[..., 3:])   # nothing of them between the lapels of the cape

    cloth_only = untrimmed(img)   # the cuffs are on the arms, not among the tails
    behind = [drape(piece(img, c["opening"]), lines, [left, middle, right])]
    for side, edge, art_edge, art_panel, to in ((-1, left, c["tails"][0], lines[0], own["left"]),
                                                (1, right, c["tails"][1], lines[2], own["right"])):
        # As far out as the cloaks hang, or as far beyond the panel as in the picture.
        t = np.linspace(0, 1, len(edge))
        flare = np.clip(edge[:, 0] + side * 34 * t ** 1.5, 3, 197)
        hang = curve(to, len(edge))
        x = np.maximum(hang[:, 0] * side, flare * side) * side
        out = np.column_stack([x, np.maximum(hang[:, 1], edge[:, 1])])
        inner = edge + (middle - edge) * 0.3
        pair = [(art_edge, out), (art_panel, inner)][::-side]
        behind.append(drape(cloth_only, [p[0] for p in pair], [p[1] for p in pair]))
    cloth = coat = stack(*behind)
    cover = own_cape(f)
    if not cover.is_empty and not own.get("rock"):
        # Between the ragged tails the own cape would show black: it takes the cloth's colours, in its shadow.
        coat = stack(shade(spread(cloth), 0.6), cloth)
    return Worn(back=stack(cloth, collar), coat=None if cover.is_empty else inside(coat, cover),
                front=stack(panels, sleeve(f, "l"), sleeve(f, "r"), cape))


ITEMS = {name: cloak(name) for name in CLOAKS} | {"star-robes": star_robes, "saint-robe": saint_robe}
