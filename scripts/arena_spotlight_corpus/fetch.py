import json, sys, urllib.request
out = sys.argv[1]
def rpc(m, p):
    req = urllib.request.Request('https://api.hive.blog', data=json.dumps({'jsonrpc':'2.0','id':1,'method':m,'params':p}).encode(), headers={'Content-Type':'application/json'})
    return json.load(urllib.request.urlopen(req, timeout=60))['result']
texts = []
for acct in ('ecency.waves', 'peak.snaps'):
    posts = rpc('bridge.get_account_posts', {'sort':'posts','account':acct,'limit':12})
    for p in posts:
        try:
            for r in rpc('condenser_api.get_content_replies', [acct, p['permlink']]):
                texts.append(r['body'])
        except Exception as e:
            print('skip', p['permlink'], e)
    print(acct, len(texts))
json.dump(texts, open(out, 'w', encoding='utf-8'), ensure_ascii=False)
