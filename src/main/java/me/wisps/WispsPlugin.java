package me.wisps;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class WispsPlugin extends JavaPlugin {

    private WispManager manager;
    private BukkitTask behaviorTask;
    private BukkitTask spawnTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        manager = new WispManager(this);

        PluginCommand cmd = getCommand("wisp");
        if (cmd != null) {
            WispCommand handler = new WispCommand(this, manager);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }
        getServer().getPluginManager().registerEvents(new WispListener(manager), this);

        startTasks();
    }

    @Override
    public void onDisable() {
        stopTasks();
    }

    public void reloadAll() {
        reloadConfig();
        manager.reload();
        startTasks();
    }

    private void startTasks() {
        stopTasks();
        long behaviorInterval = Math.max(1, getConfig().getInt("wisps.tick-interval", 5));
        long spawnInterval = Math.max(1, getConfig().getInt("random-spawn.interval-seconds", 30)) * 20L;

        behaviorTask = getServer().getScheduler().runTaskTimer(this, manager::tickWisps, 20L, behaviorInterval);
        spawnTask = getServer().getScheduler().runTaskTimer(this, manager::randomSpawnCycle, spawnInterval, spawnInterval);
    }

    private void stopTasks() {
        if (behaviorTask != null) {
            behaviorTask.cancel();
            behaviorTask = null;
        }
        if (spawnTask != null) {
            spawnTask.cancel();
            spawnTask = null;
        }
    }
}
