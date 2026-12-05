import gzip
import hashlib
import struct
import sys

BLOCK = 1024


def make(old, new):
    index = {}
    for i in range(0, len(old) - BLOCK + 1, BLOCK):
        index.setdefault(old[i:i + BLOCK], i)
    out = [b"PDLD1", struct.pack(">q", len(new)), hashlib.sha256(new).digest()]

    def insert(a, b):
        while a < b:
            n = min(b - a, 1 << 24)
            out.append(struct.pack(">bi", 2, n))
            out.append(new[a:a + n])
            a += n

    i = 0
    start = 0
    while i <= len(new) - BLOCK:
        j = index.get(new[i:i + BLOCK])
        if j is None:
            i += 1
            continue
        while i > start and j > 0 and new[i - 1] == old[j - 1]:
            i -= 1
            j -= 1
        length = 0
        while True:
            a = new[i + length:i + length + 4096]
            b = old[j + length:j + length + 4096]
            if a and a == b:
                length += len(a)
                continue
            for x, y in zip(a, b):
                if x != y:
                    break
                length += 1
            break
        insert(start, i)
        out.append(struct.pack(">bqi", 1, j, length))
        i += length
        start = i
    insert(start, len(new))
    out.append(struct.pack(">b", 0))
    return gzip.compress(b"".join(out), 9)


if __name__ == "__main__":
    with open(sys.argv[1], "rb") as f:
        previous = f.read()
    with open(sys.argv[2], "rb") as f:
        current = f.read()
    patch = make(previous, current)
    if len(patch) < len(current) * 0.7:
        name = "%s/%s-%s.delta" % (sys.argv[3], hashlib.sha256(previous).hexdigest()[:16], sys.argv[4])
        with open(name, "wb") as f:
            f.write(patch)
        print(name, len(patch), len(current))
    else:
        print("correctif inutile", len(patch), len(current))
