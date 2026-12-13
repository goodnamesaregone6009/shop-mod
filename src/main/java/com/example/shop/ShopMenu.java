package com.example.shop;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/** Display-only chest menu. Click an item to buy it (or remove it, in edit mode). */
public class ShopMenu extends ChestMenu {
    private static final int SIZE = 54;

    private final SimpleContainer display;
    private final MinecraftServer server;
    private final boolean editMode;

    public ShopMenu(int containerId, Inventory playerInventory, SimpleContainer display,
                    MinecraftServer server, boolean editMode) {
        super(MenuType.GENERIC_9x6, containerId, playerInventory, display, 6);
        this.display = display;
        this.server = server;
        this.editMode = editMode;
        refresh();
    }

    private void refresh() {
        display.clearContent();
        List<ShopStorage.Entry> entries = ShopStorage.entries(server);
        for (int i = 0; i < entries.size() && i < SIZE; i++) {
            ShopStorage.Entry e = entries.get(i);
            ItemStack shown = e.item().copy();
            List<Component> lore = new ArrayList<>();
            if (e.price() <= 0) {
                lore.add(Component.literal("Free"));
            } else {
                lore.add(Component.literal("Price: " + e.price() + " x ")
                    .append(ShopStorage.currencyFor(server, e).getHoverName()));
            }
            if (editMode) {
                lore.add(Component.literal("Click to remove from shop"));
            }
            shown.set(DataComponents.LORE, new ItemLore(lore));
            display.setItem(i, shown);
        }
    }

    @Override
    public void clicked(int slotId, int button, ContainerInput input, Player player) {
        if (slotId >= 0 && slotId < SIZE) {
            if ((input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE)
                    && player instanceof ServerPlayer sp) {
                if (editMode) {
                    removeEntry(slotId, sp);
                } else {
                    buy(slotId, sp);
                }
            }
            return; // nothing is ever moved out of or into the shop slots
        }
        if (slotId >= SIZE && (input == ContainerInput.QUICK_MOVE
                || input == ContainerInput.PICKUP_ALL
                || input == ContainerInput.QUICK_CRAFT)) {
            return; // stop shift-click / double-click / drag from touching the shop
        }
        super.clicked(slotId, button, input, player);
    }

    private void removeEntry(int slot, ServerPlayer player) {
        if (slot >= ShopStorage.entries(server).size()) return;
        ShopStorage.remove(server, slot);
        refresh();
        player.sendSystemMessage(Component.literal("Removed from the shop."));
    }

    private void buy(int slot, ServerPlayer player) {
        List<ShopStorage.Entry> entries = ShopStorage.entries(server);
        if (slot >= entries.size()) return;
        ShopStorage.Entry entry = entries.get(slot);
        ItemStack currency = ShopStorage.currencyFor(server, entry);
        boolean free = entry.price() <= 0;

        if (!free && count(player, currency) < entry.price()) {
            player.sendSystemMessage(Component.literal("You need " + entry.price() + " x ")
                .append(currency.getHoverName()).append(Component.literal(".")));
            return;
        }

        ItemStack give = entry.item().copy();
        int before = count(player, give);
        player.getInventory().add(give.copy());
        int arrived = count(player, give) - before;
        if (arrived < entry.item().getCount()) {
            removeFromInventory(player, give, arrived); // undo a partial purchase
            player.sendSystemMessage(Component.literal("Not enough inventory space."));
            return;
        }

        if (!free) {
            removeFromInventory(player, currency, entry.price());
        }
        player.level().playSound(null, player.blockPosition(),
            SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0f, 1.0f);
        player.sendSystemMessage(Component.literal((free ? "Got " : "Bought ") + entry.item().getCount() + " x ")
            .append(entry.item().getHoverName()).append(Component.literal(".")));
    }

    private static int count(ServerPlayer player, ItemStack target) {
        int total = 0;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, target)) {
                total += s.getCount();
            }
        }
        return total;
    }

    private static void removeFromInventory(ServerPlayer player, ItemStack target, int amount) {
        Inventory inv = player.getInventory();
        int left = amount;
        for (int i = 0; i < inv.getContainerSize() && left > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, target)) {
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
                if (s.isEmpty()) {
                    inv.setItem(i, ItemStack.EMPTY);
                }
            }
        }
        inv.setChanged();
    }
}
