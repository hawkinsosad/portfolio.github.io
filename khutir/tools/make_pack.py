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
    body.append(cube((2.8, FL - 0.1, z), (3.3, FL + 4.5, z + 0.7), 'l', 2))
    body.append(cube((12.7, FL - 0.1, z), (13.2, FL + 4.5, z + 0.7), 'l', 2))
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

# Зламана пастка: бочка під нею непрозора, тож діри намальовані темним на власній текстурі плетива.
def broken_wicker(holes, seed):
    import random
    rr = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            c = ['#8f8248', '#a5964f', '#978a4a', '#6f6538'][x % 4]
            if y in (4, 11): c = '#6b5a34'
            if rr.random() < 0.12: c = '#5f6b3a'                 # водорості
            im.putpixel((x, y), hexc(c))
    for (x0, y0, rows) in holes:
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                if ch != '.': im.putpixel((x0 + x, y0 + y), hexc({'#': '#17120c', 'o': '#2b2116', 'e': '#d0c27a'}[ch]))
    return im
add_texture('block/trap_broken_a', broken_wicker([(3, 3, ['.e.#e.#...', 'e#.##.##e.', '##e####o#.', '#o####oo##', '.####oo##e', 'e##o####e.', '.#e###.#..', '.e.##e.e..', '...#......'])], 1))
add_texture('block/trap_broken_b', broken_wicker([(8, 7, ['.e#.e.', '##o#.e', '#oo##.', 'e#o##.', '.##e#.', '.e#...']), (2, 2, ['e#.', '##e', '.#.'])], 2))
broken = [cube((-E, -E, -E), (16 + E, 16 + E, 16 + E), {'north': 'wa', 'south': 'wa', 'east': 'wb', 'west': 'wb', 'up': 'wa', 'down': 'frame'}, full=True)]
for (x, z, top) in ((-0.4, -0.4, 16.3), (14.4, -0.4, 6.0), (-0.4, 14.4, 9.5), (14.4, 14.4, 16.3)):      # два стояки обламані
    broken.append(cube((x, -0.3, z), (x + 2, top, z + 2), 'frame', 1))
broken += [
    cube((-0.3, -0.25, -0.3), (16.3, 1.3, 1.1), 'frame', 1), cube((-0.3, -0.25, 14.9), (16.3, 1.3, 16.3), 'frame', 1),
    cube((-0.3, -0.25, 1.1), (1.1, 1.3, 14.9), 'frame', 1), cube((14.9, -0.25, 1.1), (16.3, 1.3, 14.9), 'frame', 1),
    cube((1.5, 14.6, -0.3), (8.2, 16.2, 1.1), 'frame', 1), cube((14.9, 14.6, 5.5), (16.3, 16.2, 14.6), 'frame', 1),  # уламки верхнього обруча
    cube((-0.3, 14.6, 1.5), (1.1, 16.2, 6.8), 'frame', 1),
]
def tilt(el, axis, angle, origin):
    el['rotation'] = {'origin': list(origin), 'axis': axis, 'angle': angle}
    return el
broken += [
    tilt(cube((4.5, 16.4, 5.0), (11.5, 17.4, 12.0), 'frame', 1), 'x', 22.5, (8, 16.4, 12)),     # лійка відірвалась
    tilt(cube((5.5, 16.5, 6.0), (10.5, 17.5, 11.0), 'hole', full=True), 'x', 22.5, (8, 16.4, 12)),
    tilt(cube((6.0, 9.6, -1.1), (16.0, 11.0, -0.4), 'frame', 1), 'z', -22.5, (7, 10, -1)),      # обруч звисає
    tilt(cube((-1.1, 3.0, 6.0), (-0.4, 13.0, 7.3), 'frame', 1), 'x', 22.5, (-1, 8, 7)),
    cube((11.9, 16.2, 2.8), (12.6, 16.9, 7.0), 'rope', 1),                                      # поплавець лежить
    cube((10.8, 16.2, -0.2), (13.6, 18.9, 1.3), 'float_w', full=True), cube((10.8, 16.2, 1.3), (13.6, 18.9, 2.8), 'float_r', full=True),
]
files['assets/khutir/models/fishing/trap_broken.json'] = jdump({**trap_model, 'elements': broken,
    'textures': {**trap_model['textures'], 'wa': 'khutir:block/trap_broken_a', 'wb': 'khutir:block/trap_broken_b'}})
model_item('display:fish_trap_broken', 'fishing/trap_broken')

