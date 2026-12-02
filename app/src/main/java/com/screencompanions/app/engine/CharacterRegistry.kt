package com.screencompanions.app.engine

import com.screencompanions.app.characters.aviator.AviatorCharacterPack

object CharacterRegistry {

    /**
     * Add future cast members here one at a time.
     * Both CompanionStageView and the Hangar UI read from this list dynamically.
     */
    val availablePacks: List<CharacterPack> by lazy {
        listOf(
            AviatorCharacterPack()
            // Example for Character #2:
            // com.screencompanions.app.characters.template.TemplateCharacterPack()
        )
    }

    fun findPackById(id: String): CharacterPack? {
        return availablePacks.firstOrNull { it.manifest.id == id }
    }
}
