package tech.sethi.pebbles.crates.lootcrates

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class Pity(val opens: Int, val prizes: List<String>?, val maxChance: Int?)

data class Milestone(val opens: Int, val commands: List<String>?)

class CrateProgress {
    var opens: Int = 0
    var sincePity: Int = 0
    var recent: MutableList<String> = mutableListOf()
}

data class CratePick(val prize: Prize, val milestoneCommands: List<String>)

object CrateOdds {
    private val logger = LoggerFactory.getLogger("pebbles-crates")
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val file = File("config/pebbles-crate/progress.json")
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "pebbles-crate-progress").apply { isDaemon = true } }
    private val colourCodes = Regex("(?i)[&§](#[0-9a-f]{6}|[0-9a-fk-or])")
    private val progress = ConcurrentHashMap<String, MutableMap<String, CrateProgress>>()

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val type = object : TypeToken<Map<String, Map<String, CrateProgress>>>() {}.type
            val saved: Map<String, Map<String, CrateProgress>>? = gson.fromJson(file.readText(), type)
            saved?.forEach { (player, crates) -> progress[player] = ConcurrentHashMap(crates) }
        } catch (e: Exception) {
            val broken = File(file.path + ".broken-" + System.currentTimeMillis())
            file.renameTo(broken)
            logger.error("Could not read ${file.path}, moved it to ${broken.name}", e)
        }
    }

    fun progress(player: UUID, crateName: String): CrateProgress? = progress[player.toString()]?.get(crateName)

    fun pick(player: UUID, crate: CrateConfig, roll: (List<Prize>) -> Prize): CratePick {
        val pity = crate.pity
        val streak = crate.maxStreak ?: 0
        val milestones = crate.milestones.orEmpty()
        if (pity == null && streak <= 0 && milestones.isEmpty()) {
            return CratePick(roll(crate.prize), emptyList())
        }

        val pool = crate.prize.filter { it.chance > 0 }
        val state = progress.computeIfAbsent(player.toString()) { ConcurrentHashMap() }
            .computeIfAbsent(crate.crateName) { CrateProgress() }
        val pityPool = if (pity == null) emptyList() else pool.filter { isPityPrize(it, pity) }
        val forced = pity != null && pity.opens > 0 && pityPool.isNotEmpty() && state.sincePity + 1 >= pity.opens
        val candidates = if (forced) pityPool else pool

        var prize = roll(candidates)
        if (streak > 0 && state.recent.size >= streak && state.recent.takeLast(streak).all { it == prize.name }) {
            val others = candidates.filter { it.name != prize.name }
            if (others.isNotEmpty()) {
                prize = roll(others)
            }
        }

        state.opens += 1
        state.sincePity = if (pityPool.any { it === prize }) 0 else state.sincePity + 1
        state.recent.add(prize.name)
        while (state.recent.size > maxOf(streak, 1)) {
            state.recent.removeAt(0)
        }
        save()
        return CratePick(prize, milestones.filter { it.opens == state.opens }.flatMap { it.commands.orEmpty() })
    }

    private fun isPityPrize(prize: Prize, pity: Pity): Boolean {
        if (pity.prizes?.any { plain(it) == plain(prize.name) } == true) return true
        return pity.maxChance != null && prize.chance <= pity.maxChance
    }

    private fun plain(name: String) = colourCodes.replace(name, "").trim()

    private fun save() {
        val json = gson.toJson(progress)
        writer.execute {
            try {
                file.parentFile?.mkdirs()
                val temp = File(file.path + ".tmp")
                temp.writeText(json)
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: Exception) {
                logger.error("Could not save ${file.path}", e)
            }
        }
    }

    fun flush() {
        writer.shutdown()
        writer.awaitTermination(10, TimeUnit.SECONDS)
    }
}