# ═══════════════════ Годівниця ═══════════════════
# Низьке корито: довге вздовж X, висота 9 з 16. Стоїть усередині невидимого BARRIER.
def trough_model(full):
    el = [cube((1.2, 1.6, 3.6), (14.8, 2.8, 12.4), 'side', 1)]                       # дно
    for z in (2.6, 12.0):                                                         # довгі борти
        el.append(cube((1.2, 1.6, z), (14.8, 8.2, z + 1.4), 'side', 1))
    for x in (0.4, 14.2):                                                         # торці й ніжки
        el.append(cube((x, 1.0, 3.0), (x + 1.4, 8.6, 13.0), 'side', 1))
        for z in (2.0, 12.4):
            el.append(cube((x - 0.3, 0, z), (x + 1.7, 9.2, z + 1.6), 'post', 1))
    if full:
        el.append(cube((1.8, 2.8, 4.0), (14.2, 7.0, 12.0), {'north': 'hay_s', 'south': 'hay_s', 'east': 'hay_s',
                       'west': 'hay_s', 'up': 'hay', 'down': 'hay'}, 1))
        for (x, z, t) in ((3, 5, 'carrot'), (8.5, 9.6, 'carrot'), (11, 5.2, 'wheat'), (4.6, 9.2, 'wheat'), (7, 6.4, 'carrot')):
            el.append(cube((x, 6.8, z), (x + 2.5, 7.6, z + 1), t, 1))
    return {'parent': 'minecraft:block/block',
            'textures': {'side': 'minecraft:block/spruce_planks', 'post': 'minecraft:block/stripped_spruce_log',
                         'hay': 'minecraft:block/hay_block_top', 'hay_s': 'minecraft:block/hay_block_side',
                         'carrot': 'minecraft:block/orange_terracotta', 'wheat': 'minecraft:block/yellow_terracotta',
                         'particle': 'minecraft:block/spruce_planks'},
            'elements': el}
files['assets/khutir/models/farm/trough_full.json'] = jdump(trough_model(True))
files['assets/khutir/models/farm/trough_empty.json'] = jdump(trough_model(False))
model_item('farm:trough', 'farm/trough_full')
model_item('display:trough_full', 'farm/trough_full')
model_item('display:trough_empty', 'farm/trough_empty')

# ═══════════════════ Банка ═══════════════════
import random as _rnd
def noise_tex(name, cols, seed, stripes=None):
    """Проста «шумна» текстура з кількох кольорів; stripes — смуги по горизонталі (для бджоли/тропічної риби)."""
    rr = _rnd.Random(seed)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            if stripes:
                c = stripes[(x // 4) % len(stripes)]
            else:
                c = cols[0] if rr.random() < 0.6 else rr.choice(cols)
            im.putpixel((x, y), hexc(c))
    add_texture(name, im)

noise_tex('block/jar_cod', ['#9c7f5a', '#b3946b', '#86694a', '#c4a87e'], 1)
noise_tex('block/jar_salmon', ['#a8473f', '#bf5a4c', '#8c3a34', '#d4776a'], 2)
noise_tex('block/jar_tropical', None, 3, stripes=['#f08a1e', '#f08a1e', '#f4f4f4'])
noise_tex('block/jar_puffer', ['#e3c23a', '#f0d75a', '#c9a62a', '#ffe98a'], 4)
noise_tex('block/jar_fin', ['#5f4a33', '#6e563b'], 5)
# Бджола: розгортка 32×32, намальована вручну (не ванільна текстура).
# Мордочка (0,0)–(8,7), зад (8,0)–(16,7), бік (0,8)–(11,15) — ніс ліворуч, спина (0,16)–(8,27) — ніс угорі, черево (12,16)–(20,27).
BEE = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
def bee_px(x0, y0, rows):
    pal = dict(Y='#f3c332', L='#fbdc62', O='#d99a25', B='#4a2c17', D='#2c1a10', E='#15131c', W='#ffffff', P='#e98f7a')
    for y, row in enumerate(rows):
        for x, ch in enumerate(row): BEE.putpixel((x0 + x, y0 + y), hexc(pal[ch]))
bee_px(0, 0, ['LLLLLLLL', 'LYYYYYYL', 'YEEYYEEY', 'YEWYYWEY', 'YEEYYEEY', 'YPYYYYPY', 'OOYYYYOO'])
bee_px(8, 0, ['BBBBBBBB', 'BBBBBBBB', 'BBDDDDBB', 'BBDDDDBB', 'BBDDDDBB', 'BBBBBBBB', 'DDDDDDDD'])
bee_px(0, 8, ['LLLLBBLLBBB', 'YYYYBBYYBBB', 'YYYYBBYYBBB', 'YYYYBBYYBBB', 'YYYYBBYYBBB', 'YYYYBBYYBBB', 'OOOODDOODDD'])
bee_px(0, 16, ['LLLLLLLL', 'LYYYYYYL', 'LYYYYYYL', 'LYYYYYYL', 'BBBBBBBB', 'BBBBBBBB', 'LYYYYYYL', 'LYYYYYYL', 'BBBBBBBB', 'BBBBBBBB', 'BBBBBBBB'])
bee_px(12, 16, ['OOOOOOOO'] * 4 + ['DDDDDDDD'] * 2 + ['OOOOOOOO'] * 2 + ['DDDDDDDD'] * 3)
add_texture('block/jar_bee', BEE)
WING = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
for y_, (a_, b_) in enumerate(((3, 11), (1, 13), (0, 15), (0, 16), (0, 16), (0, 16), (1, 16), (2, 16), (3, 16), (5, 16))):
    for x_ in range(a_, b_):
        edge = x_ in (a_, b_ - 1) or y_ in (0, 9)
        WING.putpixel((x_, y_), hexc('#b9cfe2' if edge or (x_ + 2 * y_) % 7 == 0 else '#eef6ff'))
add_texture('block/jar_wing', WING)

JAR_TEX = {'glass': 'minecraft:block/glass', 'lid': 'minecraft:block/spruce_planks',
           'cord': 'minecraft:block/brown_wool', 'particle': 'minecraft:block/glass'}
def jar_base():
    return [
        cube((4, 0, 4), (12, 10, 12), 'glass', full=True),
        cube((5, 10, 5), (11, 11, 11), 'glass', full=True),
        cube((4.5, 11, 4.5), (11.5, 12.6, 11.5), 'lid', 1),
        cube((4.8, 10.1, 4.8), (11.2, 10.6, 11.2), 'cord', 1),
    ]
JAR_DISPLAY = {
    'gui': {'rotation': [25, 45, 0], 'translation': [0, 1.5, 0], 'scale': [1.15, 1.15, 1.15]},
    'ground': {'translation': [0, 3, 0], 'scale': [0.6, 0.6, 0.6]},
    'fixed': {'translation': [0, 2, 0], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.5, 0.5, 0.5]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 2, 0], 'scale': [0.6, 0.6, 0.6]},
    'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 2, 0], 'scale': [0.6, 0.6, 0.6]},
}
WATER_TINT = 0x3F76E4

