#!/usr/bin/env python3
"""Генерує ресурспак «Хутір»: власні піксельні текстури 16×16, 3D-моделі воза й сумок,
визначення предметів (assets/khutir/items). Результат: src/main/resources/khutir-pack.zip

Запуск: python3 tools/make_pack.py [--preview DIR]
Ванільні текстури НЕ копіюються — моделі лише посилаються на них (minecraft:block/...).
"""
import io, json, math, os, sys, zipfile
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'src', 'main', 'resources', 'khutir-pack.zip')

files = {}          # шлях у zip -> bytes
textures = {}       # 'item/xxx' -> Image (для превʼю)

def hexc(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i+2], 16) for i in (0, 2, 4)) + (255,)

def grid(rows, pal):
    assert len(rows) == 16, len(rows)
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        assert len(r) == 16, (y, r, len(r))
        for x, ch in enumerate(r):
            if ch != '.':
                im.putpixel((x, y), hexc(pal[ch]))
    return im

def frames(*ims):
    """Анімована текстура: кадри один під одним."""
    out = Image.new('RGBA', (16, 16 * len(ims)))
    for i, im in enumerate(ims):
        out.paste(im, (0, 16 * i))
    return out

def png(im):
    b = io.BytesIO(); im.save(b, 'PNG'); return b.getvalue()

def jdump(o):
    return json.dumps(o, indent=1, ensure_ascii=False).encode()

def add_texture(name, im, frametime=None, interpolate=False):
    files[f'assets/khutir/textures/{name}.png'] = png(im)
    textures[name] = im
    if frametime:
        files[f'assets/khutir/textures/{name}.png.mcmeta'] = jdump(
            {'animation': {'frametime': frametime, 'interpolate': interpolate}})

def flat_item(item_id, layers, tints=None, hand=None):
    """Плаский предмет (як ванільні). layers — список текстур (khutir:item/.. або minecraft:item/..)."""
    path = item_id.replace(':', '/')
    model = {'parent': hand or 'minecraft:item/generated',
             'textures': {f'layer{i}': t for i, t in enumerate(layers)}}
    files[f'assets/khutir/models/item/{path}.json'] = jdump(model)
    m = {'type': 'minecraft:model', 'model': f'khutir:item/{path}'}
    if tints:
        m['tints'] = [{'type': 'minecraft:constant', 'value': t} for t in tints]
    files[f'assets/khutir/items/{path}.json'] = jdump({'model': m})

def model_item(item_id, model_path):
    path = item_id.replace(':', '/')
    files[f'assets/khutir/items/{path}.json'] = jdump(
        {'model': {'type': 'minecraft:model', 'model': f'khutir:{model_path}'}})

# ═══════════════════ Підкови ═══════════════════
SHOE = [
    "................",
    ".....OOOOOO.....",
    "...OOHHLLLMOO...",
    "..OHHLLMMMMDDO..",
    ".OHLLOOOOOOMDDO.",
    ".OHLO......OMDO.",
    "OHLO........OMDO",
    "OLNO........ONDO",
    "OLMO........OMDO",
    "OLMO........OMDO",
    "OLNO........ONDO",
    ".OLMO......OMDO.",
    ".OLMO......OMDO.",
    "..OMMO....OMDO..",
    "..OOOO....OOOO..",
    "................",
]
SHOE_SPIKED = SHOE[:13] + [
    "..OMMO....OMDO..",
    "..OSSO....OSSO..",
    "...SS......SS...",
]
SHOE_PAL = {
    'iron':      dict(O='#2e2e33', D='#6b6b73', M='#9d9da6', L='#c9c9d1', H='#f2f2f7', N='#1e1e22'),
    'gold':      dict(O='#5a3a0a', D='#b5761a', M='#e0a62a', L='#f8d347', H='#fff7a8', N='#4a2e06'),
    'diamond':   dict(O='#0b3b3d', D='#1a8f8a', M='#2fc7c0', L='#6ff0e6', H='#d8fffb', N='#06302e'),
    'spiked':    dict(O='#2e2e33', D='#6b6b73', M='#9d9da6', L='#c9c9d1', H='#f2f2f7', N='#2a2a2e', S='#4a4a52'),
    'netherite': dict(O='#120e10', D='#2f2629', M='#4a3e42', L='#6b5c60', H='#8f7e82', N='#1b1517'),
}
for k, pal in SHOE_PAL.items():
    add_texture(f'item/horseshoe_{k}', grid(SHOE_SPIKED if k == 'spiked' else SHOE, pal))
    flat_item(f'horseshoe:{k}', [f'khutir:item/horseshoe_{k}'])

