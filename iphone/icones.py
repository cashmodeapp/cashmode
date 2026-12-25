"""Desenha iphone/site/icones/*.png (o C com o ponto, o mesmo desenho do ícone do Android), sem bibliotecas. Uso: python3 iphone/icones.py"""
import os, struct, zlib
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'site/icones')
PRETO, BRANCO, AMARELO = (13, 13, 13), (255, 255, 255), (255, 196, 0)
def cor(x, y):
    """A cor do ponto (x, y) no quadro de 512 do SVG: anel aberto a 45 graus, com o ponto na abertura."""
    if (x - 373) ** 2 + (y - 256) ** 2 <= 50 ** 2: return AMARELO
    dx, dy = x - 244, y - 256
    return BRANCO if 83.5 ** 2 <= dx * dx + dy * dy <= 165.8 ** 2 and dx <= abs(dy) else PRETO
for n in (180, 192, 512):
    S = 4; e = 512 / n; linhas = []
    for y in range(n):
        l = bytearray([0])
        for x in range(n):
            p = [cor((x + (i + .5) / S) * e, (y + (j + .5) / S) * e) for i in range(S) for j in range(S)]
            l += bytes(round(sum(q[k] for q in p) / len(p)) for k in range(3))
        linhas.append(bytes(l))
    b = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    open(f'{A}/{n}.png', 'wb').write(b'\x89PNG\r\n\x1a\n' + b(b'IHDR', struct.pack('>IIBBBBB', n, n, 8, 2, 0, 0, 0)) + b(b'IDAT', zlib.compress(b''.join(linhas), 9)) + b(b'IEND', b''))
