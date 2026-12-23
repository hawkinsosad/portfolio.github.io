#!/usr/bin/env python3
"""Шукає в моделях паку грані, що лежать в одній площині й перекриваються: у грі такі місця мерехтять (z-fighting).
Однакова текстура з обох боків — не страшно, тож показуємо лише різні. Запуск: python3 tools/check_models.py"""
import json, os, sys, zipfile
Z = zipfile.ZipFile(os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'src/main/resources/khutir-pack.zip'))
AX = {'west': (0, 0), 'east': (0, 1), 'down': (1, 0), 'up': (1, 1), 'north': (2, 0), 'south': (2, 1)}
bad = 0
for n in sorted(Z.namelist()):
    if '/models/' not in n: continue
    m = json.loads(Z.read(n)); tx = m.get('textures', {}); els = [e for e in m.get('elements', []) if 'rotation' not in e]
    F = []
    for i, e in enumerate(els):
        for f, d in e['faces'].items():
            a, s = AX[f]; o = [k for k in range(3) if k != a]
            F.append((i, f, (e['to'] if s else e['from'])[a], [(e['from'][k], e['to'][k]) for k in o], tx.get(d['texture'][1:]), a, s))
    def hidden(i, a, s, p, r):
        """Чи закрита ця ділянка іншим кубоїдом, що виступає назовні."""
        o = [k for k in range(3) if k != a]
        return any(e['from'][a] < p + (.01 if s else 0) and e['to'][a] > p - (0 if s else .01) and
                   (e['to'][a] > p + .01 if s else e['from'][a] < p - .01) and
                   all(e['from'][k] <= r[j][0] + .01 and e['to'][k] >= r[j][1] - .01 for j, k in enumerate(o)) for e in els)
    for x in range(len(F)):
        for y in range(x + 1, len(F)):
            p, q = F[x], F[y]
            if p[0] == q[0] or p[1] != q[1] or abs(p[2] - q[2]) > .04 or p[4] == q[4]: continue
            r = [(max(u[0], v[0]), min(u[1], v[1])) for u, v in zip(p[3], q[3])]
            if all(b - a > .05 for a, b in r) and not hidden(p[0], p[5], p[6], max(p[2], q[2]) if p[6] else min(p[2], q[2]), r):
                bad += 1; print(n.split('models/')[1], p[1], 'площина', p[2], q[2], r, p[4], q[4])
print('мерехтливих місць:', bad); sys.exit(bad > 0)
