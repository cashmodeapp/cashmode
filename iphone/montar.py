"""Monta o app do iPhone em uma pasta vazia: código compilado + site/ + as letras do Android.
Uso: python3 iphone/montar.py PASTA [--teste]   (--teste usa a compilação rápida, sem encolher)"""
import hashlib, json, os, shutil, sys
A = os.path.dirname(os.path.abspath(__file__)); S = os.path.abspath(sys.argv[1])
if os.path.exists(S) and os.listdir(S): sys.exit('a pasta de saída precisa estar vazia: ' + S)
tipo = 'development' if '--teste' in sys.argv else 'production'
codigo = f'{A}/build/compileSync/js/main/{tipo}Executable/kotlin'
if not os.path.exists(codigo + '/app.mjs'): sys.exit('compile antes: ./gradlew :iphone:compile' + tipo.capitalize() + 'ExecutableKotlinJs')
shutil.copytree(A + '/site', S, dirs_exist_ok=True)
shutil.copytree(codigo, S + '/codigo', ignore=shutil.ignore_patterns('*.map', '*.d.mts', 'package.json'))
shutil.copytree(A + '/../app/src/main/res/font', S + '/fontes', dirs_exist_ok=True)
shutil.copytree(A + '/../licenses', S + '/licencas')
shutil.copy(A + '/../LICENSE', S + '/LICENSE.txt')
arq = {}
for d, _, fs in os.walk(S):
    for f in fs:
        p = os.path.relpath(os.path.join(d, f), S)
        if p != 'sw.js': arq[p] = hashlib.sha256(open(os.path.join(d, f), 'rb').read()).hexdigest()[:16]
s = open(S + '/sw.js', encoding='utf8').read(); assert s.count('{}/*ARQ*/') == 1
open(S + '/sw.js', 'w', encoding='utf8').write(s.replace('{}/*ARQ*/', json.dumps(dict(sorted(arq.items())))))
open(S + '/.nojekyll', 'w').close()
print(len(arq), 'arquivos,', sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(S) for f in fs) // 1024, 'KB em', S)
