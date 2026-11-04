"""Semantic diff of two built resource trees. Usage: python resdiff.py <before> <after>"""
import json, os, sys

a, b = sys.argv[1], sys.argv[2]


def files(root):
    out = {}
    for d, _, fs in os.walk(root):
        for f in fs:
            p = os.path.join(d, f)
            out[os.path.relpath(p, root).replace(os.sep, '/')] = p
    return out


def load(p):
    if p.endswith('.json'):
        return json.loads(open(p, encoding='utf-8').read())
    return open(p, 'rb').read()


A, B = files(a), files(b)
print('only before:', sorted(set(A) - set(B)))
print('only after:', sorted(set(B) - set(A)))
for k in sorted(set(A) & set(B)):
    x, y = load(A[k]), load(B[k])
    if x != y:
        print('DIFF', k)
        if k.endswith('.json'):
            print('   before', json.dumps(x)[:300])
            print('   after ', json.dumps(y)[:300])
