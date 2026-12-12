package dev.spese.tracker

import java.text.Normalizer
import java.util.Locale

/** Rules shipped with the app. No network, external service, or personal training data. */
object OfflineCategories {
    val categories = listOf("Spesa", "Ristoranti", "Trasporti", "Casa", "Salute", "Svago", "Shopping", "Altro")

    /**
     * Category IDs stay Italian because they are stored in the database (and in learned rules).
     * This returns the English label shown in the UI. Custom categories fall back to their own name.
     */
    fun label(id: String?): String = when (id) {
        "Spesa" -> "Groceries"
        "Ristoranti" -> "Dining"
        "Trasporti" -> "Transport"
        "Casa" -> "Home"
        "Salute" -> "Health"
        "Svago" -> "Leisure"
        "Shopping" -> "Shopping"
        "Altro" -> "Other"
        else -> id.orEmpty()
    }

    /** Placeholder merchant names are stored in Italian; this returns the label shown in the UI. */
    fun merchantLabel(merchant: String): String = when (merchant) {
        "SCONOSCIUTO" -> "UNKNOWN"
        "CONTANTI" -> "CASH"
        "CARTA" -> "CARD"
        else -> merchant
    }
    enum class Source { LEARNED, LOCAL, UNKNOWN }
    data class Result(val category: String, val source: Source)

    private val dictionary = linkedMapOf(
        "Spesa" to "esselunga|coop|ipercoop|conad|carrefour|lidl|eurospin|pam|panorama supermercato|despar|interspar|eurospar|penny|aldi|md discount|tigros|famila|bennet|crai|sigma supermercato|sisa|todis|unicoop|natura si|naturasi|supermercato|supermercati|ipermercato|alimentari|minimarket|ortofrutta|macelleria|pescheria|panificio|panetteria|frutta|verdura|pane|latte|alimentare|tigre supermercato",
        "Ristoranti" to "ristorante|ristoranti|ristorazione|pizzeria|pizza|bar|caffe|caffetteria|cappuccino|trattoria|osteria|mcdonald|mc donald|mcdonalds|burger king|kfc|sushi|gelateria|gelato|pasticceria|piadineria|paninoteca|pub|bistrot|bistro|tavola calda|autogrill|just eat|deliveroo|glovo|starbucks|old wild west|road house|roadhouse|poke house|pranzo|cena|colazione|aperitivo|kebab",
        "Trasporti" to "eni|q8|tamoil|esso|shell|repsol|agip|ip station|carburante|benzina|diesel|gasolio|distributore carburante|trenitalia|italo treno|italotreno|treno|trainline|frecciarossa|autostrade|autostrada|pedaggio|telepass|taxi|uber|parcheggio|parcheggi|sosta|easypark|telepass pay|autolinee toscane|trenord|atac|metro|metropolitana|autobus|bus|biglietto treno|ryanair|easyjet|ita airways|wizz air|flibco|flixbus|aeroporto|noleggio auto|officina auto|gommista",
        "Casa" to "enel|enel energia|plenitude|eni plenitude|eni gas e luce|hera|iren|a2a|edison energia|acea|publiacqua|bolletta|bollette|affitto|condominio|luce e gas|fibra|internet casa|iliad|vodafone|fastweb|windtre|wind tre|tim|coop voce|coopvoce|ikea|leroy merlin|bricoman|tecnomat|obi|mondo convenienza|riscaldamento|idraulico|elettricista",
        "Salute" to "farmacia|farmacie|parafarmacia|farmaci|medicinali|clinica|dentista|odontoiatra|medico|visita medica|ospedale|analisi sangue|laboratorio analisi|ottica|ottico|fisioterapia|fisioterapista|ticket sanitario|ambulatorio",
        "Svago" to "netflix|spotify|cinema|the space cinema|uci cinemas|teatro|concerti|concerto|steam|steam games|valve software|playstation|psn|xbox|nintendo|disney plus|disneyplus|prime video|amazon prime video|audible|deezer|apple music|youtube premium|dazn|now tv|palestra|museo|musei|biglietto concerto|libreria|feltrinelli|mondadori|ticketone|ticketmaster|videogiochi",
        "Shopping" to "amazon|amzn|zalando|zara|h m|hm|decathlon|mediaworld|media world|unieuro|euronics|trony|apple store|ebay|vinted|temu|aliexpress|shein|ovs|primark|bershka|pull and bear|stradivarius|mango|uniqlo|calzedonia|intimissimi|tezenis|sephora|douglas|acqua e sapone|tigota|negozio abbigliamento|abbigliamento|scarpe|elettronica|cartoleria|strumenti musicali|thomann|strum musicali"
    )

    /** Accent folding and tokenization only for matching, not for modifying stored descriptions. */
    private fun tokens(value: String): List<String> = Normalizer.normalize(value.take(512), Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.isNotBlank() }

    private data class Rule(val category: String, val words: List<String>)
    private data class Hit(val category: String, val start: Int, val end: Int)
    private val rules = dictionary.flatMap { (category, entries) -> entries.split('|').map { Rule(category, tokens(it)) } }
    val ruleCount: Int get() = rules.size

    fun canLearn(merchant: String): Boolean {
        val words = tokens(merchant)
        return words.isNotEmpty() && words.joinToString(" ") !in setOf("sconosciuto", "contanti", "paypal", "sumup", "sum up", "stripe", "nexi", "satispay", "pos", "pagamento", "carta", "apple pay", "google pay")
    }

    fun classify(merchant: String, learned: String? = null): Result {
        if (canLearn(merchant) && learned in categories) return Result(learned!!, Source.LEARNED)
        val words = tokens(merchant)
        if (!canLearn(merchant)) return Result("Altro", Source.UNKNOWN)
        val hits = rules.flatMap { rule ->
            (0..(words.size - rule.words.size)).mapNotNull { start ->
                if (words.subList(start, start + rule.words.size) == rule.words)
                    Hit(rule.category, start, start + rule.words.size) else null
            }
        }
        // A more specific phrase supersedes a shorter overlapping phrase (ENI PLENITUDE vs ENI).
        val strongest = hits.filter { hit -> hits.none { other ->
            other.start <= hit.start && other.end >= hit.end && other.end - other.start > hit.end - hit.start
        } }
        val matches = strongest.map { it.category }.distinct()
        return if (matches.size == 1) Result(matches.single(), Source.LOCAL) else Result("Altro", Source.UNKNOWN)
    }
}
