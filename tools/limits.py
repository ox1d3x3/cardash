#!/usr/bin/env python3
"""Makes the speed limit files CarDash downloads, from Overture Maps' open road data.

    pip install pyarrow shapely numpy
    python3 tools/limits.py OUT_DIR WEST SOUTH EAST NORTH [RELEASE]

    python3 tools/limits.py /tmp/speed 112.8 -44 154 -10          Australia

OUT_DIR gets one file per 2 x 2 degree block, named by its south-west corner ("-32_114.lim"), and
index.txt with every block's size. Run it again for another country into the same folder to add it.
Commit the folder's contents to the branch "speed-data"; the app reads them from there.

A block (all numbers big-endian):
    "CDL1", u16 number of cells, then per cell: u16 cell, u32 offset from the start of the file; then the cells.
    cell = row * 100 + column, each 0.02 degrees, counted from the south-west corner.
    A cell: varint number of roads, then per road:
        u8 flags (1 = only along the line, 2 = only against it, 4 = miles per hour), u8 limit (0 = not known),
        varint number of points, then zigzag varints: first point from the cell's corner, the others from the
        point before, latitude then longitude, in 0.00001 degrees.
    A road is in every cell it touches or passes within about 40 m, so one cell is enough to find where you are.

Data: (c) OpenStreetMap contributors, Overture Maps Foundation. Licence: ODbL.
"""
import collections, concurrent.futures as cf, os, struct, sys

import numpy as np
import pyarrow.fs as pafs
import pyarrow.parquet as pq
import shapely

BUCKET = 'overturemaps-us-west-2/release/'
ROADS = {'motorway', 'trunk', 'primary', 'secondary', 'tertiary', 'unclassified', 'residential', 'living_street'}
CELL, SIDE = 2000, 100            # 0.02 degrees in units of 0.00001; cells along a block's side
MARGIN = 40                       # about 40 m


def store():
    kw = {}
    if os.environ.get('HTTPS_PROXY'): kw['proxy_options'] = os.environ['HTTPS_PROXY']
    if os.environ.get('SSL_CERT_FILE'): kw['tls_ca_file_path'] = os.environ['SSL_CERT_FILE']
    return pafs.S3FileSystem(anonymous=True, region='us-west-2', **kw)


def rules(limits):
    """[(from, to, flags, value)] along the line, 0..1. Limits for lorries, for some hours or that change are left out."""
    out = []
    for r in limits or []:
        w = r.get('when') or {}
        if w.get('during') or w.get('vehicle') or w.get('using') or w.get('recognized'): continue
        if w.get('mode') and not {'car', 'motor_vehicle', 'vehicle'} & set(w['mode']): continue
        m = r.get('max_speed')
        v = 0 if not m or r.get('is_max_speed_variable') else int(m['value'])
        if not 0 <= v <= 160: v = 0
        a, b = (r.get('between') or [0, 1])[:2]
        f = {'forward': 1, 'backward': 2}.get(w.get('heading'), 0) | (4 if m and m['unit'] == 'mph' else 0)
        out.append((a or 0, 1 if b is None else b, f, v))
    return out


def pieces(limits):
    rs = rules(limits)
    if not rs: return [(0, 1, 0, 0)]
    cuts = sorted({0.0, 1.0} | {x for r in rs for x in r[:2]})
    out = []
    for a, b in zip(cuts, cuts[1:]):
        here = [r for r in rs if r[0] <= a + 1e-9 and r[1] >= b - 1e-9]
        one = {r[2] & 3: r for r in here}                # the last rule wins, as in the source
        if 1 in one or 2 in one:
            for d in (1, 2): r = one.get(d, one.get(0)); out.append((a, b, d | (r[2] & 4 if r else 0), r[3] if r else 0))
        else: r = one.get(0); out.append((a, b, r[2] & 4 if r else 0, r[3] if r else 0))
    return out


def varint(b, v):
    while v > 127: b.append(v & 127 | 128); v >>= 7
    b.append(v)


def zig(b, v): varint(b, v << 1 if v >= 0 else (-v << 1) - 1)


