"""TARS Home's tile pictures. Run: python3 car/art/make.py  (needs cairosvg). Writes h_*.png into car/home."""
import math, os, cairosvg
OUT = os.path.join(os.path.dirname(__file__), "../home/src/main/res/drawable-nodpi")
os.makedirs(OUT, exist_ok=True)
INK = "#1B1D2A"
def cloud(x, y, s, c, lo): return f'<g transform="translate({x},{y}) scale({s})"><path d="M20 50a16 16 0 0 1 2-32 22 22 0 0 1 42-3 18 18 0 0 1 4 35z" fill="{c}"/><path d="M20 50a16 16 0 0 1-15-10c18 6 50 5 77-7a18 18 0 0 1-14 17z" fill="{lo}"/></g>'
def rays(cx, cy, r1, r2, n, c, w, a0=0, a1=360):
    o = ""
    for i in range(n):
        a = math.radians(a0 + (a1 - a0) * i / (n if a1 - a0 == 360 else n - 1))
        o += f'<line x1="{cx+r1*math.cos(a):.1f}" y1="{cy+r1*math.sin(a):.1f}" x2="{cx+r2*math.cos(a):.1f}" y2="{cy+r2*math.sin(a):.1f}" stroke="{c}" stroke-width="{w}" stroke-linecap="round"/>'
    return o
def star(x, y, r, c="#FFE9A8"): return f'<path d="M{x} {y-r}q{r*.18} {r*.82} {r} {r}q{-r*.82} {r*.18} {-r} {r}q{-r*.18} {-r*.82} {-r} {-r}q{r*.82} {-r*.18} {r} {-r}z" fill="{c}"/>'
MOON = lambda x, y, s: f'<path transform="translate({x},{y}) scale({s})" d="M30 2a30 30 0 1 0 28 40A25 25 0 0 1 30 2z" fill="#FFE08A"/>'
def garage(kind):
    roof, wall, trim = {"closed": ("#F2A32B", "#4A6FA5", "#DCE6F5"), "open": ("#F0483E", "#4A6FA5", "#FFD36B"), "offline": ("#7C808C", "#5A5E6A", "#9DA1AD")}[kind]
    o = f'<path d="M14 42h68v44H14z" fill="{wall}"/>'
    if kind == "open":
        o += '<path d="M24 50h48v36H24z" fill="#FFD36B"/><path d="M24 50h48v6H24z" fill="#DCE6F5"/>'
        o += '<path d="M35 67l4-7h18l4 7z" fill="#8E1F1A"/><rect x="31" y="66" width="34" height="14" rx="4" fill="#E23B32"/><circle cx="37" cy="72" r="2.6" fill="#FFF3C4"/><circle cx="59" cy="72" r="2.6" fill="#FFF3C4"/><rect x="43" y="71" width="10" height="4" rx="1" fill="#8E1F1A"/><rect x="33" y="79" width="7" height="7" rx="2" fill="#1B1D2A"/><rect x="56" y="79" width="7" height="7" rx="2" fill="#1B1D2A"/>'
    else:
        o += f'<path d="M24 50h48v36H24z" fill="{trim}"/>' + "".join(f'<path d="M24 {y}h48" stroke="{wall}" stroke-width="2.5"/>' for y in (59, 68, 77))
    o += f'<path d="M6 44L48 10l42 34" fill="none" stroke="{roof}" stroke-width="11" stroke-linecap="round" stroke-linejoin="round"/><path d="M20 42L48 20l28 22z" fill="{wall}"/>'
    if kind == "offline": o += '<circle cx="74" cy="76" r="15" fill="#1B1D2A"/><path d="M69 72a5 5 0 1 1 7 4.500q-2 1-2 3.500M74 84.500v.2" stroke="#fff" stroke-width="3.500" fill="none" stroke-linecap="round"/>'
    return o
