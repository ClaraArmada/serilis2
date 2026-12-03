"""Checks that every model/texture reference in the mod's assets resolves (generated, hand-made, or vanilla)."""
import json, os, sys, zipfile, re

gen, hand, jar = sys.argv[1], sys.argv[2], sys.argv[3]
vanilla = set(zipfile.ZipFile(jar).namelist())


def exists(rel):
    return os.path.exists(os.path.join(gen, rel)) or os.path.exists(os.path.join(hand, rel)) or rel in vanilla


def load(rel):
    for root in (gen, hand):
        p = os.path.join(root, rel)
        if os.path.exists(p):
            return json.load(open(p, encoding='utf-8'))
    if rel in vanilla:
        return json.loads(zipfile.ZipFile(jar).read(rel))
    return None


def split(ref):
    ns, path = ref.split(':', 1) if ':' in ref else ('minecraft', ref)
    return ns, path


problems = []
checked_models = set()


def check_model(ref, where):
    ns, path = split(ref)
    if path.startswith('builtin/'):
        return
    rel = f'assets/{ns}/models/{path}.json'
    if rel in checked_models:
        return
    checked_models.add(rel)
    m = load(rel)
    if m is None:
        problems.append(f'{where}: missing model {ref}')
        return
    if 'parent' in m:
        check_model(m['parent'], rel)
    for key, tex in m.get('textures', {}).items():
        if tex.startswith('#'):
            continue
        tns, tpath = split(tex)
        if not exists(f'assets/{tns}/textures/{tpath}.png'):
            problems.append(f'{rel}: missing texture {tex}')


def walk(root, sub):
    base = os.path.join(root, sub)
    for d, _, files in os.walk(base):
        for f in files:
            if f.endswith('.json'):
                yield os.path.relpath(os.path.join(d, f), root).replace('\\', '/')


blockstates = set(walk(gen, 'assets/serilis/blockstates')) | set(walk(hand, 'assets/serilis/blockstates'))
for rel in sorted(blockstates):
    bs = load(rel)
    for variants in bs.get('variants', {}).values():
        for v in variants if isinstance(variants, list) else [variants]:
            check_model(v['model'], rel)
    for part in bs.get('multipart', []):
        applies = part['apply']
        for v in applies if isinstance(applies, list) else [applies]:
            check_model(v['model'], rel)

items = set(walk(gen, 'assets/serilis/items')) | set(walk(hand, 'assets/serilis/items'))
for rel in sorted(items):
    it = load(rel)
    model = it.get('model', {})
    if model.get('type') == 'minecraft:model':
        check_model(model['model'], rel)

# every block with a blockstate has an item, a loot table and a name
lang = load('assets/serilis/lang/en_us.json') or {}
for rel in sorted(blockstates):
    block = rel[len('assets/serilis/blockstates/'):-5]
    # liquid blocks (molten rock) have neither an item (their bucket is the item) nor drops, like vanilla water/lava
    liquid = block == 'molten_rock'
    if not liquid and f'assets/serilis/items/{block}.json' not in items:
        problems.append(f'{block}: no item definition')
    if not liquid and not exists(f'data/serilis/loot_table/blocks/{block}.json'):
        problems.append(f'{block}: no loot table')
    if f'block.serilis.{block.replace("/", ".")}' not in lang:
        problems.append(f'{block}: no translation')

print(f'{len(blockstates)} blockstates, {len(items)} item definitions, {len(checked_models)} models checked: {len(problems)} problems')
for p in problems[:40]:
    print('  ' + p)
