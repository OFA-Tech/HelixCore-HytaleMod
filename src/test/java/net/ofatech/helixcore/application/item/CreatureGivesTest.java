package net.ofatech.helixcore.application.item;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.helixcore.application.TestTables;
import net.ofatech.helixcore.domain.model.item.AccessorySlot.Stored;
import net.ofatech.helixcore.domain.model.item.ItemPower;
import net.ofatech.helixcore.domain.model.item.ItemPower.Where;
import net.ofatech.helixcore.domain.model.power.Contribution;
import net.ofatech.helixcore.domain.model.power.Contribution.TraitBonus;
import org.junit.jupiter.api.Test;

/** Which contributions of a carried item work on a creature body: ONE place decides the kinds. */
class CreatureGivesTest {

    private static final Stored HEALTH_RING = new Stored("helixcore:health-ring", "{}");
    private static final Stored SPEED_BOOTS = new Stored("helixcore:speed-boots", "{}");
    private static final Stored UNKNOWN = new Stored("unknown:thing", "{}");

    private EquipmentService equipment(ItemPower... powers) {
        EquipmentService equipment = new EquipmentService(TestTables.fresh(), null, null, null);
        for (ItemPower power : powers) {
            equipment.register(power);
        }
        return equipment;
    }

    @Test
    void aHealthPowerCarriedWorksOnACreatureBody() {
        EquipmentService equipment = equipment(
                new ItemPower(HEALTH_RING.itemId(), Where.HELD, List.of(new TraitBonus("helixcore:max-health", 10))));
        assertThat(equipment.creatureGives(HEALTH_RING.itemId()))
                .containsExactly(new TraitBonus("helixcore:max-health", 10));
        assertThat(equipment.givesSomethingToACreature(HEALTH_RING.itemId())).isTrue();
    }

