package ga.kirzu.infernalexpansion.items.runes;

import ga.kirzu.infernalexpansion.InfernalUtils;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import ga.kirzu.infernalexpansion.InfernalItems;
import org.bukkit.Bukkit;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemDropHandler;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.SimpleSlimefunItem;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import javax.annotation.ParametersAreNonnullByDefault;
import java.util.Collection;

public class ThermalWalkRune extends SimpleSlimefunItem<ItemDropHandler> {

    private final static double RANGE
            = 1.5;

    @ParametersAreNonnullByDefault
    public ThermalWalkRune(ItemGroup itemGroup, SlimefunItemStack item, RecipeType recipeType, ItemStack[] recipe) {
        super(itemGroup, item, recipeType, recipe);
    }

    @Override
    public @NotNull ItemDropHandler getItemHandler() {
        return (event, player, item) -> {
            if (isItem(item.getItemStack())) {
                if (!canUse(player, true)) {
                    return true;
                }

                Slimefun.runSync(() -> use(player, item), 20L);

                return true;
            }
            return false;
        };
    }

    private void use(Player player, Item rune) {
        if (!rune.isValid()) {
            return;
        }

        Location loc = rune.getLocation();
        Collection<Entity> entities = loc.getNearbyEntitiesByType(Item.class, RANGE, RANGE, RANGE, (entity) -> {
            ItemStack item = ((Item) entity).getItemStack();

            return InfernalUtils.validBoots(item) && !isItem(item);
        });

        Item item = (Item) entities.stream().findFirst().orElse(null);
        if (item != null) {
            ItemStack itemStack = item.getItemStack();
            if (itemStack.getAmount() >= 1) {
                loc.getWorld().strikeLightningEffect(loc);

                Slimefun.runSync(() -> {
                    if (apply(rune, item)) {
                        loc.getWorld().playSound(loc, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1, 1);
                        loc.getWorld().playEffect(loc, Effect.MOBSPAWNER_FLAMES, 1);
                        InfernalUtils.sendMessage(player, "thermal-walk-rune.success");
                    } else {
                        InfernalUtils.sendMessage(player, "thermal-walk-rune.fail");
                    }
                }, 10L);
            }
        }
    }

    /**
     * Re-read both live entities at commit time, consume exactly one rune and
     * keep the boot entity (including its pickup delay, owner and other state).
     * The existing Paper main-thread callback owns both entities.
     */
    public static boolean apply(Item rune, Item boots) {
        if (rune == boots || !Bukkit.isOwnedByCurrentRegion(rune) || !Bukkit.isOwnedByCurrentRegion(boots)
                || !rune.isValid() || !boots.isValid() || !rune.getWorld().equals(boots.getWorld())) return false;
        Location origin = rune.getLocation();
        Location target = boots.getLocation();
        if (Math.abs(origin.getX() - target.getX()) > RANGE || Math.abs(origin.getY() - target.getY()) > RANGE
                || Math.abs(origin.getZ() - target.getZ()) > RANGE) return false;
        ItemStack source = rune.getItemStack();
        SlimefunItem registered = SlimefunItem.getByItem(source);
        ItemStack original = boots.getItemStack();
        if (source.getAmount() < 1 || registered == null
                || !InfernalItems.THERMAL_WALK_RUNE.getItemId().equals(registered.getId())
                || original.getAmount() != 1 || !InfernalUtils.validBoots(original)) return false;

        ItemStack enchanted = original.clone();
        InfernalUtils.setThermalWalk(enchanted, true);
        ItemStack remainder = source.clone();
        remainder.setAmount(source.getAmount() - 1);
        boots.setItemStack(enchanted);
        try {
            if (remainder.getAmount() == 0) rune.remove();
            else rune.setItemStack(remainder);
        } catch (RuntimeException | Error failure) {
            boots.setItemStack(original);
            throw failure;
        }
        return true;
    }
}