def jar(name, extra_el, extra_tex, tint=False, display=True):
    el = jar_base() + extra_el
    m = {'textures': {**JAR_TEX, **extra_tex}, 'elements': el}
    if display: m['display'] = JAR_DISPLAY
    files[f'assets/khutir/models/decor/{name}.json'] = jdump(m)
    for item in (f'decor:{name}', f'display:{name}'):
        path = item.replace(':', '/')
        d = {'type': 'minecraft:model', 'model': f'khutir:decor/{name}'}
        if tint: d['tints'] = [{'type': 'minecraft:constant', 'value': WATER_TINT}]
        files[f'assets/khutir/items/{path}.json'] = jdump({'model': d})

def water_el():
    surf = cube((4.3, 8.0, 4.3), (11.7, 8.1, 11.7), 'water', 1)
    for f in surf['faces'].values(): f['tintindex'] = 0
    return [cube((4.3, 0.2, 4.3), (11.7, 1.2, 11.7), 'sand', 1), surf]
WATER_TEX = {'water': 'minecraft:block/water_still', 'sand': 'minecraft:block/sand'}

jar('jar', [], {})
# Риба «пливе» вздовж X: голова ліворуч (x≈5), хвіст праворуч
def fish_el(body, length=5.0, h=2.4):
    x0, x1 = 5.2, 5.2 + length
    y0 = 4.2
    return [
        cube((x0, y0, 7.1), (x1, y0 + h, 8.9), 'body', 1),
        cube((x1, y0 - 0.5, 7.6), (x1 + 1.3, y0 + h + 0.5, 8.4), 'fin', 1),
        cube((x0 + 1.5, y0 + h, 7.7), (x0 + 3.2, y0 + h + 0.7, 8.3), 'fin', 1),
        cube((x0 + 0.5, y0 + h - 1.0, 7.0), (x0 + 1.1, y0 + h - 0.4, 9.0), 'eye', 1),
    ]
EYE = 'minecraft:block/black_concrete'
jar('jar_cod', water_el() + fish_el('body'), {**WATER_TEX, 'body': 'khutir:block/jar_cod', 'fin': 'khutir:block/jar_fin', 'eye': EYE}, tint=True)
jar('jar_salmon', water_el() + fish_el('body', 5.6, 2.6), {**WATER_TEX, 'body': 'khutir:block/jar_salmon', 'fin': 'minecraft:block/red_terracotta', 'eye': EYE}, tint=True)
jar('jar_tropical', water_el() + fish_el('body', 4.0, 2.8), {**WATER_TEX, 'body': 'khutir:block/jar_tropical', 'fin': 'minecraft:block/orange_concrete', 'eye': EYE}, tint=True)
jar('jar_puffer', water_el() + [
    cube((6, 3.2, 6), (10, 7.2, 10), 'body', 1),
    cube((6.6, 5.6, 5.9), (7.4, 6.4, 6.0), 'eye', 1), cube((8.6, 5.6, 5.9), (9.4, 6.4, 6.0), 'eye', 1),
    cube((5.5, 5, 7.5), (6, 5.5, 8.5), 'fin', 1), cube((10, 5, 7.5), (10.5, 5.5, 8.5), 'fin', 1),
    cube((7.5, 7.2, 7.5), (8.5, 7.7, 8.5), 'fin', 1),
], {**WATER_TEX, 'body': 'khutir:block/jar_puffer', 'fin': 'minecraft:block/white_concrete', 'eye': EYE}, tint=True)
# Бджола висить посеред банки, мордочкою вперед (−Z)
def bee_uv(x, y, w, h, flip=False):
    u = [x / 2, y / 2, (x + w) / 2, (y + h) / 2]
    return {'texture': '#bee', 'uv': [u[2], u[1], u[0], u[3]] if flip else u}
