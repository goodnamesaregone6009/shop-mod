package com.example.shop;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;

/**
 * /shop                          opens the shop (everyone)
 * /shop add <price> [currency]   sells the main-hand item (cheats/op only). Price 0 = free.
 * /shop remove                   edit mode: click an item to remove it
 * /shop currency                 hold an item to set the default currency
 * SINGLEPLAYER ONLY.
 */
public class ShopMod implements ModInitializer {

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ShopStorage.clearCache());

        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
            dispatcher.register(Commands.literal("shop")
                .executes(ctx -> open(ctx.getSource(), false))
                .then(Commands.literal("add")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .then(Commands.argument("price", IntegerArgumentType.integer(0))
                        .executes(ctx -> add(ctx.getSource(),
                            IntegerArgumentType.getInteger(ctx, "price"), null))
                        .then(Commands.argument("currency", ItemArgument.item(buildContext))
                            .executes(ctx -> add(ctx.getSource(),
                                IntegerArgumentType.getInteger(ctx, "price"),
                                ItemArgument.getItem(ctx, "currency").createItemStack(1, false))))))
                .then(Commands.literal("remove")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .executes(ctx -> open(ctx.getSource(), true)))
                .then(Commands.literal("currency")
                    .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                    .executes(ctx -> setCurrency(ctx.getSource())))));
    }

    private static boolean blocked(CommandSourceStack source) {
        if (source.getServer().isDedicatedServer()) {
            source.sendFailure(Component.literal("/shop only works in singleplayer."));
            return true;
        }
        return false;
    }

    private static int open(CommandSourceStack source, boolean editMode) throws CommandSyntaxException {
        if (blocked(source)) return 0;
        ServerPlayer player = source.getPlayerOrException();
        var server = source.getServer();
        player.openMenu(new SimpleMenuProvider(
            (id, inv, p) -> new ShopMenu(id, inv, new SimpleContainer(54), server, editMode),
            Component.literal(editMode ? "Shop - click an item to remove it" : "Shop")));
        return Command.SINGLE_SUCCESS;
    }

    /** currency == null means "use the shop's default currency". price 0 means free. */
    private static int add(CommandSourceStack source, int price, ItemStack currency) throws CommandSyntaxException {
        if (blocked(source)) return 0;
        ServerPlayer player = source.getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            source.sendFailure(Component.literal("Hold the item you want to sell."));
            return 0;
        }
        if (price == 0) {
            currency = null; // free items need no currency
        }

        if (!ShopStorage.add(source.getServer(), held.copy(), price, currency)) {
            source.sendFailure(Component.literal("The shop is full (" + ShopStorage.MAX_ENTRIES + " items)."));
            return 0;
        }

        Component message = Component.literal("Added " + held.getCount() + " x ").append(held.getHoverName());
        if (price == 0) {
            message = message.copy().append(Component.literal(" for free."));
        } else {
            ItemStack shown = currency != null ? currency : ShopStorage.currency(source.getServer());
            message = message.copy().append(Component.literal(" for " + price + " x "))
                .append(shown.getHoverName()).append(Component.literal("."));
        }
        source.sendSystemMessage(message);
        return Command.SINGLE_SUCCESS;
    }

    private static int setCurrency(CommandSourceStack source) throws CommandSyntaxException {
        if (blocked(source)) return 0;
        ServerPlayer player = source.getPlayerOrException();
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty()) {
            source.sendFailure(Component.literal("Hold the item to use as the default currency."));
            return 0;
        }
        ItemStack currency = held.copy();
        currency.setCount(1);
        ShopStorage.setCurrency(source.getServer(), currency);
        source.sendSystemMessage(Component.literal("Default currency is now ")
            .append(currency.getHoverName()).append(Component.literal(".")));
        return Command.SINGLE_SUCCESS;
    }
}
