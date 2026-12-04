package me.hubcore;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HubGui implements InventoryHolder {
    public Inventory inv;
    public final Map<Integer, List<String>> actions = new HashMap<Integer, List<String>>();
    public Inventory getInventory() { return inv; }
}
