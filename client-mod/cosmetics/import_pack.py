"""Install a local pack of player-authored textures and Bedrock cube models."""
import argparse
import json
import math
import re
import tempfile
from pathlib import Path
from PIL import Image

SLOTS = ('capes', 'wings', 'hats', 'face', 'back', 'pets', 'auras', 'arm', 'boots', 'shields')
FACES = ('north', 'south', 'west', 'east', 'up', 'down')


def rotate(point, part):
    pivot = part.get('pivot', [0, 0, 0])
    x, y, z = (point[i] - pivot[i] for i in range(3))
    for angle in part.get('rotation', [0, 0, 0]):
        a = math.radians(angle)
        x, y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a), x
    return [x + pivot[0], y + pivot[1], z + pivot[2]]


def mesh(model):
    geo = model['minecraft:geometry'][0]
    desc = geo['description']
    width, height = desc['texture_width'], desc['texture_height']
    bones = {b['name']: b for b in geo['bones']}
    result = []
    for bone in bones.values():
        chain = [bone]
        while chain[-1].get('parent') in bones:
            chain.append(bones[chain[-1]['parent']])
            if len(chain) > min(64, len(bones)):
                raise ValueError('cyclic or oversized skeleton')
        for cube in bone.get('cubes', []):
            w, h, d = cube['size']
            pad = cube.get('inflate', 0)
            vertices = []
            for n in range(8):
                point = [cube['origin'][i] + (cube['size'][i] + pad if n & (1 << i) else -pad) for i in range(3)]
                for part in [cube] + chain:
                    point = rotate(point, part)
                vertices.append(point)
            uv = cube['uv']
            if isinstance(uv, list):
                u, v = uv
                boxes = [(u+d,v+d,w,h),(u+2*d+w,v+d,w,h),(u,v+d,d,h),
                         (u+d+w,v+d,d,h),(u+d,v,w,d),(u+d+w,v+d,w,-d)]
                uv = {key: {'uv': box[:2], 'uv_size': box[2:]} for key, box in zip(FACES, boxes)}
            for side, indices in zip(FACES, ((2,3,1,0),(7,6,4,5),(6,2,0,4),(3,7,5,1),(6,7,3,2),(0,1,5,4))):
                if side not in uv:
                    continue
                u, v = uv[side]['uv']
                du, dv = uv[side]['uv_size']
                if cube.get('mirror', bone.get('mirror', False)):
                    u, du = u + du, -du
                for index, a, b in zip(indices, (0,1,1,0), (0,0,1,1)):
                    result.extend(vertices[index] + [(u+a*du)/width, (v+b*dv)/height])
            if len(result) > 120000:
                raise ValueError('model exceeds 1000 cubes')
    if not result or not all(math.isfinite(x) and abs(x) <= 1024 for x in result):
        raise ValueError('invalid geometry')
    return [round(x, 6) for x in result]


def texture(image, target, cape):
    width, height = image.size
    count = getattr(image, 'n_frames', 1)
    if count > 32 or width*height*count > 4194304 or width > 4096 or height*count > 16384:
        raise ValueError(f'{target.name} exceeds 32 frames or texture limits')
    if cape:
        if width < 64 or width > 1024 or width % 64 or height % (width//2):
            raise ValueError(f'{target.name} requires 64x32 Minecraft layout or a multiple')
        if count > 1 and height != width//2:
            raise ValueError(f'{target.name} has multiple frames per animation layer')
        if height > width//2*32:
            raise ValueError(f'{target.name} exceeds 32 frames')
    if count == 1:
        image.convert('RGBA').save(target)
        return []
    strip = Image.new('RGBA', (width, height*count))
    durations = []
    for frame in range(count):
        image.seek(frame)
        strip.paste(image.convert('RGBA'), (0, frame*height))
        durations.append(max(10, min(60000, int(image.info.get('duration') or 100))))
    strip.save(target)
    return durations


def prepare(source, dest):
    entries = []
    for slot in SLOTS:
        folder = source / slot
        if not folder.is_dir():
            continue
        for path in sorted(folder.iterdir()):
            if path.suffix.lower() not in ('.png', '.webp', '.avif'):
                continue
            if not re.fullmatch('[a-zA-Z0-9_-]{1,80}', path.stem):
                raise ValueError(f'Unsupported filename {path.name}')
            key = slot + '/' + path.stem.lower()
            if any(row['id'] == key for row in entries):
                raise ValueError(f'Duplicate {key}')
            target = dest / key
            target.parent.mkdir(parents=True, exist_ok=True)
            with Image.open(path) as image:
                durations = texture(image, target.with_suffix('.png'), slot == 'capes')
                if slot != 'capes':
                    model = json.loads(path.with_suffix('.geo.json').read_text())
                    target.with_suffix('.json').write_text(json.dumps(mesh(model), separators=(',', ':')))
            name = re.sub('([a-z])([A-Z])', r'\1 \2', path.stem).replace('_',' ').replace('-',' ')
            entries.append({'id': key, 'name': name, 'durations': durations})
    if not entries:
        raise ValueError('No supported items. Choose the folder containing the category folders.')
    (dest / 'catalog.json').write_text(json.dumps(entries))
    return len(entries)


def install(source, dest):
    dest.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest) as tmp:
        stage = Path(tmp)
        count = prepare(source, stage)
        for file in stage.glob('*/*'):
            target = dest / file.relative_to(stage)
            if target.parent.is_symlink():
                raise ValueError(f'Unexpected symlink {target.parent}')
            target.parent.mkdir(exist_ok=True)
            file.replace(target)
        (stage / 'catalog.json').replace(dest / 'catalog.json')
        return count



if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('folder', type=Path)
    parser.add_argument('--dest', type=Path, default=Path.home()/'.cairn'/'cosmetics')
    args = parser.parse_args()
    print('Installed', install(args.folder, args.dest), 'items in', args.dest)
