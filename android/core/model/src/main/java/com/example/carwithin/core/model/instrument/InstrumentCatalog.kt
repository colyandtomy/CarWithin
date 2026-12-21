package com.example.carwithin.core.model.instrument

/** All supported instruments. Currently only KYMCO H150. */
object InstrumentCatalog {
    val entries: List<InstrumentSpec> = listOf(KymcoH150Spec)
    val default: InstrumentSpec = KymcoH150Spec
    fun byId(id: String?): InstrumentSpec? = entries.firstOrNull { it.id == id }
}
