package net.ofatech.helixcore.application.creature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.api.PowersApi;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.application.item.EquipmentService;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.item.ItemPower.Where;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A creature's gear powers are on its body while the body is out, under the source "gear". */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CreatureGearPowersTest {

    private static final PlayerId ANA = PlayerId.of(new UUID(0, 1));
    private static final Stored HEALTH_RING = new Stored("helixcore:health-ring", "{}");

    private final EquipmentService equipment = new EquipmentService(TestTables.fresh(), null, null, null);
    private final List<Object[]> set = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final Map<UUID, List<Stored>> gearByCreature = new java.util.HashMap<>();

    private boolean gearOn = true;
    private final PowersApi powers = (PowersApi) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                if (!"set".equals(method.getName())) {
                    return null;
                }
                PlayerId holder = (PlayerId) args[0];
                String source = (String) args[1];
                @SuppressWarnings("unchecked")
                List<Contribution> gives = (List<Contribution>) args[2];
                if ("gear".equals(source)) {
                    set.add(new Object[] {holder.value(), source, new ArrayList<>(gives)});
                }
                return null;
            });
    private final CreatureGearPowers gearPowers = new CreatureGearPowers(
            equipment, powers, (message, throwable) -> errors.add(message), gearByCreature::get, () -> gearOn);

    @BeforeEach
    void start() {
        equipment.register(
                new ItemPower(HEALTH_RING.itemId(), Where.HELD, List.of(new TraitBonus("helixcore:max-health", 10))));
        set.clear();
        errors.clear();
        gearByCreature.clear();
        gearOn = true;
    }

    private UUID rex(UUID body, UUID creature, Stored... gear) {
        gearByCreature.put(creature, List.of(gear));
        return creature;
    }

    private List<Contribution> lastGear(UUID body) {
        for (int i = set.size() - 1; i >= 0; i--) {
            Object[] call = set.get(i);
            if (((String) call[1]).equals("gear") && call[0].equals(body)) {
                @SuppressWarnings("unchecked")
                List<Contribution> gives = (List<Contribution>) call[2];
                return gives;
            }
        }
        return null;
    }

    private List<Object[]> gearCallsFor(UUID body) {
        List<Object[]> calls = new ArrayList<>();
        for (Object[] call : set) {
            if ("gear".equals(call[1]) && call[0].equals(body)) {
                calls.add(call);
            }
        }
        return calls;
    }

    // ---- case 2: same body given powers twice is not doubled ----

    @Test
    void sameBodyGivenPowersTwiceIsNotDoubled() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING)); // reload / respawn
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // ---- case 1: same power from a second item, removing one removes only its share ----

    @Test
    void removingOneItemRemovesOnlyItsShare() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING, HEALTH_RING));
        assertThat(lastGear(body))
                .containsExactly(
                        new TraitBonus("helixcore:max-health", 10), new TraitBonus("helixcore:max-health", 10));
        gearByCreature.put(creature, List.of(HEALTH_RING));
        gearPowers.gearChanged(creature); // one item taken off while out
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // ---- case 3: give/take while out changes at once; while away, at the next body ----

    @Test
    void gearChangedWhileOutAppliesAtOnce() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature));
        assertThat(lastGear(body)).isEmpty();
        gearByCreature.put(creature, List.of(HEALTH_RING));
        gearPowers.gearChanged(creature);
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    @Test
    void whileAwayNothingChangesUntilTheNextBody() {
        UUID body = UUID.randomUUID();
        UUID nextBody = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        gearPowers.bodyLeft(body);
        assertThat(lastGear(body)).isEmpty(); // taken off when the body left
        gearByCreature.put(creature, List.of()); // taken off while away
        gearPowers.gearChanged(creature); // not out: nothing is set
        assertThat(lastGear(body)).isEmpty();
        gearPowers.bodyAppeared(nextBody, rex(nextBody, creature));
        assertThat(lastGear(nextBody)).isEmpty();
    }

    // ---- case A: body comes back after unload / restart, powers are on again ----

    @Test
    void returningBodyGetsItsGearPowersAgain() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
        gearPowers.bodyLeft(body); // unload
        assertThat(lastGear(body)).isEmpty();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING)); // load again
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // ---- leave and appear of the same body id, in both orders ----

    @Test
    void leaveThenAppearOfTheSameBodyId() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        gearPowers.bodyLeft(body);
        assertThat(lastGear(body)).isEmpty();
        gearPowers.bodyAppeared(body, rex(body, creature));
        assertThat(lastGear(body)).isEmpty();
    }

    @Test
    void appearThenLeaveOfTheSameBodyId() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
        gearPowers.bodyLeft(body);
        assertThat(lastGear(body)).isEmpty();
    }

    // ---- an item given while the body is appearing is read inside the lock ----

    @Test
    void itemGivenWhileAppearingWinsOverTheOldGear() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        UUID individual = rex(body, creature);
        gearByCreature.put(creature, List.of(HEALTH_RING)); // the item is there when the body appears
        gearPowers.bodyAppeared(body, individual);
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // ---- case 5: body goes, nothing left ----

    @Test
    void bodyLeftTakesTheGearPowersOff() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
        gearPowers.bodyLeft(body);
        assertThat(lastGear(body)).isEmpty();
    }

    // ---- case 6: setting off stops powers, on again returns them ----

    @Test
    void gearOffStopsPowersAndGearOnReturnsThem() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
        gearOn = false;
        gearPowers.settingChanged();
        assertThat(lastGear(body)).isEmpty();
        gearOn = true;
        gearPowers.settingChanged(); // body did not leave, powers come back
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // Off then quickly on: the "off" notice may be handled after the setting is on again.
    @Test
    void aLateOffNoticeDoesNotTakeAwayWhatTheSettingAllowsAgain() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        gearOn = true; // already back on when the older change is delivered
        gearPowers.settingChanged();
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // gear off: a change to a creature that is out is not applied at all.
    @Test
    void gearChangedIgnoresTheSetting() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearOn = false;
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING, HEALTH_RING));
        assertThat(lastGear(body)).isEmpty(); // nothing is given while gear is off
        gearByCreature.put(creature, List.of(HEALTH_RING)); // one item taken back
        gearPowers.gearChanged(creature); // gear off: not applied
        assertThat(lastGear(body)).isEmpty(); // still nothing
        // switch on: the new gear comes on for the body that is out
        gearOn = true;
        gearPowers.gearChanged(creature);
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // The setting is read again inside the lock for each body:
    // switched off between bodies, the second gets nothing.
    @Test
    void theSettingIsReadAgainForEachBody() {
        UUID bodyA = UUID.randomUUID();
        UUID bodyB = UUID.randomUUID();
        UUID creatureA = UUID.randomUUID();
        UUID creatureB = UUID.randomUUID();
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        CreatureGearPowers toggling = new CreatureGearPowers(
                equipment,
                powers,
                (message, throwable) -> {},
                gearByCreature::get,
                () -> reads.getAndIncrement() < 3); // true for two appearances and one body, false for the other
        toggling.bodyAppeared(bodyA, rex(bodyA, creatureA, HEALTH_RING));
        toggling.bodyAppeared(bodyB, rex(bodyB, creatureB, HEALTH_RING));
        int before = set.size();
        toggling.settingChanged();
        assertThat((List<?>) set.get(before)[2]).isNotEmpty();
        assertThat((List<?>) set.get(before + 1)[2]).isEmpty();
    }

    @Test
    void bodyAppearingWhileGearIsOffIsClearedOfWhatItStillWore() {
        gearOn = false;
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        assertThat(lastGear(body)).isEmpty();
        gearOn = true;
        gearPowers.settingChanged();
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // ---- case 7: unknown mod power skipped with one log line, item kept, others work ----

    @Test
    void unknownPowerIsSkippedAndTheOthersStillWork() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        Stored unknown = new Stored("unknown:thing", "{}");
        gearByCreature.put(creature, List.of(unknown, HEALTH_RING));
        gearPowers.bodyAppeared(body, rex(body, creature, unknown, HEALTH_RING));
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
        assertThat(errors).hasSize(1);
        assertThat(errors.get(0)).contains("unknown:thing");
        gearPowers.gearChanged(creature);
        assertThat(errors).hasSize(1);
    }

    // ---- case 8: health powers only change the trait, no heal or kill in our code ----

    @Test
    void healthPowerIsAppliedAndRemovedWithoutTouchingHealth() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        assertThat(lastGear(body)).containsExactly(new TraitBonus("helixcore:max-health", 10));
        gearPowers.bodyLeft(body);
        assertThat(lastGear(body)).isEmpty();
    }

    // ---- case 9: one creature's error does not stop the others ----

    @Test
    void oneBodyThatCannotBePowersDoesNotStopTheOthersOnAppear() {
        UUID bodyA = UUID.randomUUID();
        UUID bodyB = UUID.randomUUID();
        UUID creatureA = UUID.randomUUID();
        UUID creatureB = UUID.randomUUID();
        AtomicBoolean failA = new AtomicBoolean(true);
        PowersApi failing = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if ("set".equals(method.getName())
                            && failA.get()
                            && "gear".equals(args[1])
                            && args[0].equals(PlayerId.of(bodyA))) {
                        throw new IllegalStateException("this body's powers cannot be applied");
                    }
                    if ("set".equals(method.getName()) && "gear".equals(args[1])) {
                        set.add(new Object[] {((PlayerId) args[0]).value(), args[1], new ArrayList<>((List<?>) args[2])
                        });
                    }
                    return null;
                });
        CreatureGearPowers failingPowers =
                new CreatureGearPowers(equipment, failing, (m, t) -> errors.add(m), gearByCreature::get, () -> true);
        gearByCreature.put(creatureA, List.of(HEALTH_RING));
        gearByCreature.put(creatureB, List.of(HEALTH_RING));
        assertThatCode(() -> failingPowers.bodyAppeared(bodyA, rex(bodyA, creatureA, HEALTH_RING)))
                .doesNotThrowAnyException();
        failingPowers.bodyAppeared(bodyB, rex(bodyB, creatureB, HEALTH_RING));
        assertThat(errors).hasSize(1);
        assertThat(lastGear(bodyB)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    @Test
    void aSettingChangeKeepsGoingWhenOneBodyFails() {
        UUID bodyA = UUID.randomUUID();
        UUID bodyB = UUID.randomUUID();
        UUID creatureA = UUID.randomUUID();
        UUID creatureB = UUID.randomUUID();
        AtomicBoolean failA = new AtomicBoolean(true);
        PowersApi failing = (PowersApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {PowersApi.class}, (proxy, method, args) -> {
                    if ("set".equals(method.getName())
                            && "gear".equals(args[1])
                            && failA.getAndSet(false)
                            && args[0].equals(PlayerId.of(bodyA))) {
                        throw new IllegalStateException("this body's powers cannot be applied");
                    }
                    if ("set".equals(method.getName()) && "gear".equals(args[1])) {
                        set.add(new Object[] {((PlayerId) args[0]).value(), args[1], new ArrayList<>((List<?>) args[2])
                        });
                    }
                    return null;
                });
        CreatureGearPowers failingPowers =
                new CreatureGearPowers(equipment, failing, (m, t) -> errors.add(m), gearByCreature::get, () -> true);
        gearByCreature.put(creatureA, List.of(HEALTH_RING));
        gearByCreature.put(creatureB, List.of(HEALTH_RING));
        failingPowers.bodyAppeared(bodyA, rex(bodyA, creatureA, HEALTH_RING));
        failingPowers.bodyAppeared(bodyB, rex(bodyB, creatureB, HEALTH_RING));
        failingPowers.settingChanged();
        assertThat(errors).hasSize(1);
        assertThat(lastGear(bodyB)).containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    // ---- point E: leave and change exclude each other ----

    @Test
    void gearChangedOnABodyThatLeftSetsNothing() {
        UUID body = UUID.randomUUID();
        UUID creature = UUID.randomUUID();
        gearPowers.bodyAppeared(body, rex(body, creature, HEALTH_RING));
        gearPowers.bodyLeft(body);
        gearByCreature.put(creature, List.of(HEALTH_RING));
        gearPowers.gearChanged(creature); // not out: nothing is set
        assertThat(lastGear(body)).isEmpty();
    }
}