# ═══════════════════ Віз (іконка) ═══════════════════
CART_ICON = [
    "................",
    "................",
    "................",
    "....cccccc......",
    "...cCCCCCCc.....",
    "OOOOOOOOOOOOOO..",
    "OHLLHLLLHLLLLO..",
    "OLMMLMMMLMMMMO..",
    "OMMMMMMMMMMMMOrr",
    "ODDDDDDDDDDDDO.r",
    "OOwwwOOOOwwwOO..",
    ".wWsWw...wWsWw..",
    ".wshsw...wshsw..",
    ".wWsWw...wWsWw..",
    "..www.....www...",
    "................",
]
add_texture('item/cart', grid(CART_ICON, dict(
    O='#3b2716', D='#5c3d22', M='#7d5533', L='#a07045', H='#c08d5a',
    c='#5a3a18', C='#c48a3c', r='#6e4b2a', w='#2b1d10', W='#5a3c22', s='#7c5734', h='#9a9a9a')))
flat_item('horse:cart', ['khutir:item/cart'])

# ═══════════════════ Пурпуровий ключ ═══════════════════
KEY = [
    "......OOOO......",
    ".....OHLLMO.....",
    "....OHO..OMO....",
    "....OLO..ODO....",
    "....OMO..ODO....",
    ".....OMMDDO.....",
    "......OLDO......",
    "......OLDO......",
    "......OLDO......",
    "......OLDO......",
    "......OLDOOO....",
    "......OLDMMO....",
    "......OLDOOO....",
    "......OLDMO.....",
    "......OMDOO.....",
    ".......OO.......",
]
add_texture('item/end_key', grid(KEY, dict(O='#2d1830', D='#6b3f74', M='#a26aa9', L='#cf9fd3', H='#f2dcf3')))
flat_item('end:key', ['khutir:item/end_key'])

# ═══════════════════ Осколок Енду (мерехтить) ═══════════════════
SHARD = [
    "................",
    "...........O....",
    "..........OHO...",
    ".........OHLO...",
    "........OHLLMO..",
    ".......OHLLMMO..",
    "......OHLLMMDO..",
    ".....OLLLMMDO...",
    "....OLLMMMDDO...",
    "...OLLMMMDDO....",
    "...OLMMMDDO.....",
    "..OLMMDDDO......",
    "..OMMDDO........",
    "..ODDOO.........",
    "..OOO...........",
    "................",
]
spal = dict(O='#1e1430', D='#4f3478', M='#8a5fc0', L='#c3a0ea', H='#f5ecff')
def shimmer(rows, row_from, row_to):
    """Кадр з яскравою смугою між рядками."""
    r2 = []
    for y, r in enumerate(rows):
        if row_from <= y <= row_to:
            r = r.replace('M', 'L').replace('D', 'M')
        r2.append(r)
    return grid(r2, spal)
add_texture('item/end_shard', frames(grid(SHARD, spal), shimmer(SHARD, 1, 4), shimmer(SHARD, 5, 8),
                                     shimmer(SHARD, 9, 13), grid(SHARD, spal), grid(SHARD, spal)), frametime=3)
flat_item('end:shard', ['khutir:item/end_shard'])

