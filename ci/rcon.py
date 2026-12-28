import socket, struct, sys, time
def pkt(s, i, t, body):
    d = struct.pack('<ii', i, t) + body.encode() + b'\0\0'
    s.sendall(struct.pack('<i', len(d)) + d)
    n = struct.unpack('<i', s.recv(4))[0]
    r = b''
    while len(r) < n: r += s.recv(n - len(r))
    return r[8:-2].decode(errors='replace')
s = socket.create_connection(('localhost', 25575), 10)
pkt(s, 1, 3, 'test')
for c in sys.argv[1:]:
    print('>', c, '=>', pkt(s, 2, 2, c))
    time.sleep(0.2)
