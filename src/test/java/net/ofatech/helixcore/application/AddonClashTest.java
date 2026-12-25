package net.ofatech.helixcore.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.helixcore.application.ability.AbilityService;
import net.ofatech.helixcore.application.summon.SummonService;
import net.ofatech.helixcore.domain.model.ability.Ability;
import net.ofatech.helixcore.domain.model.ability.AbilityUse;
import net.ofatech.helixcore.domain.model.ability.Activation;
import net.ofatech.helixcore.domain.model.summon.Summon;
import net.ofatech.helixcore.domain.ports.Summoner;
import org.junit.jupiter.api.Test;

/** Two mods registering the same id: one written rule decides, whatever the loading order. */
class AddonClashTest {

    private static final PlayerId ANA = PlayerId.of(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    private final AbilityService abilities = new AbilityService(TestTables.fresh(), null, null, null);

    private static Ability jab(String words) {
        return new Ability("demo:jab", Activation.PRESS) {
            @Override
            public void onUse(PlayerId player, AbilityUse use) {}

            @Override
            public String incantation() {
                return words;
            }
        };
    }

    @Test
    void theHigherPriorityWinsInEitherOrder() {
        Ability low = jab("");
        Ability high = jab("");

        abilities.register("amod", 0, low);
        abilities.register("zmod", 5, high);
        assertThat(abilities.find("demo:jab")).containsSame(high);

        AbilityService other = new AbilityService(TestTables.fresh(), null, null, null);
        other.register("zmod", 5, high);
        other.register("amod", 0, low);
        assertThat(other.find("demo:jab")).containsSame(high);
    }

    @Test
    void aTieGoesToTheModIdFirstInTheAlphabet() {
        Ability first = jab("");
        abilities.register("amod", 0, first);
        abilities.register("zmod", 0, jab(""));

        assertThat(abilities.find("demo:jab")).containsSame(first);
    }

    @Test
    void takingAnEntryOutLetsTheNextModTakeOver() {
        Ability next = jab("");
        abilities.register("zmod", 0, next);
        Subscription winner = abilities.register("amod", 0, jab(""));

        winner.close();

        assertThat(abilities.find("demo:jab")).containsSame(next);
    }

    @Test
    void theCallWithoutAModStillReplacesWhatItRegisteredBefore() {
        Ability second = jab("");
        abilities.register(jab(""));
        abilities.register(second);

        assertThat(abilities.find("demo:jab")).containsSame(second);
    }

    @Test
    void anyModReplacesWhatHelixCoreItselfRegistered() {
        Ability mods = jab("");
        abilities.register("helixcore", Entries.BUILT_IN, jab(""));
        abilities.register("zmod", 0, mods);

        assertThat(abilities.find("demo:jab")).containsSame(mods);
    }

    @Test
    void theWordsOfAnAbilityNotInUseDoNothing() {
        abilities.register("amod", 0, jab("rise"));
        abilities.register("zmod", 0, jab("fall"));

        assertThat(abilities.say(ANA, "fall")).isEmpty();
    }

    @Test
    void aSummonKeepsTheLeashOfTheOneInUse() {
        List<Double> leashes = new ArrayList<>();
        SummonService summons = new SummonService(
                TestTables.fresh(),
                new Summoner() {
                    @Override
                    public boolean spawn(PlayerId owner, Call call, java.util.function.BooleanSupplier wanted) {
                        return false;
                    }

                    @Override
                    public int active(PlayerId owner, String summonId) {
                        return 0;
                    }

                    @Override
                    public void bind(String summonId, double leash, double sharedDamage) {
                        leashes.add(leash);
                    }

                    @Override
                    public java.util.List<Out> out(PlayerId owner, String summonId) {
                        return java.util.List.of();
                    }

                    @Override
                    public void dismiss(PlayerId owner, java.util.UUID body) {}

                    @Override
                    public void dismiss(PlayerId owner) {}
                },
                null,
                null,
                null);

        Subscription winner = summons.register("amod", 0, wolf(5));
        summons.register("zmod", 0, wolf(20));
        winner.close();

        assertThat(leashes).containsExactly(5.0, 5.0, 20.0);
    }

    private static Summon wolf(double leash) {
        return new Summon("demo:wolf", "Wolf", "Wolf", Optional.empty(), 1)
                .withBond(new Summon.Bond(List.of(), Optional.empty(), leash, 0));
    }
}