# ═══════════════════ Королева рою (махає крилами) ═══════════════════
QUEEN_A = [
    "................",
    ".......w.ww.....",
    "......wWwWWw....",
    "......wWWWWw....",
    "...g.g.wWWw.....",
    "...gGGgOOOOOO...",
    "..OOOOOKYYKYYO..",
    ".OYYYOKKYYKYYKO.",
    ".OYeYOKKYYKYYKKO",
    ".OYYYOKKYYKYYKO.",
    "..OOOOOKYYKYYO..",
    "....O.O.OOOOO...",
    "...O...O........",
    "................",
    "................",
    "................",
]
QUEEN_B = [
    "................",
    "................",
    "................",
    "........wwwww...",
    "...g.g.wWWWWWw..",
    "...gGGgOwwwwwO..",
    "..OOOOOKYYKYYO..",
    ".OYYYOKKYYKYYKO.",
    ".OYeYOKKYYKYYKKO",
    ".OYYYOKKYYKYYKO.",
    "..OOOOOKYYKYYO..",
    "....O.O.OOOOO...",
    "...O...O........",
    "................",
    "................",
    "................",
]
qpal = dict(O='#2a1a08', Y='#f2c23a', K='#3a2a14', w='#a9cfe0', W='#e6f6ff', g='#fff08a', G='#e0a020', e='#120a04')
add_texture('item/bee_queen', frames(grid(QUEEN_A, qpal), grid(QUEEN_B, qpal)), frametime=2)
flat_item('bees:queen', ['khutir:item/bee_queen'])

# ═══════════════════ Записка в пляшці ═══════════════════
NOTE = [
    "......OOO.......",
    "......OkO.......",
    "......OkO.......",
    ".....OgggO......",
    ".....OgHgO......",
    "....OgHpggO.....",
    "...OgHppppgO....",
    "...OgHpPPpgO....",
    "...OgpPppPgO....",
    "...OgpppPpgO....",
    "...OgpPPppgO....",
    "...OgppppHgO....",
    "...OggggggHO....",
    "....OggggggO....",
    ".....OOOOOO.....",
    "................",
]
add_texture('item/message_bottle', grid(NOTE, dict(O='#2f4a5a', k='#8a5a2c', g='#9fd0e6', H='#e6f7ff',
                                                 p='#efe2c0', P='#9c7b52')))
flat_item('fishing:note', ['khutir:item/message_bottle'])

# ═══════════════════ Страви ═══════════════════
# Супи: ванільна миска (шар 0) + власний суп (шар 1) у тих самих пікселях, що й ванільні супи
def soup(colors, bits):
    rows = ["................"] * 16
    rows = list(rows)
    rows[6] = ".....aaaaaa....."
    rows[7] = "...abbaabbba...."
    rows[8] = "...bccbbcbcb...."
    rows[9] = ".....cccccc.c..."
    rows[10] = "..........cc...."
    pal = dict(a=colors[0], b=colors[1], c=colors[2])
    im = grid(rows, pal)
    for (x, y, c) in bits:
        im.putpixel((x, y), hexc(c))
    return im
add_texture('item/borshch_soup', soup(['#d23a4a', '#a01e32', '#6e1020'],
                                     [(5, 7, '#f4f0e8'), (6, 7, '#f4f0e8'), (9, 8, '#3f8a2e'), (7, 8, '#e08a2a')]))
add_texture('item/yushka_soup', soup(['#e8cf8c', '#c9a65a', '#9a7a3a'],
                                     [(4, 7, '#f0b080'), (8, 7, '#f0b080'), (6, 8, '#3f8a2e'), (10, 8, '#e0e0d0')]))
add_texture('item/hunter_soup', soup(['#9a5a2e', '#74401e', '#4e2a12'],
                                     [(5, 7, '#c08050'), (9, 7, '#d0a070'), (7, 8, '#e0c890'), (10, 8, '#3f6a2e')]))
