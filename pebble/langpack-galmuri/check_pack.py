"""Decode a built language pack and render sample text from its font slots.

usage: check_pack.py PACK.pbl OUT.png
Checks the table CRCs, then draws Hangul with the same glyph format the
firmware reads (fontgen v2: hash table, offset tables, 1-bit glyphs packed in
little-endian 32-bit words). Characters the pack leaves to the built-in font
(digits, Latin) are drawn as gaps.
"""
import struct
import sys
from PIL import Image, ImageDraw

sys.path.insert(0, sys.argv[3]) if len(sys.argv) > 3 else None
PACK, OUT = sys.argv[1], sys.argv[2]

data = open(PACK, 'rb').read()
count, body_crc, _ = struct.unpack('<III', data[:12])
body0 = 12 + 256 * 16


def crc32(buf):
    crc = 0xFFFFFFFF
    for start in range(0, len(buf), 4):
        word = buf[start:start + 4]
        if len(word) < 4:
            word = word[::-1] + b'\0' * (4 - len(word))
        for byte in reversed(word):
            crc ^= byte << 24
            for _ in range(8):
                crc = ((crc << 1) ^ (0x04C11DB7 if crc & 0x80000000 else 0)) & 0xFFFFFFFF
    return crc


entries = [struct.unpack('<IIII', data[12 + 16 * i:28 + 16 * i]) for i in range(count)]
end = max(off + ln for _, off, ln, _ in entries)
assert body0 + end == len(data), 'last resource must end the pack'
for rid, off, ln, c in entries:
    assert crc32(data[body0 + off:body0 + off + ln]) == c, f'resource {rid} crc'
print(f'{count} resources, CRCs ok, {len(data)} bytes')


class PFont:
    def __init__(self, raw):
        (self.version, self.max_height, self.n, self.wildcard, self.table_size,
         self.cp_bytes, hdr, self.features) = struct.unpack('<BBHHBBBB', raw[:10])
        self.raw = raw
        off16 = self.features & 1
        self.off_bytes = 2 if off16 else 4
        self.hash_at = hdr
        self.offsets_at = hdr + self.table_size * 4
        entry = self.cp_bytes + self.off_bytes
        total = sum(raw[self.hash_at + 4 * i + 1] for i in range(self.table_size))
        self.glyphs_at = self.offsets_at + total * entry
        self.fmt = '<' + ('L' if self.cp_bytes == 4 else 'H') + ('L' if self.off_bytes == 4 else 'H')
        self.entry = entry

    def lookup(self, cp):
        h, size, acc = struct.unpack('<BBH', self.raw[self.hash_at + 4 * (cp % self.table_size):][:4])
        for k in range(size):
            c, o = struct.unpack(self.fmt, self.raw[self.offsets_at + acc + k * self.entry:][:self.entry])
            if c == cp:
                return o
        return None

    def glyph(self, cp):
        o = self.lookup(cp)
        if o is None:
            return None
        p = self.glyphs_at + o
        w, h, left, top, adv = struct.unpack('<BBbbb', self.raw[p:p + 5])
        bits = []
        words = (w * h + 31) // 32
        for k in range(words):
            word = struct.unpack('<I', self.raw[p + 5 + 4 * k:p + 9 + 4 * k])[0]
            bits.extend((word >> i) & 1 for i in range(32))
        return w, h, left, top, adv, bits


slots = {i: data[body0 + entries[i][1]:body0 + entries[i][1] + entries[i][2]] for i in range(1, 11)}
names = ['14', '14 bold', '18', '18 bold', '24', '24 bold', '28', '28 bold', '36', '36 bold']
SAMPLE = '김민수 오늘 저녁 강남역에서 보자 늦으면 연락 줘 ㅎㅎ 똠방각하 뷁'

sc = 2
img = Image.new('1', (144, 168 * 2), 1)
y = 2
for i in (1, 2, 3, 4, 5, 6, 7):
    f = PFont(slots[i])
    line_h = int(names[i - 1].split()[0])
    x = 2
    for ch in SAMPLE:
        g = f.glyph(ord(ch))
        if g is None:
            x += line_h // 3
            continue
        w, h, left, top, adv, bits = g
        if x + adv > 142:
            x = 2
            y += line_h
        for yy in range(h):
            for xx in range(w):
                if bits[yy * w + xx]:
                    px, py = x + left + xx, y + top + yy
                    if 0 <= px < 144 and 0 <= py < img.height:
                        img.putpixel((px, py), 0)
        x += adv
    y += line_h + 3
img = img.crop((0, 0, 144, min(img.height, y + 2)))
img.convert('RGB').resize((img.width * sc, img.height * sc), Image.NEAREST).save(OUT)
for i in range(1, 11):
    f = PFont(slots[i])
    print(f'slot {names[i - 1]}: v{f.version} {f.n} glyphs, 똠={f.lookup(ord("똠")) is not None} 뷁={f.lookup(ord("뷁")) is not None}')
