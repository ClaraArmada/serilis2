import sys


class Patch:
    """Exact-text replacements on one file; every 'old' must occur exactly `count` times. Keeps the line endings."""

    def __init__(self, path):
        self.path = path
        raw = open(path, 'rb').read()
        self.crlf = b'\r\n' in raw
        self.s = raw.decode('utf-8').replace('\r\n', '\n')

    def rep(self, old, new, count=1):
        n = self.s.count(old)
        if n != count:
            sys.exit('%s: found %d (want %d): %s' % (self.path, n, count, old[:100]))
        self.s = self.s.replace(old, new)

    def save(self):
        out = self.s.replace('\n', '\r\n') if self.crlf else self.s
        open(self.path, 'wb').write(out.encode('utf-8'))
        print('patched', self.path)
