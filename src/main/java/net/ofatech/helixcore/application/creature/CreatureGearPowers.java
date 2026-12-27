package net.ofatech.helixcore.application.creature;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.item.EquipmentService;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.power.Contribution;

/**
 * A creature's gear powers are on its body while the body is out, under the source {@code gear}. Setting them,
 * changing them with the gear and taking them off when the body leaves are all plain code: no Hytale class is
 * used, so it can be tested without a running game.
 *
 * <p>appear, leave and change exclude each other on this class's own lock, and every call to PowersApi happens
 * inside that lock while the body is still known to be out, so a body cannot leave between the check and the set.
 * PowersApi is never called while holding SummonService's lock, so a power listener that reaches back into
 * SummonService cannot deadlock here. PowerService's own listeners (traits, lasting effects, change listeners)
 * do not call back into this class, so holding this lock while calling it cannot deadlock either.
 *
 * <p>The creature-gear setting is asked once, in the place all three use, so a body that appears while the setting
 * is off gets no powers and gear changed while off is not applied.
 */
public final class CreatureGearPowers {

    private final EquipmentService items;
    private final PowersApi powers;
    private final BiConsumer<String, Throwable> errors;
    private final Function<UUID, List<Stored>> gearOf;
    private final Supplier<Boolean> gearEnabled;
    /** The live body of each creature whose gear powers are on it: body -> creature record id. */
    private final Map<UUID, UUID> out = new ConcurrentHashMap<>();

    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final Object lock = new Object();

    public CreatureGearPowers(
            EquipmentService items,
            PowersApi powers,
            BiConsumer<String, Throwable> errors,
            Function<UUID, List<Stored>> gearOf,
            Supplier<Boolean> gearEnabled) {
        this.items = items;
        this.powers = powers;
        this.errors = errors;
        this.gearOf = gearOf;
        this.gearEnabled = gearEnabled;
    }

    /** The body of this creature is now in the world: track it, and put its gear powers on it when the setting is on. */
    public void bodyAppeared(UUID body, UUID creature) {
        synchronized (lock) {
            out.put(body, creature);
            // Set even when it is nothing: a saved body may still wear a health bonus from before.
            setPowers(body, gearEnabled.get() ? contributions(gearOf.apply(creature)) : List.of());
        }
    }

    /** The body left the world: take its gear powers off. The set runs inside the lock after the check. */
    public void bodyLeft(UUID body) {
        synchronized (lock) {
            UUID creature = out.remove(body);
            if (creature != null) {
                setPowers(body, List.of());
            }
        }
    }

    /** This creature's gear changed: if its body is out, put the new powers on it at once. */
    public void gearChanged(UUID creature) {
        synchronized (lock) {
            UUID body = bodyOf(creature);
            if (body == null) {
                return; // not out: the next body will get them
            }
            if (!gearEnabled.get()) {
                return; // off now: not applied
            }
            // Check and set in the same exclusive section: the body cannot leave in between.
            setPowers(body, contributions(gearOf.apply(creature)));
        }
    }

    /** Turns creature gear powers off for every body that is out, or back on again. Bodies stay tracked. */
    public void gearOn(boolean on) {
        if (on) {
            if (!gearEnabled.get()) {
                return;
            }
            List<Map.Entry<UUID, UUID>> bodies;
            synchronized (lock) {
                bodies = new ArrayList<>(out.entrySet());
            }
            for (var entry : bodies) {
                synchronized (lock) {
                    if (!gearEnabled.get()) {
                        continue; // switched off in the middle: no more powers
                    }
                    if (!entry.getValue().equals(out.get(entry.getKey()))) {
                        continue; // the body left or was replaced in between
                    }
                    setPowers(entry.getKey(), contributions(gearOf.apply(entry.getValue())));
                }
            }
        } else {
            List<UUID> bodies;
            synchronized (lock) {
                bodies = new ArrayList<>(out.keySet());
            }
            for (UUID body : bodies) {
                synchronized (lock) {
                    if (!out.containsKey(body)) {
                        continue; // already left
                    }
                    setPowers(body, List.of());
                }
            }
        }
    }

    /** Puts powers on one body, catching any failure so one body never stops the others. */
    private void setPowers(UUID body, List<Contribution> gives) {
        try {
            powers.set(PlayerId.of(body), "gear", gives);
        } catch (RuntimeException e) {
            errors.accept("Gear powers of body " + body + " could not be applied", e);
        }
    }

    /** What this creature's gear gives a body, skipping an item whose mod or power is gone. */
    private List<Contribution> contributions(List<Stored> gear) {
        List<Contribution> gives = new ArrayList<>();
        for (Stored item : gear) {
            List<Contribution> itemGives = items.creatureGives(item.itemId());
            if (itemGives.isEmpty()) {
                if (reported.add(item.itemId())) {
                    errors.accept(
                            "Gear item " + item.itemId()
                                    + " gives a creature nothing on this server; the item stays in its record",
                            null);
                }
                continue;
            }
            gives.addAll(itemGives);
        }
        return gives;
    }

    private UUID bodyOf(UUID creature) {
        for (Map.Entry<UUID, UUID> entry : out.entrySet()) {
            if (entry.getValue().equals(creature)) {
                return entry.getKey();
            }
        }
        return null;
    }
}
