package me.wisps;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vex;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class WispManager {

    private final WispsPlugin plugin;
    private final NamespacedKey typeKey;

    private long runCounter = 0;
    private boolean particleWarned = false;

    // --- кэш настроек (обновляется в reload()) ---
    private boolean invulnerable;
    private int particleRange;
    private int adminSpawnRadius;
    private int soundEveryRuns;
    private int damageEveryRuns;

    private double sparkleRadius;
    private int sparkleEffectTicks;
    private int regenAmplifier;
    private int saturationAmplifier;

    private double energyRadius;
    private double energyDamage;
    private boolean energyCanAttack;

    public WispManager(WispsPlugin plugin) {
        this.plugin = plugin;
        this.typeKey = new NamespacedKey(plugin, "wisp_type");
        reload();
    }

    public void reload() {
        FileConfiguration c = plugin.getConfig();
        int tickInterval = Math.max(1, c.getInt("wisps.tick-interval", 5));

        invulnerable = c.getBoolean("wisps.invulnerable", true);
        particleRange = Math.max(150, c.getInt("wisps.particle-range", 160));
        adminSpawnRadius = Math.max(1, c.getInt("admin-spawn.radius-around-player", 8));
        soundEveryRuns = Math.max(1, c.getInt("wisps.sound-interval-ticks", 20) / tickInterval);
        damageEveryRuns = Math.max(1, c.getInt("wisps.energy.damage-interval-ticks", 20) / tickInterval);

        sparkleRadius = c.getDouble("wisps.sparkle.effect-radius", 5.0);
        sparkleEffectTicks = Math.max(1, c.getInt("wisps.sparkle.effect-seconds", 2) * 20);
        regenAmplifier = c.getInt("wisps.sparkle.regeneration-amplifier", 2);
        saturationAmplifier = c.getInt("wisps.sparkle.saturation-amplifier", 2);

        energyRadius = c.getDouble("wisps.energy.damage-radius", 5.0);
        energyDamage = c.getDouble("wisps.energy.damage-amount", 2.0);
        energyCanAttack = c.getBoolean("wisps.energy.can-attack", false);
    }

    public boolean canEnergyAttack() {
        return energyCanAttack;
    }

    // ------------------------------------------------------------------
    // Спавн / поиск / удаление
    // ------------------------------------------------------------------

    public LivingEntity spawn(WispType type, Location loc) {
        World world = loc.getWorld();
        if (type == WispType.SPARKLE) {
            return world.spawn(loc, Allay.class, a -> {
                prepare(a, type);
                a.setCanDuplicate(false);
            });
        }
        return world.spawn(loc, Vex.class, v -> {
            prepare(v, type);
            v.setLimitedLifetime(false);
        });
    }

    /** Спавн возле игрока: случайная точка в радиусе admin-spawn.radius-around-player. */
    public LivingEntity spawnNear(WispType type, Player player) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Location base = player.getLocation();
        double angle = rnd.nextDouble(0, Math.PI * 2);
        double dist = rnd.nextDouble(2, Math.max(3, adminSpawnRadius));
        Location loc = base.clone().add(
                Math.cos(angle) * dist,
                1 + rnd.nextInt(0, 3),
                Math.sin(angle) * dist);
        return spawn(type, loc);
    }

    private void prepare(LivingEntity e, WispType type) {
        e.setPersistent(true);
        e.setRemoveWhenFarAway(false);
        e.setSilent(true);
        e.setInvulnerable(invulnerable);
        e.setCanPickupItems(false);
        e.customName(Component.text(type.displayName()));
        e.setCustomNameVisible(false);
        e.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type.id());

        EntityEquipment eq = e.getEquipment();
        if (eq != null) {
            eq.setItemInMainHand(new ItemStack(Material.AIR));
            eq.setItemInOffHand(new ItemStack(Material.AIR));
        }
        ensureInvisible(e);
    }

    private void ensureInvisible(LivingEntity e) {
        if (!e.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
            // infinite, amplifier 1, без частиц (как в исходной команде)
            e.addPotionEffect(new PotionEffect(
                    PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 1, false, false));
        }
    }

    public WispType typeOf(Entity entity) {
        if (!(entity instanceof Allay) && !(entity instanceof Vex)) {
            return null;
        }
        String id = entity.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        return id == null ? null : WispType.fromId(id);
    }

    public List<LivingEntity> allWisps() {
        List<LivingEntity> list = new ArrayList<>();
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntitiesByClasses(Allay.class, Vex.class)) {
                if (e instanceof LivingEntity le && typeOf(e) != null) {
                    list.add(le);
                }
            }
        }
        return list;
    }

    public LivingEntity nearest(Location from, double maxDistance) {
        LivingEntity best = null;
        double bestSq = maxDistance * maxDistance;
        for (LivingEntity e : allWisps()) {
            if (e.getWorld() != from.getWorld()) {
                continue;
            }
            double d = e.getLocation().distanceSquared(from);
            if (d <= bestSq) {
                bestSq = d;
                best = e;
            }
        }
        return best;
    }

    public int removeWithin(Location center, double radius) {
        int removed = 0;
        double sq = radius * radius;
        for (LivingEntity e : allWisps()) {
            if (e.getWorld() == center.getWorld() && e.getLocation().distanceSquared(center) <= sq) {
                e.remove();
                removed++;
            }
        }
        return removed;
    }

    public int removeAll() {
        int removed = 0;
        for (LivingEntity e : allWisps()) {
            e.remove();
            removed++;
        }
        return removed;
    }

    // ------------------------------------------------------------------
    // Случайный спавн вокруг игроков
    // ------------------------------------------------------------------

    public void randomSpawnCycle() {
        FileConfiguration c = plugin.getConfig();
        if (!c.getBoolean("random-spawn.enabled", true)) {
            return;
        }

        int radius = Math.max(1, c.getInt("random-spawn.radius", 100));
        int minDist = Math.max(0, c.getInt("random-spawn.min-distance-from-player", 20));
        double chance = c.getDouble("random-spawn.chance-per-player", 0.5);
        int maxPerArea = c.getInt("random-spawn.max-per-player-area", 4);
        int maxTotal = c.getInt("random-spawn.max-total", 100);
        int minH = Math.max(0, c.getInt("random-spawn.min-height-above-ground", 1));
        int maxH = Math.max(minH, c.getInt("random-spawn.max-height-above-ground", 4));
        Set<String> worlds = new HashSet<>(c.getStringList("random-spawn.worlds"));
        int wSparkle = Math.max(0, c.getInt("random-spawn.weights.sparkle", 50));
        int wEnergy = Math.max(0, c.getInt("random-spawn.weights.energy", 50));
        if (wSparkle + wEnergy <= 0) {
            return;
        }

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        List<LivingEntity> all = allWisps();

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (all.size() >= maxTotal) {
                break;
            }
            if (p.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            World world = p.getWorld();
            boolean allowed = worlds.isEmpty()
                    ? world.getEnvironment() == World.Environment.NORMAL
                    : worlds.contains(world.getName());
            if (!allowed) {
                continue;
            }
            if (rnd.nextDouble() > chance) {
                continue;
            }

            Location pl = p.getLocation();
            int near = 0;
            for (LivingEntity e : all) {
                if (e.getWorld() != world) {
                    continue;
                }
                Location el = e.getLocation();
                if (Math.abs(el.getX() - pl.getX()) <= radius && Math.abs(el.getZ() - pl.getZ()) <= radius) {
                    near++;
                }
            }
            if (near >= maxPerArea) {
                continue;
            }

            Location spot = randomSpot(pl, radius, minDist, minH, maxH);
            if (spot == null) {
                continue;
            }

            WispType type = rnd.nextInt(wSparkle + wEnergy) < wSparkle ? WispType.SPARKLE : WispType.ENERGY;
            all.add(spawn(type, spot));
        }
    }

    private Location randomSpot(Location center, int radius, int minDist, int minH, int maxH) {
        World world = center.getWorld();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();

        for (int attempt = 0; attempt < 10; attempt++) {
            int dx = rnd.nextInt(-radius, radius + 1);
            int dz = rnd.nextInt(-radius, radius + 1);
            if ((long) dx * dx + (long) dz * dz < (long) minDist * minDist) {
                continue;
            }
            int x = center.getBlockX() + dx;
            int z = center.getBlockZ() + dz;
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            int ground = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
            int y = ground + 1 + rnd.nextInt(minH, maxH + 1);
            if (y >= world.getMaxHeight()) {
                continue;
            }
            return new Location(world, x + 0.5, y, z + 0.5);
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Поведение (аналог командных блоков)
    // ------------------------------------------------------------------

    public void tickWisps() {
        runCounter++;
        boolean doSound = runCounter % soundEveryRuns == 0;
        boolean doDamage = runCounter % damageEveryRuns == 0;

        for (LivingEntity e : allWisps()) {
            if (!e.isValid()) {
                continue;
            }
            WispType type = typeOf(e);
            if (type == null) {
                continue;
            }
            ensureInvisible(e);

            Location loc = e.getLocation();
            World w = loc.getWorld();

            if (type == WispType.SPARKLE) {
                particle(w, Particle.DRAGON_BREATH, loc, 5);
                particle(w, Particle.ELECTRIC_SPARK, loc, 5);
                if (doSound) {
                    w.playSound(loc, "minecraft:item.bucket.empty_lava", SoundCategory.MASTER, 2f, 2f);
                }
                double sq = sparkleRadius * sparkleRadius;
                for (Player p : w.getPlayers()) {
                    if (p.getLocation().distanceSquared(loc) <= sq) {
                        p.addPotionEffect(new PotionEffect(
                                PotionEffectType.REGENERATION, sparkleEffectTicks, regenAmplifier));
                        p.addPotionEffect(new PotionEffect(
                                PotionEffectType.SATURATION, sparkleEffectTicks, saturationAmplifier));
                    }
                }
            } else {
                particle(w, Particle.ELECTRIC_SPARK, loc, 5);
                particle(w, Particle.FLAME, loc, 10);
                if (doSound) {
                    w.playSound(loc, "minecraft:item.trident.return", SoundCategory.MASTER, 2f, 2f);
                }
                if (doDamage) {
                    Player target = nearestPlayer(w, loc, energyRadius);
                    if (target != null) {
                        target.damage(energyDamage);
                    }
                }
            }
        }
    }

    private Player nearestPlayer(World w, Location loc, double radius) {
        Player best = null;
        double bestSq = radius * radius;
        for (Player p : w.getPlayers()) {
            GameMode gm = p.getGameMode();
            if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) {
                continue;
            }
            double d = p.getLocation().distanceSquared(loc);
            if (d <= bestSq) {
                bestSq = d;
                best = p;
            }
        }
        return best;
    }

    private void particle(World w, Particle particle, Location loc, int count) {
        try {
            // force(true) + receivers(range): частицы видны далеко, а не только в 32 блоках
            var builder = particle.builder()
                    .location(loc)
                    .count(count)
                    .offset(0.3, 0.3, 0.3)
                    .extra(0.01)
                    .force(true)
                    .receivers(particleRange);
            if (particle.getDataType() == Float.class) {
                builder.data(1.0f);
            }
            builder.spawn();
        } catch (Exception ex) {
            if (!particleWarned) {
                particleWarned = true;
                plugin.getLogger().warning("Не удалось показать частицу " + particle + ": " + ex);
            }
        }
    }
}