flat_item('food:borshch', ['minecraft:item/bowl', 'khutir:item/borshch_soup'])
flat_item('food:yushka', ['minecraft:item/bowl', 'khutir:item/yushka_soup'])
flat_item('food:hunter_stew', ['minecraft:item/bowl', 'khutir:item/hunter_soup'])

VARENYKY = [
    "................",
    "................",
    "................",
    "................",
    "......OOOO......",
    "....OOcLLcOO....",
    "...OcLLLLLLcO...",
    "..OcLLHHLLLLcO..",
    "..OLLHLLLrLLLO..",
    "..OcMMMMMMMMcO..",
    "...OcOcOcOcO....",
    "..OOOO..........",
    ".OcLLcO.........",
    "OcLHLLcO........",
    "OcMMMMcO........",
    ".OcOcOO.........",
]
add_texture('item/varenyky', grid(VARENYKY, dict(O='#6a5a3a', c='#d8c89a', L='#f4ead0', H='#ffffff', M='#d0bf90', r='#8a1a3a')))
flat_item('food:varenyky', ['khutir:item/varenyky'])

SALO = [
    "................",
    "................",
    "................",
    "................",
    "....RRRRRRRR....",
    "...RWWWWWWWWR...",
    "..RWWHWWWWWWWR..",
    "..RpPPppPPpPPR..",
    "..RWWWWWWWWWWR..",
    ".OOOOOOOOOOOOOO.",
    ".OcBBBBBBBBBBcO.",
    ".OcbBBbBBBbBBcO.",
    ".OcBBBBBbBBBBcO.",
    ".OccccccccccccO.",
    "..OOOOOOOOOOOO..",
    "................",
]
add_texture('item/salo', grid(SALO, dict(O='#4a3018', R='#7a4a2a', p='#c05a5a', P='#e08a8a', W='#f6efe6', H='#ffffff',
                                         c='#9a6a30', B='#e6c88a', b='#c9a466')))
flat_item('food:salo', ['khutir:item/salo'])

PIE = [
    "................",
    "................",
    "................",
    "................",
    "....OOOOOOOO....",
    "..OOcrRrRrRcOO..",
    ".OcrRRrRRrRRrcO.",
    ".OcRrRRrRRrRRcO.",
    ".OcrRRrRRrRRrcO.",
    ".OccccccccccccO.",
    ".OCCCCCCCCCCCCO.",
    ".OcCcCcCcCcCcCO.",
    "..OOOOOOOOOOOO..",
    "................",
    "................",
    "................",
]
add_texture('item/berry_pie', grid(PIE, dict(O='#5a3418', c='#c48a4a', C='#e0aa62', r='#7a1a3a', R='#c8304a')))
flat_item('food:berry_pie', ['khutir:item/berry_pie'])

PANCAKES = [
    "................",
    "................",
    "................",
    "......hhhh......",
    "....OOhHHhOO....",
    "...OLLhhhhLLO...",
    "..OMMMMhMMMMMO..",
    "..OOOOOhOOOOOO..",
    "..OLLLLLLLLhLO..",
    "..OMMMMMMMMhMO..",
    "..OOOOOOOOOhOO..",
    "..OLLLLLLLLLLO..",
    "..OMMMMMMMMMMO..",
    "...OOOOOOOOOO...",
    "................",
    "................",
]
add_texture('item/pancakes', grid(PANCAKES, dict(O='#7a4a1a', L='#f0c878', M='#d69a48', h='#f2a51a', H='#ffd65a')))
flat_item('food:pancakes', ['khutir:item/pancakes'])

