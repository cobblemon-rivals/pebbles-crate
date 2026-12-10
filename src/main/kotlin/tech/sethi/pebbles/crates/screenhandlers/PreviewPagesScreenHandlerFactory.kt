package tech.sethi.pebbles.crates.screenhandlers

import net.minecraft.component.DataComponentTypes
import net.minecraft.entity.player.PlayerEntity
import net.minecraft.entity.player.PlayerInventory
import net.minecraft.inventory.SimpleInventory
import net.minecraft.item.ItemStack
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket
import net.minecraft.screen.NamedScreenHandlerFactory
import net.minecraft.screen.ScreenHandler
import net.minecraft.screen.ScreenHandlerType
import net.minecraft.screen.slot.Slot
import net.minecraft.screen.slot.SlotActionType
import net.minecraft.server.network.ServerPlayerEntity
import net.minecraft.text.Text
import tech.sethi.pebbles.crates.lootcrates.CrateConfig
import tech.sethi.pebbles.crates.lootcrates.Preview
import tech.sethi.pebbles.crates.lootcrates.PreviewItem
import tech.sethi.pebbles.crates.util.ParseableMessage
import tech.sethi.pebbles.crates.util.ParseableName
import tech.sethi.pebbles.crates.util.setLore

class PreviewPagesScreenHandlerFactory(private val crateConfig: CrateConfig, private val preview: Preview) :
    NamedScreenHandlerFactory {
    private val pages = preview.pages.orEmpty()
    private val rows = (preview.rows ?: 6).coerceIn(1, 6)
    private val type = when (rows) {
        1 -> ScreenHandlerType.GENERIC_9X1
        2 -> ScreenHandlerType.GENERIC_9X2
        3 -> ScreenHandlerType.GENERIC_9X3
        4 -> ScreenHandlerType.GENERIC_9X4
        5 -> ScreenHandlerType.GENERIC_9X5
        else -> ScreenHandlerType.GENERIC_9X6
    }

    private fun title(page: Int): Text = ParseableName(pages[page].title ?: "").returnMessageAsStyledText()

    override fun getDisplayName(): Text = title(0)

    override fun createMenu(syncId: Int, inv: PlayerInventory, player: PlayerEntity): ScreenHandler {
        val inventory = SimpleInventory(rows * 9)
        val totalWeight = crateConfig.prize.sumOf { it.chance }
        val prizes = crateConfig.prize.associateBy { it.name }
        val tabs = pages.mapNotNull { it.tab }.filter { it.slot in 0 until inventory.size() }.map { it.slot to tabStack(it) }

        fun show(page: Int) {
            inventory.clear()
            for (entry in pages[page].prizes.orEmpty()) {
                val prize = prizes[entry.name] ?: continue
                if (entry.slot in 0 until inventory.size()) {
                    inventory.setStack(entry.slot, prizeStack(prize, totalWeight))
                }
            }
            for ((slot, stack) in tabs) {
                inventory.setStack(slot, stack.copy())
            }
        }
        show(0)

        return object : ScreenHandler(type, syncId) {
            var page = 0

            init {
                for (row in 0 until rows) {
                    for (col in 0 until 9) {
                        addSlot(object : Slot(inventory, col + row * 9, 8 + col * 18, 18 + row * 18) {
                            override fun canTakeItems(playerEntity: PlayerEntity) = false
                            override fun canInsert(stack: ItemStack) = false
                        })
                    }
                }
                val offset = (rows - 4) * 18
                for (row in 0 until 3) {
                    for (col in 0 until 9) {
                        addSlot(Slot(inv, col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + offset))
                    }
                }
                for (col in 0 until 9) {
                    addSlot(Slot(inv, col, 8 + col * 18, 161 + offset))
                }
            }

            override fun canUse(player: PlayerEntity) = true

            override fun quickMove(player: PlayerEntity, slot: Int): ItemStack = ItemStack.EMPTY

            override fun onSlotClick(slotIndex: Int, button: Int, action: SlotActionType, playerEntity: PlayerEntity) {
                super.onSlotClick(slotIndex, button, action, playerEntity)
                val target = pages.indexOfFirst { it.tab?.slot == slotIndex }
                if (target < 0 || target == page || playerEntity !is ServerPlayerEntity) return
                page = target
                show(page)
                playerEntity.networkHandler.sendPacket(OpenScreenS2CPacket(syncId, type, title(page)))
                syncState()
            }
        }
    }

    private fun tabStack(tab: PreviewItem): ItemStack = buildStack(tab.material, 1, tab.nbt).apply {
        set(DataComponentTypes.CUSTOM_NAME, ParseableName(tab.name).returnMessageAsStyledText())
        tab.lore?.let { lore -> setLore(this, lore.map { ParseableMessage(it, prizeName = "").returnMessageAsStyledText() }) }
    }
}
