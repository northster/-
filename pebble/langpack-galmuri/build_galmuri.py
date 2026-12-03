"""Rebuild the Korean language pack with Galmuri pixel fonts.

Keeps the STRINGS resource (translations) and the slot layout of the base
pack, and regenerates the ten GOTHIC_* slots from Galmuri with the official
pebbleos-translations fontgen. Galmuri glyphs are pixel squares on a
100-unit grid, so every size is an integer multiple of its native size and
renders without any distortion. Missing bold cuts are made by smearing each
glyph one pixel to the right (classic pixel bold).

usage: build_galmuri.py BASE.pbl TOOLS_DIR GALMURI_DIST_DIR OUT.pbl
"""
import json
import struct
import sys
from pathlib import Path

from fontTools.ttLib import TTFont

BASE, TOOLS, GAL, OUT = (Path(a) for a in sys.argv[1:5])
sys.path.insert(0, str(TOOLS))
from fontgen import Font, MAX_GLYPHS_EXTENDED  # noqa: E402
from pack_format import FONT_SLOTS, MAX_GLYPH_SIZE, serialize  # noqa: E402

WORK = OUT.parent / 'work'
WORK.mkdir(parents=True, exist_ok=True)


def pixel_bold(src, dst):
    """Union of each glyph with itself shifted one pixel right."""
    from fontTools.pens.transformPen import TransformPen
    from fontTools.pens.ttGlyphPen import TTGlyphPen

    f = TTFont(src)
    px = 100  # Galmuri's pixel unit
    glyf, hmtx = f['glyf'], f['hmtx']
    glyphset = f.getGlyphSet()
    for name in f.getGlyphOrder():
        # composites pick up their (already bold) components as they are
        if glyf[name].numberOfContours == 0 or glyf[name].isComposite():
            continue
        pen = TTGlyphPen(glyphset)
        glyphset[name].draw(pen)
        glyphset[name].draw(TransformPen(pen, (1, 0, 0, 1, px, 0)))
        g = pen.glyph()
        g.recalcBounds(glyf)
        glyf[name] = g
        adv, _ = hmtx[name]
        hmtx[name] = (adv + px, g.xMin if g.numberOfContours else 0)
    f.save(dst)
    return dst


def strip_wildcard(src, dst):
    """fontgen refuses fonts that map U+25AF, the firmware's missing-glyph box."""
    f = TTFont(src)
    for sub in f['cmap'].tables:
        sub.cmap.pop(0x25AF, None)
    f.save(dst)
    return dst


g9, g11, g11b, g14 = (strip_wildcard(str(GAL / n), str(WORK / n)) for n in
                      ('Galmuri9.ttf', 'Galmuri11.ttf', 'Galmuri11-Bold.ttf', 'Galmuri14.ttf'))
g14b = pixel_bold(g14, str(WORK / 'Galmuri14-PixelBold.ttf'))

# slot -> (font file, pixel height); native sizes: Galmuri9=10, 11=12, 14=15
PLAN = {
    'GOTHIC_14_EXTENDED': (g9, 10), 'GOTHIC_14_BOLD_EXTENDED': (g11b, 12),  # 10px pixel bold clogs up
    'GOTHIC_18_EXTENDED': (g11, 12), 'GOTHIC_18_BOLD_EXTENDED': (g11b, 12),
    'GOTHIC_24_EXTENDED': (g14, 15), 'GOTHIC_24_BOLD_EXTENDED': (g14b, 15),
    'GOTHIC_28_EXTENDED': (g11, 24), 'GOTHIC_28_BOLD_EXTENDED': (g11b, 24),
    'GOTHIC_36_EXTENDED': (g11, 36), 'GOTHIC_36_BOLD_EXTENDED': (g11b, 36),
}


# A font's offset table must stay under 64 KB: with 6-byte entries that is
# about 10,920 glyphs, fewer than the 11,172 modern Hangul syllables. Fill the
# budget in order of need (the base pack does the same, with 10,948 glyphs).
GLYPH_BUDGET = 10918  # plus the wildcard box and the ellipsis fontgen adds
DOUBLE_FINALS = {3, 5, 6, 9, 10, 11, 12, 13, 14, 15, 18}  # ㄳ ㄵ ㄶ ㄺ..ㅀ ㅄ