SUN = lambda cx, cy, r, w: f'<circle cx="{cx}" cy="{cy}" r="{r}" fill="#FFC531"/><circle cx="{cx-r*.25}" cy="{cy-r*.25}" r="{r*.55}" fill="#FFDD73"/>' + rays(cx, cy, r + 6, r + 14, 10, "#FF9F1C", w)
drop = lambda x, y, c="#4DB5FF": f'<path d="M{x} {y}c5 7 6 9 6 12a6 6 0 0 1-12 0c0-3 1-5 6-12z" fill="{c}"/>'
def flake(x, y): return rays(x, y, 0, 7, 6, "#CDEBFF", 2.6)
RAVEN = '''<circle cx="48" cy="48" r="42" fill="#7B4DFF"/><circle cx="48" cy="48" r="42" fill="none" stroke="#C9B5FF" stroke-width="3"/>
<path d="M14 66C22 60 25 52 28 43 32 30 43 22 55 22c6 0 11 3 13 8l17 7-16 4c1 16-7 28-21 33l-20 3 5-7z" fill="#14131F"/>
<path d="M33 52c5 10 16 13 29 5-5 12-17 17-31 16z" fill="#3A2F63"/><circle cx="60" cy="32" r="3.200" fill="#FFE08A"/>
<path d="M46 74v10M54 71v12" stroke="#14131F" stroke-width="3.500" stroke-linecap="round"/>'''
ART = {
 "garage_closed": garage("closed"), "garage_open": garage("open"), "garage_offline": garage("offline"),
 "sun": SUN(48, 48, 22, 6),
 "moon": MOON(14, 14, 1.12) + star(76, 24, 9) + star(66, 46, 6),
 "partly": SUN(58, 36, 17, 5) + cloud(4, 34, .95, "#F4F8FF", "#C4D3EA"),
 "cloud": cloud(20, 12, .82, "#8FA3C4", "#7489AD") + cloud(4, 32, .98, "#E6EDF9", "#B9C8E0"),
 "rain": cloud(6, 6, .98, "#A9BBD8", "#8297BC") + drop(28, 60) + drop(48, 68) + drop(68, 60),
 "snow": cloud(6, 6, .98, "#E6EDF9", "#B9C8E0") + flake(26, 72) + flake(48, 80) + flake(70, 72),
 "storm": cloud(6, 6, .98, "#8D96BA", "#666F96") + '<path d="M52 46L34 70h13l-6 20 22-27H50l9-17z" fill="#FFD02E"/>',
 "fog": cloud(6, 4, .98, "#C6CEDD", "#A3AEC4") + "".join(f'<path d="M{a} {y}H{b}" stroke="{c}" stroke-width="6" stroke-linecap="round"/>' for a, b, y, c in ((14, 72, 66, "#DDE4F0"), (26, 84, 78, "#B7C1D6"), (12, 60, 90, "#DDE4F0"))),
 "calendar": '<rect x="10" y="16" width="76" height="72" rx="12" fill="#FFFFFF"/><path d="M10 40V28a12 12 0 0 1 12-12h52a12 12 0 0 1 12 12v12z" fill="#19B5A5"/><path d="M30 8v16M66 8v16" stroke="#0B6B62" stroke-width="7" stroke-linecap="round"/>',
 "raven": RAVEN,
 "morning": '<path d="M6 66a42 42 0 0 1 84 0z" fill="#FF7A59"/><path d="M18 66a30 30 0 0 1 60 0z" fill="#FFA63D"/><path d="M30 66a18 18 0 0 1 36 0z" fill="#FFE27A"/><path d="M4 70h88M16 80h64M30 90h36" stroke="#38C6E8" stroke-width="6" stroke-linecap="round"/>' + rays(48, 66, 48, 55, 5, "#FFC531", 5, 205, 335),
 "evening": '<circle cx="48" cy="48" r="42" fill="#2F3FA8"/><path d="M8 60c14-10 26 4 42-4s28-6 39 2a42 42 0 0 1-81 2z" fill="#1E2A78"/>' + MOON(24, 18, .82) + star(70, 28, 8) + star(24, 34, 5) + star(66, 50, 5),
 "talk": '<circle cx="48" cy="48" r="42" fill="#F2A32B"/><rect x="36" y="16" width="24" height="42" rx="12" fill="#FFFFFF"/>' + "".join(f'<path d="M36 {y}h24" stroke="#F2A32B" stroke-width="2.500"/>' for y in (30, 38, 46)) + '<path d="M26 46a22 22 0 0 0 44 0M48 68v10M36 79h24" stroke="#5B3403" stroke-width="6" fill="none" stroke-linecap="round"/>',
}
svg = lambda b: f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 96 96">{b}</svg>'
if __name__ == "__main__":
    for k, b in ART.items(): cairosvg.svg2png(bytestring=svg(b).encode(), write_to=f"{OUT}/h_{k}.png", output_width=192, output_height=192)
