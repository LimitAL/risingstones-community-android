package top.cxmeow.risingstones.feature.glamour.domain

/** Aggregated dye consumption across equipped items. */
data class GlamourDyeUsage(
    val id: Int,
    val dye: GlamourDye?,
    val quantity: Int,
) {
    companion object {
        /**
         * Summarizes dye consumption across [equipments].
         * Each dyed channel consumes 1 dye; both channels on the same piece are counted separately.
         * Sorted by descending quantity, breaking ties by ascending dye ID.
         */
        fun summarize(equipments: List<GlamourEquipment>): List<GlamourDyeUsage> {
            val quantities = linkedMapOf<Int, Int>()
            val dyes = linkedMapOf<Int, GlamourDye>()
            for (equipment in equipments) {
                for (dye in equipment.dyes) {
                    if (dye.id !in dyes) {
                        dyes[dye.id] = dye
                    }
                }
                for (index in 0 until equipment.dyeSlotCount) {
                    if (equipment.hasDye(index)) {
                        val dyeId = equipment.dyeIds[index]
                        quantities[dyeId] = (quantities[dyeId] ?: 0) + 1
                    }
                }
            }
            return quantities.entries
                .map { (id, quantity) -> GlamourDyeUsage(id = id, dye = dyes[id], quantity = quantity) }
                .sortedWith(compareByDescending<GlamourDyeUsage> { it.quantity }.thenBy { it.id })
        }
    }
}
