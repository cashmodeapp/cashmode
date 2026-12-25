#!/usr/bin/env python3
"""Calcula por fora do app os cenários 6, 7 e 8, a partir da regra escrita em docs/EXPERIENCIA.md, seção 10.

Simula uma pessoa inventada que gasta todo dia exatamente o que a regra libera e escreve a vida dela em
cenarios/*.txt, com os valores esperados. Não lê nem roda o código do app: se os dois divergem, o teste falha.

Uso: python3 cenarios/calculo/plano.py            (refaz os três arquivos e mostra a tabela mês a mês)
     python3 cenarios/calculo/plano.py exemplos   (contas da seção 10)
Dinheiro sempre em centavos.
"""
import calendar
import datetime as dt
import pathlib
import sys

DIA = dt.timedelta(days=1)


def data(t):
    return dt.date.fromisoformat(t)


def soma_mes(d, n, dia=None):
    m = d.month - 1 + n
    ano, mes = d.year + m // 12, m % 12 + 1
    return dt.date(ano, mes, min(dia or d.day, calendar.monthrange(ano, mes)[1]))


def br(c):
    s = f"{abs(c) // 100:,}".replace(",", ".") + f",{abs(c) % 100:02d}"
    return ("-" if c < 0 else "") + s


class Previsto:
    """Todo mês, no mesmo dia. tipo: entra | sai | guarda. cartao=True cai na fatura."""

    def __init__(self, nome, tipo, valor, inicio, ate=None, cartao=False, para=None):
        self.nome, self.tipo, self.valor, self.inicio = nome, tipo, valor, data(inicio)
        self.ate = data(ate) if ate else None
        self.cartao, self.para, self.feitos = cartao, para, set()

    def datas(self, ate):
        n, r = 0, []
        while (d := soma_mes(self.inicio, n)) <= ate:
            if self.ate and d > self.ate:
                break
            if d not in self.feitos:
                r.append(d)
            n += 1
        return r

    def vale_no_mes(self, s, s2):
        return self.inicio < s2 and (self.ate is None or self.ate >= s)


