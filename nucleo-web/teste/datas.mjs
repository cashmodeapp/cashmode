// Compara o calendário do motor com o do JavaScript, dia a dia, de 1999 a 2101.
const { provarData } = await import(process.argv[2])
const iso = d => d.toISOString().slice(0, 10)
let n = 0, erros = 0
for (let t = Date.UTC(1999, 0, 1); t < Date.UTC(2101, 0, 1); t += 864e5) {
  const d = new Date(t), meses = (n % 49) - 24
  const alvo = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + meses, 1))
  const ultimo = new Date(Date.UTC(alvo.getUTCFullYear(), alvo.getUTCMonth() + 1, 0)).getUTCDate()
  alvo.setUTCDate(Math.min(d.getUTCDate(), ultimo))
  const certo = [iso(new Date(t + 864e5)), iso(alvo), String(t / 864e5), String(d.getUTCDay() || 7), iso(d)]
  const deu = provarData(iso(d), meses)
  if (certo.some((v, i) => v !== deu[i])) { if (erros++ < 5) console.log(iso(d), meses, certo, deu) }
  n++
}
console.log(`${n} dias, ${erros} diferenças`)
process.exit(erros ? 1 : 0)
