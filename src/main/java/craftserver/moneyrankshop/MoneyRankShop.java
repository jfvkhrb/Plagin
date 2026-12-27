package com.craftserver.moneyrankshop;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.InheritanceNode;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class MoneyRankShop extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private Economy economy; private LuckPerms luckPerms; private Database database;
    private final Map<String,RankDefinition> ranks=new LinkedHashMap<>();
    private final Set<UUID> processing=ConcurrentHashMap.newKeySet();

    @Override public void onEnable(){
        saveDefaultConfig();
        try { database=new Database(new java.io.File(getDataFolder(),"moneyrankshop.db")); }
        catch(Exception e){getLogger().severe("Could not open SQLite database: "+e.getMessage());getServer().getPluginManager().disablePlugin(this);return;}
        hookDependencies(); loadRanks();
        Objects.requireNonNull(getCommand("srankshop")).setExecutor(this);
        Objects.requireNonNull(getCommand("srankshop")).setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this,this);
        long seconds=Math.max(15,getConfig().getLong("settings.expiry-check-interval-seconds",60));
        Bukkit.getScheduler().runTaskTimer(this,this::cleanupExpired,20L*seconds,20L*seconds);
        getLogger().info("MoneyRankShop enabled. World-independent temporary ranks are active.");
    }
    @Override public void onDisable(){try{if(database!=null)database.close();}catch(SQLException e){getLogger().warning(e.getMessage());}}
    private void hookDependencies(){
        RegisteredServiceProvider<Economy> eco=getServer().getServicesManager().getRegistration(Economy.class);
        economy=eco==null?null:eco.getProvider();
        if(Bukkit.getPluginManager().getPlugin("LuckPerms")!=null) luckPerms=Bukkit.getServicesManager().load(LuckPerms.class);
    }
    private void loadRanks(){
        ranks.clear(); ConfigurationSection sec=getConfig().getConfigurationSection("ranks"); if(sec==null)return;
        for(String id:sec.getKeys(false)){ConfigurationSection r=sec.getConfigurationSection(id);if(r==null)continue;
            Material mat=Material.matchMaterial(r.getString("material","EMERALD")); if(mat==null||!mat.isItem())mat=Material.EMERALD;
            Map<Integer,Double> prices=new LinkedHashMap<>(); ConfigurationSection ps=r.getConfigurationSection("prices");
            if(ps!=null)for(String key:ps.getKeys(false)){try{int months=Integer.parseInt(key);double price=ps.getDouble(key);if(List.of(1,3,6,12).contains(months)&&Double.isFinite(price)&&price>0)prices.put(months,price);}catch(NumberFormatException ignored){}}
            ranks.put(id,new RankDefinition(id,color(r.getString("display-name",id)),mat,r.getStringList("description"),r.getString("luckperms-group",id),r.getBoolean("enabled",true),prices));
        }
    }
    private String color(String s){return ChatColor.translateAlternateColorCodes('&',s==null?"":s);}
    private String msg(String key){return color(getConfig().getString("messages.prefix",""))+color(getConfig().getString("messages."+key,""));}
    private void send(Player p,String key,Map<String,String> vars){String s=msg(key);for(var e:vars.entrySet())s=s.replace("{"+e.getKey()+"}",e.getValue());p.sendMessage(s);}
    private String money(double amount){return getConfig().getString("settings.currency-symbol","$")+String.format(Locale.US,"%,.2f",amount);}

    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        if(args.length>0){String sub=args[0].toLowerCase(Locale.ROOT);
            if(sub.equals("reload")){if(!sender.hasPermission("moneyrankshop.admin")){sender.sendMessage(msg("no-permission"));return true;}reloadConfig();loadRanks();hookDependencies();sender.sendMessage(msg("reloaded"));return true;}
            if(sub.equals("admin")){if(!sender.hasPermission("moneyrankshop.admin")){sender.sendMessage(msg("no-permission"));return true;}sender.sendMessage(color("&aMoneyRankShop Admin: &f/srankshop reload, /srankshop history <player>"));return true;}
            if(sub.equals("history")&&args.length>=2){if(!sender.hasPermission("moneyrankshop.admin")){sender.sendMessage(msg("no-permission"));return true;}OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]);try{List<String> rows=database.history(target.getUniqueId(),10);sender.sendMessage(color("&aRecent purchases for "+args[1]+":"));rows.forEach(x->sender.sendMessage(color("&7- "+x)));}catch(SQLException e){sender.sendMessage(color("&cDatabase error."));}return true;}
        }
        if(!(sender instanceof Player p)){sender.sendMessage("Only players can open the shop.");return true;}
        if(!p.hasPermission("moneyrankshop.use")){p.sendMessage(msg("no-permission"));return true;}
        if(economy==null){p.sendMessage(msg("economy-missing"));return true;}if(luckPerms==null){p.sendMessage(msg("luckperms-missing"));return true;}
        openMain(p);return true;
    }
    @Override public List<String> onTabComplete(CommandSender s,Command c,String a,String[] args){if(args.length==1)return List.of("admin","reload","history").stream().filter(x->x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();return Collections.emptyList();}

    private void openMain(Player p){List<RankDefinition> available=ranks.values().stream().filter(RankDefinition::enabled).toList();if(available.isEmpty()){p.sendMessage(msg("no-ranks"));return;}
        Inventory inv=Bukkit.createInventory(new ShopHolder(ShopHolder.Menu.MAIN,null,0),27,color(getConfig().getString("settings.shop-title","&8Rank Shop")));
        int[] slots={10,12,14,16,22};int i=0;for(RankDefinition rank:available){if(i>=slots.length)break;ItemStack item=new ItemStack(rank.material());ItemMeta meta=item.getItemMeta();meta.setDisplayName(rank.displayName());List<String> lore=new ArrayList<>();for(String line:rank.description())lore.add(color(line));lore.add(color("&7World: &f"+p.getWorld().getName()));lore.add(color("&eClick to choose duration"));meta.setLore(lore);item.setItemMeta(meta);inv.setItem(slots[i++],item);}
        p.openInventory(inv);
    }
    private void openDuration(Player p,RankDefinition rank){Inventory inv=Bukkit.createInventory(new ShopHolder(ShopHolder.Menu.DURATION,rank.id(),0),27,color(getConfig().getString("settings.duration-title","&8Choose duration")));
        int[] months={1,3,6,12};int[] slots={10,12,14,16};for(int i=0;i<months.length;i++){int m=months[i];Double price=rank.prices().get(m);if(price==null)continue;ItemStack item=new ItemStack(Material.CLOCK);ItemMeta meta=item.getItemMeta();meta.setDisplayName(color("&a"+m+" Month"+(m==1?"":"s")));meta.setLore(List.of(color("&7Price: &e"+money(price)),color("&eClick to continue")));item.setItemMeta(meta);inv.setItem(slots[i],item);}p.openInventory(inv);
    }
    private void openConfirm(Player p,RankDefinition rank,int months){double price=rank.prices().getOrDefault(months,-1.0);if(price<=0)return;Inventory inv=Bukkit.createInventory(new ShopHolder(ShopHolder.Menu.CONFIRM,rank.id(),months),27,color(getConfig().getString("settings.confirm-title","&8Confirm purchase")));
        ItemStack yes=new ItemStack(Material.LIME_WOOL);ItemMeta ym=yes.getItemMeta();ym.setDisplayName(color("&a&lCONFIRM PURCHASE"));ym.setLore(List.of(color("&7Rank: "+rank.displayName()),color("&7Duration: &f"+months+" month(s)"),color("&7Cost: &e"+money(price)),color("&7World: &f"+p.getWorld().getName())));yes.setItemMeta(ym);inv.setItem(11,yes);
        ItemStack no=new ItemStack(Material.RED_WOOL);ItemMeta nm=no.getItemMeta();nm.setDisplayName(color("&cCancel"));no.setItemMeta(nm);inv.setItem(15,no);p.openInventory(inv);
    }
    @EventHandler public void onInventoryClick(InventoryClickEvent event){if(!(event.getWhoClicked() instanceof Player p))return;if(!(event.getInventory().getHolder() instanceof ShopHolder holder))return;event.setCancelled(true);if(event.getRawSlot()<0||event.getRawSlot()>=event.getInventory().getSize())return;
        if(holder.menu()==ShopHolder.Menu.MAIN){int slot=event.getRawSlot();List<Integer> slots=List.of(10,12,14,16,22);int index=slots.indexOf(slot);if(index<0)return;List<RankDefinition> available=ranks.values().stream().filter(RankDefinition::enabled).toList();if(index<available.size())openDuration(p,available.get(index));}
        else if(holder.menu()==ShopHolder.Menu.DURATION){int[] slots={10,12,14,16};int[] months={1,3,6,12};for(int i=0;i<slots.length;i++)if(event.getRawSlot()==slots[i]){RankDefinition rank=ranks.get(holder.rankId());if(rank!=null&&rank.prices().containsKey(months[i])){if(getConfig().getBoolean("settings.confirm-purchase",true))openConfirm(p,rank,months[i]);else purchase(p,rank,months[i]);}return;}}
        else if(holder.menu()==ShopHolder.Menu.CONFIRM){if(event.getRawSlot()==11){RankDefinition rank=ranks.get(holder.rankId());if(rank!=null)purchase(p,rank,holder.months());}else if(event.getRawSlot()==15)openMain(p);}
    }
    private void purchase(Player p,RankDefinition rank,int months){
        if(processing.contains(p.getUniqueId())){p.sendMessage(msg("already-processing"));return;}if(economy==null||luckPerms==null){p.sendMessage(economy==null?msg("economy-missing"):msg("luckperms-missing"));return;}
        String world=p.getWorld().getName();double price=rank.prices().getOrDefault(months,-1.0);if(price<=0){p.sendMessage(msg("invalid-duration"));return;}if(economy.getBalance(p)<price){send(p,"insufficient-funds",Map.of("price",money(price),"balance",money(economy.getBalance(p))));return;}
        processing.add(p.getUniqueId());p.closeInventory();
        final Database.ActiveRank previous;try{previous=database.getActive(p.getUniqueId(),world);}catch(SQLException ex){processing.remove(p.getUniqueId());p.sendMessage(msg("purchase-failed"));getLogger().severe(ex.getMessage());return;}
        long now=System.currentTimeMillis();long expiry=now+Duration.ofDays(30L*months).toMillis();
        // Withdraw only after the target LuckPerms group is confirmed to exist.
        if(luckPerms.getGroupManager().getGroup(rank.luckPermsGroup())==null){processing.remove(p.getUniqueId());p.sendMessage(color("&cLuckPerms group '"+rank.luckPermsGroup()+"' does not exist."));return;}
        var response=economy.withdrawPlayer(p,price);if(!response.transactionSuccess()){processing.remove(p.getUniqueId());p.sendMessage(msg("purchase-failed"));return;}
        UUID uuid=p.getUniqueId();String player=p.getName();
        luckPerms.getUserManager().loadUser(uuid).thenCompose(user->{
            if(previous!=null)removeWorldGroup(user,previous.group(),world);
            InheritanceNode node=InheritanceNode.builder(rank.luckPermsGroup()).withContext(getConfig().getString("settings.world-context-key","world"),world).expiry(Duration.ofMillis(Math.max(1000,expiry-System.currentTimeMillis()))).build();
            user.data().add(node);return luckPerms.getUserManager().saveUser(user);
        }).whenComplete((unused,error)->Bukkit.getScheduler().runTask(this,()->{
            processing.remove(uuid);
            if(error!=null){economy.depositPlayer(p,price);p.sendMessage(msg("purchase-failed"));getLogger().severe("LuckPerms purchase failed: "+error.getMessage());return;}
            try{database.savePurchase(uuid,player,world,rank.id(),rank.luckPermsGroup(),months,price,now,expiry);send(p,"purchase-success",Map.of("rank",rank.displayName(),"months",String.valueOf(months),"world",world));}
            catch(SQLException ex){p.sendMessage(color("&cRank applied, but purchase history could not be saved. Contact an administrator."));getLogger().severe(ex.getMessage());}
        }));
    }
    private void removeWorldGroup(User user,String group,String world){String key=getConfig().getString("settings.world-context-key","world");for(Node node:new HashSet<>(user.getNodes(NodeType.INHERITANCE))){InheritanceNode inheritance=(InheritanceNode)node;if(inheritance.getGroupName().equalsIgnoreCase(group)&&inheritance.getContexts().contains(key,world))user.data().remove(node);}}
    private void cleanupExpired(){if(luckPerms==null||database==null)return;try{for(Database.ExpiredRank expired:database.expired(System.currentTimeMillis())){database.deleteActive(expired.uuid(),expired.world());Player online=Bukkit.getPlayer(expired.uuid());if(online!=null)online.sendMessage(color("&8[&aRankShop&8] &eYour "+expired.rankId()+" rank has expired in world "+expired.world()+"."));}}catch(SQLException e){getLogger().warning("Expiry cleanup failed: "+e.getMessage());}}
}
