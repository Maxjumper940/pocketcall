"""Minimal offline-mode Minecraft 26.3 (protocol 777) bot used to integration-test the PocketCall Paper plugin.
It speaks the PocketCall plugin-message protocol directly (no rendering)."""
import socket, struct, threading, zlib, time, uuid, io, queue, re

PROTO = 777
# packet ids from the vanilla 26.3 packets.json report
L_C_HELLO, L_C_COMPRESSION, L_C_FINISHED = 1, 3, 2
L_S_HELLO, L_S_ACK = 0, 3
C_C_PAYLOAD, C_C_FINISH, C_C_KEEPALIVE, C_C_PING, C_C_KNOWNPACKS = 1, 3, 4, 5, 15
C_S_PAYLOAD, C_S_FINISH, C_S_KEEPALIVE, C_S_PONG, C_S_KNOWNPACKS = 2, 3, 4, 5, 7
P_C_PAYLOAD, P_C_KEEPALIVE, P_C_PING, P_C_POSITION, P_C_STARTCFG, P_C_SYSCHAT = 24, 45, 62, 73, 120, 124
P_S_TELEPORT, P_S_COMMAND, P_S_PAYLOAD, P_S_KEEPALIVE, P_S_PONG, P_S_LOADED, P_S_CFGACK = 0, 7, 22, 28, 45, 44, 16

import os
if os.environ.get('MC_PROFILE') == '1.21.11':
    PROTO = 774
    C_C_KNOWNPACKS = 14
    P_C_KEEPALIVE, P_C_PING, P_C_POSITION, P_C_STARTCFG, P_C_SYSCHAT = 43, 59, 70, 116, 119
    P_S_COMMAND, P_S_PAYLOAD, P_S_KEEPALIVE, P_S_PONG, P_S_LOADED, P_S_CFGACK = 6, 21, 27, 44, 43, 15

def varint(n):
    n &= 0xFFFFFFFF; out = b''
    while True:
        b = n & 0x7F; n >>= 7
        if n: out += bytes([b | 0x80])
        else: return out + bytes([b])

def read_varint_stream(f):
    n = shift = 0
    while True:
        c = f.read(1)
        if not c: raise EOFError
        b = c[0]; n |= (b & 0x7F) << shift; shift += 7
        if not b & 0x80: return n

def read_varint(buf, i):
    n = shift = 0
    while True:
        b = buf[i]; i += 1; n |= (b & 0x7F) << shift; shift += 7
        if not b & 0x80: return n, i

def mcstr(s):
    b = s.encode(); return varint(len(b)) + b

class Bot:
    def __init__(self, name, port=25599, modded=True):
        self.name, self.port, self.modded = name, port, modded
        self.uuid = uuid.uuid3(uuid.NAMESPACE_OID, 'OfflinePlayer:' + name)
        self.threshold = -1
        self.state = 'login'
        self.payloads = queue.Queue()   # (channel, bytes)
        self.chat = []
        self.alive = True
        self.sock = socket.create_connection(('127.0.0.1', port))
        self.f = self.sock.makefile('rb')
        self.lock = threading.Lock()
        self.ready = threading.Event()

    def send(self, pid, data=b''):
        body = varint(pid) + data
        if self.threshold >= 0:
            if len(body) >= self.threshold:
                comp = zlib.compress(body); body = varint(len(body)) + comp
            else:
                body = varint(0) + body
        with self.lock:
            self.sock.sendall(varint(len(body)) + body)

    def recv(self):
        length = read_varint_stream(self.f)
        data = self.f.read(length)
        while len(data) < length:
            more = self.f.read(length - len(data))
            if not more: raise EOFError
            data += more
        if self.threshold >= 0:
            dlen, i = read_varint(data, 0)
            data = zlib.decompress(data[i:]) if dlen else data[i:]
        pid, i = read_varint(data, 0)
        return pid, data[i:]

    def connect(self):
        self.send(0, varint(PROTO) + mcstr('127.0.0.1') + struct.pack('>H', self.port) + varint(2))
        self.send(L_S_HELLO, mcstr(self.name) + self.uuid.bytes)
        threading.Thread(target=self.loop, daemon=True).start()
        if not self.ready.wait(20): raise RuntimeError(self.name + ' failed to join')
        if self.modded:
            self.send(P_S_PAYLOAD, mcstr('minecraft:register') + b'pocketcall:main')
        return self

    def loop(self):
        try:
            while self.alive:
                pid, d = self.recv()
                if self.state == 'login':
                    if pid == L_C_COMPRESSION: self.threshold = read_varint(d, 0)[0]
                    elif pid == L_C_FINISHED:
                        self.send(L_S_ACK); self.state = 'config'
                        self.send(0, mcstr('en_us') + bytes([4]) + varint(0) + b'\x01' + bytes([0x7f]) + varint(1) + b'\x00\x01' + varint(0))  # client_information (best effort)
                    elif pid == 0: raise RuntimeError('login disconnect: ' + repr(d[:200]))
                elif self.state == 'config':
                    if pid == C_C_KNOWNPACKS: self.send(C_S_KNOWNPACKS, d)
                    elif pid == C_C_KEEPALIVE: self.send(C_S_KEEPALIVE, d)
                    elif pid == C_C_PING: self.send(C_S_PONG, d)
                    elif pid == C_C_FINISH:
                        self.send(C_S_FINISH); self.state = 'play'
                    elif pid == 2: raise RuntimeError('config disconnect: ' + repr(d[:300]))
                else:
                    if pid == P_C_KEEPALIVE: self.send(P_S_KEEPALIVE, d)
                    elif pid == P_C_PING: self.send(P_S_PONG, d)
                    elif pid == P_C_POSITION:
                        pass  # teleport confirm not needed for plugin-message tests
                        if not self.ready.is_set():
                            self.send(P_S_LOADED); self.ready.set()
                    elif pid == P_C_PAYLOAD:
                        n, i = read_varint(d, 0); ch = d[i:i+n].decode(); self.payloads.put((ch, d[i+n:]))
                    elif pid == P_C_SYSCHAT:
                        txt = ''.join(re.findall(rb'[\x20-\x7e]{2,}', d)[i].decode() for i in range(len(re.findall(rb'[\x20-\x7e]{2,}', d))))
                        self.chat.append(txt)
                    elif pid == P_C_STARTCFG:
                        self.send(P_S_CFGACK); self.state = 'config'
        except Exception as e:
            if self.alive: print(self.name, 'loop ended:', e)
            self.alive = False

    def plugin(self, data):
        self.send(P_S_PAYLOAD, mcstr('pocketcall:main') + data)

    def command(self, cmd):
        self.send(P_S_COMMAND, mcstr(cmd))

    def next_pc(self, timeout=5, want=None):
        end = time.time() + timeout
        while time.time() < end:
            try: ch, d = self.payloads.get(timeout=max(0.01, end - time.time()))
            except queue.Empty: break
            if ch == 'pocketcall:main' and (want is None or d[0] == want): return d
        return None

    def drain(self):
        out = []
        while True:
            try:
                ch, d = self.payloads.get_nowait()
                if ch == 'pocketcall:main': out.append(d)
            except queue.Empty: return out

    def close(self):
        self.alive = False
        try: self.sock.shutdown(socket.SHUT_RDWR); self.sock.close()
        except Exception: pass
