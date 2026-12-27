package com.craftserver.moneyrankshop;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class ShopHolder implements InventoryHolder {
    public enum Menu { MAIN, DURATION, CONFIRM }
    private final Menu menu; private final String rankId; private final int months;
    public ShopHolder(Menu menu,String rankId,int months){this.menu=menu;this.rankId=rankId;this.months=months;}
    public Menu menu(){return menu;} public String rankId(){return rankId;} public int months(){return months;}
    @Override public Inventory getInventory(){return null;}
}
