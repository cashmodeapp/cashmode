# Cenários

Cada `.txt` é uma pessoa **fictícia** usando o app, com os valores que alguém calculou à mão. Todos viram teste (`ScenarioTest`).
Rodar um: `./cenario.sh cenarios/nome.txt`. Com a planilha: `./cenario.sh cenarios/nome.txt 2026 /pasta/saida`.

Uma instrução por linha; `#` começa comentário. Valores em português: `6,97` ou `1.234,56`. Nomes com espaço vão entre aspas.

## Cadastro
```
conta santander uso 1.500,00 2026-11-01 banco=Santander      # uso | caixinha | reserva | guardado | dinheiro
conta vale uso 400,00 2026-11-01 livre=nao                   # livre=sim/nao troca o padrão do tipo
cartao roxo fecha=3 vence=10 paga=santander limite=4.000,00 banco=Nubank
categoria lanche orcado=100,00
categoria salario tipo=entrada
previsto pagamento entra 2.000,00 2026-12-01 cada=mes conta=santander cat=salario # entra | sai | guarda; cada=semana/mes/ano
previsto internet sai 99,90 2026-11-10 cada=mes conta=santander                 # ou cartao=roxo
previsto venda entra 300,00 2026-12-15 conta=santander certo=nao
previsto guardar guarda 200,00 2026-12-02 cada=mes conta=santander para=reserva ate=2027-06-30
muda pagamento 2027-01-01 valor=2.300,00 data=2027-01-04     # só uma ocorrência; pula=sim para pular
encerra internet
nivela nao                                                   # desliga "guardar para o período seguinte" (o padrão é ligado)
organiza sim                                                 # modo que organiza (seção 10); nao | sim (passo de 10%) | 5 | 20. Nos cenários, começa desligado
meta reserva 1.200,00 2027-06-30                             # quanto quer ter em uma conta guardada, e até quando
corte fechamento                                             # entrada (padrão) | fechamento | 2027-01-15
```
## Dia a dia
A data no começo é "hoje"; `data=` lança em outro dia. A ordem das linhas é a ordem em que a pessoa mexe no app.
```
2026-11-03 gasta santander 6,97 cat=lanche nome="Padaria"
2026-11-03 gasta roxo 300,00 x=3 nome="Tênis"                # 3 parcelas; de=2 começa na segunda (valor = soma das que faltam)
2026-11-03 gasta roxo 800,00 x=10 de=3 fatura=2026-12 fora=sim   # parcelamento antigo, a partir da fatura que fecha em 12/2026
2026-11-04 recebe santander 50,00
2026-11-04 devolvem santander 20,00 cat=lanche               # no cartão é estorno
2026-11-05 move santander caixinha 100,00
2026-11-01 jatinha roxo 412,00 fatura=2026-11                # fatura que já existia no cadastro
2026-11-10 paga roxo 2026-11                                 # tudo o que falta; valor=... para parte; com=conta
2026-11-10 aconteceu internet                                # recebi/paguei o próximo pendente; valor=..., data=...
2026-11-15 confere santander 1.234,56                        # ajuste; cartão também, com fatura=AAAA-MM
2026-11-16 exclui "Padaria"                                  # o último com esse nome
```
O app pode perguntar antes de gravar. Sem `sim=`, a resposta é não. `sim=previsto`, `sim=fatura`, `sim=saldo`, `sim=nafatura`.
A fatura é identificada pelo mês em que **fecha**. Compra no dia do fechamento cai na seguinte.

## Conferência
```
2026-11-15 espera saldo santander 1.234,56
2026-11-15 espera fatura roxo 2026-12 300,00                 # quanto falta pagar
2026-11-15 espera estado roxo 2026-11 paga                   # aberta | fechada | atrasada | paga | futura
2026-11-15 espera livre 900,00
2026-11-15 espera dia 45,00          # e também: resta, amanha, sobra, guardado, dias, depois, falta, limite <cartao>,
2026-11-15 espera gastou 2026-11 512,30     # entrou, guardou, categoria <nome> <mês>
2026-11-15 espera folga 900,00       # modo que organiza: folga, permitido, comprometido, etapa (1 a 4)
2026-11-15 mostra                    # imprime tudo, para investigar
```

## Cenários calculados por programa
`6`, `7` e `8` são gerados por `python3 cenarios/calculo/plano.py`: ele segue a regra escrita em `docs/EXPERIENCIA.md` (seção 10), sem usar o código do app. Mudou a regra? Mude o texto, o programa e o motor, nessa ordem.
