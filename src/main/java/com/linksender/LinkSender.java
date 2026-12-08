package com.linksender;

import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.*;

public class LinkSender extends JavaPlugin {

  private static final Set<String> RESERVED = Set.of("create", "delete", "list", "reload");

  private final HashMap<String, String> links = new HashMap<>();

  private File linksFile;
  private FileConfiguration linksConfig;

  @Override
  public void onEnable() {

    createLinksFile();
    loadLinks();

    PluginCommand command = getCommand("link");
    if (command != null) {
      command.setExecutor(this);
      command.setTabCompleter(this);
    }

    getLogger().info("Link-Sender enabled");
  }

  @Override
  public void onDisable() {
  }

  private void createLinksFile() {

    linksFile = new File(getDataFolder(), "links.yml");

    if (!linksFile.exists()) {
      linksFile.getParentFile().mkdirs();
      saveResource("links.yml", false);
    }

    linksConfig = YamlConfiguration.loadConfiguration(linksFile);
  }

  private void loadLinks() {

    links.clear();

    ConfigurationSection section = linksConfig.getConfigurationSection("links");
    if (section == null)
      return;

    for (String key : section.getKeys(false)) {

      String url = section.getString(key);

      if (url == null || !isValidUrl(url)) {
        getLogger().warning("Ignoring link '" + key + "': invalid URL (must start with http:// or https://).");
        continue;
      }

      links.put(key.toLowerCase(), url);
    }
  }

  private boolean saveLinks() {

    try {
      linksConfig.save(linksFile);
      return true;
    } catch (IOException e) {
      getLogger().severe("Could not save links.yml: " + e.getMessage());
      return false;
    }
  }

  private void reloadLinks() {

    linksConfig = YamlConfiguration.loadConfiguration(linksFile);
    loadLinks();
  }

  private void setLink(String name, String url) {
    removeKey(name);
    linksConfig.set("links." + name, url);
  }

  private boolean removeKey(String name) {

    ConfigurationSection section = linksConfig.getConfigurationSection("links");
    if (section == null)
      return false;

    boolean found = false;

    for (String key : new ArrayList<>(section.getKeys(false))) {
      if (key.equalsIgnoreCase(name)) {
        linksConfig.set("links." + key, null);
        found = true;
      }
    }

    return found;
  }

  private boolean isValidUrl(String url) {

    try {
      URI uri = new URI(url);
      String scheme = uri.getScheme();

      return scheme != null
          && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
          && uri.getHost() != null;

    } catch (URISyntaxException e) {
      return false;
    }
  }

  private Component createLinkMessage(String name, String url) {

    return Component.text("🔗 ")
        .append(Component.text(name, NamedTextColor.AQUA))
        .append(Component.text(" | Click to open", NamedTextColor.GRAY))
        .clickEvent(ClickEvent.openUrl(url));
  }

  private boolean noPerm(CommandSender sender, String permission) {

    if (sender.hasPermission(permission))
      return false;

    sender.sendMessage("§cYou don't have permission.");
    return true;
  }

  @Override
  public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

    if (args.length == 0) {
      sender.sendMessage("§7Usage:");
      sender.sendMessage("§e/link create <name> <url>");
      sender.sendMessage("§e/link delete <name>");
      sender.sendMessage("§e/link list");
      sender.sendMessage("§e/link reload");
      sender.sendMessage("§e/link <name> [player]");
      return true;
    }

    switch (args[0].toLowerCase()) {

      case "create": {

        if (noPerm(sender, "link.create"))
          return true;

        if (args.length != 3) {
          sender.sendMessage("§eUsage: /link create <name> <url>");
          if (args.length > 3)
            sender.sendMessage("§cThe URL cannot contain spaces.");
          return true;
        }

        String name = args[1].toLowerCase();
        String url = args[2];

        if (!name.matches("[a-z0-9_-]+")) {
          sender.sendMessage("§cName can only contain letters, numbers, '_' and '-'.");
          return true;
        }

        if (RESERVED.contains(name)) {
          sender.sendMessage("§cThat name is reserved.");
          return true;
        }

        if (!isValidUrl(url)) {
          sender.sendMessage("§cInvalid URL. It must start with http:// or https://");
          return true;
        }

        reloadLinks();
        setLink(name, url);

        if (!saveLinks()) {
          sender.sendMessage("§cCould not save links.yml (see console).");
          return true;
        }

        loadLinks();
        sender.sendMessage("§aLink '" + name + "' created.");
        return true;
      }

      case "delete": {

        if (noPerm(sender, "link.delete"))
          return true;

        if (args.length < 2) {
          sender.sendMessage("§eUsage: /link delete <name>");
          return true;
        }

        String name = args[1].toLowerCase();

        reloadLinks();

        if (!removeKey(name)) {
          sender.sendMessage("§cThat link does not exist.");
          return true;
        }

        if (!saveLinks()) {
          sender.sendMessage("§cCould not save links.yml (see console).");
          return true;
        }

        loadLinks();
        sender.sendMessage("§aLink deleted.");
        return true;
      }

      case "list": {

        if (noPerm(sender, "link.list"))
          return true;

        sender.sendMessage("§7Available links:");

        for (String key : links.keySet()) {
          sender.sendMessage("§e- " + key);
        }

        return true;
      }

      case "reload": {

        if (noPerm(sender, "link.reload"))
          return true;

        reloadLinks();
        sender.sendMessage("§aLinks reloaded.");
        return true;
      }
    }

    String name = args[0].toLowerCase();

    if (!links.containsKey(name)) {
      sender.sendMessage("§cThat link does not exist.");
      return true;
    }

    String url = links.get(name);
    Component message = createLinkMessage(name, url);

    if (args.length == 1) {

      if (!(sender instanceof Player)) {
        sender.sendMessage("§cFrom the console you must specify a player: /link <name> <player>");
        return true;
      }

      if (!sender.hasPermission("link.me")) {
        sender.sendMessage("§cYou don't have permission.");
        return true;
      }

      sender.sendMessage(message);
      return true;
    }

    if (args.length == 2) {

      if (!sender.hasPermission("link.send")) {
        sender.sendMessage("§cOnly OPs can send links.");
        return true;
      }

      Player target = Bukkit.getPlayer(args[1]);

      if (target == null) {
        sender.sendMessage("§cPlayer not found.");
        return true;
      }

      target.sendMessage(message);
      sender.sendMessage("§aLink sent to " + target.getName());
      return true;
    }

    sender.sendMessage("§eUsage: /link " + name + " [player]");
    return true;
  }

  @Override
  public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {

    List<String> completions = new ArrayList<>();

    if (args.length == 1) {

      if (sender.hasPermission("link.create"))
        completions.add("create");

      if (sender.hasPermission("link.delete"))
        completions.add("delete");

      if (sender.hasPermission("link.list"))
        completions.add("list");

      if (sender.hasPermission("link.reload"))
        completions.add("reload");

      completions.addAll(links.keySet());
    }

    if (args.length == 2) {

      String first = args[0].toLowerCase();

      if (first.equals("delete") && sender.hasPermission("link.delete"))
        completions.addAll(links.keySet());

      if (links.containsKey(first) && sender.hasPermission("link.send")) {
        for (Player p : Bukkit.getOnlinePlayers()) {
          completions.add(p.getName());
        }
      }
    }

    String typed = args[args.length - 1].toLowerCase();
    completions.removeIf(s -> !s.toLowerCase().startsWith(typed));

    return completions;
  }
}