def ks(cp):
    try:
        chr(cp).encode('euc-kr')
        return True
    except UnicodeEncodeError:
        return False


def is_hanja(cp):
    return 0x4E00 <= cp <= 0x9FFF or 0xF900 <= cp <= 0xFAFF


def is_syllable(cp):
    return 0xAC00 <= cp <= 0xD7A3


def pick(candidates):
    """Priority: KS X 1001 syllables, jamo and KS symbols (no Hanja); then
    other syllables without a double final; then the rest of the syllables."""
    tiers = [
        sorted(cp for cp in candidates if ks(cp) and not is_hanja(cp)),
        sorted(cp for cp in candidates if 0x3131 <= cp <= 0x318E or 0x1100 <= cp <= 0x11FF),
        sorted(cp for cp in candidates if is_syllable(cp) and not ks(cp)
               and (cp - 0xAC00) % 28 not in DOUBLE_FINALS),
        sorted(cp for cp in candidates if is_syllable(cp) and not ks(cp)),
    ]
    chosen = []
    seen = set()
    for tier in tiers:
        for cp in tier:
            if cp not in seen and len(chosen) < GLYPH_BUDGET:
                seen.add(cp)
                chosen.append(cp)
    return set(chosen)


snap = json.loads((TOOLS.parent / 'data' / 'builtin_font_coverage.json').read_text())

data = BASE.read_bytes()
count = struct.unpack('<I', data[:4])[0]
table = [struct.unpack('<IIII', data[12 + 16 * i: 28 + 16 * i]) for i in range(count)]
body0 = 12 + 256 * 16
res = [data[body0 + off: body0 + off + ln] for _, off, ln, _ in table]
strings, base_slots = res[0], res[1:]
assert len(base_slots) == len(FONT_SLOTS)

built = {}
report = []
for slot, (path, px) in PLAN.items():
    name_h = int(slot.split('_')[1])
    font = Font(path, px, MAX_GLYPHS_EXTENDED, MAX_GLYPH_SIZE, False, baseline=name_h)
    have = set(TTFont(path).getBestCmap())
    builtin = set(snap['fonts'][slot]['codepoints'])
    # U+25AF is the firmware's "missing glyph" box and must stay unassigned
    font.codepoints = pick(have - builtin - {0x25AF})
    font.regex = None
    font.build_tables()
    built[slot] = font.bitstring()
    missing = sum(1 for cp in range(0xAC00, 0xD7A4) if cp not in font.codepoints)
    report.append(f'{slot}: {Path(path).name} @{px}px, {len(font.codepoints)} glyphs '
                  f'({missing} rare syllables left out), {len(built[slot])} bytes')

# Non-Gothic slots reuse a Gothic slot exactly like the base pack does.
idx_of = {base_slots[FONT_SLOTS.index(s)]: s for s in PLAN}
slots = []
for i, slot in enumerate(FONT_SLOTS):
    if slot in built:
        slots.append(built[slot])
    else:
        src = idx_of.get(base_slots[i])
        if src is None:
            raise SystemExit(f'{slot}: base pack data matches no Gothic slot')
        slots.append(built[src])
        report.append(f'{slot}: same as {src}')

OUT.write_bytes(serialize([strings] + slots))

# Lite: every slot that used the 36px cut takes the 28px (24px glyph) one,
# which roughly halves the pack.
lite = [built['GOTHIC_28_EXTENDED'] if s is built['GOTHIC_36_EXTENDED']
        else built['GOTHIC_28_BOLD_EXTENDED'] if s is built['GOTHIC_36_BOLD_EXTENDED']
        else s for s in slots]
LITE = OUT.with_name(OUT.stem + '-lite.pbl')
LITE.write_bytes(serialize([strings] + lite))
print('lite', LITE, LITE.stat().st_size)
print('\n'.join(report))
print('pack', OUT, OUT.stat().st_size)
