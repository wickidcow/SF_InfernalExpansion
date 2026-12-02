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
            var uuid = boots.getUniqueId();
            require(ThermalWalkRune.apply(source, boots), "rune application declined");
            ItemStack output = boots.getItemStack();
            require(source.isValid() && source.getItemStack().getAmount() == 2, "did not consume exactly one rune");
            require(boots.isValid() && boots.getUniqueId().equals(uuid) && boots.getPickupDelay() == 123, "boot entity changed");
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
            Item last = world.dropItem(at, one);
            Item second = world.dropItem(at.clone().add(0.5, 0, 0), original.clone());
            require(ThermalWalkRune.apply(last, second), "last rune application failed");
            require(!last.isValid() && second.isValid() && InfernalUtils.hasThermalWalk(second.getItemStack()),
                    "last rune conservation failed");
            second.remove();
            receipt("PASS", "eight registered IDs; one rune consumed per boot; repeat declined; PDC/lore and entity preserved; native byte roundtrip");
        } catch (Throwable failure) {
            getLogger().log(java.util.logging.Level.SEVERE, "Native Infernal probe failed", failure);
            receipt("FAIL", failure.toString());
        }
        return true;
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
