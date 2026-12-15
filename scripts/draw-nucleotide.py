"""Draw the waving nucleotide concept using Python geometry and SVG paths."""

from math import cos, sin, sqrt
from pathlib import Path

PLUM = "#28193d"
CREAM = "#fff6da"
LAVENDER = "#bba6f7"
GOLD = "#ffcb77"
SAGE = "#83cbb4"
CORAL = "#ff978d"


def path(d, f="none", s=PLUM, w=4):
    return f'<path d="{d}" fill="{f}" stroke="{s}" stroke-width="{w}"/>'


def ellipse(x, y, rx, ry, f, s=PLUM, w=4):
    return f'<ellipse cx="{x}" cy="{y}" rx="{rx}" ry="{ry}" fill="{f}" stroke="{s}" stroke-width="{w}"/>'


def group(transform, body):
    return f'<g transform="{transform}">{body}</g>'


def star(x, y, r, c=GOLD):
    return group(
        f"translate({x} {y})scale({r / 10})",
        path("M0 -13Q1 -1 10 0Q1 1 0 13Q-1 1 -10 0Q-1 -1 0 -13", c, "none"),
    )


def tube(d, c, w=30):
    return path(d, "none", PLUM, w + 8) + path(d, "none", c, w)


def face(x, y, k=1, blink=False, gaze=0):
    art = ""
    for i in [-1, 1]:
        a = i * 36
        if blink:
            art += ellipse(a * 1.36, 13, 12, 6, CORAL, "none")
            art += path(f"M{a-10} 0q10 11 20 0", "none", PLUM, 5)
            continue
        art += (
            ellipse(a * 1.36, 13, 12, 6, CORAL, "none")
            + ellipse(a + gaze, 0, 10, 13, PLUM, "none")
            + ellipse(a + gaze - 3, -5, 3.9, 4, "white", "none")
            + ellipse(a + gaze + 4, 4, 1.8, 2, "white", "none")
        )
        art += path(f"M{a - 7} -21 q7 -5 14 -1", "none", PLUM, 2.7)
    art += path("M-10 8 Q0 13 10 8 C10 27 -10 27 -10 8Z", PLUM, PLUM, 2) + path(
        "M-6 17Q0 13 6 17Q0 25 -6 17", CORAL, "none"
    )
    return group(f"translate({x} {y}) scale({k})", art)


def sprig():
    art = path("M0 0Q-58 -27 -72 -98", "none", SAGE, 2)
    for x, y, r in [
        (-15, -10, 9),
        (-32, -25, -3),
        (-47, -43, -14),
        (-59, -63, -22),
        (-69, -83, -24),
    ]:
        art += group(
            f"translate({x} {y}) rotate({r})",
            path("M0 0Q-32 3 -33 -16Q-10 -17 0 0", SAGE, "none")
            + path("M0 0Q-7 -20 5 -30Q16 -10 0 0", "#c4e6d1", "none"),
        )
    return art


def background():
    art = path(
        "M49 232C47 118 136 97 202 63C317 3 453 113 453 241C453 364 368 431 222 424C95 418 31 340 49 232Z",
        PLUM,
        "none",
    )
    art += group(
        "rotate(-22 250 240)", ellipse(250, 240, 229, 159, "none", "#dfad67", 1.4)
    )
    for i in range(40):
        x = 250 + 185 * cos(i * 2.4) * sqrt(i / 40)
        y = 238 + 174 * sin(i * 2.4) * sqrt(i / 40)
        art += ellipse(x, y, 1.4, 1.4, ["#a99fc3", CREAM, GOLD][i % 3], "none")
    for x, y, r in [
        (116, 160, 12),
        (368, 127, 8),
        (402, 221, 12),
        (90, 249, 6),
        (157, 92, 5),
        (302, 68, 5),
        (433, 112, 12),
        (66, 142, 6),
        (418, 293, 5),
        (132, 290, 7),
        (334, 329, 6),
    ]:
        art += star(x, y, r)
    art += group("translate(158 410)", sprig()) + group(
        "translate(351 409)scale(-1 1)", sprig()
    )
    for x, y in [(71, 329), (91, 367), (441, 344), (405, 382)]:
        art += ellipse(x, y, 5, 5, CORAL, "none")
    return art + ellipse(250, 395, 78, 9, "#53436d", "none")


def arms(*, foreground=False):
    # Foreground layers start at the outline of the body instead of behind it.
    left = "M152 246" if foreground else "M185 246"
    right = "M336 242" if foreground else "M313 242"
    return (
        tube(left + " Q136 254 137 212", CREAM, 18)
        + path(
            "M128 220Q105 215 112 205Q115 201 123 205Q111 182 126 185L133 196Q136 178 145 188L146 201Q162 189 161 205Q158 218 145 223",
            CREAM,
        )
        + tube(right + "Q345 248 351 271", CREAM, 18)
        + ellipse(351, 276, 14, 15, CREAM)
        + path("M98 191l-9 -7 M106 177l-3 -10", "none", GOLD, 3)
    )


def feet():
    return "".join(
        group(
            f"translate(250 0)scale({i} 1)",
            path(
                "M28 332Q23 367 37 379C56 394 93 380 75 363Q70 357 55 358L52 331Z",
                CREAM,
            ),
        )
        for i in [-1, 1]
    )


def resting_arms():
    return tube("M170 246Q112 307 176 309M330 246Q388 307 324 309", CREAM, 20)


def nucleotide(*, blink=False, waving=True, gaze=0, include_arms=True):
    art = feet()
    if include_arms and waving:
        art += group("translate(-60 0)scale(1.24 1)", arms())
    elif include_arms:
        art += resting_arms()
    # The two bonds connect the sugar to the green base and gold phosphate.
    art += tube("M206 173L176 115 M302 185L352 155", CREAM, 18)
    art += group(
        "translate(358 154) rotate(20)",
        path("M-31 -16L0 -34L30 -16V18L0 35L-31 18Z", SAGE)
        + path("M-18 -11L0 -22L17 -11", "none", "#daf4d1", 4),
    )
    art += (
        ellipse(172, 107, 38, 38, GOLD)
        + ellipse(161, 94, 11, 7, CREAM, "none")
        + star(185, 119, 7, CREAM)
    )
    # The rounded pentagon forms the sugar and frames the face.
    art += path(
        "M215 147Q249 122 280 146L339 195Q366 217 352 264L329 323Q319 353 283 352L211 352Q178 351 167 319L145 251Q135 219 164 193Z",
        LAVENDER,
    )
    art += path(
        "M211 177Q248 145 285 176Q343 218 329 267Q318 331 277 331H218Q179 331 167 265Q157 216 211 177Z",
        CREAM,
        "none",
    )
    art += path("M177 196L218 161Q240 144 256 147", "none", "#f0e2ff", 6)
    art += face(248, 232, 1.19, blink, gaze) + star(249, 306, 11, GOLD) + star(267, 293, 5, CORAL)
    return art


def render() -> str:
    return (
        '<svg xmlns="http://www.w3.org/2000/svg" width="500" height="470" '
        'viewBox="0 0 500 470" stroke-linejoin="round" stroke-linecap="round">'
        + background()
        + nucleotide()
        + "</svg>"
    )


if __name__ == "__main__":
    output = (
        Path(__file__).resolve().parents[1]
        / "design/vault/concepts/adorable-nucleotide.svg"
    )
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(render(), encoding="utf-8")
