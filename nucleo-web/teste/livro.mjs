import { readFileSync } from 'node:fs'
const m = await import(process.argv[2]), falhas = [...m.provarLivro(), ...m.provarCopia(readFileSync(new URL('copias/0.4.1.json', import.meta.url), 'utf8'))]
falhas.forEach(f => console.log('FALHOU ' + f)); console.log(falhas.length ? `${falhas.length} falhas` : 'gravação: tudo certo'); process.exit(falhas.length ? 1 : 0)