# ═══════════════════ Риба: ванільна форма + власний колір (tint) ═══════════════════
FISH = {  # id: (база, колір RGB)
    'roach': ('cod', 0xC8D0E0), 'perch': ('cod', 0xB8D070), 'carp': ('cod', 0xE0B060),
    'pike': ('cod', 0x8FB070), 'catfish': ('cod', 0x7A7060), 'herring': ('cod', 0xC0D8F0),
    'mackerel': ('cod', 0x80B0D0), 'flounder': ('cod', 0xC0A080), 'tuna': ('cod', 0x7088C0),
    'crucian': ('cod', 0xF0D080), 'tench': ('cod', 0xA0B060), 'eel': ('cod', 0x6A7050),
    'trout': ('salmon', 0xE0C0C0), 'grayling': ('cod', 0xB0B8D0), 'beluga': ('cod', 0xD0D8E0),
    'tilapia': ('cod', 0xB0B0B8), 'piranha': ('tropical_fish', 0xD06060), 'goldfish': ('tropical_fish', 0xFFD040),
}
for fid, (base, rgb) in FISH.items():
    flat_item(f'fish:{fid}', [f'minecraft:item/{base}'], tints=[rgb - 0x1000000 if rgb > 0x7FFFFFFF else (0xFF000000 | rgb) - (1 << 32)])

# ═══════════════════ 3D: віз (кузов + колесо) і сідельна сумка ═══════════════════
P = 'minecraft:block/spruce_planks'
D = 'minecraft:block/dark_oak_planks'
LOG = 'minecraft:block/stripped_dark_oak_log'
LOGT = 'minecraft:block/stripped_dark_oak_log_top'
IRON = 'minecraft:block/iron_block'

def cube(f, t, tex, uv_scale=1.0, full=None):
    """Кубоїд. UV — за розміром грані (як у Blockbench), або вся текстура (full) — для бочок, сіна, ящиків."""
    if full is None:
        full = isinstance(tex, dict) or tex in ('crate', 'sack')
    faces = {}
    (x1, y1, z1), (x2, y2, z2) = f, t
    dims = {'north': (x1, y1, x2, y2), 'south': (x1, y1, x2, y2), 'east': (z1, y1, z2, y2),
            'west': (z1, y1, z2, y2), 'up': (x1, z1, x2, z2), 'down': (x1, z1, x2, z2)}
    for face, (a, b, c, d) in dims.items():
        if full:
            uv = [0, 0, 16, 16]
        else:
            w, h = min(16, abs(c - a) * uv_scale), min(16, abs(d - b) * uv_scale)
            u0, v0 = (a * uv_scale) % 16, (b * uv_scale) % 16
            if u0 + w > 16: u0 = 16 - w
            if v0 + h > 16: v0 = 16 - h
            uv = [round(u0, 3), round(v0, 3), round(u0 + w, 3), round(v0 + h, 3)]
        faces[face] = {'texture': '#' + (tex[face] if isinstance(tex, dict) else tex), 'uv': uv}
    for v in (*f, *t):
        assert -16 <= v <= 32, ('координата поза межами моделі', f, t)
    return {'from': list(f), 'to': list(t), 'faces': faces}

# Кузов воза. Модель у половинному масштабі (8 одиниць = 1 блок), у грі збільшується вдвічі.
# Центр (8, 8, 8) = точка на землі під центром воза. −Z — вперед (до коня).
def hs(v): return v  # для читабельності: усі числа нижче вже в половинному масштабі
body = []
FL = 12.5           # низ днища (висота ~0.56 блока)
body.append(cube((3.2, FL, 1.2), (12.8, FL + 1, 14.8), 'p', 2))                 # днище
body.append(cube((3.2, FL + 1, 1.2), (3.8, FL + 4, 14.8), 'd', 2))             # лівий борт
body.append(cube((12.2, FL + 1, 1.2), (12.8, FL + 4, 14.8), 'd', 2))           # правий борт
body.append(cube((3.8, FL + 1, 14.2), (12.2, FL + 4, 14.8), 'd', 2))           # задній борт
body.append(cube((3.8, FL + 1, 1.2), (12.2, FL + 3.5, 1.8), 'd', 2))           # передній борт
body.append(cube((2.9, FL + 4, 1.0), (3.9, FL + 4.5, 15.0), 'l', 2))           # верхні планки
body.append(cube((12.1, FL + 4, 1.0), (13.1, FL + 4.5, 15.0), 'l', 2))
for z in (1.0, 7.6, 14.3):                                                     # стійки бортів
    body.append(cube((2.8, FL, z), (3.3, FL + 4.5, z + 0.7), 'l', 2))
    body.append(cube((12.7, FL, z), (13.2, FL + 4.5, z + 0.7), 'l', 2))