class Vida:
    def __init__(self, comeco, saldo, salario, previstos, fecha=None, vence=None, passo=10):
        self.comeco, self.hoje, self.saldo = data(comeco), data(comeco), saldo
        self.salario, self.previstos = salario, previstos
        self.fecha, self.vence, self.passo = fecha, vence, passo
        self.itens = []      # (fatura, valor, data da compra, numero da parcela, fixo?)
        self.pagas = set()
        self.do_dia = set()  # compras do dia a dia no cartão
        self.gastos = []     # (data, peso) do dia a dia

    # -- cartão: a fatura é identificada pela data em que fecha
    def fatura_de(self, d):
        f = d.replace(day=min(self.fecha, calendar.monthrange(d.year, d.month)[1]))
        return f if d < f else soma_mes(f, 1, self.fecha)

    def vencimento(self, f):
        return soma_mes(f, 0 if self.vence > self.fecha else 1, self.vence)

    def compra(self, valor, parcelas=1, de=1, fixo=False, quando=None, primeira=None):
        d = quando or self.hoje
        f = primeira or self.fatura_de(d)
        n = parcelas - de + 1
        cada = valor // n
        for i in range(n):
            self.itens.append((soma_mes(f, i, self.fecha), valor - cada * (n - 1) if i == 0 else cada, d, de + i, fixo))

    def deve(self, f):
        return 0 if f in self.pagas else sum(i[1] for i in self.itens if i[0] == f)

    # -- a regra
    def regra(self):
        h = self.hoje
        s = next(d for d in [soma_mes(self.salario.inicio, n) for n in range(60)] if d > h)
        s2 = soma_mes(s, 1, self.salario.inicio.day)
        antes = soma_mes(s, -1, self.salario.inicio.day)
        c = max(antes, self.comeco)
        dias, dias2 = (s - h).days, (s2 - s).days

        def mov(a, b):
            """Entradas e saídas previstas com data em [a, b): entra, sai, guarda."""
            t = {"entra": 0, "sai": 0, "guarda": 0}
            for p in self.previstos:
                for d in p.datas(b - DIA + dt.timedelta(days=62)):
                    quando = self.vencimento(self.fatura_de(d)) if p.cartao else d
                    if max(quando, h) >= a and quando < b:
                        t[p.tipo] += p.valor
            return t

        faturas = sorted({i[0] for i in self.itens})
        devido = lambda a, b, fixo: sum(i[1] for f in faturas if f not in self.pagas and a <= self.vencimento(f) < b for i in self.itens if i[0] == f and i[4] in fixo)
        m1, m2 = mov(h, s), mov(s, s2)
        caixa = self.saldo + m1["entra"] - m1["sai"] - m1["guarda"] - devido(dt.date.min, s, (True, False))
        cartao = devido(s, s2, (False,)) + sum(v for f, v, d, n, fixo in self.itens if not fixo and d >= c and n == 1 and self.vencimento(f) >= s2)
        proximo = m2["entra"] - m2["sai"] - m2["guarda"] - devido(s, s2, (True,))
        # mês típico
        tip = {"entra": 0, "sai": 0, "guarda": 0}
        for p in self.previstos:
            if p.vale_no_mes(s, s2):
                tip[p.tipo] += p.valor
        parcelas = sum(v for f, v, d, n, fixo in self.itens if not fixo and n > 1 and d < c and s <= self.vencimento(f) < s2)
        tipico = tip["entra"] - tip["sai"] - tip["guarda"] - parcelas
        # o mês
        gasto = sum(p for d, p in self.gastos if d >= c)
        gasto_hoje = sum(p for d, p in self.gastos if d == h)
        folga = caixa - cartao
        manha = folga + gasto_hoje
        comeco = folga + gasto
        inteiro = (s - antes).days
        piso = max(0, tipico) * (s - c).days * (100 - self.passo) // (inteiro * 100)
        # compras que já existiam quando o mês começou: sem elas, não há dependência para reduzir
        antigas = sum(v for f, v, d, n, fixo in self.itens if not fixo and not (d >= c and (d, f, v) in self.do_dia) and c <= self.vencimento(f) < s2)
        permitido = min(max(0, piso - comeco), 2 * antigas)
        if permitido > 0:
            dia = min((manha + permitido) // dias, tipico // inteiro, (manha + proximo) // dias)
        else:
            dia = min(manha // dias, (manha + proximo) // (dias + dias2))
        return dict(caixa=caixa, cartao=cartao, folga=folga, permitido=permitido, dia=max(0, dia) if caixa >= 0 else 0, tipico=tipico, dias=dias,
                    proximo=proximo, comprometido=max(0, cartao - max(0, caixa)), entra=m2["entra"], fixo=m2["entra"] - proximo - m2["guarda"], s=s)


def viver(nome, titulo, v, fim, cabeca, eventos=None, meio="roxo", reserva=0, conferir=7):
    """Um dia de cada vez: recebe, paga o que vence e gasta o que a regra libera. Devolve o texto do cenário e a tabela."""
    eventos, linhas, tabela = eventos or {}, [], []
    pior, guardado, n = v.saldo, reserva, 0
    while v.hoje <= data(fim):
        h = v.hoje
        for tipo, *arg in eventos.get(h.isoformat(), []):
            if tipo == "previsto":
                v.previstos.append(arg[0])
                linhas.append(arg[1])
            elif tipo == "recebe":
                v.saldo += arg[0]
                linhas.append(f'{h} recebe conta {br(arg[0])} nome="{arg[1]}"')
        ordem = sorted(v.previstos, key=lambda p: {"entra": 0, "guarda": 1, "sai": 2}[p.tipo])
        for p in ordem:
            for d in [d for d in p.datas(h)]:
                p.feitos.add(d)
                linhas.append(f"{h} aconteceu {p.nome}")
                if p.cartao:
                    v.compra(p.valor, fixo=True)
                elif p.tipo == "entra":
                    v.saldo += p.valor
                else:
                    v.saldo -= p.valor
                    guardado += p.valor if p.tipo == "guarda" else 0
        for f in sorted({i[0] for i in v.itens}):
            if v.fecha and v.vencimento(f) == h and v.deve(f) > 0:
                v.saldo -= v.deve(f)
                v.pagas.add(f)
                linhas.append(f"{h} paga roxo {f:%Y-%m}")
        pior = min(pior, v.saldo)
        r = v.regra()
        vespera = r["dias"] == 1
        olhar = n % conferir == 0 or vespera or h.isoformat() in eventos
        if olhar:
            linhas += [f"{h} espera dia {br(r['dia'])}", f"{h} espera folga {br(r['folga'])}", f"{h} espera permitido {br(r['permitido'])}"]
        if r["dia"] > 0:
            if meio == "roxo":
                v.compra(r["dia"])
                v.do_dia.add((h, v.fatura_de(h), r["dia"]))
                peso = r["dia"]
            else:
                v.saldo -= r["dia"]
                peso = r["dia"]
            v.gastos.append((h, peso))
            linhas.append(f'{h} gasta {meio} {br(r["dia"])} nome="Gastos do dia"')
        pior = min(pior, v.saldo)
        r = v.regra()
        if olhar:
            linhas += [f"{h} espera resta 0,00", f"{h} espera saldo conta {br(v.saldo)}", f"{h} espera comprometido {br(r['comprometido'])}"]
        if vespera:
            tabela.append((r["s"], r["comprometido"], 100 * r["comprometido"] // r["entra"], r["fixo"], r["dia"], r["folga"], guardado))
            if guardado:
                linhas.append(f"{h} espera guardado {br(guardado)}")
        v.hoje += DIA
        n += 1
    texto = f"# {titulo}\n# Pessoa inventada. Gerado por cenarios/calculo/plano.py a partir da regra escrita; não editar à mão.\n" + cabeca + "\n" + "\n".join(linhas) + "\n"
    return nome, texto, tabela, pior


def pessoas():
    sal = Previsto("salario", "entra", 260000, "2026-12-05")
    v = Vida("2026-11-20", -38000, sal, [sal, Previsto("aluguel", "sai", 90000, "2026-12-10"), Previsto("acordo", "sai", 23000, "2026-12-12", "2027-04-12"),
             Previsto("luz", "sai", 14000, "2026-12-15"), Previsto("internet", "sai", 10000, "2026-12-18")], 28, 8, passo=20)
    v.compra(62000, primeira=data("2026-11-28"), quando=data("2026-11-20"))
    yield viver("6-sai-do-buraco", "Rui: conta no negativo, dívida antiga em acordo e fatura. Passo firme (20%).", v, "2027-05-20", """
organiza 20
conta conta uso -380,00 2026-11-20
conta reserva reserva 0,00 2026-11-20
cartao roxo fecha=28 vence=8 paga=conta
previsto salario entra 2.600,00 2026-12-05 cada=mes conta=conta
previsto aluguel sai 900,00 2026-12-10 cada=mes conta=conta
previsto acordo sai 230,00 2026-12-12 cada=mes conta=conta ate=2027-04-12
previsto luz sai 140,00 2026-12-15 cada=mes conta=conta
previsto internet sai 100,00 2026-12-18 cada=mes conta=conta
2026-11-20 jatinha roxo 620,00
""", {"2026-11-22": [("recebe", 60000, "Conserto que fez")],
      "2027-04-06": [("previsto", Previsto("guardar", "guarda", 10000, "2027-05-05"), "previsto guardar guarda 100,00 2027-05-05 cada=mes conta=conta para=reserva")]})

    sal = Previsto("salario", "entra", 320000, "2026-12-05")
    v = Vida("2026-12-05", 15000, sal, [sal, Previsto("aluguel", "sai", 110000, "2026-12-10"), Previsto("internet", "sai", 10000, "2026-12-20"),
             Previsto("streaming", "sai", 4000, "2026-12-15", cartao=True)], 3, 10)
    v.compra(150000, primeira=data("2026-12-03"), quando=data("2026-12-01"))
    v.compra(72000, 10, 5, primeira=data("2027-01-03"), quando=data("2026-12-04"))
    yield viver("7-vive-no-credito", "Bia: passa tudo no cartão e o salário chega com dono. Passo normal (10%).", v, "2027-05-10", """
organiza sim
conta conta uso 150,00 2026-12-05
cartao roxo fecha=3 vence=10 paga=conta
previsto salario entra 3.200,00 2026-12-05 cada=mes conta=conta
previsto aluguel sai 1.100,00 2026-12-10 cada=mes conta=conta
previsto internet sai 100,00 2026-12-20 cada=mes conta=conta
previsto streaming sai 40,00 2026-12-15 cada=mes cartao=roxo
2026-12-05 jatinha roxo 1.500,00 fatura=2026-12
2026-12-05 gasta roxo 720,00 x=10 de=5 fatura=2027-01 data=2026-12-04 fora=sim nome="Celular"
""")

    sal = Previsto("salario", "entra", 280000, "2027-01-01")
    v = Vida("2026-12-14", 90000, sal, [sal, Previsto("pensao", "entra", 60000, "2026-12-15"), Previsto("aluguel", "sai", 95000, "2027-01-05"),
             Previsto("escola", "sai", 48000, "2027-01-10"), Previsto("luz", "sai", 16000, "2026-12-20")])
    yield viver("8-comeca-a-juntar", "Caio: duas entradas, paga no débito e separa primeiro o que quer guardar.", v, "2027-05-05", """
organiza sim
conta conta uso 900,00 2026-12-14
conta reserva reserva 0,00 2026-12-14
previsto salario entra 2.800,00 2027-01-01 cada=mes conta=conta
previsto pensao entra 600,00 2026-12-15 cada=mes conta=conta
previsto aluguel sai 950,00 2027-01-05 cada=mes conta=conta
previsto escola sai 480,00 2027-01-10 cada=mes conta=conta
previsto luz sai 160,00 2026-12-20 cada=mes conta=conta
""", {"2026-12-28": [("previsto", Previsto("guardar", "guarda", 15000, "2027-01-01"), "previsto guardar guarda 150,00 2027-01-01 cada=mes conta=conta para=reserva")],
      "2027-02-20": [("previsto", Previsto("viagem", "guarda", 10000, "2027-03-01"), "previsto viagem guarda 100,00 2027-03-01 cada=mes conta=conta para=reserva")]}, meio="conta")


def exemplos():
    def pessoa(saldo, fatura, hoje="2026-12-18"):
        sal = Previsto("salario", "entra", 300000, "2027-01-05")
        v = Vida(hoje, saldo, sal, [sal, Previsto("aluguel", "sai", 90000, "2027-01-10"), Previsto("internet", "sai", 9000, "2026-12-20")], 3, 10)
        v.compra(fatura, primeira=data("2027-01-03"), quando=data(hoje))
        return v
    for nome, v in (("1. com folga", pessoa(180000, 63000)), ("2. depende", pessoa(99000, 120000)), ("3. falta", pessoa(6000, 0))):
        r = v.regra()
        print(nome, {k: (br(x) if isinstance(x, int) and k != "dias" else str(x)) for k, x in r.items()})
    sal = Previsto("salario", "entra", 300000, "2027-01-05")
    v = Vida("2027-01-05", 63000, sal, [sal, Previsto("aluguel", "sai", 90000, "2027-01-10"), Previsto("internet", "sai", 9000, "2027-01-20"),
             Previsto("guardar", "guarda", 20000, "2027-01-05")], 3, 10)
    v.compra(63000, primeira=data("2027-01-03"), quando=data("2026-12-18"))
    # o salário de hoje ainda vai cair
    r = v.regra()
    print("4. guarda primeiro", {k: (br(x) if isinstance(x, int) and k != "dias" else str(x)) for k, x in r.items()})


if __name__ == "__main__":
    if "exemplos" in sys.argv:
        exemplos()
    else:
        pasta = pathlib.Path(__file__).resolve().parent.parent
        for nome, texto, tabela, pior in pessoas():
            (pasta / f"{nome}.txt").write_text(texto, encoding="utf-8")
            print(f"\n{nome}: menor saldo da conta {br(pior)}")
            print("salário de    comprometido com compras   %   contas fixas   valor do dia   folga na véspera   guardado")
            for s, c, pc, fx, d, fg, g in tabela:
                print(f"{s}   {br(c):>12}   {pc:>3}%   {br(fx):>10}   {br(d):>8}   {br(fg):>10}   {br(g):>8}")