def wing(x0, x1, uv):
    f = {'texture': '#wing', 'uv': uv}
    return {'from': [x0, 7.05, 7.0], 'to': [x1, 7.05, 9.4], 'faces': {'up': f, 'down': f},
            'rotation': {'origin': [8, 7.05, 8], 'axis': 'z', 'angle': 22.5 if x0 >= 8 else -22.5}}
jar('jar_bee', [
    {'from': [6, 3.6, 5.2], 'to': [10, 7.1, 10.7], 'faces': {
        'north': bee_uv(0, 0, 8, 7), 'south': bee_uv(8, 0, 8, 7),
        'west': bee_uv(0, 8, 11, 7), 'east': bee_uv(0, 8, 11, 7, True),
        'up': bee_uv(0, 16, 8, 11), 'down': bee_uv(12, 16, 8, 11)}},
    wing(4.4, 7.6, [0, 0, 16, 10]), wing(8.4, 11.6, [16, 0, 0, 10]),
    cube((6.7, 6.9, 4.4), (6.95, 7.9, 5.2), 'eye', 1), cube((9.05, 6.9, 4.4), (9.3, 7.9, 5.2), 'eye', 1),   # вусики
    cube((7.8, 5.0, 10.7), (8.2, 5.4, 11.3), 'eye', 1),                                                  # жало
    cube((6.6, 3.0, 6.4), (7.0, 3.6, 6.8), 'eye', 1), cube((9.0, 3.0, 6.4), (9.4, 3.6, 6.8), 'eye', 1),
    cube((6.6, 3.0, 8.0), (7.0, 3.6, 8.4), 'eye', 1), cube((9.0, 3.0, 8.0), (9.4, 3.6, 8.4), 'eye', 1),   # лапки
], {'bee': 'khutir:block/jar_bee', 'wing': 'khutir:block/jar_wing', 'eye': EYE})
jar('jar_slime', [
    cube((5.4, 0.3, 5.4), (10.6, 5.5, 10.6), 'slime', full=True),
    cube((6.4, 1.2, 6.4), (9.6, 4.4, 9.6), 'core', 1),
    cube((6.4, 3.4, 5.3), (7.4, 4.4, 5.4), 'eye', 1), cube((8.6, 3.4, 5.3), (9.6, 4.4, 5.4), 'eye', 1),
    cube((8.0, 1.8, 5.3), (8.8, 2.4, 5.4), 'eye', 1),
], {'slime': 'minecraft:block/slime_block', 'core': 'minecraft:block/lime_concrete', 'eye': 'minecraft:block/green_concrete'})
jar('jar_magma', [
    cube((5.4, 0.3, 5.4), (10.6, 4.8, 10.6), 'magma', full=True),
    cube((6.2, 2.8, 5.3), (7.4, 3.6, 5.4), 'eye', 1), cube((8.6, 2.8, 5.3), (9.8, 3.6, 5.4), 'eye', 1),
], {'magma': 'minecraft:block/magma', 'eye': 'minecraft:block/shroomlight'})
# Світлячки: гілочка кущика і світні цятки
fly = [
    cube((5.5, 0.2, 8), (10.5, 6.5, 8), {'north': 'bush', 'south': 'bush', 'east': 'bush', 'west': 'bush', 'up': 'bush', 'down': 'bush'}, full=True),
    cube((8, 0.2, 5.5), (8, 6.5, 10.5), {'north': 'bush', 'south': 'bush', 'east': 'bush', 'west': 'bush', 'up': 'bush', 'down': 'bush'}, full=True),
]
for i, (x, y, z) in enumerate(((5.2, 7.5, 6.0), (9.8, 8.6, 6.8), (7.2, 4.8, 5.2), (10.3, 5.2, 9.6), (6.0, 6.0, 10.2), (8.6, 9.3, 9.0), (6.8, 8.8, 7.9), (9.2, 3.0, 5.6))):
    fly.append(cube((x, y, z), (x + 0.8, y + 0.8, z + 0.8), 'glow' if i % 2 else 'glow2', 1))
jar('jar_firefly', fly, {'bush': 'minecraft:block/firefly_bush', 'glow': 'minecraft:block/verdant_froglight_side',
                         'glow2': 'minecraft:block/ochre_froglight_side'})
