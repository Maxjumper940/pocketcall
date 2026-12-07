import sys, time, struct, os, random
sys.path.insert(0, os.path.dirname(__file__))
from mcbot import Bot
C_HELLO, C_CALL, C_ACCEPT, C_DECLINE, C_HANGUP, C_FRAME, C_CONTACTS, C_MEDIA = range(1, 9)
S_WELCOME, S_CONTACTS, S_INCOMING, S_RINGING, S_STARTED, S_ENDED, S_FRAME, S_PEER_MEDIA = range(1, 9)
def utf(s): b = s.encode(); return struct.pack('>H', len(b)) + b
def frame(fid, idx, cnt, data): return bytes([C_FRAME]) + struct.pack('>ihhi', fid, idx, cnt, len(data)) + data
results = []
def check(name, cond, info=''):
    results.append((name, bool(cond))); print(('PASS ' if cond else 'FAIL ') + name, info)
def ended_reason(d): return d[3:3 + struct.unpack('>H', d[1:3])[0]].decode() if d else None

a = Bot('Alice').connect(); b = Bot('Bob').connect(); c = Bot('Carol', modded=False).connect()
time.sleep(1.0)
for bot in (a, b):
    bot.plugin(bytes([C_HELLO]) + struct.pack('>i', 1) + utf('test'))
wa = a.next_pc(5, S_WELCOME); wb = b.next_pc(5, S_WELCOME)
check('welcome received by modded clients', wa and wb)
if wa:
    _, ver, fps, q, w, h, src = struct.unpack('>biiiiii', wa[:25]); check('welcome settings', (fps, q, w, h) == (12, 60, 320, 240), (ver, fps, q, w, h, src))
a.plugin(bytes([C_CONTACTS])); ct = a.next_pc(5, S_CONTACTS)
check('contacts list', ct and b'Bob' in ct and b'Carol' in ct, ct and len(ct))
# call a player without the mod
a.command('call Carol'); nt = a.next_pc(5, 12); time.sleep(1)
check('no-mod target notice goes to the phone (S_NOTICE), not chat', nt and b'no-mod-target' in nt and not any('PocketCall' in m for m in a.chat), (nt, a.chat[-1:]))
check('install hint to non-modded target', any('tried to call you' in m for m in c.chat), c.chat[-1:])
# call flow
a.plugin(bytes([C_CALL]) + utf('Bob'))
check('caller gets RINGING', a.next_pc(5, S_RINGING))
check('callee gets INCOMING', b.next_pc(5, S_INCOMING))
b.plugin(bytes([C_ACCEPT]))
sa = a.next_pc(5, S_STARTED); sb = b.next_pc(5, S_STARTED)
check('both get STARTED', sa and sb)
b.drain(); c.drain()
jpeg = open(sys.argv[1], 'rb').read() if len(sys.argv) > 1 else os.urandom(45000)
chunks = [jpeg[i:i + 30000] for i in range(0, len(jpeg), 30000)]
for i, ch in enumerate(chunks): a.plugin(frame(7, i, len(chunks), ch))
got = []
end = time.time() + 5
while len(got) < len(chunks) and time.time() < end:
    d = b.next_pc(1, S_FRAME)
    if d: got.append(d)
