"""Builds every icon asset from one geometric definition. Run: python3 build_icon.py"""
import math, os, subprocess
R = os.path.dirname(os.path.abspath(__file__)) + "/../"
RES, WEB = R + "app/src/main/res/", R + "server/src/main/resources/web/"
BG, PHONE, BEAM1, BEAM2 = "#28305A", "#B4C5FF", "#FFC85C", "#FF8F6B"
r0, r1, L = 13.0, 26.0, 112.0
d = math.asin((r1 - r0) / L)
a = math.radians(45) - d            # outer edges sit at exactly 45 degrees
ox, oy = 101.0, 128.0
def beam(s):
    ex, ey = ox + L * math.cos(a), oy + s * L * math.sin(a)
    def p(cx, cy, r, t): return f"{cx + r * math.cos(t):.2f},{cy + s * r * math.sin(t):.2f}"
    n1, n2 = a - math.pi / 2 - d, a + math.pi / 2 + d
    f, g = (1, 1) if s > 0 else (0, 0)
    return (f"M{p(ox, oy, r0, n1)}L{p(ex, ey, r1, n1)}A{r1:g},{r1:g} 0 1 {f} {p(ex, ey, r1, n2)}"
            f"L{p(ox, oy, r0, n2)}A{r0:g},{r0:g} 0 0 {g} {p(ox, oy, r0, n1)}Z")
def bar(x, y, w, h, r):
    return (f"M{x},{y + r}a{r},{r} 0 0 1 {2 * r},0v{h - 2 * r}a{r},{r} 0 0 1 {-2 * r},0Z")
PATHS = [(bar(44, 34, 52, 188, 26), PHONE), (beam(-1), BEAM1), (beam(1), BEAM2)]
def svg(bg, rx, scale, extra=""):
    g = "".join(f'<path d="{p}" fill="{c}"/>' for p, c in PATHS)
    t = 128 - 128 * scale
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 256 256"{extra}><title>Kino</title>'
            + (f'<rect width="256" height="256" rx="{rx}" fill="{bg}"/>' if bg else "")
            + f'<g transform="translate({t:g} {t:g}) scale({scale})">{g}</g></svg>\n')
def vector(size, scale, mono, tint=""):
    t = 128 * (1 - scale)
    alphas = ["1", ".78", ".56"]
    body = "".join(
        f'\n        <path android:pathData="{p}" android:fillColor="{"#FFFFFFFF" if mono else "#FF" + c[1:]}"'
        + (f' android:fillAlpha="{alphas[i]}"' if mono else "") + " />" for i, (p, c) in enumerate(PATHS))
    return (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{size}dp" android:height="{size}dp"\n'
            f'    android:viewportWidth="256" android:viewportHeight="256"{tint}>\n'
            f'    <group android:scaleX="{scale}" android:scaleY="{scale}" android:translateX="{t:g}" android:translateY="{t:g}">{body}\n    </group>\n</vector>\n')
def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, "w").write(text)
write(RES + "drawable/ic_launcher_foreground.xml", vector(108, .65, False))
write(RES + "drawable/ic_launcher_monochrome.xml", vector(108, .65, True))
write(RES + "drawable/ic_kino.xml", vector(24, 1.1, True))
write(RES + "values/ic_launcher_background.xml", f'<resources>\n    <color name="ic_launcher_background">{BG}</color>\n</resources>\n')
write(RES + "mipmap-anydpi/ic_launcher.xml", '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n    <background android:drawable="@color/ic_launcher_background" />\n    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')
write(WEB + "icon.svg", svg(BG, 72, .74))
write(R + "design/icon-square.svg", svg(BG, 0, .74))     # iOS rounds the corners itself
write(R + "design/logo.svg", svg(None, 0, 1))
