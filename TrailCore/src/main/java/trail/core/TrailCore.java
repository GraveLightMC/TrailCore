package trail.core;

import dev.xoperr.blissgems.BlissGems;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

public final class TrailCore extends JavaPlugin implements Listener {
    private BlissGems bliss;
    private NamespacedKey kind, recipe;
    private final Map<UUID,Long> cooldown = new HashMap<>(), lastBuy = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>();
    private static final String MENU = "Trail Energy Merchant";
    private static final int[] SLOTS = {10,12,14,16,22};
    @Override public void onEnable() {
        bliss=(BlissGems)getServer().getPluginManager().getPlugin("BlissGems");
        if(bliss==null || !bliss.isEnabled()) {getServer().getPluginManager().disablePlugin(this);return;}
        kind=new NamespacedKey(this,"kind"); recipe=new NamespacedKey(this,"energy_bottle");
        getServer().getPluginManager().registerEvents(this,this);
        new GearRules(this).start();
        ShapedRecipe r=new ShapedRecipe(recipe,tag(Material.EXPERIENCE_BOTTLE,"bottle","Trail Energy Bottle"));
        r.shape("NDN","DAD","NDN"); r.setIngredient('N',Material.NETHERITE_SCRAP);
        r.setIngredient('D',Material.DIAMOND);r.setIngredient('A',Material.ENCHANTED_GOLDEN_APPLE);
        getServer().addRecipe(r);
    }
    @Override public void onDisable(){ if(recipe!=null)getServer().removeRecipe(recipe); }
    private ItemStack tag(Material m,String type,String name){
        ItemStack s=new ItemStack(m);ItemMeta meta=s.getItemMeta();meta.setDisplayName(name);
        meta.getPersistentDataContainer().set(kind,PersistentDataType.STRING,type);s.setItemMeta(meta);return s;
    }
    private boolean is(ItemStack s,String type){return s!=null && s.hasItemMeta() && type.equals(s.getItemMeta().getPersistentDataContainer().get(kind,PersistentDataType.STRING));}
    private boolean merchant(Entity e){return e.getPersistentDataContainer().has(kind,PersistentDataType.STRING) && "merchant".equals(e.getPersistentDataContainer().get(kind,PersistentDataType.STRING));}
    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args){
        if(!(sender instanceof Player p))return true;
        if(!p.hasPermission("trailcore.admin"))return true;
        if(args.length==1 && args[0].equalsIgnoreCase("egg")){
            ItemStack egg=tag(Material.VILLAGER_SPAWN_EGG,"egg","Trail Merchant Egg");
            if(p.getInventory().firstEmpty()<0){p.sendMessage("Free an inventory slot first.");return true;}
            p.getInventory().addItem(egg);p.sendMessage("Place the egg on a block to create a merchant.");return true;
        }
        p.sendMessage("/trailcore egg");return true;
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEvent e){
        if(e.getHand()!=EquipmentSlot.HAND)return;
        Player p=e.getPlayer();ItemStack s=e.getItem();
        if(is(s,"egg")){
            e.setCancelled(true);
            if(!p.hasPermission("trailcore.admin") || p.getGameMode()!=GameMode.CREATIVE || e.getAction()!=Action.RIGHT_CLICK_BLOCK || e.getClickedBlock()==null)return;
            Location l=e.getClickedBlock().getRelative(e.getBlockFace()).getLocation().add(.5,0,.5);
            if(!l.getBlock().isPassable() || !l.clone().add(0,1,0).getBlock().isPassable())return;
            Villager v=l.getWorld().spawn(l,Villager.class);v.setAI(false);v.setInvulnerable(true);v.setPersistent(true);v.setRemoveWhenFarAway(false);v.setCustomName("Trail Energy Merchant");v.setCustomNameVisible(true);v.getPersistentDataContainer().set(kind,PersistentDataType.STRING,"merchant");return;
        }
        if(is(s,"bottle") && (e.getAction()==Action.RIGHT_CLICK_AIR || e.getAction()==Action.RIGHT_CLICK_BLOCK)){
            e.setCancelled(true);if(p.getGameMode()!=GameMode.SURVIVAL && p.getGameMode()!=GameMode.ADVENTURE)return;
            int energy=bliss.getEnergyManager().getEnergy(p), max=bliss.getConfigManager().getMaxEnergy();
            if(energy>=max){p.sendMessage("Your gem is already at maximum energy.");return;}
            s.setAmount(s.getAmount()-1);bliss.getEnergyManager().setEnergy(p,energy+1);p.sendMessage("+1 gem energy");
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void open(PlayerInteractEntityEvent e){
        if(!merchant(e.getRightClicked()))return;e.setCancelled(true);
        if(e.getHand()!=EquipmentSlot.HAND)return;
        Player p=e.getPlayer();Inventory inv=Bukkit.createInventory(null,27,MENU);
        String[] names={"Starter","Combat","Advanced","Combat & Utility","Ultimate"};
        for(int i=0;i<5;i++){ItemStack icon=tag(Material.SHULKER_BOX,"offer"+(i+1),names[i]+" - "+(i+1)+" energy");inv.setItem(SLOTS[i],icon);}p.openInventory(inv);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!e.getView().getTitle().equals(MENU))return;e.setCancelled(true);
        if(!(e.getWhoClicked() instanceof Player p) || e.getRawSlot()>=27 || e.getRawSlot()<0 || e.getClick()!=ClickType.LEFT)return;
        int tier=0;for(int i=0;i<5;i++)if(e.getRawSlot()==SLOTS[i])tier=i+1;if(tier==0)return;
        UUID id=p.getUniqueId();long now=System.currentTimeMillis();if(!busy.add(id))return;
        try{
            if(now-lastBuy.getOrDefault(id,0L)<1000)return;
            if(p.getGameMode()!=GameMode.SURVIVAL && p.getGameMode()!=GameMode.ADVENTURE)return;
            int energy=bliss.getEnergyManager().getEnergy(p);
            if(energy-tier<1){p.sendMessage("Not enough energy (keep at least 1). ");return;}
            if(tier>=4 && now<cooldown.getOrDefault(id,0L)){p.sendMessage("Bundle cooldown: "+((cooldown.get(id)-now+999)/1000)+"s");return;}
            List<ItemStack> boxes=kit(tier);int empty=0;for(ItemStack s:p.getInventory().getStorageContents())if(s==null||s.getType().isAir())empty++;
            if(empty<boxes.size()){p.sendMessage("Make room for all shulker boxes first.");return;}
            bliss.getEnergyManager().setEnergy(p,energy-tier);
            for(ItemStack box:boxes)p.getInventory().addItem(box);
            lastBuy.put(id,now);if(tier>=4)cooldown.put(id,now+86400000L);
            p.closeInventory();p.sendMessage("Purchased tier "+tier+" for "+tier+" energy.");
        }finally{busy.remove(id);}
    }
    @EventHandler public void drag(InventoryDragEvent e){if(e.getView().getTitle().equals(MENU))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void hit(EntityDamageByEntityEvent e){
        if(!(e.getDamager() instanceof Player p))return;
        if(p.getInventory().getItemInMainHand().getType()!=Material.MACE)return;
        if(p.hasCooldown(Material.MACE)){e.setCancelled(true);return;}p.setCooldown(Material.MACE,600);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void enchant(EnchantItemEvent e){if(e.getItem().getType()==Material.MACE)e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void anvil(PrepareAnvilEvent e){if(e.getInventory().getItem(0)!=null && e.getInventory().getItem(0).getType()==Material.MACE)e.setResult(null);}
    @EventHandler(priority=EventPriority.HIGHEST) public void grind(PrepareGrindstoneEvent e){/* vanilla grindstone cannot add enchantments */}
    @EventHandler(priority=EventPriority.HIGHEST) public void villagerDamage(EntityDamageEvent e){if(merchant(e.getEntity()))e.setCancelled(true);}
    private ItemStack ench(Material m,Object... pairs){ItemStack s=new ItemStack(m);for(int i=0;i<pairs.length;i+=2){Enchantment en=Enchantment.getByKey(NamespacedKey.minecraft((String)pairs[i]));if(en!=null)s.addUnsafeEnchantment(en,(Integer)pairs[i+1]);}return s;}
    private ItemStack box(String name,Material color,List<ItemStack> contents){
        ItemStack s=new ItemStack(color);BlockStateMeta meta=(BlockStateMeta)s.getItemMeta();meta.setDisplayName(name);
        org.bukkit.block.ShulkerBox sh=(org.bukkit.block.ShulkerBox)meta.getBlockState();int slot=0;
        for(ItemStack item:contents){if(slot>=27)throw new IllegalStateException("Kit exceeds box capacity");sh.getInventory().setItem(slot++,item);}meta.setBlockState(sh);s.setItemMeta(meta);return s;
    }
    private List<ItemStack> gear(boolean nether){
        List<ItemStack> a=new ArrayList<>();
        for(Material m:new Material[]{Material.DIAMOND_HELMET,Material.DIAMOND_CHESTPLATE,Material.DIAMOND_LEGGINGS,Material.DIAMOND_BOOTS}){
            ItemStack s=ench(m,"protection",3,"unbreaking",3,"mending",1);
            if(m==Material.DIAMOND_HELMET){add(s,"respiration",3);add(s,"aqua_affinity",1);}
            if(m==Material.DIAMOND_LEGGINGS)add(s,"swift_sneak",3);
            if(m==Material.DIAMOND_BOOTS){add(s,"feather_falling",4);add(s,"depth_strider",3);add(s,"soul_speed",3);}
            a.add(s);
        }
        a.add(ench(nether?Material.NETHERITE_SWORD:Material.DIAMOND_SWORD,"sharpness",3,"unbreaking",3,"mending",1,"looting",3,"fire_aspect",2,"sweeping_edge",3,"knockback",2));
        a.add(ench(nether?Material.NETHERITE_PICKAXE:Material.DIAMOND_PICKAXE,"efficiency",5,"unbreaking",3,"mending",1,"fortune",3));
        a.add(ench(nether?Material.NETHERITE_AXE:Material.DIAMOND_AXE,"sharpness",3,"efficiency",5,"unbreaking",3,"mending",1));return a;
    }
    private void add(ItemStack s,String key,int level){Enchantment en=Enchantment.getByKey(NamespacedKey.minecraft(key));if(en!=null)s.addUnsafeEnchantment(en,level);}
    private void supplies(List<ItemStack>a,int gaps,int wind,int pearls){a.add(new ItemStack(Material.GOLDEN_APPLE,gaps));a.add(new ItemStack(Material.WIND_CHARGE,wind));a.add(new ItemStack(Material.ENDER_PEARL,pearls));a.add(new ItemStack(Material.COOKED_BEEF,32));a.add(new ItemStack(Material.SHIELD));}
    private ItemStack pvp(boolean advanced){List<ItemStack>a=gear(advanced);supplies(a,advanced?64:32,64,32);a.add(new ItemStack(Material.COBWEB,16));a.add(new ItemStack(Material.OBSIDIAN,32));return box("Trail PvP Kit",Material.RED_SHULKER_BOX,a);}
    private ItemStack trap(){List<ItemStack>a=new ArrayList<>();for(Material m:new Material[]{Material.PISTON,Material.STICKY_PISTON,Material.OBSERVER,Material.DISPENSER,Material.REDSTONE,Material.REPEATER,Material.COBWEB,Material.OBSIDIAN,Material.SLIME_BLOCK,Material.HONEY_BLOCK,Material.LEVER,Material.STONE_PRESSURE_PLATE})a.add(new ItemStack(m,32));return box("Trail Trap Kit",Material.GRAY_SHULKER_BOX,a);}
    private List<ItemStack> kit(int tier){List<ItemStack>a=new ArrayList<>();
        if(tier==1)a.add(box("Trail Starter",Material.PURPLE_SHULKER_BOX,gear(false)));
        if(tier==2){List<ItemStack>b=gear(false);supplies(b,32,64,32);a.add(box("Trail Combat",Material.RED_SHULKER_BOX,b));}
        if(tier==3)a.add(pvp(true));
        if(tier==4){a.add(pvp(true));a.add(trap());}
        if(tier==5){a.add(pvp(true));a.add(pvp(true));a.add(trap());List<ItemStack>b=new ArrayList<>();b.add(new ItemStack(Material.MACE));b.add(ench(Material.NETHERITE_SWORD,"sharpness",3,"unbreaking",3,"mending",1,"looting",3,"fire_aspect",2,"sweeping_edge",3,"knockback",2));b.add(ench(Material.NETHERITE_AXE,"sharpness",3,"efficiency",5,"unbreaking",3,"mending",1));b.add(ench(Material.NETHERITE_PICKAXE,"efficiency",5,"fortune",3,"unbreaking",3,"mending",1));b.add(new ItemStack(Material.GOLDEN_APPLE,32));b.add(new ItemStack(Material.WIND_CHARGE,64));a.add(box("Trail Bonus",Material.BLACK_SHULKER_BOX,b));}
        return a;
    }
}