for lvl in range(1, 5):
    top = 0.2 + 2.3 * lvl
    jar(f'jar_honey_{lvl}', [cube((4.3, 0.2, 4.3), (11.7, top, 11.7),
        {'north': 'h', 'south': 'h', 'east': 'h', 'west': 'h', 'up': 'ht', 'down': 'ht'}, full=True)],
        {'h': 'minecraft:block/honey_block_side', 'ht': 'minecraft:block/honey_block_top'})

# ═══════════════════ Вказівник ═══════════════════
# Стовп: центр (8, ·, 8), низ на землі (y=0), висота ~1.8 блока.
files['assets/khutir/models/travel/signpost_post.json'] = jdump({
    'textures': {'log': 'minecraft:block/stripped_spruce_log', 'cap': 'minecraft:block/spruce_planks',
                 'stone': 'minecraft:block/cobblestone', 'particle': 'minecraft:block/stripped_spruce_log'},
    'elements': [
        cube((6.5, 0.1, 6.5), (9.5, 28, 9.5), 'log', 1),
        cube((6, 28, 6), (10, 29.5, 10), 'cap', 1),
        cube((5, 0, 5), (11, 1.5, 11), 'stone', 1),
    ],
    'display': {'gui': {'rotation': [20, 45, 0], 'translation': [0, -3, 0], 'scale': [0.5, 0.5, 0.5]},
                'ground': {'scale': [0.3, 0.3, 0.3]},
                'thirdperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, -2, 2], 'scale': [0.35, 0.35, 0.35]},
                'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, -3, 0], 'scale': [0.35, 0.35, 0.35]}},
})
# Дошка-стрілка: проходить крізь стовп, вістря — у бік −Z (у грі −Z моделі = напрям, куди «дивиться» сутність).
# Центр висоти дошки — y=9.
arrow = [cube((7.3, 6, -4), (8.7, 12, 10.5), 'board', 1)]
for i, z in enumerate((-5, -6, -7, -8, -9)):
    d = 0.5 * (i + 1)
    arrow.append(cube((7.3, 6 + d, z), (8.7, 12 - d, z + 1), 'board', 1))
arrow.append(cube((7.2, 5.9, 9.8), (8.8, 12.1, 10.6), 'edge', 1))
files['assets/khutir/models/travel/signpost_arrow.json'] = jdump({
    'textures': {'board': 'minecraft:block/oak_planks', 'edge': 'minecraft:block/stripped_oak_log',
                 'particle': 'minecraft:block/oak_planks'},
    'elements': arrow,
})
model_item('display:signpost_post', 'travel/signpost_post')
model_item('display:signpost_arrow', 'travel/signpost_arrow')
# іконка предмета: стовп із двома стрілками
files['assets/khutir/models/travel/signpost_icon.json'] = jdump({
    'textures': {'log': 'minecraft:block/stripped_spruce_log', 'cap': 'minecraft:block/spruce_planks',
                 'board': 'minecraft:block/oak_planks', 'particle': 'minecraft:block/oak_planks'},
    'elements': [
        cube((6.5, -8, 6.5), (9.5, 22, 9.5), 'log', 1),
        cube((6, 22, 6), (10, 23.5, 10), 'cap', 1),
        cube((7.3, 15, -4), (8.7, 20, 10.5), 'board', 1),
        cube((7.3, 15.5, -5.5), (8.7, 19.5, -4), 'board', 1),
        cube((5.5, 8, 7.3), (20, 13, 8.7), 'board', 1),
        cube((20, 8.5, 7.3), (21.5, 12.5, 8.7), 'board', 1),
    ],
    'display': {'gui': {'rotation': [20, 30, 0], 'translation': [0, -1, 0], 'scale': [0.55, 0.55, 0.55]},
                'ground': {'scale': [0.35, 0.35, 0.35]},
                'fixed': {'scale': [0.55, 0.55, 0.55]},
                'thirdperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 2], 'scale': [0.4, 0.4, 0.4]},
                'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
                'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]}},
})
model_item('travel:signpost', 'travel/signpost_icon')

# ═══════════════════ Дошка оголошень ═══════════════════
PAPER = [
    "................",
    ".WWWWWWWWWWWWWW.",
    ".WWWWWRRWWWWWWW.",
    ".WWWWWRRWWWWWWW.",
    ".WWWWWWWWWWWWWW.",
    ".WLLLLLLLLLLLWW.",
    ".WWWWWWWWWWWWWW.",
    ".WLLLLLLLLLWWWW.",
    ".WWWWWWWWWWWWWW.",
    ".WLLLLLLLLLLLLW.",
    ".WWWWWWWWWWWWWW.",
    ".WLLLLLLWWWWWWW.",
    ".WWWWWWWWWWWWWW.",
    ".WWWWWWWWWLLLLW.",
    ".WWWWWWWWWWWWWW.",
    "................",
]
add_texture('block/notice_paper', grid(PAPER, dict(W='#efe6cf', L='#6b5a45', R='#b8322c')))
add_texture('block/notice_paper_done', grid(PAPER, dict(W='#d9e8c8', L='#6b5a45', R='#3f8f3a')))
# Стоїть на двох ніжках; лицем до −Z (у грі — до гравця, що ставив). Плагін показує її в масштабі 1.25:
# разом ~1.6 блока завширшки і ~2.4 заввишки. Жодні дві видимі грані не лежать в одній площині (інакше мерехтять).
def board_model(notes):
    el = [
        cube((-1.6, 0, 7.0), (0.4, 28.4, 9.2), 'post', 1),
        cube((15.6, 0, 7.0), (17.6, 28.4, 9.2), 'post', 1),
        cube((0.3, 11.8, 7.4), (15.7, 27.6, 8.8), 'panel', 1),
        # рамка
        cube((-2.1, 26.9, 6.7), (18.1, 28.3, 9.5), 'frame', 1),
        cube((-2.1, 10.6, 6.7), (18.1, 12.0, 9.5), 'frame', 1),
        # дашок
        cube((-3, 28.2, 5.2), (19, 29.3, 11.0), 'roof', 1),
        cube((-2.4, 29.2, 6.3), (18.4, 30.4, 9.9), 'roof', 1),
    ]
    spots = [(0.9, 20.2), (5.7, 20.6), (10.6, 20.0), (2.9, 13.1), (8.6, 12.7)]
    page, edge = {'texture': '#paper', 'uv': [1, 1, 15, 15]}, {'texture': '#paper', 'uv': [2, 4, 3, 5]}
    for i, (x, y) in enumerate(spots[:notes]):
        el.append({'from': [x, y, 7.0], 'to': [x + 4.6, y + 6.0, 7.35],
                   'faces': {'north': page, 'east': edge, 'west': edge, 'up': edge, 'down': edge}})
        el.append(cube((x + 1.95, y + 4.8, 6.6), (x + 2.65, y + 5.5, 7.0), 'pin', 1))
    m = {'textures': {'post': 'minecraft:block/spruce_log', 'panel': 'minecraft:block/spruce_planks',
                      'frame': 'minecraft:block/stripped_dark_oak_log', 'roof': 'minecraft:block/dark_oak_planks',
                      'paper': 'khutir:block/notice_paper', 'pin': 'minecraft:block/red_concrete',
                      'particle': 'minecraft:block/spruce_planks'},
         'elements': el,
         'display': {'gui': {'rotation': [15, 20, 0], 'translation': [0, -3.3, 0], 'scale': [0.46, 0.46, 0.46]},
                     'ground': {'scale': [0.3, 0.3, 0.3]},
                     'fixed': {'scale': [0.5, 0.5, 0.5]},
                     'thirdperson_righthand': {'rotation': [0, 0, 0], 'translation': [0, -2, 2], 'scale': [0.3, 0.3, 0.3]},
                     'firstperson_righthand': {'rotation': [0, 20, 0], 'translation': [0, -3, 0], 'scale': [0.3, 0.3, 0.3]},
                     'firstperson_lefthand': {'rotation': [0, 200, 0], 'translation': [0, -3, 0], 'scale': [0.3, 0.3, 0.3]}}}
    return m
for n in range(0, 6):
    files[f'assets/khutir/models/villagers/board_{n}.json'] = jdump(board_model(n))
    model_item(f'display:board_{n}', f'villagers/board_{n}')
model_item('villagers:board', 'villagers/board_3')

# ═══════════════════ Карти ═══════════════════
# Текстура 32×32, сама карта 22×30. У руці власника й в інвентарі видно масть, збоку й на землі — сорочку.
GLYPH = {
    '2': ['.###.', '#...#', '....#', '..##.', '.#...', '#....', '#####'],
    '3': ['####.', '....#', '....#', '.###.', '....#', '....#', '####.'],
    '4': ['#..#.', '#..#.', '#..#.', '#####', '...#.', '...#.', '...#.'],
    '5': ['#####', '#....', '####.', '....#', '....#', '#...#', '.###.'],
    '6': ['.###.', '#....', '#....', '####.', '#...#', '#...#', '.###.'],
    '7': ['#####', '....#', '...#.', '...#.', '..#..', '..#..', '..#..'],
    '8': ['.###.', '#...#', '#...#', '.###.', '#...#', '#...#', '.###.'],
    '9': ['.###.', '#...#', '#...#', '.####', '....#', '....#', '.###.'],
    '10': ['#..###', '#..#.#', '#..#.#', '#..#.#', '#..#.#', '#..#.#', '#..###'],
    'j': ['..###', '...#.', '...#.', '...#.', '...#.', '#..#.', '.##..'],
    'q': ['.###.', '#...#', '#...#', '#...#', '#.#.#', '#..#.', '.##.#'],
    'k': ['#...#', '#..#.', '#.#..', '##...', '#.#..', '#..#.', '#...#'],
    'a': ['.###.', '#...#', '#...#', '#####', '#...#', '#...#', '#...#'],
}
SUIT = {
    's': ['.....#.....', '....###....', '...#####...', '..#######..', '.#########.', '###########', '###########', '####.#.####', '.##..#..##.', '....###....', '...#####...'],
    'h': ['.###...###.', '#####.#####', '###########', '###########', '###########', '.#########.', '..#######..', '...#####...', '....###....', '.....#.....', '...........'],
    'd': ['.....#.....', '....###....', '...#####...', '..#######..', '.#########.', '###########', '.#########.', '..#######..', '...#####...', '....###....', '.....#.....'],
    'c': ['....###....', '...#####...', '...#####...', '....###....', '.###.#.###.', '###########', '###########', '.###.#.###.', '.....#.....', '....###....', '...#####...'],
}
def card_base(fill, edge):
    im = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
    for y in range(1, 31):
        for x in range(5, 27):
            if (x in (5, 26)) and (y in (1, 30)): continue
            im.putpixel((x, y), hexc(edge if x in (5, 26) or y in (1, 30) else fill))
    return im
def stamp(im, rows, x0, y0, col, k=1):
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch == '#':
                for dx in range(k):
                    for dy in range(k): im.putpixel((x0 + x * k + dx, y0 + y * k + dy), hexc(col))
back = card_base('#f4efe2', '#8a8272')
for y in range(3, 29):
    for x in range(7, 25):
        d = abs(x - 15.5) + abs(y - 15.5)
        edge = x in (7, 24) or y in (3, 28)
        back.putpixel((x, y), hexc('#6d1420' if edge else '#e2b04a' if d < 3.5 else '#c9384a' if (x + y) % 4 == 0 or (x - y) % 4 == 0 else '#9b2233'))
def card_model(face):
    """Карта на столі: лицем угору, низ карти — до гравця (−Z)."""
    u = [2.5, 0.5, 13.5, 15.5]
    side = {'texture': '#back', 'uv': [3, 0.6, 13, 0.9]}
    f = {k: dict(side) for k in ('north', 'south', 'east', 'west')}
    f['up'] = {'texture': '#face', 'uv': [u[2], u[3], u[0], u[1]]}
    f['down'] = {'texture': '#back', 'uv': u}
    return jdump({'textures': {'face': f'khutir:block/card/{face}', 'back': 'khutir:block/card/back', 'particle': 'khutir:block/card/back'},
                  'elements': [{'from': [6.2, 0.02, 5.55], 'to': [9.8, 0.06, 10.45], 'faces': f}]})
def card_texture(name, im):
    for d in ('item', 'block'): files[f'assets/khutir/textures/{d}/card/{name}.png'] = png(im)
    files[f'assets/khutir/models/item/card/{name}.json'] = jdump({'parent': 'minecraft:item/generated', 'textures': {'layer0': f'khutir:item/card/{name}'}})
    files[f'assets/khutir/models/games/card_{name}.json'] = card_model(name)
    model_item(f'display:card_{name}', f'games/card_{name}')
card_texture('back', back)
model_item('display:card_frame_back', 'item/card/back')
for s_, rows in SUIT.items():
    for r_, g in GLYPH.items():
        col = '#c8202f' if s_ in 'hd' else '#1d1d24'
        im = card_base('#fdfaf0', '#c99a2e' if r_ in 'jqka' else '#8a8272')
        stamp(im, g, 7, 3, col, 2)
        stamp(im, rows, 14, 18, col)
        card_texture(r_ + s_, im)
        # Лице бачить лише той, хто тримає карту (view_entity — «це гравець, чиїми очима дивимось»).
        # Саме умова, а не firstperson: моди на вигляд рук (Punchy тощо) малюють свою руку як third person.
        face = {'type': 'minecraft:model', 'model': f'khutir:item/card/{r_ + s_}'}
        files[f'assets/khutir/items/card/{r_ + s_}.json'] = jdump({'model': {
            'type': 'minecraft:select', 'property': 'minecraft:display_context',
            'cases': [{'when': ['gui', 'firstperson_righthand', 'firstperson_lefthand', 'fixed'], 'model': face}],
            'fallback': {'type': 'minecraft:condition', 'property': 'minecraft:view_entity', 'on_true': face,
                         'on_false': {'type': 'minecraft:model', 'model': 'khutir:item/card/back'}}}})
# колода: стос карт сорочкою до нас
deck = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
for i in range(4, 0, -1):
    deck.alpha_composite(card_base('#f4efe2' if i % 2 else '#d8d0bc', '#8a8272'), (i - 1, 0))
deck.alpha_composite(back, (0, 0), (2, 0))
files['assets/khutir/textures/item/cards/deck.png'] = png(deck)
flat_item('cards:deck', ['khutir:item/cards/deck'])

# ═══════════════════ Ліхтар на сідлі ═══════════════════
# Центр (8, 8, 8) обох моделей — вушко гака: кронштейн нерухомий, ліхтар хитається довкола цієї точки.
# +X — від коня, −Z — вперед. Бік коня — на x≈4.2.
files['assets/khutir/models/horse/lantern_bracket.json'] = jdump({
    'textures': {'iron': 'minecraft:block/anvil', 'strap': 'minecraft:block/stripped_dark_oak_log', 'stud': 'minecraft:block/gold_block',
                 'particle': 'minecraft:block/anvil'},
    'elements': [
        cube((4.0, 6.2, 8.8), (4.8, 8.6, 15), 'strap', 1),       # ремінь від сідла
        cube((4.0, 2.5, 6.9), (4.7, 10.0, 9.1), 'strap', 1),     # шкіряна накладка
        cube((4.6, 4.2, 7.3), (5.2, 9.8, 8.7), 'iron', 1),      # пластина
        cube((5.1, 5.0, 7.7), (5.4, 5.6, 8.3), 'stud', 1),
        cube((5.0, 8.7, 7.5), (8.9, 9.6, 8.5), 'iron', 1),       # плече
        cube((5.0, 7.0, 7.65), (5.8, 7.9, 8.35), 'iron', 1), cube((5.6, 7.8, 7.65), (6.7, 8.8, 8.35), 'iron', 1),  # підкіс
        cube((7.6, 7.7, 7.6), (8.4, 8.8, 8.4), 'iron', 1),       # гак
    ]})
model_item('display:lantern_bracket', 'horse/lantern_bracket')
def lantern_model(tex):
    def box(f, t, side, cap):
        faces = {k: {'texture': '#l', 'uv': side} for k in ('north', 'south', 'east', 'west')}
        faces['up'] = faces['down'] = {'texture': '#l', 'uv': cap}
        return {'from': f, 'to': t, 'faces': faces}
    def link(f, t, a, b, uv):
        u = [uv[2], uv[1], uv[0], uv[3]]
        return {'from': f, 'to': t, 'rotation': {'origin': [8, 8, 8], 'axis': 'y', 'angle': 45},
                'faces': {a: {'texture': '#l', 'uv': u}, b: {'texture': '#l', 'uv': uv}}}
    return jdump({'textures': {'l': tex, 'particle': tex}, 'elements': [
        box([5, -4.5, 5], [11, 2.5, 11], [0, 2, 6, 9], [0, 9, 6, 15]),
        box([6, 2.5, 6], [10, 4.5, 10], [1, 0, 5, 2], [1, 10, 5, 14]),
        link([6.5, 4.5, 8], [9.5, 8.5, 8], 'north', 'south', [11, 1, 14, 5]),
        link([8, 4.5, 6.5], [8, 8.5, 9.5], 'west', 'east', [11, 6, 14, 10]),
    ]})
for l_ in ('lantern', 'soul_lantern', 'copper_lantern', 'exposed_copper_lantern', 'weathered_copper_lantern', 'oxidized_copper_lantern'):
    files[f'assets/khutir/models/horse/{l_}.json'] = lantern_model(f'minecraft:block/{l_}')
    model_item(f'display:horse_{l_}', f'horse/{l_}')

# ═══════════════════ Кріплення шалкера на крупі ═══════════════════
# Центр (8, 8, 8) = центр шалкера; сам він займає 4…12 (півблока). Круп коня — на y≈3.2, боки — x≈2.5 і 13.5.
rack = [
    cube((3, 3.1, 3.4), (13, 4, 12.6), 'pad', 1),                                   # підкладка
    cube((4.4, 3.4, 0.6), (5.4, 3.9, 3.4), 'strap', 1), cube((10.6, 3.4, 0.6), (11.6, 3.9, 3.4), 'strap', 1),  # ремінці до сідла
]
for z in (5.0, 9.6):
    rack += [
        cube((3.7, 12, z), (12.3, 12.35, z + 1.4), 'strap', 1),                     # поверх шалкера
        cube((3.65, 3.4, z), (4, 12.35, z + 1.4), 'strap', 1), cube((12, 3.4, z), (12.35, 12.35, z + 1.4), 'strap', 1),
        cube((2.1, 3.3, z), (4, 3.7, z + 1.4), 'strap', 1), cube((12, 3.3, z), (13.9, 3.7, z + 1.4), 'strap', 1),
        cube((2.1, -1.5, z), (2.5, 3.7, z + 1.4), 'strap', 1), cube((13.5, -1.5, z), (13.9, 3.7, z + 1.4), 'strap', 1),  # на боки коня
        cube((3.4, 6.4, z - 0.2), (3.7, 8, z + 1.6), 'buckle', 1), cube((12.3, 6.4, z - 0.2), (12.6, 8, z + 1.6), 'buckle', 1),
    ]
files['assets/khutir/models/horse/shulker_rack.json'] = jdump({
    'textures': {'pad': 'minecraft:block/brown_wool', 'strap': 'minecraft:block/stripped_dark_oak_log',
                 'buckle': 'minecraft:block/gold_block', 'particle': 'minecraft:block/brown_wool'},
    'elements': rack})
model_item('display:shulker_rack', 'horse/shulker_rack')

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