body.append(cube((1.8, 11.1, 9.1), (14.2, 12.1, 9.9), 'l', 2))                 # вісь
body.append(cube((5.6, FL - 0.5, 9.0), (6.4, FL, 10.0), 'l', 2))               # кріплення осі
body.append(cube((9.6, FL - 0.5, 9.0), (10.4, FL, 10.0), 'l', 2))
body.append(cube((4.6, FL + 0.3, -10.5), (5.3, FL + 1.0, 1.2), 'l', 2))         # оглоблі
body.append(cube((10.7, FL + 0.3, -10.5), (11.4, FL + 1.0, 1.2), 'l', 2))
HAY = {f: 'hay' for f in ('north', 'south', 'east', 'west')}; HAY.update(up='hay_top', down='hay_top')
BAR = {f: 'barrel' for f in ('north', 'south', 'east', 'west')}; BAR.update(up='barrel_top', down='barrel_top')
body.append(cube((4.0, FL + 1, 8.6), (8.4, FL + 5.0, 13.8), HAY, 2))           # тюк сіна
body.append(cube((8.9, FL + 1, 2.4), (11.9, FL + 5.0, 5.4), BAR, 2))           # бочка
body.append(cube((4.0, FL + 1, 2.4), (8.2, FL + 3.6, 6.6), 'crate', 2))        # ящик
body.append(cube((9.0, FL + 1, 9.0), (11.8, FL + 2.8, 13.6), 'sack', 2))       # мішок
cart_body = {
    'textures': {'p': P, 'd': D, 'l': LOG, 'particle': P,
                 'hay': 'minecraft:block/hay_block_side', 'hay_top': 'minecraft:block/hay_block_top',
                 'barrel': 'minecraft:block/barrel_side', 'barrel_top': 'minecraft:block/barrel_top',
                 'crate': 'minecraft:block/oak_planks', 'sack': 'minecraft:block/brown_wool'},
    'elements': body,
}
files['assets/khutir/models/cart/body.json'] = jdump(cart_body)
model_item('display:cart_body', 'cart/body')

# Колесо: піксельне кільце (як коло в Minecraft) + 4 спиці + маточина. Вісь обертання — X.
wheel = []
RO, RI = 8.0, 6.2      # зовнішній і внутрішній радіус обода
for row in range(16):
    yc = row + 0.5 - 8
    if abs(yc) >= RO: continue
    xo = math.sqrt(RO * RO - yc * yc)
    zo1, zo2 = round(8 - xo), round(8 + xo)
    if abs(yc) < RI:
        xi = math.sqrt(RI * RI - yc * yc)
        zi1, zi2 = round(8 - xi), round(8 + xi)
        if zi1 > zo1: wheel.append(cube((7, row, zo1), (9, row + 1, zi1), 'rim', 1))
        if zo2 > zi2: wheel.append(cube((7, row, zi2), (9, row + 1, zo2), 'rim', 1))
    else:
        wheel.append(cube((7, row, zo1), (9, row + 1, zo2), 'rim', 1))
