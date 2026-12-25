package trail.core;

import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

/** Server-side normalization. Books retain their enchantments until applied. */
public final class GearRules implements Listener {
    private final JavaPlugin plugin;
    private final Enchantment protection = Enchantment.getByKey(NamespacedKey.minecraft("protection"));
    private final Enchantment sharpness = Enchantment.getByKey(NamespacedKey.minecraft("sharpness"));
    public GearRules(JavaPlugin plugin) { this.plugin = plugin; }
    private Material diamondArmor(Material m) {
        return switch (m) {
            case NETHERITE_HELMET -> Material.DIAMOND_HELMET;
            case NETHERITE_CHESTPLATE -> Material.DIAMOND_CHESTPLATE;
            case NETHERITE_LEGGINGS -> Material.DIAMOND_LEGGINGS;
            case NETHERITE_BOOTS -> Material.DIAMOND_BOOTS;
            default -> m;
        };
    }
    /** Mutates the stack, preserving its other item metadata. */
    public boolean normalize(ItemStack s) {
        if (s == null || s.getType().isAir()) return false;
        boolean changed = false;
        Material d = diamondArmor(s.getType());
        if (d != s.getType()) { s.setType(d); changed = true; }
        if (!s.hasItemMeta()) return changed;
        ItemMeta meta = s.getItemMeta();
        if (s.getType() == Material.MACE) {
            for (Enchantment en : meta.getEnchants().keySet()) { meta.removeEnchant(en); changed = true; }
        } else {
            if (protection != null && meta.getEnchantLevel(protection) > 3) { meta.addEnchant(protection, 3, true); changed = true; }
            if (sharpness != null && meta.getEnchantLevel(sharpness) > 3) { meta.addEnchant(sharpness, 3, true); changed = true; }
        }
        if (changed) s.setItemMeta(meta);
        return changed;
    }
    private void scan(Player p) {
        boolean changed = false;
        PlayerInventory inv = p.getInventory();
        for (int i=0; i<inv.getSize(); i++) {
            ItemStack s=inv.getItem(i);
            if (normalize(s)) { inv.setItem(i,s); changed=true; }
        }
        ItemStack cursor=p.getItemOnCursor();
        if (normalize(cursor)) { p.setItemOnCursor(cursor); changed=true; }
        if(changed) p.sendMessage("§eGear adjusted to Trail SMP rules.");
    }
    private void later(Player p) { Bukkit.getScheduler().runTask(plugin, () -> { if(p.isOnline()) scan(p); }); }
    @EventHandler(priority=EventPriority.HIGHEST) public void anvil(PrepareAnvilEvent e) {
        ItemStack out=e.getResult(); if(out==null) return;
        ItemStack copy=out.clone(); if(normalize(copy)) e.setResult(copy);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void smith(PrepareSmithingEvent e) {
        ItemStack out=e.getResult(); if(out==null) return;
        if(diamondArmor(out.getType())!=out.getType()) e.setResult(null);
        else { ItemStack copy=out.clone(); if(normalize(copy)) e.setResult(copy); }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void enchant(EnchantItemEvent e) {
        if(e.getItem().getType()==Material.MACE) { e.setCancelled(true); return; }
        if(protection!=null && e.getEnchantsToAdd().getOrDefault(protection,0)>3) e.getEnchantsToAdd().put(protection,3);
        if(sharpness!=null && e.getEnchantsToAdd().getOrDefault(sharpness,0)>3) e.getEnchantsToAdd().put(sharpness,3);
        later(e.getEnchanter());
    }
    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true) public void click(InventoryClickEvent e) {
        if(e.getWhoClicked() instanceof Player p) later(p);
    }
    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true) public void drag(InventoryDragEvent e) {
        if(e.getWhoClicked() instanceof Player p) later(p);
    }
    @EventHandler(priority=EventPriority.MONITOR, ignoreCancelled=true) public void pickup(org.bukkit.event.entity.EntityPickupItemEvent e) { if(e.getEntity() instanceof Player p) later(p); }
    @EventHandler public void join(PlayerJoinEvent e) { later(e.getPlayer()); }
    @EventHandler public void held(PlayerItemHeldEvent e) { later(e.getPlayer()); }
    @EventHandler public void swap(PlayerSwapHandItemsEvent e) { later(e.getPlayer()); }
    public void start() { Bukkit.getPluginManager().registerEvents(this,plugin); Bukkit.getScheduler().runTaskTimer(plugin, () -> { for(Player p:Bukkit.getOnlinePlayers()) scan(p); }, 20L, 20L); }
}
