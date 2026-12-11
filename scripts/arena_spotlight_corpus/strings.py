import json, re, sys, glob, os
import xml.etree.ElementTree as ET
res = sys.argv[1]; out = sys.argv[2]
d = {}
for f in sorted(glob.glob(os.path.join(res, 'values*', 'strings.xml'))):
    loc = os.path.basename(os.path.dirname(f))
    m = {}
    for e in ET.parse(f).getroot().iter('string'):
        t = ''.join(e.itertext())
        t = t.replace("\\'", "'").replace('\\"', '"').replace('\\n', '\n').replace('\\@', '@').replace('\\?', '?')
        m[e.get('name')] = t
    d[loc] = m
json.dump(d, open(out, 'w', encoding='utf-8'), ensure_ascii=False)
print({k: len(v) for k, v in d.items()})
