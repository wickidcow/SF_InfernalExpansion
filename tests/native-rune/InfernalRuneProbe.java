package ga.kirzu.validation;

import ga.kirzu.infernalexpansion.InfernalUtils;
import ga.kirzu.infernalexpansion.items.runes.ThermalWalkRune;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import java.nio.file.Files;
import java.util.List;

public final class InfernalRuneProbe extends JavaPlugin {
    private boolean started;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) || started) return false;
        started = true;
        try {
            require(Bukkit.getPluginManager().isPluginEnabled("InfernalExpansion"), "addon not enabled");
            require("1.1.2".equals(Bukkit.getPluginManager().getPlugin("InfernalExpansion").getPluginMeta().getVersion()), "addon version mismatch");
            for (String id : List.of("ANCIENT_RUNE_THERMAL_WALK", "ANCIENT_RUNE_BED",
                    "PORTABLE_NETHER_TELEPORTER", "PYROMANIAC_BLAZE_ROD", "FIREBALL_LAUNCHER",
                    "PIGLIN_TALISMAN", "ENDER_PIGLIN_TALISMAN", "PIGLIN_ATTRACTOR")) {
                require(SlimefunItem.getById(id) != null, "unregistered item " + id);
            }
            World world = Bukkit.getWorld("infernal-rune-probe");
            require(world != null, "test world missing");
            Location at = new Location(world, 8.5, 80, 8.5);
            // A headless Paper server need not keep the spawn chunk entity-ticking.
            // Load it explicitly and keep a plugin ticket before spawning either item.
            world.getChunkAtAsync(at.getBlockX() >> 4, at.getBlockZ() >> 4, true)
                .whenComplete((chunk, failure) -> Bukkit.getScheduler().runTask(this, () -> {
                    try {
                        if (failure != null) throw new IllegalStateException("fixture chunk load failed", failure);
                        chunk.addPluginChunkTicket(this);
                        awaitChunk(at, 0);
                    } catch (Throwable error) { fail(error); }
                }));
        } catch (Throwable failure) {
            fail(failure);
        }
        return true;
    }

    private void awaitChunk(Location at, int attempt) {
        try {
            require(at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4), "fixture chunk unloaded");
            if (!at.getChunk().isEntitiesLoaded()) {
                require(attempt < 40, "fixture entities not loaded");
                Bukkit.getScheduler().runTaskLater(this, () -> awaitChunk(at, attempt + 1), 5);
                return;
            }
            spawnFirst(at);
        } catch (Throwable failure) { fail(failure); }
    }

    private void spawnFirst(Location at) {
        try {
            World world = at.getWorld();
            ItemStack runes = SlimefunItem.getById("ANCIENT_RUNE_THERMAL_WALK").getItem().clone();
            runes.setAmount(3);
            ItemStack original = new ItemStack(Material.DIAMOND_BOOTS);
            var meta = original.getItemMeta();
            var key = new NamespacedKey(this, "unrelated");
            meta.getPersistentDataContainer().set(key, PersistentDataType.INTEGER, 12345);
            meta.lore(List.of(Component.text("Preserve this lore")));
            original.setItemMeta(meta);

            Item source = world.dropItem(at, runes);
            Item boots = world.dropItem(at.clone().add(0.5, 0, 0), original);
            source.setGravity(false);
            boots.setGravity(false);
            source.setPickupDelay(Integer.MAX_VALUE);
            boots.setPickupDelay(123);
            source.setVelocity(new org.bukkit.util.Vector());
            boots.setVelocity(new org.bukkit.util.Vector());
            awaitEntities(source, boots, () -> verifyFirst(source, boots, original, runes, at, key), 0);
        } catch (Throwable failure) { fail(failure); }
    }

    private void awaitEntities(Item source, Item boots, Runnable verify, int attempt) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                if (!source.isValid() || !boots.isValid()) {
                    require(attempt < 40, "spawned fixture items never became valid");
                    awaitEntities(source, boots, verify, attempt + 1);
                    return;
                }
                verify.run();
            } catch (Throwable failure) { fail(failure); }
        }, 5);
    }

    private void verifyFirst(Item source, Item boots, ItemStack original, ItemStack runes, Location at, NamespacedKey key) {
        try {
            var uuid = boots.getUniqueId();
            int pickupDelay = boots.getPickupDelay();
            logPreconditions(source, boots);
            require(ThermalWalkRune.apply(source, boots), "rune application declined");
            ItemStack output = boots.getItemStack();
            require(source.isValid() && source.getItemStack().getAmount() == 2, "did not consume exactly one rune");
            require(boots.isValid() && boots.getUniqueId().equals(uuid) && boots.getPickupDelay() == pickupDelay, "boot entity changed");
            require(output.getAmount() == 1 && InfernalUtils.hasThermalWalk(output), "output not enchanted");
            require(output.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.INTEGER) == 12345,
                    "unrelated typed PDC lost");
            require(output.getItemMeta().lore().contains(Component.text("Preserve this lore")), "unrelated lore lost");
            require(!ThermalWalkRune.apply(source, boots) && source.getItemStack().getAmount() == 2, "repeat consumed a rune");
            ItemStack roundtrip = ItemStack.deserializeBytes(output.serializeAsBytes());
            require(output.isSimilar(roundtrip) && InfernalUtils.hasThermalWalk(roundtrip), "native bytes roundtrip failed");
            source.remove();
            boots.remove();

            ItemStack one = runes.clone();
            one.setAmount(1);
            Item last = at.getWorld().dropItem(at, one);
            Item second = at.getWorld().dropItem(at.clone().add(0.5, 0, 0), original.clone());
            last.setGravity(false);
            second.setGravity(false);
            last.setVelocity(new org.bukkit.util.Vector());
            second.setVelocity(new org.bukkit.util.Vector());
            awaitEntities(last, second, () -> verifyLast(last, second), 0);
        } catch (Throwable failure) { fail(failure); }
    }

    private void verifyLast(Item last, Item second) {
        try {
            logPreconditions(last, second);
            require(ThermalWalkRune.apply(last, second), "last rune application failed");
            require(!last.isValid() && second.isValid() && InfernalUtils.hasThermalWalk(second.getItemStack()),
                    "last rune conservation failed");
            second.remove();
            receipt("PASS", "eight registered IDs; one rune consumed per boot; repeat declined; PDC/lore and entity preserved; native byte roundtrip");
        } catch (Throwable failure) { fail(failure); }
    }

    private void logPreconditions(Item source, Item boots) {
        var id = SlimefunItem.getByItem(source.getItemStack());
        getLogger().info("INFERNAL_RUNE_PRECONDITIONS sourceValid=" + source.isValid()
            + " bootsValid=" + boots.isValid() + " sourceOwned=" + Bukkit.isOwnedByCurrentRegion(source)
            + " bootsOwned=" + Bukkit.isOwnedByCurrentRegion(boots) + " sameWorld=" + source.getWorld().equals(boots.getWorld())
            + " distanceSquared=" + source.getLocation().distanceSquared(boots.getLocation())
            + " sourceAmount=" + source.getItemStack().getAmount() + " sourceId=" + (id == null ? "null" : id.getId())
            + " bootsAmount=" + boots.getItemStack().getAmount() + " validBoots=" + InfernalUtils.validBoots(boots.getItemStack()));
    }

    private void fail(Throwable failure) {
        getLogger().log(java.util.logging.Level.SEVERE, "Native Infernal probe failed", failure);
        receipt("FAIL", failure.toString());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private void receipt(String state, String message) {
        try {
            Files.createDirectories(getDataFolder().toPath());
            Files.writeString(getDataFolder().toPath().resolve(state + ".txt"), message + "\n");
            getLogger().info("INFERNAL_RUNE_" + state + " " + message);
        } catch (Exception failure) { throw new IllegalStateException(failure); }
    }
}
