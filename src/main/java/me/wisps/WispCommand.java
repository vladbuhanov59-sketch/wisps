package me.wisps;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class WispCommand implements TabExecutor {

    private static final String PERM = "wisps.admin";

    private final WispsPlugin plugin;
    private final WispManager manager;

    public WispCommand(WispsPlugin plugin, WispManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            msg(sender, "У вас нет прав.", NamedTextColor.RED);
            return true;
        }
        if (args.length == 0) {
            help(sender, label);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "spawn" -> spawn(sender, args, label);
            case "remove" -> remove(sender, args, label);
            case "list" -> list(sender);
            case "toggle" -> toggle(sender);
            case "reload" -> {
                plugin.reloadAll();
                msg(sender, "Конфиг перезагружен.", NamedTextColor.GREEN);
            }
            default -> help(sender, label);
        }
        return true;
    }

    private void help(CommandSender s, String label) {
        msg(s, "/" + label + " spawn <sparkle|energy> [кол-во] [игрок] - создать висп(ов) возле игрока (по умолчанию возле вас)", NamedTextColor.YELLOW);
        msg(s, "/" + label + " remove [nearest|<радиус>|all] - удалить виспов", NamedTextColor.YELLOW);
        msg(s, "/" + label + " list - список и количество виспов", NamedTextColor.YELLOW);
        msg(s, "/" + label + " toggle - вкл/выкл случайный спавн", NamedTextColor.YELLOW);
        msg(s, "/" + label + " reload - перезагрузить конфиг", NamedTextColor.YELLOW);
    }

    private void spawn(CommandSender sender, String[] args, String label) {
        if (args.length < 2) {
            msg(sender, "Использование: /" + label + " spawn <sparkle|energy> [кол-во] [игрок]", NamedTextColor.RED);
            return;
        }
        WispType type = WispType.fromId(args[1]);
        if (type == null) {
            msg(sender, "Неизвестный тип. Доступно: sparkle, energy.", NamedTextColor.RED);
            return;
        }

        // Остальные аргументы: число = количество, иначе имя игрока (в любом порядке)
        int count = 1;
        Player target = null;
        for (int i = 2; i < args.length; i++) {
            try {
                count = Math.max(1, Math.min(50, Integer.parseInt(args[i])));
            } catch (NumberFormatException ex) {
                target = Bukkit.getPlayerExact(args[i]);
                if (target == null) {
                    msg(sender, "Игрок не найден или не в сети: " + args[i], NamedTextColor.RED);
                    return;
                }
            }
        }

        if (target == null) {
            if (sender instanceof Player self) {
                target = self;
            } else {
                msg(sender, "Из консоли укажите игрока: /" + label + " spawn <тип> [кол-во] <игрок>", NamedTextColor.RED);
                return;
            }
        }

        for (int i = 0; i < count; i++) {
            manager.spawnNear(type, target);
        }
        msg(sender, "Создано: " + type.displayName() + " x" + count + " возле " + target.getName(),
                NamedTextColor.GREEN);
    }

    private void remove(CommandSender sender, String[] args, String label) {
        String mode = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "nearest";

        if (mode.equals("all")) {
            int n = manager.removeAll();
            msg(sender, "Удалено виспов: " + n, NamedTextColor.GREEN);
            return;
        }
        if (!(sender instanceof Player p)) {
            msg(sender, "Из консоли доступно только: remove all", NamedTextColor.RED);
            return;
        }
        if (mode.equals("nearest")) {
            LivingEntity e = manager.nearest(p.getLocation(), 32);
            if (e == null) {
                msg(sender, "Рядом (32 блока) нет виспов.", NamedTextColor.RED);
                return;
            }
            WispType t = manager.typeOf(e);
            e.remove();
            msg(sender, "Удалён: " + (t == null ? "висп" : t.displayName()), NamedTextColor.GREEN);
            return;
        }
        try {
            double radius = Double.parseDouble(mode);
            if (radius <= 0 || radius > 1000) {
                msg(sender, "Радиус должен быть от 1 до 1000.", NamedTextColor.RED);
                return;
            }
            int n = manager.removeWithin(p.getLocation(), radius);
            msg(sender, "Удалено виспов в радиусе " + radius + ": " + n, NamedTextColor.GREEN);
        } catch (NumberFormatException ex) {
            msg(sender, "Использование: /" + label + " remove [nearest|<радиус>|all]", NamedTextColor.RED);
        }
    }

    private void list(CommandSender sender) {
        List<LivingEntity> all = manager.allWisps();
        int sparkle = 0;
        int energy = 0;
        for (LivingEntity e : all) {
            if (manager.typeOf(e) == WispType.SPARKLE) {
                sparkle++;
            } else {
                energy++;
            }
        }
        msg(sender, "Виспов всего: " + all.size() + " (Спаркл: " + sparkle + ", Энергосфера: " + energy + ")",
                NamedTextColor.AQUA);

        if (sender instanceof Player p) {
            List<LivingEntity> near = new ArrayList<>();
            for (LivingEntity e : all) {
                if (e.getWorld() == p.getWorld()) {
                    near.add(e);
                }
            }
            near.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(p.getLocation())));
            for (int i = 0; i < Math.min(10, near.size()); i++) {
                LivingEntity e = near.get(i);
                Location l = e.getLocation();
                WispType t = manager.typeOf(e);
                msg(sender, String.format("  %s: %d %d %d (%.0f бл.)",
                        t == null ? "?" : t.displayName(),
                        l.getBlockX(), l.getBlockY(), l.getBlockZ(),
                        l.distance(p.getLocation())), NamedTextColor.GRAY);
            }
        }
    }

    private void toggle(CommandSender sender) {
        boolean now = !plugin.getConfig().getBoolean("random-spawn.enabled", true);
        plugin.getConfig().set("random-spawn.enabled", now);
        plugin.saveConfig();
        msg(sender, "Случайный спавн: " + (now ? "включён" : "выключен"),
                now ? NamedTextColor.GREEN : NamedTextColor.YELLOW);
    }

    private static void msg(CommandSender s, String text, NamedTextColor color) {
        s.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(PERM)) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(List.of("spawn", "remove", "list", "toggle", "reload"), args[0]);
        }
        if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "spawn":
                    return filter(List.of("sparkle", "energy"), args[1]);
                case "remove":
                    return filter(List.of("nearest", "all", "10", "25", "50"), args[1]);
                default:
                    return List.of();
            }
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("spawn")) {
            List<String> options = new ArrayList<>(List.of("1", "5", "10"));
            for (Player p : Bukkit.getOnlinePlayers()) {
                options.add(p.getName());
            }
            return filter(options, args[args.length - 1]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String o : options) {
            if (o.startsWith(p)) {
                out.add(o);
            }
        }
        return out;
    }
}
