package com.example.shop;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Shop entries and default currency, saved to <world>/shop.json */
public final class ShopStorage {
    /** currency == null means "use the shop's default currency". price == 0 means free. */
    public record Entry(ItemStack item, int price, ItemStack currency) {}

    public static final int MAX_ENTRIES = 54;
    private static final Logger LOGGER = LoggerFactory.getLogger("shop");
    private static final List<Entry> ENTRIES = new ArrayList<>();
    private static ItemStack defaultCurrency = new ItemStack(Items.DIAMOND);
    private static boolean loaded = false;

    private ShopStorage() {}

    public static void clearCache() {
        ENTRIES.clear();
        defaultCurrency = new ItemStack(Items.DIAMOND);
        loaded = false;
    }

    public static List<Entry> entries(MinecraftServer server) {
        ensureLoaded(server);
        return ENTRIES;
    }

    public static ItemStack currency(MinecraftServer server) {
        ensureLoaded(server);
        return defaultCurrency;
    }

    /** The currency an entry is actually paid in. */
    public static ItemStack currencyFor(MinecraftServer server, Entry entry) {
        return entry.currency() != null ? entry.currency() : currency(server);
    }

    public static boolean add(MinecraftServer server, ItemStack item, int price, ItemStack currency) {
        ensureLoaded(server);
        if (ENTRIES.size() >= MAX_ENTRIES) return false;
        ENTRIES.add(new Entry(item, price, currency));
        save(server);
        return true;
    }

    public static void remove(MinecraftServer server, int index) {
        ensureLoaded(server);
        if (index >= 0 && index < ENTRIES.size()) {
            ENTRIES.remove(index);
            save(server);
        }
    }

    public static void setCurrency(MinecraftServer server, ItemStack stack) {
        ensureLoaded(server);
        defaultCurrency = stack;
        save(server);
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("shop.json");
    }

    private static void ensureLoaded(MinecraftServer server) {
        if (loaded) return;
        loaded = true;
        Path path = file(server);
        if (!Files.exists(path)) return;
        try {
            var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            JsonObject root = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            if (root.has("currency")) {
                ItemStack.CODEC.parse(ops, root.get("currency")).result().ifPresent(s -> defaultCurrency = s);
            }
            if (root.has("entries")) {
                for (JsonElement element : root.getAsJsonArray("entries")) {
                    JsonObject o = element.getAsJsonObject();
                    int price = o.get("price").getAsInt();
                    ItemStack entryCurrency = null;
                    if (o.has("currency")) {
                        entryCurrency = ItemStack.CODEC.parse(ops, o.get("currency")).result().orElse(null);
                    }
                    final ItemStack c = entryCurrency;
                    ItemStack.CODEC.parse(ops, o.get("item")).result()
                        .ifPresent(s -> ENTRIES.add(new Entry(s, price, c)));
                }
            }
        } catch (Exception e) {
            LOGGER.error("Could not load shop from {}", path, e);
        }
    }

    private static void save(MinecraftServer server) {
        Path path = file(server);
        try {
            var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            JsonObject root = new JsonObject();
            ItemStack.CODEC.encodeStart(ops, defaultCurrency).result().ifPresent(j -> root.add("currency", j));
            JsonArray array = new JsonArray();
            for (Entry e : ENTRIES) {
                JsonObject o = new JsonObject();
                ItemStack.CODEC.encodeStart(ops, e.item()).result().ifPresent(j -> o.add("item", j));
                o.addProperty("price", e.price());
                if (e.currency() != null) {
                    ItemStack.CODEC.encodeStart(ops, e.currency()).result().ifPresent(j -> o.add("currency", j));
                }
                array.add(o);
            }
            root.add("entries", array);
            Files.createDirectories(path.getParent());
            Files.writeString(path, root.toString());
        } catch (Exception e) {
            LOGGER.error("Could not save shop to {}", path, e);
        }
    }
}