    @Test
    void moveSpeedAndFlightArePlayersOnly() {
        EquipmentService equipment = equipment(
                new ItemPower(SPEED_BOOTS.itemId(), Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))));
        assertThat(equipment.creatureGives(SPEED_BOOTS.itemId())).isEmpty();
        assertThat(equipment.givesSomethingToACreature(SPEED_BOOTS.itemId())).isFalse();
    }

    @Test
    void aWornPowerDoesNotWorkOnACreatureBody() {
        EquipmentService equipment = equipment(
                new ItemPower(HEALTH_RING.itemId(), Where.WORN, List.of(new TraitBonus("helixcore:max-health", 10))));
        assertThat(equipment.creatureGives(HEALTH_RING.itemId())).isEmpty();
        assertThat(equipment.givesSomethingToACreature(HEALTH_RING.itemId())).isFalse();
    }

    @Test
    void anyCountsWhenCarried() {
        EquipmentService equipment = equipment(
                new ItemPower(HEALTH_RING.itemId(), Where.ANY, List.of(new TraitBonus("helixcore:max-health", 10))));
        assertThat(equipment.creatureGives(HEALTH_RING.itemId()))
                .containsExactly(new TraitBonus("helixcore:max-health", 10));
    }

    @Test
    void unknownPowerGivesNothingAndIsRefused() {
        EquipmentService equipment = equipment();
        assertThat(equipment.creatureGives(UNKNOWN.itemId())).isEmpty();
        assertThat(equipment.givesSomethingToACreature(UNKNOWN.itemId())).isFalse();
    }

    @Test
    void oneUsablePowerIsEnough() {
        EquipmentService equipment = equipment(
                new ItemPower(SPEED_BOOTS.itemId(), Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))),
                new ItemPower(HEALTH_RING.itemId(), Where.HELD, List.of(new TraitBonus("helixcore:max-health", 10))));
        assertThat(equipment.givesSomethingToACreature(HEALTH_RING.itemId())).isTrue();
        assertThat(equipment.givesSomethingToACreature(SPEED_BOOTS.itemId())).isFalse();
    }

    // ONE place: one allowed and one refused trait of each kind it knows.

    @Test
    void maxHealthWorksAndMoveSpeedDoesNot() {
        EquipmentService health = equipment(new ItemPower(
                "helixcore:health-ring", Where.HELD, List.of(new TraitBonus("helixcore:max-health", 10))));
        assertThat(health.creatureGives("helixcore:health-ring"))
                .containsExactly(new TraitBonus("helixcore:max-health", 10));

        EquipmentService speed = equipment(new ItemPower(
                "helixcore:speed-boots", Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))));
        assertThat(speed.creatureGives("helixcore:speed-boots")).isEmpty();
    }

    @Test
    void invulnerableWorksAndFlightDoesNot() {
        EquipmentService gear = equipment(
                new ItemPower("helixcore:charm", Where.HELD, List.of(new TraitBonus("helixcore:invulnerable", 1))));
        assertThat(gear.creatureGives("helixcore:charm")).containsExactly(new TraitBonus("helixcore:invulnerable", 1));

        EquipmentService wings =
                equipment(new ItemPower("helixcore:wings", Where.HELD, List.of(new TraitBonus("helixcore:flight", 1))));
        assertThat(wings.creatureGives("helixcore:wings")).isEmpty();
    }

    @Test
    void fallImmunityWorksAndFlightDoesNot() {
        EquipmentService gear = equipment(
                new ItemPower("helixcore:boots", Where.HELD, List.of(new TraitBonus("helixcore:fall-immunity", 1))));
        assertThat(gear.creatureGives("helixcore:boots")).containsExactly(new TraitBonus("helixcore:fall-immunity", 1));

        EquipmentService wings =
                equipment(new ItemPower("helixcore:wings", Where.HELD, List.of(new TraitBonus("helixcore:flight", 1))));
        assertThat(wings.creatureGives("helixcore:wings")).isEmpty();
    }

    @Test
    void reflectWorksAndMoveSpeedDoesNot() {
        EquipmentService gear = equipment(
                new ItemPower("helixcore:mirror", Where.HELD, List.of(new TraitBonus("helixcore:reflect", 0.5))));
        assertThat(gear.creatureGives("helixcore:mirror")).containsExactly(new TraitBonus("helixcore:reflect", 0.5));

        EquipmentService speed = equipment(new ItemPower(
                "helixcore:speed-boots", Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))));
        assertThat(speed.creatureGives("helixcore:speed-boots")).isEmpty();
    }

    @Test
    void guardWorksAndMoveSpeedDoesNot() {
        EquipmentService gear =
                equipment(new ItemPower("helixcore:ward", Where.HELD, List.of(new TraitBonus("helixcore:guard", 2))));
        assertThat(gear.creatureGives("helixcore:ward")).containsExactly(new TraitBonus("helixcore:guard", 2));

        EquipmentService speed = equipment(new ItemPower(
                "helixcore:speed-boots", Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))));
        assertThat(speed.creatureGives("helixcore:speed-boots")).isEmpty();
    }

    @Test
    void pierceWorksAndMoveSpeedDoesNot() {
        EquipmentService gear =
                equipment(new ItemPower("helixcore:lance", Where.HELD, List.of(new TraitBonus("helixcore:pierce", 1))));
        assertThat(gear.creatureGives("helixcore:lance")).containsExactly(new TraitBonus("helixcore:pierce", 1));

        EquipmentService speed = equipment(new ItemPower(
                "helixcore:speed-boots", Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))));
        assertThat(speed.creatureGives("helixcore:speed-boots")).isEmpty();
    }

    @Test
    void strengthWorksAndMoveSpeedDoesNot() {
        EquipmentService gear = equipment(
                new ItemPower("helixcore:gauntlet", Where.HELD, List.of(new TraitBonus("helixcore:strength", 1))));
        assertThat(gear.creatureGives("helixcore:gauntlet")).containsExactly(new TraitBonus("helixcore:strength", 1));

        EquipmentService speed = equipment(new ItemPower(
                "helixcore:speed-boots", Where.HELD, List.of(new TraitBonus("helixcore:move-speed", 0.5))));
        assertThat(speed.creatureGives("helixcore:speed-boots")).isEmpty();
    }

    @Test
    void resistancePrefixWorksAndMaxManaDoesNot() {
        EquipmentService gear = equipment(new ItemPower(
                "helixcore:charm", Where.HELD, List.of(new TraitBonus("helixcore:resistance-fire", 0.5))));
        assertThat(gear.creatureGives("helixcore:charm"))
                .containsExactly(new TraitBonus("helixcore:resistance-fire", 0.5));

        EquipmentService mana = equipment(
                new ItemPower("helixcore:gem", Where.HELD, List.of(new TraitBonus("helixcore:max-mana", 10))));
        assertThat(mana.creatureGives("helixcore:gem")).isEmpty();
    }

    @Test
    void banePrefixWorksAndMaxStaminaDoesNot() {
        EquipmentService gear = equipment(
                new ItemPower("helixcore:sword", Where.HELD, List.of(new TraitBonus("helixcore:bane-undead", 1))));
        assertThat(gear.creatureGives("helixcore:sword")).containsExactly(new TraitBonus("helixcore:bane-undead", 1));

        EquipmentService stamina = equipment(
                new ItemPower("helixcore:gem", Where.HELD, List.of(new TraitBonus("helixcore:max-stamina", 10))));
        assertThat(stamina.creatureGives("helixcore:gem")).isEmpty();
    }

    @Test
    void weaknessToPrefixWorksAndAnAbilityGrantDoesNot() {
        EquipmentService gear = equipment(new ItemPower(
                "helixcore:charm", Where.HELD, List.of(new TraitBonus("helixcore:weakness-to-undead", 1))));
        assertThat(gear.creatureGives("helixcore:charm"))
                .containsExactly(new TraitBonus("helixcore:weakness-to-undead", 1));

        EquipmentService ability = equipment(
                new ItemPower("helixcore:wand", Where.HELD, List.of(new Contribution.AbilityGrant("helixcore:zap"))));
        assertThat(ability.creatureGives("helixcore:wand")).isEmpty();
    }

    @Test
    void weaknessItemPrefixWorksAndALookDoesNot() {
        EquipmentService gear = equipment(new ItemPower(
                "helixcore:charm", Where.HELD, List.of(new TraitBonus("helixcore:weakness-item-helixcore:sword", 1))));
        assertThat(gear.creatureGives("helixcore:charm"))
                .containsExactly(new TraitBonus("helixcore:weakness-item-helixcore:sword", 1));

        EquipmentService look =
                equipment(new ItemPower("helixcore:cloak", Where.HELD, List.of(new Contribution.Look("eyes", "red"))));
        assertThat(look.creatureGives("helixcore:cloak")).isEmpty();
    }
}