def group(job):
    path, g, box = job
    f = pq.ParquetFile(store().open_input_file(path))
    t = f.read_row_group(g, columns=['subtype', 'class', 'speed_limits', 'geometry'])
    keep = [i for i, (s, c) in enumerate(zip(t['subtype'].to_pylist(), t['class'].to_pylist())) if s == 'road' and c in ROADS]
    if not keep: return {}
    t = t.take(keep)
    geo = shapely.from_wkb(np.array(t['geometry'].to_pylist(), dtype=object))
    cells = collections.defaultdict(list)                 # (block lat, block lon, cell) -> [road bytes]
    for line, lim in zip(geo, t['speed_limits'].to_pylist()):
        x, y, X, Y = line.bounds
        if x > box[2] or X < box[0] or y > box[3] or Y < box[1]: continue
        for a, b, flags, v in pieces(lim):
            part = line if a <= 0 and b >= 1 else shapely.ops.substring(line, a, b, normalized=True)
            p = np.rint(shapely.get_coordinates(shapely.simplify(part, 0.00004)) * 1e5).astype(np.int64)
            if len(p) < 2: continue
            runs = {}                                     # cell -> [first, last] pairs of points in a row
            for i in range(len(p) - 1):
                (x0, y0), (x1, y1) = p[i], p[i + 1]
                c0, c1 = (min(x0, x1) - MARGIN) // CELL, (max(x0, x1) + MARGIN) // CELL
                r0, r1 = (min(y0, y1) - MARGIN) // CELL, (max(y0, y1) + MARGIN) // CELL
                for r in range(r0, r1 + 1):
                    for c in range(c0, c1 + 1):
                        if (c1 > c0 and r1 > r0) and not touches(x0, y0, x1, y1, c * CELL - MARGIN, r * CELL - MARGIN, (c + 1) * CELL + MARGIN, (r + 1) * CELL + MARGIN): continue
                        q = runs.setdefault((r, c), [])
                        if q and q[-1][1] == i: q[-1][1] = i + 1
                        else: q.append([i, i + 1])
            for (r, c), q in runs.items():
                for i, j in q:
                    o = bytearray((flags, v))
                    varint(o, j - i + 1)
                    ly, lx = r * CELL, c * CELL
                    for X_, Y_ in p[i:j + 1].tolist(): zig(o, Y_ - ly); zig(o, X_ - lx); ly, lx = Y_, X_
                    cells[(int(r // SIDE), int(c // SIDE), int(r % SIDE * SIDE + c % SIDE))].append(bytes(o))
    return dict(cells)


def touches(x0, y0, x1, y1, a, b, c, d):
    """Does the line cross the box?"""
    t0, t1, dx, dy = 0.0, 1.0, x1 - x0, y1 - y0
    for p, q in ((-dx, x0 - a), (dx, c - x0), (-dy, y0 - b), (dy, d - y0)):
        if p == 0:
            if q < 0: return False
            continue
        r = q / p
        if p < 0: t0 = max(t0, r)
        else: t1 = min(t1, r)
        if t0 > t1: return False
    return True


def main():
    out, box = sys.argv[1], tuple(map(float, sys.argv[2:6]))
    s3 = store()
    rel = sys.argv[6] if len(sys.argv) > 6 else max(f.base_name for f in s3.get_file_info(pafs.FileSelector(BUCKET)) if f.type == pafs.FileType.Directory)
    files = [f.path for f in s3.get_file_info(pafs.FileSelector(f'{BUCKET}{rel}/theme=transportation/type=segment/')) if f.is_file]

    def near(path):
        m = pq.ParquetFile(s3.open_input_file(path)).metadata
        ix = {m.schema.column(i).path: i for i in range(m.num_columns)}
        r = []
        for g in range(m.num_row_groups):
            s = lambda n: m.row_group(g).column(ix['bbox.' + n]).statistics
            if s('xmin').min <= box[2] and s('xmax').max >= box[0] and s('ymin').min <= box[3] and s('ymax').max >= box[1]: r.append((path, g, box))
        return r

    with cf.ThreadPoolExecutor(16) as e: jobs = [j for r in e.map(near, files) for j in r]
    print(f'{rel}: {len(jobs)} parts to read', flush=True)
    blocks = collections.defaultdict(lambda: collections.defaultdict(list))
    with cf.ProcessPoolExecutor() as e:
        for n, r in enumerate(e.map(group, jobs)):
            for (la, lo, cell), roads in r.items(): blocks[la, lo][cell] += roads
            if n % 25 == 24: print(n + 1, flush=True)
    os.makedirs(out, exist_ok=True)
    total = 0
    for (la, lo), cells in blocks.items():
        keys = sorted(cells)
        at, head, body = 6 + 6 * len(keys), bytearray(b'CDL1' + struct.pack('>H', len(keys))), bytearray()
        for k in keys:
            head += struct.pack('>HI', k, at + len(body))
            varint(body, len(cells[k]))
            for r in cells[k]: body += r
        with open(f'{out}/{la * 2}_{lo * 2}.lim', 'wb') as f: f.write(head + body)
        total += len(head) + len(body)
    with open(f'{out}/index.txt', 'w') as f:
        f.write(f'# speed limits from Overture Maps {rel}; (c) OpenStreetMap contributors, Overture Maps Foundation; ODbL\n')
        for n in sorted(os.listdir(out)):
            if n.endswith('.lim'): f.write(f'{n[:-4]} {os.path.getsize(f"{out}/{n}")}\n')
    print(f'{len(blocks)} blocks, {total / 1e6:.1f} MB')


if __name__ == '__main__':
    import shapely.ops
    main()
