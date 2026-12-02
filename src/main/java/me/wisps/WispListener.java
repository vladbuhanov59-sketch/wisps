package me.wisps;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityTargetEvent;

public final class WispListener implements Listener {

    private final WispManager manager;

    public WispListener(WispManager manager) {
        this.manager = manager;
    }

    /** Энергосфера (Vex) не атакует сама, если can-attack: false - урон идёт только от эффекта. */
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent event) {
        if (manager.canEnergyAttack()) {
            return;
        }
        if (manager.typeOf(event.getEntity()) == WispType.ENERGY) {
            event.setCancelled(true);
        }
    }
}