re = b''.join(g[13:] for g in sorted(got, key=lambda g: struct.unpack('>h', g[5:7])[0]))
check('frame relayed intact to peer (%d bytes, %d chunks)' % (len(jpeg), len(chunks)), re == jpeg)
check('max serverbound payload under vanilla 32767', max(len(frame(7, 0, 1, ch)) for ch in chunks) + len('pocketcall:main') + 1 < 32767)
time.sleep(0.5)
check('third party received no frames', not any(d[0] == S_FRAME for d in c.drain()))
a.plugin(bytes([C_MEDIA, 1, 0, 1])); check('peer media state relayed', b.next_pc(3, S_PEER_MEDIA))
# flood / rate limit
time.sleep(1.1); b.drain()
small = os.urandom(1000)
t0 = time.time()
for i in range(300): a.plugin(frame(100 + i, 0, 1, small))
time.sleep(0.5)
n = sum(1 for d in b.drain() if d[0] == S_FRAME)
check('rate limit caps flood (got %d of 300 in <1s)' % n, n <= 96 + 12, time.time() - t0)
# hangup via command
b.command('hangup')
ea = a.next_pc(5, S_ENDED); eb = b.next_pc(5, S_ENDED)
check('hangup ends call for both', ended_reason(ea) == 'hangup' and ended_reason(eb) == 'hangup', (ended_reason(ea), ended_reason(eb)))
# frames after hangup dropped
a.plugin(frame(999, 0, 1, small)); time.sleep(0.5)
check('no relay after hangup', not any(d[0] == S_FRAME for d in b.drain()))
# busy
a.plugin(bytes([C_CALL]) + utf('Bob')); b.next_pc(3, S_INCOMING)
c.command('call Bob'); time.sleep(0.7)
check('non-modded caller told to install mod', any('need the PocketCall mod' in m for m in c.chat), c.chat[-1:])
# decline
b.command('decline')
check('decline -> caller ENDED declined', ended_reason(a.next_pc(5, S_ENDED)) == 'declined')
# quit mid-call
a.plugin(bytes([C_CALL]) + utf('Bob')); b.next_pc(3, S_INCOMING); b.plugin(bytes([C_ACCEPT])); a.next_pc(3, S_STARTED)
b.close(); 
check('peer quit -> ENDED left', ended_reason(a.next_pc(8, S_ENDED)) == 'left')
# ring timeout (30s)
b2 = Bot('Bob').connect(); time.sleep(0.5); b2.plugin(bytes([C_HELLO]) + struct.pack('>i', 1) + utf('t')); b2.next_pc(3, S_WELCOME)
a.drain(); a.plugin(bytes([C_CALL]) + utf('Bob')); a.next_pc(3, S_RINGING)
r = a.next_pc(35, S_ENDED)
check('ring timeout -> ENDED missed after ~30s', ended_reason(r) == 'missed')
time.sleep(0.7); b2.drain()
check('no call chat lines for modded players (phone UI only)', not any('Missed call' in m or 'calling you' in m for m in b2.chat))
# text messages (Messages app)
C_MSG, S_MSG, S_MSG_FAIL = 9, 9, 10
a.drain(); b2.drain()
a.plugin(bytes([C_MSG]) + utf('Bob') + utf('hey \u00a7cthere'))
m = b2.next_pc(3, S_MSG)
txt = None
if m:
    o = 17; nl = struct.unpack('>H', m[o:o+2])[0]; o += 2 + nl; tl = struct.unpack('>H', m[o:o+2])[0]; txt = m[o+2:o+2+tl].decode()
check('text relayed to target (formatting stripped)', txt == 'hey cthere' or txt == 'hey there', txt)
check('sender gets no echo', not any(d[0] == S_MSG for d in a.drain()))
a.plugin(bytes([C_MSG]) + utf('Bob') + utf('spam'))
check('rate limit -> MSG_FAIL slow-down', a.next_pc(3, S_MSG_FAIL) is not None)
time.sleep(0.5); a.plugin(bytes([C_MSG]) + utf('Nobody') + utf('hi'))
check('offline target -> MSG_FAIL', a.next_pc(3, S_MSG_FAIL) is not None)
# voice: bots that announce Simple Voice Chat (secret request) get joined to the call's private group
import mcbot
def svc(bot):
    bot.send(mcbot.P_S_PAYLOAD, mcbot.mcstr('minecraft:register') + b'voicechat:secret\x00voicechat:request_secret')
    bot.send(mcbot.P_S_PAYLOAD, mcbot.mcstr('voicechat:request_secret') + struct.pack('>i', 20))
v1 = Bot('Vee').connect(); v2 = Bot('Wes').connect(); time.sleep(0.5)
for v in (v1, v2):
    v.plugin(bytes([C_HELLO]) + struct.pack('>i', 1) + utf('t')); v.next_pc(3, S_WELCOME); svc(v)
time.sleep(1.5)
v1.plugin(bytes([C_CALL]) + utf('Wes')); v2.next_pc(3, S_INCOMING); v2.plugin(bytes([C_ACCEPT]))
st = v1.next_pc(3, S_STARTED)
voice = None
if st: o = 17; nl = struct.unpack('>H', st[o:o+2])[0]; voice = st[o + 2 + nl]
check('voice group created and both players joined (S_STARTED voice=true)', voice == 1, voice)
v1.plugin(bytes([C_HANGUP])); time.sleep(0.3)
for v in (v1, v2): v.close()
for bot in (a, b2, c): bot.close()
print('\n%d/%d passed' % (sum(r for _, r in results), len(results)))