wheel.append(cube((7.4, 7.3, 2), (8.6, 8.7, 14), 'spoke', 1))
wheel.append(cube((7.4, 2, 7.3), (8.6, 14, 8.7), 'spoke', 1))
wheel.append(cube((6.2, 6.6, 6.6), (9.8, 9.4, 9.4), 'hub', 1))
files['assets/khutir/models/cart/wheel.json'] = jdump({
    'textures': {'rim': D, 'spoke': LOG, 'hub': 'minecraft:block/dark_oak_log_top', 'particle': D},
    'elements': wheel,
})
model_item('display:cart_wheel', 'cart/wheel')

# Сідельна сумка: довга вздовж коня (Z), клапани й пряжки з обох боків (X), ремінець угору
bag = [
    cube((5, 3, 1.5), (11, 11.5, 14.5), 'leather', 1),
    cube((4.6, 7.5, 1.2), (5, 12, 14.8), 'flap', 1),
    cube((11, 7.5, 1.2), (11.4, 12, 14.8), 'flap', 1),
    cube((4.6, 11.5, 1.2), (11.4, 12.2, 14.8), 'flap', 1),
    cube((4.3, 7, 7), (4.6, 9, 9), 'buckle', 1),
    cube((11.4, 7, 7), (11.7, 9, 9), 'buckle', 1),
    cube((7.4, 12.2, 6.5), (8.6, 16, 9.5), 'strap', 1),
    cube((5, 2.6, 1.5), (11, 3, 14.5), 'flap', 1),
]
files['assets/khutir/models/horse/saddlebag.json'] = jdump({
    'textures': {'leather': 'minecraft:block/brown_wool', 'flap': 'minecraft:block/brown_terracotta',
                 'buckle': 'minecraft:block/gold_block', 'strap': 'minecraft:block/stripped_dark_oak_log',
                 'particle': 'minecraft:block/brown_wool'},
    'elements': bag,
})
model_item('display:saddlebag', 'horse/saddlebag')

# Підкова на копиті: металеве кільце навколо низу ноги (нога коня 4×4 пікселі, від землі).
# Центр моделі (8, 8, 8) = центр копита на рівні землі.
SHOE_TEX = {'iron': 'minecraft:block/iron_block', 'gold': 'minecraft:block/gold_block',
            'diamond': 'minecraft:block/diamond_block', 'spiked': 'minecraft:block/iron_block',
            'netherite': 'minecraft:block/netherite_block'}
for k, t in SHOE_TEX.items():
    lo, hi, w = 5.75, 10.25, 0.45     # трохи ширше за ногу (6..10), щоб було видно
    y0, y1 = 8.0, 9.6
    el = [
        cube((lo, y0, lo), (hi, y1, lo + w), 'm', 1),
        cube((lo, y0, hi - w), (hi, y1, hi), 'm', 1),
        cube((lo, y0, lo + w), (lo + w, y1, hi - w), 'm', 1),
        cube((hi - w, y0, lo + w), (hi, y1, hi - w), 'm', 1),
    ]
    # цвяхи — темні точки на боках
    for (x, z) in ((lo - 0.05, 7.4), (lo - 0.05, 8.6), (hi - 0.4, 7.4), (hi - 0.4, 8.6)):
        el.append(cube((x, 8.5, z - 0.3), (x + 0.45, 9.1, z + 0.3), 'n', 1))
    tex = {'m': t, 'n': 'minecraft:block/polished_blackstone', 'particle': t}
    if k == 'spiked':
        for (x, z) in ((lo - 0.3, lo - 0.3), (hi - 0.4, lo - 0.3), (lo - 0.3, hi - 0.4), (hi - 0.4, hi - 0.4)):
            el.append(cube((x, 7.9, z), (x + 0.7, 9.0, z + 0.7), 'n', 1))
    files[f'assets/khutir/models/horse/shoe_{k}.json'] = jdump({'textures': tex, 'elements': el})
    model_item(f'display:shoe_{k}', f'horse/shoe_{k}')

