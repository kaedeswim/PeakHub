package me.hubcore;

import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/** Vault = compatibilidad con LuckPerms, PermissionsEx, GroupManager, zPermissions, UltraPerms, bPermissions, etc. */
public class VaultHook {
    private Permission perm;
    private Chat chat;

    public VaultHook() { load(); }

    public void load() {
        RegisteredServiceProvider<Permission> rp = Bukkit.getServicesManager().getRegistration(Permission.class);
        if (rp != null) perm = rp.getProvider();
        RegisteredServiceProvider<Chat> rc = Bukkit.getServicesManager().getRegistration(Chat.class);
        if (rc != null) chat = rc.getProvider();
    }

    public String group(Player p) {
        if (perm == null) load();
        try { return perm == null ? null : perm.getPrimaryGroup(p); } catch (Throwable t) { return null; }
    }
    public String prefix(Player p) {
        if (chat == null) load();
        try { return chat == null ? null : chat.getPlayerPrefix(p); } catch (Throwable t) { return null; }
    }
    public String suffix(Player p) {
        if (chat == null) load();
        try { return chat == null ? null : chat.getPlayerSuffix(p); } catch (Throwable t) { return null; }
    }
}
