package com.invisia.financeiro.app.ui

/*
 * O catálogo de assinaturas. É só este arquivo: para corrigir um nome, incluir ou tirar um serviço, mexa na lista abaixo.
 * Só o nome, escrito, para a pessoa reconhecer o que assina: sem logotipo, sem cor de marca e sem preço sugerido.
 */

/**
 * [name] é o que aparece. [same] são outros nomes do mesmo serviço, separados por vírgula: quem já anotou com um deles vê a assinatura marcada.
 * [find] são palavras que só ajudam a busca.
 */
internal class Service(val name: String, val same: String = "", val find: String = "")

internal val services = listOf(
    Service("Netflix"),
    Service("Globoplay", "globo play", "globo mais tv"),
    Service("Disney+", "disney plus", "star"),
    Service("Prime Video", "amazon prime video", "amazon"),
    Service("HBO Max", "max, hbo"),
    Service("Spotify", find = "musica"),
    Service("YouTube Premium", find = "you tube google"),
    Service("ChatGPT", "chat gpt, gpt, openai", "ia"),
    Service("Claude", "claude ai", "anthropic ia"),
    Service("Gemini", "google gemini, google ai, google ia", "ia"),
    Service("Google One", "google drive", "gmail nuvem fotos armazenamento"),
    Service("iCloud+", "icloud", "apple nuvem fotos armazenamento"),
    Service("Apple Music", find = "musica"),
    Service("Apple TV", "apple tv plus"),
    Service("Amazon Prime", find = "frete"),
    Service("Meli+", "meli mais, melimais", "mercado livre"),
    Service("Clube iFood", "ifood clube", "entrega comida"),
    Service("Uber One", find = "corrida entrega"),
    Service("YouTube Music", find = "you tube google musica"),
    Service("Deezer", find = "musica"),
    Service("Crunchyroll", find = "anime"),
    Service("Paramount+", "paramount plus"),
    Service("Premiere", find = "futebol globo"),
    Service("Microsoft 365", "office 365, office", "word excel nuvem onedrive"),
    Service("Canva", find = "arte"),
    Service("Adobe", "adobe creative cloud, creative cloud, photoshop", "lightroom"),
    Service("Perplexity", find = "ia"),
    Service("Copilot", "microsoft copilot", "ia"),
    Service("Dropbox", find = "nuvem"),
    Service("Xbox Game Pass", "game pass, gamepass", "jogos microsoft"),
    Service("PlayStation Plus", "ps plus, psn", "jogos sony play"),
    Service("Nintendo Online", "nintendo switch online", "jogos"),
    Service("Smart Fit", "smartfit", "academia"),
    Service("Wellhub", "gympass", "academia"),
    Service("TotalPass", "total pass", "academia"),
    Service("Rappi", "rappi pro, rappi prime", "entrega comida"),
    Service("Vivo", find = "celular internet plano"),
    Service("Claro", find = "celular internet plano net"),
    Service("TIM", find = "celular internet plano"),
)

private const val PLAIN = "áàâãä:a,éèêë:e,íìîï:i,óòôõö:o,úùûü:u,ç:c"
private val plain = PLAIN.split(',').flatMap { g -> g.substringBefore(':').map { it to g.last() } }.toMap()

/** Sem acento, sem sinal e em minúscula: "Disney+" e "disney" são iguais. */
internal fun plainName(text: String) = text.lowercase().map { c -> plain[c] ?: if (c.isLetterOrDigit()) c else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")

private val names = services.flatMap { s -> (s.same.split(',') + s.name).map { plainName(it) to s } }.filter { it.first.isNotEmpty() }.sortedByDescending { it.first.length }
private val words = services.associateWith { " " + plainName("${it.name} ${it.same} ${it.find}") }

/** O serviço de que a pessoa está falando em "Netflix 4K". Nulo quando não é nenhum do catálogo. Apelido curto, como "max", só vale sozinho. */
internal fun serviceOf(text: String): Service? = plainName(text).let { t -> names.firstOrNull { (n, s) -> t == n || t.startsWith("$n ") && (n.length > 3 || n == plainName(s.name)) }?.second }

/** Busca pelo começo de cada palavra, também pelos apelidos. */
internal fun findServices(query: String): List<Service> = plainName(query).let { q -> if (q.isEmpty()) services else services.filter { " $q" in words.getValue(it) || q.replace(" ", "") in words.getValue(it).replace(" ", "") && q.length > 3 } }
