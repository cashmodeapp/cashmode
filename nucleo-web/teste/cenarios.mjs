// O motor compilado para o navegador tem de dar os mesmos valores que as personas calcularam à mão.
import { readdirSync, readFileSync } from 'node:fs'
const { rodarCenario } = await import(process.argv[2])
const pasta = new URL('../../cenarios/', import.meta.url)
let total = 0, erros = 0
for (const nome of readdirSync(pasta).filter(n => n.endsWith('.txt') && (!process.argv[3] || n.startsWith(process.argv[3]))).sort()) {
  const [conferidos, ...falhas] = rodarCenario(readFileSync(new URL(nome, pasta), 'utf8'))
  total += +conferidos; erros += falhas.length
  console.log(`${nome}: ${conferidos} conferidos, ${falhas.length} falhas`); falhas.slice(0, 5).forEach(f => console.log('  ' + f))
}
console.log(`TOTAL ${total} conferidos, ${erros} falhas`)
process.exit(erros || !total ? 1 : 0)