# Риболовна пастка: плетений бамбуковий кошик з рамою, лійкою зверху і поплавцем.
# Трохи більша за блок (−0.15…16.15), щоб повністю накрити бочку, на якій вона стоїть у світі.
E = 0.15
trap = [
    cube((-E, -E, -E), (16 + E, 16 + E, 16 + E), {'north': 'wicker', 'south': 'wicker', 'east': 'wicker',
         'west': 'wicker', 'up': 'lid', 'down': 'frame'}, full=True),
]
# рама: вертикальні стійки по кутах і обручі зверху/знизу
for (x, z) in ((-0.4, -0.4), (14.4, -0.4), (-0.4, 14.4), (14.4, 14.4)):
    trap.append(cube((x, -0.3, z), (x + 2, 16.3, z + 2), 'frame', 1))
for y in (-0.3, 7.2, 14.6):
    trap.append(cube((-0.3, y, -0.3), (16.3, y + 1.6, 1.1), 'frame', 1))
    trap.append(cube((-0.3, y, 14.9), (16.3, y + 1.6, 16.3), 'frame', 1))
    trap.append(cube((-0.3, y, 1.1), (1.1, y + 1.6, 14.9), 'frame', 1))
    trap.append(cube((14.9, y, 1.1), (16.3, y + 1.6, 14.9), 'frame', 1))
# лійка-вхід зверху
trap.append(cube((4.5, 16.2, 4.5), (11.5, 17.2, 11.5), 'frame', 1))
trap.append(cube((5.5, 16.3, 5.5), (10.5, 17.3, 10.5), 'hole', full=True))
# мотузка і поплавець
trap.append(cube((11.6, 16.2, 7.6), (12.4, 21, 8.4), 'rope', 1))
trap.append(cube((10.5, 21, 6.5), (13.5, 22.5, 9.5), 'float_r', full=True))
trap.append(cube((10.5, 22.5, 6.5), (13.5, 24, 9.5), 'float_w', full=True))
trap_model = {
    'parent': 'minecraft:block/block',
    'textures': {'wicker': 'minecraft:block/bamboo_planks', 'lid': 'minecraft:block/bamboo_mosaic',
                 'frame': 'minecraft:block/stripped_spruce_log', 'hole': 'minecraft:block/black_concrete',
                 'rope': 'minecraft:block/brown_wool', 'float_r': 'minecraft:block/red_wool',
                 'float_w': 'minecraft:block/white_wool', 'particle': 'minecraft:block/bamboo_planks'},
    'elements': trap,
}
files['assets/khutir/models/fishing/trap.json'] = jdump(trap_model)
model_item('fishing:trap', 'fishing/trap')
model_item('display:fish_trap', 'fishing/trap')

# ═══════════════════ pack.mcmeta + іконка ═══════════════════
files['pack.mcmeta'] = jdump({'pack': {
    'description': '§6Хутір §7— текстури та моделі сервера',
    'min_format': 97, 'max_format': 199}})
icon = textures['item/horseshoe_gold'].resize((64, 64), Image.NEAREST)
files['pack.png'] = png(icon)

def build():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with zipfile.ZipFile(OUT, 'w', zipfile.ZIP_DEFLATED) as z:
        for p in sorted(files):
            zi = zipfile.ZipInfo(p, date_time=(2026, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(zi, files[p])
    print('pack:', OUT, os.path.getsize(OUT), 'bytes,', len(files), 'files')

if __name__ == '__main__':
    build()
    if '--preview' in sys.argv:
        d = sys.argv[sys.argv.index('--preview') + 1]
        os.makedirs(d, exist_ok=True)
        S = 8
        names = sorted(textures)
        sheet = Image.new('RGBA', (len(names) * (16 * S + 8), 16 * S), (70, 70, 70, 255))
        for i, n in enumerate(names):
            im = textures[n].crop((0, 0, 16, 16)).resize((16 * S, 16 * S), Image.NEAREST)
            sheet.alpha_composite(im, (i * (16 * S + 8), 0))
        sheet.save(os.path.join(d, 'items.png'))
        print('preview:', names)
