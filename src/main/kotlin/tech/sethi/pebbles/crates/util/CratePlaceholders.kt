package tech.sethi.pebbles.crates.util

import eu.pb4.placeholders.api.PlaceholderResult
import eu.pb4.placeholders.api.Placeholders
import net.minecraft.util.Identifier
import tech.sethi.pebbles.crates.lootcrates.CrateConfigManager
import tech.sethi.pebbles.crates.lootcrates.CrateOdds

object CratePlaceholders {
    fun register() {
        Placeholders.register(Identifier.of("pebbles_crate", "opens")) { context, argument ->
            val player = context.player() ?: return@register PlaceholderResult.invalid("No player")
            val crate = argument?.trim()?.takeIf { it.isNotEmpty() } ?: return@register PlaceholderResult.invalid("No crate")
            PlaceholderResult.value((CrateOdds.progress(player.uuid, crate)?.opens ?: 0).toString())
        }
        Placeholders.register(Identifier.of("pebbles_crate", "pity")) { context, argument ->
            val player = context.player() ?: return@register PlaceholderResult.invalid("No player")
            val config = argument?.trim()?.let { CrateConfigManager.getCrateConfig(it) }
                ?: return@register PlaceholderResult.invalid("No crate")
            val pity = config.pity ?: return@register PlaceholderResult.value("")
            val since = CrateOdds.progress(player.uuid, config.crateName)?.sincePity ?: 0
            PlaceholderResult.value((pity.opens - since).coerceAtLeast(1).toString())
        }
    }
}
